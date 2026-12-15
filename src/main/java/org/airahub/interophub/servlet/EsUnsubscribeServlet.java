package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.service.EmailOptOutService;
import org.airahub.interophub.service.EmailPreferenceLinks;
import org.airahub.interophub.service.EsNormalizer;

/**
 * Public email preferences page, no sign-in required. Every link carries a
 * signed token for one address (email template design, Section 4.3); an
 * address alone no longer opens anyone's preferences.
 *
 * <ul>
 * <li>GET ?t=TOKEN: manage topic subscriptions, or unsubscribe from
 * everything.</li>
 * <li>GET ?t=TOKEN&amp;scope=all|topic:ID: confirm turning off one thing (a
 * GET never changes anything, so link scanners can't unsubscribe
 * people).</li>
 * <li>POST ?t=TOKEN&amp;scope=... with List-Unsubscribe=One-Click: the
 * one-click unsubscribe of RFC 8058, sent by mail clients.</li>
 * <li>GET without a valid token (including old ?email= links): a form that
 * emails a fresh link to the address.</li>
 * </ul>
 */
public class EsUnsubscribeServlet extends HttpServlet {

    private final EsSubscriptionDao esSubscriptionDao;
    private final EmailPreferenceLinks preferenceLinks;
    private final EmailOptOutService optOutService;

    public EsUnsubscribeServlet() {
        this.esSubscriptionDao = new EsSubscriptionDao();
        this.preferenceLinks = new EmailPreferenceLinks();
        this.optOutService = new EmailOptOutService();
    }

    // -------------------------------------------------------------------------
    // GET
    // -------------------------------------------------------------------------

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        String contextPath = request.getContextPath();
        String token = trimToNull(request.getParameter("t"));
        Optional<String> email = preferenceLinks.verify(token);
        if (email.isEmpty()) {
            renderRequestLink(response, contextPath, EsNormalizer.normalizeEmail(request.getParameter("email")),
                    token != null || request.getParameter("email") != null, false);
            return;
        }
        String emailNormalized = email.get();

