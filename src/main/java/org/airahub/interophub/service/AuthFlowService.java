package org.airahub.interophub.service;

import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import org.airahub.interophub.dao.AppRedirectAllowlistDao;
import org.airahub.interophub.dao.AppRegistryDao;
import org.airahub.interophub.dao.AuthLoginCodeDao;
import org.airahub.interophub.dao.HubSettingDao;
import org.airahub.interophub.dao.MagicLinkDao;
import org.airahub.interophub.dao.SessionDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.AppRedirectAllowlist;
import org.airahub.interophub.model.AppRegistry;
import org.airahub.interophub.model.AuthLoginCode;
import org.airahub.interophub.model.HubSetting;
import org.airahub.interophub.model.MagicLink;
import org.airahub.interophub.model.Session;
import org.airahub.interophub.model.User;

public class AuthFlowService {
    public static final String SESSION_COOKIE_NAME = "interophub_session";
    private static final String CDC_EMAIL_DOMAIN = "@cdc.gov";
    public static final String PARAM_APP_CODE = "app_code";
    public static final String PARAM_RETURN_TO = "return_to";
    public static final String PARAM_STATE = "state";
    public static final String PARAM_REQUESTED_URL = "requested_url";
    public static final String PARAM_CODE_CHALLENGE = "code_challenge";
    public static final String PARAM_CODE_CHALLENGE_METHOD = "code_challenge_method";
    public static final String PARAM_RESPONSE_MODE = "response_mode";
    public static final String PARAM_PROMPT = "prompt";
    /**
     * Servlet-session keys for an in-progress external sign-in. {@code prompt=login} revokes the
     * InteropHub auth session and clears its cookie, and leaves these keys in place.
     */
    public static final String EXTERNAL_AUTH_ATTRIBUTE_PREFIX = "interophub.externalAuth.";
    private static final String ATTR_EXTERNAL_APP_CODE = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "appCode";
    private static final String ATTR_EXTERNAL_RETURN_TO = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "returnTo";
    private static final String ATTR_EXTERNAL_STATE = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "state";
    private static final String ATTR_EXTERNAL_REQUESTED_URL = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "requestedUrl";
    private static final String ATTR_EXTERNAL_CODE_CHALLENGE = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "codeChallenge";
    private static final String ATTR_EXTERNAL_CODE_CHALLENGE_METHOD = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "codeChallengeMethod";
    private static final String ATTR_EXTERNAL_RESPONSE_MODE = EXTERNAL_AUTH_ATTRIBUTE_PREFIX + "responseMode";
    private static final String ATTR_INTERNAL_REQUESTED_URL = "interophub.internalAuth.requestedUrl";

    /** How long a sign-in link works; the sign-in email says so (EmailTemplates). */
    static final int MAGIC_LINK_DAYS = 7;
    private static final int SESSION_DAYS = 30;
    private static final int LOGIN_CODE_MINUTES = 5;
    private static final int MIN_STATE_LENGTH = 8;
    private static final int MAX_STATE_LENGTH = 255;
    private static final int MAX_URL_LENGTH = 500;
    private static final int MAX_APP_CODE_LENGTH = 60;

    private final MagicLinkDao magicLinkDao;
    private final SessionDao sessionDao;
    private final UserDao userDao;
    private final HubSettingDao hubSettingDao;
    private final AppRegistryDao appRegistryDao;
    private final AppRedirectAllowlistDao appRedirectAllowlistDao;
    private final AuthLoginCodeDao authLoginCodeDao;
    private final SecureRandom secureRandom;
    private final TopicSpaceAutoMembershipService autoMembershipService;

    public AuthFlowService() {
        this.magicLinkDao = new MagicLinkDao();
        this.sessionDao = new SessionDao();
        this.userDao = new UserDao();
        this.hubSettingDao = new HubSettingDao();
        this.appRegistryDao = new AppRegistryDao();
        this.appRedirectAllowlistDao = new AppRedirectAllowlistDao();
        this.authLoginCodeDao = new AuthLoginCodeDao();
        this.secureRandom = new SecureRandom();
        this.autoMembershipService = new TopicSpaceAutoMembershipService();
    }

    public String issueMagicLink(User user, HttpServletRequest request) {
        return issueMagicLink(user, request, null);
    }