        String scopeRaw = trimToNull(request.getParameter("scope"));
        if (scopeRaw != null) {
            Optional<EmailOptOutService.Scope> scope = optOutService.parseScope(scopeRaw);
            if (scope.isEmpty()) {
                renderManagePage(response, contextPath, token, emailNormalized,
                        "That link names something that no longer exists. Your current subscriptions are below.");
                return;
            }
            boolean done = "true".equals(request.getParameter("done"))
                    || optOutService.isAlreadyOff(emailNormalized, scope.get());
            renderScopePage(response, contextPath, token, emailNormalized, scope.get(), done);
            return;
        }
        if ("true".equals(request.getParameter("confirmed"))) {
            renderConfirmationPage(response, contextPath, token, emailNormalized);
            return;
        }
        if ("true".equals(request.getParameter("resubscribed"))) {
            renderResubscribedPage(response, contextPath, token, emailNormalized);
            return;
        }
        renderManagePage(response, contextPath, token, emailNormalized, null);
    }

    // -------------------------------------------------------------------------
    // POST
    // -------------------------------------------------------------------------

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        request.setCharacterEncoding("UTF-8");
        String contextPath = request.getContextPath();
        String action = trimToNull(request.getParameter("action"));

        if ("send_link".equals(action)) {
            optOutService.sendPreferencesLink(EsNormalizer.normalizeEmail(request.getParameter("email")));
            renderRequestLink(response, contextPath, null, false, true);
            return;
        }

        String token = trimToNull(request.getParameter("t"));
        Optional<String> email = preferenceLinks.verify(token);

        // RFC 8058 one-click: the mail client POSTs List-Unsubscribe=One-Click to the header URL.
        if ("One-Click".equals(request.getParameter("List-Unsubscribe"))) {
            Optional<EmailOptOutService.Scope> scope = optOutService.parseScope(request.getParameter("scope"));
            if (email.isEmpty() || scope.isEmpty()) {
                response.sendError(HttpServletResponse.SC_BAD_REQUEST, "Invalid unsubscribe link.");
                return;
            }
            optOutService.apply(email.get(), scope.get());
            response.setContentType("text/plain;charset=UTF-8");
            response.getWriter().println("Unsubscribed.");
            return;
        }

        if (email.isEmpty()) {
            renderRequestLink(response, contextPath, null, true, false);
            return;
        }
        String emailNormalized = email.get();
        String self = contextPath + EmailPreferenceLinks.PATH + "?t=" + token;

        if ("unsubscribe_scope".equals(action)) {
            Optional<EmailOptOutService.Scope> scope = optOutService.parseScope(request.getParameter("scope"));
            if (scope.isEmpty()) {
                response.sendRedirect(self);
                return;
            }
            optOutService.apply(emailNormalized, scope.get());
            response.sendRedirect(self + "&scope=" + URLEncoder.encode(scope.get().value(), StandardCharsets.UTF_8)
                    + "&done=true");
            return;
        }

        if ("unsubscribe_all".equals(action)) {
            optOutService.unsubscribeAll(emailNormalized);
            response.sendRedirect(self + "&confirmed=true");
            return;
        }

        if ("save".equals(action)) {
            // all_ids contains comma-separated IDs of every subscription shown on the page
            Set<Long> allIds = parseLongSet(trimToNull(request.getParameter("all_ids")));
            Set<Long> checkedIds = new HashSet<>();
            for (Long id : allIds) {
                if (request.getParameter("sub_" + id) != null) {
                    checkedIds.add(id);
                }
            }
            // Delete unchecked subscriptions, re-checking that each belongs to this address
            Set<Long> currentIds = new HashSet<>();
            for (EsSubscriptionDao.ActiveSubscriptionRow row : esSubscriptionDao
                    .findAllActiveByEmailNormalized(emailNormalized)) {
                currentIds.add(row.getEsSubscriptionId());
            }
            for (Long id : allIds) {
                if (!checkedIds.contains(id) && currentIds.contains(id)) {
                    esSubscriptionDao.removeById(id);
                }
            }
            response.sendRedirect(self);
            return;
        }

        if ("resubscribe_general".equals(action)) {
            Optional<EsSubscription> existing = esSubscriptionDao.findGeneralByEmailNormalized(emailNormalized);
            if (existing.isPresent()) {
                EsSubscription sub = existing.get();
                if (sub.getStatus() == EsSubscription.SubscriptionStatus.UNSUBSCRIBED) {
                    esSubscriptionDao.setTopicSubscriptionStatus(sub.getEsSubscriptionId(),
                            EsSubscription.SubscriptionStatus.SUBSCRIBED, null);
                }
            } else {
                EsSubscription newSub = new EsSubscription();
                newSub.setEmail(emailNormalized);
                newSub.setEmailNormalized(emailNormalized);
                newSub.setSubscriptionType(EsSubscription.SubscriptionType.GENERAL_ES);
                newSub.setStatus(EsSubscription.SubscriptionStatus.SUBSCRIBED);
                esSubscriptionDao.saveOrUpdate(newSub);
            }
            response.sendRedirect(self + "&resubscribed=true");
            return;
        }

        response.sendRedirect(self);
    }

    // -------------------------------------------------------------------------
    // Rendering
    // -------------------------------------------------------------------------

    private void renderManagePage(HttpServletResponse response, String contextPath, String token,
            String emailNormalized, String notice) throws IOException {
        List<EsSubscriptionDao.ActiveSubscriptionRow> subs = esSubscriptionDao
                .findAllActiveByEmailNormalized(emailNormalized);
        boolean generalOff = esSubscriptionDao.hasGeneralUnsubscribed(emailNormalized);

        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            writePageHeader(out, contextPath, "Manage Email Preferences");
            out.println("  <main class=\"es-unsubscribe-page\">");
            out.println("    <section class=\"es-unsubscribe-card\">");
            out.println("      <h1>Manage Email Preferences</h1>");
            out.println("      <p class=\"es-unsubscribe-email\">Managing preferences for: <strong>"
                    + escapeHtml(emailNormalized) + "</strong></p>");
            if (notice != null) {
                out.println("      <p class=\"es-muted\">" + escapeHtml(notice) + "</p>");
            }
            if (generalOff) {
                out.println("      <p class=\"es-muted\">This address is unsubscribed from InteropHub email.</p>");
                writeResubscribeForm(out, contextPath, token);
            }

            if (subs.isEmpty()) {
                out.println("      <p class=\"es-unsubscribe-none\">You have no active email subscriptions.</p>");
                out.println("      <p class=\"es-unsubscribe-none\">You can subscribe to specific topics at: "
                        + "<a href=\"" + contextPath + "/es/topics?space=emerging-standards\">Emerging Standards Topics</a></p>");
            } else {
                String allIds = buildAllIds(subs);

                out.println("      <form method=\"post\" action=\"" + contextPath + EmailPreferenceLinks.PATH + "\">");
                writeTokenField(out, token);
                out.println("        <input type=\"hidden\" name=\"all_ids\" value=\"" + escapeHtml(allIds) + "\" />");

                out.println("        <div class=\"es-unsubscribe-list\">");

                // GENERAL_ES subscription first
                for (EsSubscriptionDao.ActiveSubscriptionRow row : subs) {
                    if (row.getSubscriptionType() == EsSubscription.SubscriptionType.GENERAL_ES) {
                        out.println("          <label class=\"es-unsubscribe-row\">");
                        out.println("            <input type=\"checkbox\" name=\"sub_" + row.getEsSubscriptionId()
                                + "\" value=\"1\" checked />");
                        out.println("            <span>General Emerging Standards updates</span>");
                        out.println("          </label>");
                    }
                }

                // TOPIC subscriptions
                boolean hasTopics = false;
                for (EsSubscriptionDao.ActiveSubscriptionRow row : subs) {
                    if (row.getSubscriptionType() == EsSubscription.SubscriptionType.TOPIC) {
                        if (!hasTopics) {
                            out.println("          <p class=\"es-unsubscribe-section-label\">Topic subscriptions:</p>");
                            hasTopics = true;
                        }
                        String label = row.getTopicName() != null ? row.getTopicName()
                                : "Topic #" + row.getEsTopicId();
                        String badge = "";
                        if (row.getStatus() == EsSubscription.SubscriptionStatus.CHAMPION) {
                            badge = " <span class=\"es-champion-badge\">Champion</span>";
                        } else if (row.getStatus() == EsSubscription.SubscriptionStatus.SUPPORT) {
                            badge = " <span class=\"es-champion-badge\">Support</span>";
                        }
                        out.println("          <label class=\"es-unsubscribe-row\">");
                        out.println("            <input type=\"checkbox\" name=\"sub_" + row.getEsSubscriptionId()
                                + "\" value=\"1\" checked />");
                        out.println("            <span>" + escapeHtml(label) + badge + "</span>");
                        out.println("          </label>");
                    }
                }

                out.println("        </div>");

                out.println("        <div class=\"es-unsubscribe-actions\">");
                out.println("          <button type=\"submit\" name=\"action\" value=\"unsubscribe_all\""
                        + " class=\"es-unsubscribe-all-btn\">Unsubscribe from Everything</button>");
                out.println("          <button type=\"submit\" name=\"action\" value=\"save\""
                        + " class=\"es-secondary-button\">Save Changes</button>");
                out.println("        </div>");
                out.println("      </form>");
            }
            out.println("      <p class=\"es-unsubscribe-topics-link\">Sign-in emails, and emails about something "
                    + "you've been asked to do (such as a review or a presentation), are always sent.</p>");

            out.println("    </section>");
            out.println("  </main>");
            writePageFooter(out);
        }
    }

    private void renderScopePage(HttpServletResponse response, String contextPath, String token,
            String emailNormalized, EmailOptOutService.Scope scope, boolean done) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            writePageHeader(out, contextPath, (done ? "Unsubscribed" : "Unsubscribe") + " — InteropHub");
            out.println("  <main class=\"es-unsubscribe-page\">");
            out.println("    <section class=\"es-unsubscribe-card\">");
            if (done) {
                out.println("      <h1>You're unsubscribed</h1>");
                out.println("      <p><strong>" + escapeHtml(emailNormalized) + "</strong> is no longer getting "
                        + escapeHtml(scope.isAll() ? "InteropHub email you can turn off" : "email for " + scope.description())
                        + ".</p>");
            } else {
                out.println("      <h1>Unsubscribe?</h1>");
                out.println("      <p>Stop " + escapeHtml(scope.description()) + " for <strong>"
                        + escapeHtml(emailNormalized) + "</strong>?</p>");
                out.println("      <form method=\"post\" action=\"" + contextPath + EmailPreferenceLinks.PATH + "\">");
                writeTokenField(out, token);
                out.println("        <input type=\"hidden\" name=\"scope\" value=\"" + escapeHtml(scope.value()) + "\" />");
                out.println("        <div class=\"es-unsubscribe-actions\">");
                out.println("          <button type=\"submit\" name=\"action\" value=\"unsubscribe_scope\""
                        + " class=\"es-unsubscribe-all-btn\">Unsubscribe</button>");
                out.println("        </div>");
                out.println("      </form>");
            }
            out.println("      <p class=\"es-unsubscribe-topics-link\"><a href=\"" + contextPath + EmailPreferenceLinks.PATH
                    + "?t=" + escapeHtml(token) + "\">Manage all your email preferences</a></p>");
            out.println("    </section>");
            out.println("  </main>");
            writePageFooter(out);
        }
    }

    private void renderConfirmationPage(HttpServletResponse response, String contextPath, String token,
            String emailNormalized) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            writePageHeader(out, contextPath, "Unsubscribed — InteropHub");
            out.println("  <main class=\"es-unsubscribe-page\">");
            out.println("    <section class=\"es-unsubscribe-card\">");
            out.println("      <h1>You've been unsubscribed</h1>");
            out.println("      <p>You have been unsubscribed from all InteropHub emails for: <strong>"
                    + escapeHtml(emailNormalized) + "</strong></p>");
            out.println("      <p class=\"es-muted\">We're sorry to see you go. You can re-subscribe below "
                    + "or manage specific topic subscriptions anytime.</p>");
            writeResubscribeForm(out, contextPath, token);
            out.println("      <p class=\"es-unsubscribe-topics-link\">Browse and subscribe to specific topics: "
                    + "<a href=\"" + contextPath + "/es/topics?space=emerging-standards\">Emerging Standards Topics</a></p>");
            out.println("    </section>");
            out.println("  </main>");
            writePageFooter(out);
        }
    }

    private void renderResubscribedPage(HttpServletResponse response, String contextPath, String token,
            String emailNormalized) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            writePageHeader(out, contextPath, "Re-subscribed — InteropHub");
            out.println("  <main class=\"es-unsubscribe-page\">");
            out.println("    <section class=\"es-unsubscribe-card\">");
            out.println("      <h1>You've been re-subscribed</h1>");
            out.println("      <p>You are now subscribed to general Emerging Standards updates for: <strong>"
                    + escapeHtml(emailNormalized) + "</strong></p>");
            out.println("      <p><a href=\"" + contextPath + EmailPreferenceLinks.PATH + "?t=" + escapeHtml(token)
                    + "\">Manage preferences</a></p>");
            out.println("    </section>");
            out.println("  </main>");
            writePageFooter(out);
        }
    }

    /** The page for a missing, old-style or broken link: ask for the address and email it a fresh link. */
    private void renderRequestLink(HttpServletResponse response, String contextPath, String prefillEmail,
            boolean oldOrBrokenLink, boolean sent) throws IOException {
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            writePageHeader(out, contextPath, "Manage Email Preferences — InteropHub");
            out.println("  <main class=\"es-unsubscribe-page\">");
            out.println("    <section class=\"es-unsubscribe-card\">");
            out.println("      <h1>Manage Email Preferences</h1>");
            if (sent) {
                out.println("      <p>If that address gets email from InteropHub, a link to its email preferences "
                        + "is on its way. It may take a few minutes to arrive.</p>");
            } else {
                if (oldOrBrokenLink) {
                    out.println("      <p class=\"es-muted\">This link no longer opens email preferences on its own. "
                            + "Enter your address and we'll email you a new link.</p>");
                } else {
                    out.println("      <p class=\"es-muted\">Enter your address and we'll email you a link to "
                            + "choose which InteropHub emails you get.</p>");
                }
                out.println("      <form method=\"post\" action=\"" + contextPath + EmailPreferenceLinks.PATH + "\">");
                out.println("        <div class=\"es-unsubscribe-list\">");
                out.println("          <label for=\"email\">Email address</label>");
                out.println("          <input id=\"email\" name=\"email\" type=\"email\" required value=\""
                        + escapeHtml(prefillEmail != null ? prefillEmail : "") + "\" />");
                out.println("        </div>");
                out.println("        <div class=\"es-unsubscribe-actions\">");
                out.println("          <button type=\"submit\" name=\"action\" value=\"send_link\""
                        + " class=\"es-unsubscribe-all-btn\">Email me a link</button>");
                out.println("        </div>");
                out.println("      </form>");
            }
            out.println("      <p class=\"es-unsubscribe-topics-link\">Signed in? You can also manage email on "
                    + "<a href=\"" + contextPath + "/account\">your account page</a>.</p>");
            out.println("    </section>");
            out.println("  </main>");
            writePageFooter(out);
        }
    }

    private void writeResubscribeForm(PrintWriter out, String contextPath, String token) {
        out.println("      <form method=\"post\" action=\"" + contextPath + EmailPreferenceLinks.PATH + "\""
                + " class=\"es-resubscribe-form\">");
        writeTokenField(out, token);
        out.println("        <button type=\"submit\" name=\"action\" value=\"resubscribe_general\""
                + " class=\"es-secondary-button\">Re-subscribe to general updates</button>");
        out.println("      </form>");
    }

    private void writeTokenField(PrintWriter out, String token) {
        out.println("        <input type=\"hidden\" name=\"t\" value=\"" + escapeHtml(token) + "\" />");
    }

    private void writePageHeader(PrintWriter out, String contextPath, String title) {
        out.println("<!DOCTYPE html>");
        out.println("<html lang=\"en\">");
        out.println("<head>");
        out.println("  <meta charset=\"UTF-8\" />");
        out.println("  <meta name=\"viewport\" content=\"width=device-width, initial-scale=1.0\" />");
        out.println("  <title>" + escapeHtml(title) + "</title>");
        out.println("  <link rel=\"stylesheet\" href=\"" + contextPath + "/css/main.css\" />");
        out.println("  <style>");
        out.println("    .es-unsubscribe-page { display: flex; justify-content: center; padding: 2rem 1rem; }");
        out.println("    .es-unsubscribe-card { background: var(--panel); border: 1px solid var(--border);"
                + " border-radius: 8px; padding: 2rem; max-width: 560px; width: 100%; }");
        out.println("    .es-unsubscribe-card h1 { margin-top: 0; font-size: 1.4rem; }");
        out.println("    .es-unsubscribe-email { color: var(--muted); font-size: 0.9rem; margin-bottom: 1.5rem; }");
        out.println("    .es-unsubscribe-list { display: flex; flex-direction: column; gap: 0.5rem;"
                + " margin-bottom: 1.5rem; }");
        out.println("    .es-unsubscribe-row { display: flex; align-items: center; gap: 0.6rem;"
                + " font-size: 0.95rem; cursor: pointer; padding: 0.3rem 0; }");
        out.println("    .es-unsubscribe-row input[type=checkbox] { width: 1.1rem; height: 1.1rem;"
                + " flex-shrink: 0; }");
        out.println("    .es-unsubscribe-section-label { font-size: 0.8rem; font-weight: 600;"
                + " color: var(--muted); text-transform: uppercase; letter-spacing: 0.05em;"
                + " margin: 0.75rem 0 0.25rem; }");
        out.println("    .es-unsubscribe-actions { display: flex; flex-wrap: wrap; gap: 0.75rem;"
                + " align-items: center; }");
        out.println("    .es-unsubscribe-all-btn { background: var(--accent); color: #fff;"
                + " border: none; border-radius: 6px; padding: 0.6rem 1.2rem; font-size: 0.95rem;"
                + " cursor: pointer; }");
        out.println("    .es-unsubscribe-all-btn:hover { opacity: 0.88; }");
        out.println("    .es-secondary-button { background: transparent; border: 1px solid var(--border);"
                + " border-radius: 6px; padding: 0.6rem 1.2rem; font-size: 0.95rem; cursor: pointer;"
                + " color: var(--text); }");
        out.println("    .es-secondary-button:hover { background: var(--border); }");
        out.println("    .es-resubscribe-form { margin: 1.25rem 0; }");
        out.println("    .es-unsubscribe-topics-link { font-size: 0.9rem; color: var(--muted); margin-top: 1rem; }");
        out.println("    .es-unsubscribe-none { color: var(--muted); }");
        out.println("    .es-muted { color: var(--muted); }");
        out.println("    .es-champion-badge { font-size: 0.75rem; background: var(--accent); color: #fff;"
                + " border-radius: 4px; padding: 0 0.4rem; margin-left: 0.3rem; }");
        out.println("  </style>");
        out.println("</head>");
        out.println("<body>");
        LocalEnvBannerRenderer.renderIfLocalhost(out);
    }

    private void writePageFooter(PrintWriter out) {
        PageFooterRenderer.render(out);
        out.println("</body>");
        out.println("</html>");
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String buildAllIds(List<EsSubscriptionDao.ActiveSubscriptionRow> subs) {
        StringBuilder sb = new StringBuilder();
        for (EsSubscriptionDao.ActiveSubscriptionRow row : subs) {
            if (sb.length() > 0)
                sb.append(',');
            sb.append(row.getEsSubscriptionId());
        }
        return sb.toString();
    }

    private static Set<Long> parseLongSet(String csv) {
        Set<Long> result = new HashSet<>();
        if (csv == null || csv.isBlank())
            return result;
        for (String part : csv.split(",")) {
            Long val = parseLongOrNull(part.trim());
            if (val != null)
                result.add(val);
        }
        return result;
    }

    private static Long parseLongOrNull(String s) {
        if (s == null || s.isBlank())
            return null;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String trimToNull(String s) {
        if (s == null)
            return null;
        String t = s.trim();
        return t.isEmpty() ? null : t;
    }

    private static String escapeHtml(String s) {
        if (s == null)
            return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&#x27;");
    }
}