    public String issueMagicLink(User user, HttpServletRequest request, ExternalAuthRequest externalAuthRequest) {
        return issueMagicLinkWithMetadata(user, request, externalAuthRequest).getMagicLinkUrl();
    }

    public IssuedMagicLink issueMagicLinkWithMetadata(User user, HttpServletRequest request,
            ExternalAuthRequest externalAuthRequest) {
        if (user == null || user.getUserId() == null) {
            throw new IllegalArgumentException("User is required before issuing a magic link.");
        }

        String rawToken = generateToken();
        MagicLink link = new MagicLink();
        link.setUserId(user.getUserId());
        link.setTokenHash(sha256(rawToken));
        link.setExpiresAt(LocalDateTime.now().plusDays(MAGIC_LINK_DAYS));
        link.setRequestIp(resolveIp(request.getRemoteAddr()));
        link.setUserAgent(trimToMax(request.getHeader("User-Agent"), 300));
        if (externalAuthRequest != null) {
            link.setAppId(externalAuthRequest.getAppId());
            link.setReturnTo(externalAuthRequest.getReturnTo());
            link.setStateNonce(externalAuthRequest.getState());
            link.setRequestedUrl(externalAuthRequest.getRequestedUrl());
            link.setCodeChallenge(externalAuthRequest.getCodeChallenge());
            link.setCodeChallengeMethod(externalAuthRequest.getCodeChallengeMethod());
        } else {
            recallInternalRequestedUrl(request)
                    .ifPresent(link::setRequestedUrl);
        }
        magicLinkDao.save(link);

        return new IssuedMagicLink(link.getMagicId(), buildMagicLinkUrl(rawToken));
    }

    public AuthenticatedSession consumeMagicLink(String rawToken, HttpServletRequest request) {
        if (rawToken == null || rawToken.isBlank()) {
            throw new IllegalArgumentException("Magic link token is required.");
        }

        byte[] tokenHash = sha256(rawToken.trim());
        MagicLink magicLink = magicLinkDao.findValidUnconsumedByTokenHash(tokenHash)
                .orElseThrow(() -> new IllegalArgumentException("Magic link is invalid or expired."));

        magicLinkDao.markConsumed(magicLink.getMagicId());

        User user = userDao.findById(magicLink.getUserId())
                .orElseThrow(() -> new IllegalStateException("User for magic link was not found."));

        if (!Boolean.TRUE.equals(user.getEmailVerified())) {
            user.setEmailVerified(Boolean.TRUE);
            userDao.saveOrUpdate(user);
        }

        // The email is proven at this point, so private Topic Spaces open to its domain can add this person.
        autoMembershipService.applyForUser(user);

        String rawSessionToken = generateToken();
        Session session = new Session();
        session.setUserId(user.getUserId());
        session.setSessionTokenHash(sha256(rawSessionToken));
        session.setExpiresAt(LocalDateTime.now().plusDays(SESSION_DAYS));
        session.setLastIp(resolveIp(request.getRemoteAddr()));
        session.setLastUserAgent(trimToMax(request.getHeader("User-Agent"), 300));
        sessionDao.save(session);

        String externalRedirectUrl = null;
        String internalRedirectUrl = null;
        ExternalAuthRequest externalAuthRequest = resolveExternalAuthRequestForMagicLink(magicLink);
        if (externalAuthRequest != null) {
            externalRedirectUrl = issueExternalLoginCodeRedirect(user, externalAuthRequest);
        } else {
            internalRedirectUrl = resolveInternalRedirectForMagicLink(magicLink);
        }

        return new AuthenticatedSession(user, rawSessionToken, externalRedirectUrl, internalRedirectUrl);
    }

    public boolean isMagicLinkTokenValid(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return false;
        }

        byte[] tokenHash = sha256(rawToken.trim());
        return magicLinkDao.findValidUnconsumedByTokenHash(tokenHash).isPresent();
    }

    public String issueExternalLoginCodeRedirect(User user, ExternalAuthRequest externalAuthRequest) {
        if (user == null || user.getUserId() == null) {
            throw new IllegalArgumentException("Authenticated user is required.");
        }
        if (externalAuthRequest == null || externalAuthRequest.getAppId() == null) {
            throw new IllegalArgumentException("External auth request is required.");
        }

        String rawLoginCode = generateToken();
        AuthLoginCode loginCode = new AuthLoginCode();
        loginCode.setUserId(user.getUserId());
        loginCode.setAppId(externalAuthRequest.getAppId());
        loginCode.setCodeHash(sha256(rawLoginCode));
        loginCode.setExpiresAt(LocalDateTime.now().plusMinutes(LOGIN_CODE_MINUTES));
        loginCode.setReturnTo(externalAuthRequest.getReturnTo());
        loginCode.setStateNonce(externalAuthRequest.getState());
        loginCode.setRequestedUrl(externalAuthRequest.getRequestedUrl());
        loginCode.setCodeChallenge(externalAuthRequest.getCodeChallenge());
        loginCode.setCodeChallengeMethod(externalAuthRequest.getCodeChallengeMethod());
        authLoginCodeDao.save(loginCode);

        return ExternalRedirect.build(
                externalAuthRequest.getReturnTo(),
                rawLoginCode,
                externalAuthRequest.getState(),
                externalAuthRequest.isFragmentResponse());
    }

    public Optional<ExternalAuthRequest> parseExternalAuthRequest(HttpServletRequest request) {
        String appCode = trimToNull(request.getParameter(PARAM_APP_CODE));
        String returnTo = trimToNull(request.getParameter(PARAM_RETURN_TO));
        String state = trimToNull(request.getParameter(PARAM_STATE));
        String requestedUrl = trimToNull(request.getParameter(PARAM_REQUESTED_URL));
        String codeChallenge = trimToNull(request.getParameter(PARAM_CODE_CHALLENGE));
        String codeChallengeMethod = trimToNull(request.getParameter(PARAM_CODE_CHALLENGE_METHOD));
        String responseMode = trimToNull(request.getParameter(PARAM_RESPONSE_MODE));

        if (appCode == null && returnTo == null && state == null && requestedUrl == null
                && codeChallenge == null && codeChallengeMethod == null && responseMode == null) {
            return Optional.empty();
        }

        AppRegistry appRegistry = appRegistryDao.findByAppCode(required(appCode, "app_code"))
                .orElseThrow(() -> new IllegalArgumentException("app_code is not registered."));

        boolean topicReference = GuideApps.TOPIC_REFERENCE.equals(appRegistry.getAppCode());
        if (topicReference) {
            TopicReferenceSignInRules.check(returnTo, codeChallenge, codeChallengeMethod, responseMode);
        }

        ExternalAuthRequest parsed = validateExternalAuthRequest(
                appRegistry,
                required(returnTo, "return_to"),
                required(state, "state"),
                required(requestedUrl, "requested_url"));
        if (topicReference) {
            parsed = parsed.withPkce(codeChallenge, codeChallengeMethod, true);
        }
        return Optional.of(parsed);
    }

    public void rememberExternalAuthRequest(HttpServletRequest request, ExternalAuthRequest externalAuthRequest) {
        if (request == null || externalAuthRequest == null) {
            return;
        }

        var session = request.getSession(true);
        session.setAttribute(ATTR_EXTERNAL_APP_CODE, externalAuthRequest.getAppCode());
        session.setAttribute(ATTR_EXTERNAL_RETURN_TO, externalAuthRequest.getReturnTo());
        session.setAttribute(ATTR_EXTERNAL_STATE, externalAuthRequest.getState());
        session.setAttribute(ATTR_EXTERNAL_REQUESTED_URL, externalAuthRequest.getRequestedUrl());
        if (externalAuthRequest.getCodeChallenge() == null) {
            session.removeAttribute(ATTR_EXTERNAL_CODE_CHALLENGE);
            session.removeAttribute(ATTR_EXTERNAL_CODE_CHALLENGE_METHOD);
            session.removeAttribute(ATTR_EXTERNAL_RESPONSE_MODE);
        } else {
            session.setAttribute(ATTR_EXTERNAL_CODE_CHALLENGE, externalAuthRequest.getCodeChallenge());
            session.setAttribute(ATTR_EXTERNAL_CODE_CHALLENGE_METHOD, externalAuthRequest.getCodeChallengeMethod());
            session.setAttribute(ATTR_EXTERNAL_RESPONSE_MODE,
                    externalAuthRequest.isFragmentResponse() ? "fragment" : null);
        }
    }

    public Optional<ExternalAuthRequest> recallExternalAuthRequest(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }

        var session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }

        String appCode = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_APP_CODE));
        String returnTo = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_RETURN_TO));
        String state = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_STATE));
        String requestedUrl = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_REQUESTED_URL));
        String codeChallenge = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_CODE_CHALLENGE));
        String codeChallengeMethod = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_CODE_CHALLENGE_METHOD));
        String responseMode = trimToNull((String) session.getAttribute(ATTR_EXTERNAL_RESPONSE_MODE));

        if (appCode == null || returnTo == null || state == null || requestedUrl == null) {
            return Optional.empty();
        }

        Optional<AppRegistry> appRegistry = appRegistryDao.findByAppCode(appCode);
        if (appRegistry.isEmpty()) {
            clearRememberedExternalAuthRequest(request);
            return Optional.empty();
        }

        try {
            ExternalAuthRequest parsed = validateExternalAuthRequest(appRegistry.get(), returnTo, state, requestedUrl);
            if (GuideApps.TOPIC_REFERENCE.equals(parsed.getAppCode())) {
                TopicReferenceSignInRules.check(returnTo, codeChallenge, codeChallengeMethod, responseMode);
                parsed = parsed.withPkce(codeChallenge, codeChallengeMethod, true);
            }
            return Optional.of(parsed);
        } catch (IllegalArgumentException ex) {
            clearRememberedExternalAuthRequest(request);
            return Optional.empty();
        }
    }

    public void clearRememberedExternalAuthRequest(HttpServletRequest request) {
        if (request == null) {
            return;
        }

        var session = request.getSession(false);
        if (session == null) {
            return;
        }

        session.removeAttribute(ATTR_EXTERNAL_APP_CODE);
        session.removeAttribute(ATTR_EXTERNAL_RETURN_TO);
        session.removeAttribute(ATTR_EXTERNAL_STATE);
        session.removeAttribute(ATTR_EXTERNAL_REQUESTED_URL);
        session.removeAttribute(ATTR_EXTERNAL_CODE_CHALLENGE);
        session.removeAttribute(ATTR_EXTERNAL_CODE_CHALLENGE_METHOD);
        session.removeAttribute(ATTR_EXTERNAL_RESPONSE_MODE);
    }

    private ExternalAuthRequest validateExternalAuthRequest(AppRegistry appRegistry, String returnTo, String state,
            String requestedUrl) {
        if (!Boolean.TRUE.equals(appRegistry.getEnabled()) || Boolean.TRUE.equals(appRegistry.getKillSwitch())) {
            throw new IllegalArgumentException("The selected application is not available for login.");
        }

        String appCode = trimToMax(required(trimToNull(appRegistry.getAppCode()), "app_code"), MAX_APP_CODE_LENGTH);
        String normalizedReturnTo = validateAbsoluteHttpUrl(required(returnTo, "return_to"), "return_to");
        String normalizedRequestedUrl = validateAbsoluteHttpUrl(required(requestedUrl, "requested_url"),
                "requested_url");
        String normalizedState = required(state, "state");
        if (normalizedState.length() < MIN_STATE_LENGTH || normalizedState.length() > MAX_STATE_LENGTH) {
            throw new IllegalArgumentException(
                    "state must be between " + MIN_STATE_LENGTH + " and " + MAX_STATE_LENGTH + " characters.");
        }

        List<AppRedirectAllowlist> allowlistEntries = appRedirectAllowlistDao
                .findEnabledByAppId(appRegistry.getAppId());
        boolean allowed = allowlistEntries.stream()
                .map(AppRedirectAllowlist::getBaseUrl)
                .map(this::trimToNull)
                .filter(baseUrl -> baseUrl != null)
                .anyMatch(baseUrl -> matchesAllowedBase(baseUrl, normalizedReturnTo));
        if (!allowed) {
            throw new IllegalArgumentException("return_to is not in the configured allowlist for this app_code.");
        }

        return new ExternalAuthRequest(appRegistry.getAppId(), appCode, normalizedReturnTo, normalizedState,
                normalizedRequestedUrl);
    }

    public Optional<User> findAuthenticatedUser(HttpServletRequest request) {
        Optional<String> token = extractSessionToken(request);
        if (token.isEmpty()) {
            rememberInternalRequestedUrl(request);
            return Optional.empty();
        }

        Optional<Session> session = sessionDao.findValidByTokenHash(sha256(token.get()));
        if (session.isEmpty()) {
            rememberInternalRequestedUrl(request);
            return Optional.empty();
        }

        Optional<User> user = userDao.findById(session.get().getUserId());
        if (user.isEmpty()) {
            rememberInternalRequestedUrl(request);
            return Optional.empty();
        }

        return user;
    }

    public void rememberInternalRequestedUrl(HttpServletRequest request) {
        if (request == null || !"GET".equalsIgnoreCase(request.getMethod())) {
            return;
        }

        String path = request.getRequestURI();
        String query = trimToNull(request.getQueryString());
        if (path == null || path.isBlank()) {
            return;
        }

        String contextPath = request.getContextPath();
        if (contextPath != null && !contextPath.isBlank() && path.startsWith(contextPath)) {
            path = path.substring(contextPath.length());
        }
        if (path.isBlank()) {
            path = "/";
        }
        if (!path.startsWith("/")) {
            path = "/" + path;
        }

        String candidate = query == null ? path : (path + "?" + query);
        String normalized = validateInternalRequestedUrl(candidate).orElse(null);
        if (normalized == null) {
            return;
        }

        request.getSession(true).setAttribute(ATTR_INTERNAL_REQUESTED_URL, normalized);
    }

    /**
     * Remembers an InteropHub path (such as a Small Group participation page) so the
     * next magic link returns there. A path that isn't a safe internal one is ignored.
     */
    public void rememberInternalReturn(HttpServletRequest request, String path) {
        if (request == null) {
            return;
        }
        validateInternalRequestedUrl(path)
                .ifPresent(accepted -> request.getSession(true).setAttribute(ATTR_INTERNAL_REQUESTED_URL, accepted));
    }

    /**
     * Remembers a hosted-guide path so the next magic link carries it. A new tab
     * that opens the link still returns there. Any other value is dropped.
     */
    public void rememberGuideViewReturn(HttpServletRequest request, String candidate) {
        if (request == null) {
            return;
        }
        String accepted = GuideViewReturn.accept(candidate).orElse(null);
        if (accepted == null) {
            clearRememberedInternalRequestedUrl(request);
            return;
        }
        request.getSession(true).setAttribute(ATTR_INTERNAL_REQUESTED_URL, accepted);
    }

    /** Stores an accepted guide path on the magic link and reads back where it will send the reader. */
    String guideViewReturnOnMagicLink(MagicLink link, String candidate) {
        if (link == null) {
            return null;
        }
        GuideViewReturn.accept(candidate).ifPresent(link::setRequestedUrl);
        if (resolveExternalAuthRequestForMagicLink(link) != null) {
            return null;
        }
        return resolveInternalRedirectForMagicLink(link);
    }

    boolean returnToMatchesAllowlist(String baseUrl, String returnToUrl) {
        try {
            return matchesAllowedBase(baseUrl, returnToUrl);
        } catch (RuntimeException ex) {
            return false;
        }
    }

    public Optional<String> recallInternalRequestedUrl(HttpServletRequest request) {
        if (request == null) {
            return Optional.empty();
        }

        var session = request.getSession(false);
        if (session == null) {
            return Optional.empty();
        }

        String requestedUrl = trimToNull((String) session.getAttribute(ATTR_INTERNAL_REQUESTED_URL));
        if (requestedUrl == null) {
            return Optional.empty();
        }

        Optional<String> normalized = validateInternalRequestedUrl(requestedUrl);
        if (normalized.isEmpty()) {
            clearRememberedInternalRequestedUrl(request);
            return Optional.empty();
        }
        return normalized;
    }

    public void clearRememberedInternalRequestedUrl(HttpServletRequest request) {
        if (request == null) {
            return;
        }

        var session = request.getSession(false);
        if (session == null) {
            return;
        }

        session.removeAttribute(ATTR_INTERNAL_REQUESTED_URL);
    }

    public Optional<User> findAuthenticatedAdminUser(HttpServletRequest request) {
        return findAuthenticatedUser(request)
                .filter(this::isAdminUser);
    }

    public Optional<User> findAuthenticatedCdcOrAdminUser(HttpServletRequest request) {
        return findAuthenticatedUser(request)
                .filter(this::isCdcOrAdminUser);
    }

    public boolean isAdminUser(User user) {
        return user != null && Boolean.TRUE.equals(user.getIsAdmin());
    }

    public boolean isCdcOrAdminUser(User user) {
        return isAdminUser(user) || hasEmailDomain(user, CDC_EMAIL_DOMAIN);
    }

    private boolean hasEmailDomain(User user, String requiredDomain) {
        if (user == null) {
            return false;
        }

        String email = user.getEmailNormalized();
        if (email == null || email.isBlank()) {
            email = user.getEmail();
        }
        if (email == null || email.isBlank()) {
            return false;
        }

        return email.trim().toLowerCase().endsWith(requiredDomain);
    }

    /**
     * Revokes the InteropHub auth-session row behind the session cookie. Does not invalidate the
     * servlet session, so an external sign-in remembered there survives {@code prompt=login}.
     */
    public void logout(HttpServletRequest request) {
        extractSessionToken(request)
                .ifPresent(token -> sessionDao.revokeByTokenHash(sha256(token)));
    }

    public Cookie buildSessionCookie(String rawSessionToken, HttpServletRequest request) {
        Cookie cookie = new Cookie(SESSION_COOKIE_NAME, rawSessionToken);
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setPath(resolveCookiePath(request));
        cookie.setMaxAge(SESSION_DAYS * 24 * 60 * 60);
        return cookie;
    }

    public Cookie buildClearedSessionCookie(HttpServletRequest request) {
        Cookie cookie = new Cookie(SESSION_COOKIE_NAME, "");
        cookie.setHttpOnly(true);
        cookie.setSecure(request.isSecure());
        cookie.setPath(resolveCookiePath(request));
        cookie.setMaxAge(0);
        return cookie;
    }

    private Optional<String> extractSessionToken(HttpServletRequest request) {
        Cookie[] cookies = request.getCookies();
        if (cookies == null) {
            return Optional.empty();
        }

        for (Cookie cookie : cookies) {
            if (SESSION_COOKIE_NAME.equals(cookie.getName())) {
                String value = cookie.getValue();
                if (value != null && !value.isBlank()) {
                    return Optional.of(value);
                }
                return Optional.empty();
            }
        }

        return Optional.empty();
    }

    private String buildMagicLinkUrl(String rawToken) {
        String baseUrl = hubSettingDao.findActive()
                .or(() -> hubSettingDao.findFirst())
                .map(HubSetting::getExternalBaseUrl)
                .map(String::trim)
                .filter(v -> !v.isBlank())
                .orElse("http://localhost:8080/hub");

        if (baseUrl.endsWith("/")) {
            return baseUrl + "magic-link?token=" + rawToken;
        }
        return baseUrl + "/magic-link?token=" + rawToken;
    }

    private String resolveCookiePath(HttpServletRequest request) {
        String contextPath = request.getContextPath();
        if (contextPath == null || contextPath.isBlank()) {
            return "/";
        }
        return contextPath;
    }

    private byte[] resolveIp(String rawIp) {
        if (rawIp == null || rawIp.isBlank()) {
            return null;
        }
        try {
            return InetAddress.getByName(rawIp).getAddress();
        } catch (Exception ex) {
            return null;
        }
    }

    private String generateToken() {
        byte[] bytes = new byte[32];
        secureRandom.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private byte[] sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return digest.digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Exception ex) {
            throw new IllegalStateException("Could not hash token.", ex);
        }
    }

    private String trimToMax(String value, int maxLength) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() <= maxLength) {
            return trimmed;
        }
        return trimmed.substring(0, maxLength);
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String required(String value, String label) {
        String normalized = trimToNull(value);
        if (normalized == null) {
            throw new IllegalArgumentException(label + " is required.");
        }
        return normalized;
    }

    private String validateAbsoluteHttpUrl(String value, String label) {
        String normalized = trimToMax(value, MAX_URL_LENGTH);
        if (!value.equals(normalized)) {
            throw new IllegalArgumentException(label + " exceeds maximum length of " + MAX_URL_LENGTH + " characters.");
        }
        URI uri = parseUri(normalized, label);
        if (!uri.isAbsolute()) {
            throw new IllegalArgumentException(label + " must be an absolute URL.");
        }
        String scheme = uri.getScheme();
        if (scheme == null ||
                !("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))) {
            throw new IllegalArgumentException(label + " must use http or https.");
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalArgumentException(label + " must include a host.");
        }
        return uri.toString();
    }

    private boolean matchesAllowedBase(String baseUrl, String returnToUrl) {
        URI base = parseUri(baseUrl, "allowlist base");
        URI target = parseUri(returnToUrl, "return_to");

        if (!equalsIgnoreCase(base.getScheme(), target.getScheme())) {
            return false;
        }
        if (!equalsIgnoreCase(base.getHost(), target.getHost())) {
            return false;
        }
        if (normalizePort(base) != normalizePort(target)) {
            return false;
        }

        String basePath = normalizePath(base.getPath());
        String targetPath = normalizePath(target.getPath());
        if ("/".equals(basePath)) {
            return true;
        }
        return targetPath.equals(basePath) || targetPath.startsWith(basePath + "/");
    }

    private URI parseUri(String raw, String label) {
        try {
            return new URI(raw);
        } catch (URISyntaxException ex) {
            throw new IllegalArgumentException(label + " is not a valid URL.");
        }
    }

    private boolean equalsIgnoreCase(String left, String right) {
        if (left == null || right == null) {
            return left == right;
        }
        return left.equalsIgnoreCase(right);
    }

    private int normalizePort(URI uri) {
        int port = uri.getPort();
        if (port != -1) {
            return port;
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private String normalizePath(String path) {
        if (path == null || path.isBlank()) {
            return "/";
        }
        if (!path.startsWith("/")) {
            return "/" + path;
        }
        if (path.length() > 1 && path.endsWith("/")) {
            return path.substring(0, path.length() - 1);
        }
        return path;
    }

    private Optional<String> validateInternalRequestedUrl(String value) {
        String original = trimToNull(value);
        String normalized = trimToMax(original, MAX_URL_LENGTH);
        if (normalized == null || normalized.length() != original.length()) {
            return Optional.empty();
        }
        if (!normalized.startsWith("/") || normalized.startsWith("//")) {
            return Optional.empty();
        }

        String path = normalized;
        int queryStart = normalized.indexOf('?');
        if (queryStart >= 0) {
            path = normalized.substring(0, queryStart);
        }
        if (path.equals("/home") || path.equals("/magic-link")) {
            return Optional.empty();
        }

        try {
            URI uri = new URI(normalized);
            if (uri.isAbsolute() || uri.getHost() != null || uri.getScheme() != null) {
                return Optional.empty();
            }
        } catch (URISyntaxException ex) {
            return Optional.empty();
        }

        return Optional.of(normalized);
    }

    private ExternalAuthRequest resolveExternalAuthRequestForMagicLink(MagicLink magicLink) {
        String returnTo = trimToNull(magicLink.getReturnTo());
        String state = trimToNull(magicLink.getStateNonce());
        String requestedUrl = trimToNull(magicLink.getRequestedUrl());

        if (returnTo == null && state == null && requestedUrl == null && magicLink.getAppId() == null) {
            return null;
        }

        if (magicLink.getAppId() != null) {
            return attachStoredPkce(validateExternalAuthRequest(
                    appRegistryDao.findById(magicLink.getAppId())
                            .orElseThrow(() -> new IllegalStateException("App for login request was not found.")),
                    required(returnTo, "return_to"),
                    required(state, "state"),
                    required(requestedUrl, "requested_url")), magicLink);
        }

        if (returnTo == null || state == null || requestedUrl == null) {
            return null;
        }

        Optional<AppRegistry> resolvedApp = findEnabledAppByReturnTo(returnTo);
        if (resolvedApp.isEmpty()) {
            return null;
        }

        return attachStoredPkce(validateExternalAuthRequest(resolvedApp.get(), returnTo, state, requestedUrl), magicLink);
    }

    private ExternalAuthRequest attachStoredPkce(ExternalAuthRequest request, MagicLink magicLink) {
        if (request == null || !GuideApps.TOPIC_REFERENCE.equals(request.getAppCode())) {
            return request;
        }
        String challenge = trimToNull(magicLink.getCodeChallenge());
        String method = trimToNull(magicLink.getCodeChallengeMethod());
        TopicReferenceSignInRules.check(request.getReturnTo(), challenge, method, "fragment");
        return request.withPkce(challenge, method, true);
    }

    private String resolveInternalRedirectForMagicLink(MagicLink magicLink) {
        return validateInternalRequestedUrl(trimToNull(magicLink.getRequestedUrl()))
                .orElse(null);
    }

    private Optional<AppRegistry> findEnabledAppByReturnTo(String returnTo) {
        List<AppRegistry> candidateApps = appRegistryDao.findAllOrdered().stream()
                .filter(app -> app.getAppId() != null)
                .filter(app -> Boolean.TRUE.equals(app.getEnabled()))
                .filter(app -> !Boolean.TRUE.equals(app.getKillSwitch()))
                .toList();

        for (AppRegistry app : candidateApps) {
            List<AppRedirectAllowlist> allowlistEntries = appRedirectAllowlistDao.findEnabledByAppId(app.getAppId());
            boolean matches = allowlistEntries.stream()
                    .map(AppRedirectAllowlist::getBaseUrl)
                    .map(this::trimToNull)
                    .filter(baseUrl -> baseUrl != null)
                    .anyMatch(baseUrl -> matchesAllowedBase(baseUrl, returnTo));
            if (matches) {
                return Optional.of(app);
            }
        }
        return Optional.empty();
    }

    public static class AuthenticatedSession {
        private final User user;
        private final String rawSessionToken;
        private final String externalRedirectUrl;
        private final String internalRedirectUrl;

        public AuthenticatedSession(User user, String rawSessionToken, String externalRedirectUrl,
                String internalRedirectUrl) {
            this.user = user;
            this.rawSessionToken = rawSessionToken;
            this.externalRedirectUrl = externalRedirectUrl;
            this.internalRedirectUrl = internalRedirectUrl;
        }

        public User getUser() {
            return user;
        }

        public String getRawSessionToken() {
            return rawSessionToken;
        }

        public Optional<String> getExternalRedirectUrl() {
            return Optional.ofNullable(externalRedirectUrl);
        }

        public Optional<String> getInternalRedirectUrl() {
            return Optional.ofNullable(internalRedirectUrl);
        }
    }

    public static class ExternalAuthRequest {
        private final Long appId;
        private final String appCode;
        private final String returnTo;
        private final String state;
        private final String requestedUrl;
        private final String codeChallenge;
        private final String codeChallengeMethod;
        private final boolean fragmentResponse;

        public ExternalAuthRequest(Long appId, String appCode, String returnTo, String state, String requestedUrl) {
            this(appId, appCode, returnTo, state, requestedUrl, null, null, false);
        }

        public ExternalAuthRequest(Long appId, String appCode, String returnTo, String state, String requestedUrl,
                String codeChallenge, String codeChallengeMethod, boolean fragmentResponse) {
            this.appId = appId;
            this.appCode = appCode;
            this.returnTo = returnTo;
            this.state = state;
            this.requestedUrl = requestedUrl;
            this.codeChallenge = codeChallenge;
            this.codeChallengeMethod = codeChallengeMethod;
            this.fragmentResponse = fragmentResponse;
        }

        public ExternalAuthRequest withPkce(String codeChallenge, String codeChallengeMethod, boolean fragmentResponse) {
            return new ExternalAuthRequest(appId, appCode, returnTo, state, requestedUrl, codeChallenge,
                    codeChallengeMethod, fragmentResponse);
        }

        public Long getAppId() {
            return appId;
        }

        public String getAppCode() {
            return appCode;
        }

        public String getReturnTo() {
            return returnTo;
        }

        public String getState() {
            return state;
        }

        public String getRequestedUrl() {
            return requestedUrl;
        }

        public String getCodeChallenge() {
            return codeChallenge;
        }

        public String getCodeChallengeMethod() {
            return codeChallengeMethod;
        }

        public boolean isFragmentResponse() {
            return fragmentResponse;
        }
    }

    public static class IssuedMagicLink {
        private final Long magicId;
        private final String magicLinkUrl;

        public IssuedMagicLink(Long magicId, String magicLinkUrl) {
            this.magicId = magicId;
            this.magicLinkUrl = magicLinkUrl;
        }

        public Long getMagicId() {
            return magicId;
        }

        public String getMagicLinkUrl() {
            return magicLinkUrl;
        }
    }
}
