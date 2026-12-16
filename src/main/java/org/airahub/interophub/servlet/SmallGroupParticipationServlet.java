package org.airahub.interophub.servlet;

import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupInvitation.Answer;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ViewerTimeZones;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.EsNormalizer;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.service.MeetingTimeFormatter;
import org.airahub.interophub.service.PersonNames;
import org.airahub.interophub.service.ReviewTimes;
import org.airahub.interophub.service.SmallGroupMeetingRules;
import org.airahub.interophub.service.SmallGroupMeetingService;
import org.airahub.interophub.service.SmallGroupParticipationRules;
import org.airahub.interophub.service.SmallGroupParticipationService;
import org.airahub.interophub.service.SmallGroupParticipationService.View;
import org.airahub.interophub.service.SmallGroupParticipationService.Visitor;
import org.immregistries.aira.web.AiraPage;

/**
 * A Small Group's participation page (Small Group design, Section 5): "Join the
 * work group." Step 1 needs no sign-in (5.5): a personal link carries the
 * invitation token ({@code ?t=}), and anyone else gives their email (the share
 * link). {@code ?answer=REVIEWER} pre-selects a choice; nothing is saved until the
 * person presses the button, because mail scanners follow links. Steps 2 and 3
 * need an account, so the page offers a sign-in link in place.
 * Route: /es/work-group/{smallGroupId}
 */
public class SmallGroupParticipationServlet extends HttpServlet {
    public static final String PATH = "/es/work-group/";

    private static final String SESSION_PREFIX = "interophub.workGroup.invitation.";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US);

    private final AuthFlowService authFlowService = new AuthFlowService();
    private final SmallGroupParticipationService participation = new SmallGroupParticipationService();
    private final SmallGroupMeetingService meetings = new SmallGroupMeetingService();
    private final org.airahub.interophub.service.MeetingInviteService invites =
            new org.airahub.interophub.service.MeetingInviteService();
    private final org.airahub.interophub.service.PublicUrlService publicUrls =
            new org.airahub.interophub.service.PublicUrlService();

    /** The participation page's path for a Small Group. */
    public static String href(String contextPath, Long smallGroupId) {
        return (contextPath == null ? "" : contextPath) + PATH + smallGroupId;
    }

    /** Who the request is for: the signed-in user, the token's person, or the person who answered in this session. */
    private record Who(User signedIn, Visitor visitor, String token, EsSmallGroupInvitation tokenInvitation,
            EsSmallGroupInvitation.Source source) {
    }

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Long groupId = groupId(request);
        if ("1".equals(request.getParameter("forget")) && groupId != null) {
            HttpSession session = request.getSession(false);
            if (session != null) {
                session.removeAttribute(SESSION_PREFIX + groupId);
            }
            response.sendRedirect(href(request.getContextPath(), groupId));
            return;
        }
        Who who = who(request, groupId);
        Optional<View> view = participation.view(who.signedIn(), who.visitor(), groupId);
        if (view.isEmpty()) {
            if (who.signedIn() == null) {
                // Perhaps not open yet: the people who run it can sign in to see it.
                response.sendRedirect(request.getContextPath() + "/home");
                return;
            }
            missing(request, response);
            return;
        }
        participation.seen(view.get(), who.source());
        render(request, response, who, view.get(), null, null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response)
            throws IOException, ServletException {
        request.setCharacterEncoding("UTF-8");
        if (!CsrfTokenSupport.isValid(request)) {
            response.sendError(HttpServletResponse.SC_FORBIDDEN, "Invalid request token. Reload the page and try again.");
            return;
        }
        Long groupId = groupId(request);
        Who who = who(request, groupId);
        Visitor visitor = who.visitor();
        if (visitor == null) {
            // The share link: the person says who they are.
            visitor = new Visitor(null, false, trim(request.getParameter("email")), trim(request.getParameter("firstName")),
                    trim(request.getParameter("lastName")), trim(request.getParameter("organization")), false);
            String typed = EsNormalizer.normalizeEmail(visitor.email());
            Long remembered = remembered(request, groupId);
            if (typed != null && remembered != null) {
                Visitor same = participation.byId(groupId, remembered)
                        .filter(invitation -> typed.equals(invitation.getEmailNormalized()))
                        .map(invitation -> participation.visitorFor(invitation, true)).orElse(null);
                if (same != null) {
                    visitor = same;
                }
            }
        }
        if ("signin".equals(request.getParameter("intent"))) {
            signIn(request, response, groupId, who, visitor);
            return;
        }
        String intent = request.getParameter("intent");
        if ("meeting".equals(intent) || "keep".equals(intent) || "invites".equals(intent)) {
            meetingAnswer(request, response, groupId, who, intent);
            return;
        }
        try {
            SmallGroupParticipationService.Result result = participation.answer(who.signedIn(), visitor, groupId,
                    SmallGroupParticipationRules.parseAnswer(request.getParameter("answer")), who.source());
            if (who.signedIn() == null) {
                request.getSession(true).setAttribute(SESSION_PREFIX + groupId, result.invitationId());
            }
            response.sendRedirect(pagePath(request.getContextPath(), groupId, who.token()) + separator(who.token())
                    + "notice=" + URLEncoder.encode(result.notice(), StandardCharsets.UTF_8));
        } catch (IllegalArgumentException ex) {
            Optional<View> view = participation.view(who.signedIn(), who.visitor(), groupId);
            if (view.isEmpty()) {
                missing(request, response);
                return;
            }
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            String signInEmail = ex instanceof SmallGroupParticipationService.SignInNeeded ? visitor.email() : null;
            render(request, response, who, view.get(), ex.getMessage(), signInEmail);
        }
    }

    /** Step 2 (Section 5.3): one meeting's I can attend / I can't attend, or Keep me in the group. */
    private void meetingAnswer(HttpServletRequest request, HttpServletResponse response, Long groupId, Who who,
            String intent) throws IOException {
        Optional<View> view = who.signedIn() == null ? Optional.empty()
                : participation.view(who.signedIn(), who.visitor(), groupId);
        if (view.isEmpty()) {
            missing(request, response);
            return;
        }
        String notice;
        try {
            if (!view.get().accepting() || view.get().level() != EsSmallGroupParticipant.Level.GROUP) {
                throw new IllegalArgumentException("Only members of the Group are asked about the meetings.");
            }
            if ("invites".equals(intent)) {
                Long seriesId = view.get().group().getEsTopicMeetingId();
                if ("on".equals(request.getParameter("invites"))) {
                    invites.requestInvites(seriesId, who.signedIn());
                    notice = "Thanks. We'll email you a calendar invite for each meeting you can attend.";
                } else {
                    invites.withdraw(seriesId, who.signedIn());
                    notice = "We'll stop emailing you the calendar invites, and take back the ones we sent.";
                }
            } else if ("keep".equals(intent)) {
                SmallGroupMeetingService.Step step = meetings.step(who.signedIn(), view.get().group(),
                        view.get().participant());
                User user = who.signedIn();
                meetings.keepGroup(user, view.get().initiative().getEsInitiativeId(), view.get().group(),
                        view.get().participant(), step.summary(), PersonNames.display(user.getDisplayName(),
                                user.getFirstName(), user.getLastName(), null, null, user.getEmail()));
                notice = "Thanks. You're staying in the group; the organizer will know which meetings you'll miss.";
            } else {
                Long meetingId;
                try {
                    meetingId = Long.valueOf(request.getParameter("meetingId"));
                } catch (NumberFormatException ex) {
                    throw new IllegalArgumentException("Choose a meeting.");
                }
                String attend = request.getParameter("attend");
                if (!"yes".equals(attend) && !"no".equals(attend)) {
                    throw new IllegalArgumentException("Choose I can attend or I can't attend.");
                }
                meetings.answer(who.signedIn(), view.get().group(), view.get().participant(), meetingId,
                        "yes".equals(attend));
                notice = null;
            }
        } catch (IllegalArgumentException ex) {
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            render(request, response, who, view.get(), ex.getMessage(), null);
            return;
        }
        response.sendRedirect(pagePath(request.getContextPath(), groupId, who.token())
                + (notice == null ? "" : separator(who.token()) + "notice="
                        + URLEncoder.encode(notice, StandardCharsets.UTF_8))
                + "#step-2");
    }

    /**
     * Sends a sign-in link that returns to this page (Section 5.5). Someone without an
     * account gets a pending one first, so they are not asked to register.
     */
    private void signIn(HttpServletRequest request, HttpServletResponse response, Long groupId, Who who,
            Visitor visitor) throws IOException, ServletException {
        String posted = EsNormalizer.normalizeEmail(request.getParameter("email"));
        User account = posted != null && visitor != null && posted.equals(EsNormalizer.normalizeEmail(visitor.email()))
                ? participation.accountForSignIn(visitor) : null;
        if (account == null) {
            Optional<View> view = participation.view(who.signedIn(), who.visitor(), groupId);
            if (view.isEmpty()) {
                missing(request, response);
                return;
            }
            response.setStatus(HttpServletResponse.SC_BAD_REQUEST);
            render(request, response, who, view.get(), "Enter the email address you answered with.", null);
            return;
        }
        authFlowService.rememberInternalReturn(request, pagePath("", groupId, who.token()));
        request.getRequestDispatcher("/send-welcome-email").forward(request, response);
    }

    private Who who(HttpServletRequest request, Long groupId) {
        User signedIn = authFlowService.findAuthenticatedUser(request).orElse(null);
        String token = trim(request.getParameter("t"));
        EsSmallGroupInvitation tokenInvitation = participation.byToken(groupId, token).orElse(null);
        if (tokenInvitation == null) {
            token = null;
        }
        if (signedIn != null) {
            return new Who(signedIn, Visitor.signedIn(signedIn), token, tokenInvitation,
                    tokenInvitation != null ? tokenInvitation.getSource()
                            : "banner".equals(request.getParameter("via")) ? EsSmallGroupInvitation.Source.BANNER
                                    : EsSmallGroupInvitation.Source.TOPIC_PAGE);
        }
        if (tokenInvitation != null) {
            return new Who(null, participation.visitorFor(tokenInvitation, true), token, tokenInvitation,
                    tokenInvitation.getSource());
        }
        Long remembered = remembered(request, groupId);
        EsSmallGroupInvitation answered = participation.byId(groupId, remembered).orElse(null);
        if (answered != null) {
            return new Who(null, participation.visitorFor(answered, true), null, null, answered.getSource());
        }
        return new Who(null, null, null, null, EsSmallGroupInvitation.Source.SHARE_LINK);
    }

    private static Long remembered(HttpServletRequest request, Long groupId) {
        HttpSession session = request.getSession(false);
        Object value = session == null || groupId == null ? null : session.getAttribute(SESSION_PREFIX + groupId);
        return value instanceof Long id ? id : null;
    }

    private static Long groupId(HttpServletRequest request) {
        String path = request.getPathInfo();
        if (path == null) {
            return null;
        }
        String id = path.startsWith("/") ? path.substring(1) : path;
        int slash = id.indexOf('/');
        if (slash >= 0) {
            id = id.substring(0, slash);
        }
        try {
            return Long.parseLong(id);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String pagePath(String contextPath, Long groupId, String token) {
        return href(contextPath, groupId) + (token == null ? "" : "?t=" + URLEncoder.encode(token,
                StandardCharsets.UTF_8));
    }

    private static String separator(String token) {
        return token == null ? "?" : "&";
    }

    private void render(HttpServletRequest request, HttpServletResponse response, Who who, View view, String error,
            String signInEmail) throws IOException {
        String contextPath = request.getContextPath();
        ViewerTimeZones.Choice timeZone = TimeZoneLine.resolve(request, who.signedIn());
        ZoneId zone = timeZone.zone();
        EsSmallGroup group = view.group();
        String csrf = CsrfTokenSupport.getOrCreateToken(request);
        Answer preselect = SmallGroupParticipationRules.parseChoice(request.getParameter("answer"));
        if (preselect != null && !view.offered().contains(preselect)) {
            preselect = view.offered().contains(Answer.REVIEWER) ? Answer.REVIEWER : null;
        }
        Answer posted = SmallGroupParticipationRules.parseChoice(request.getParameter("answer"));
        Answer selected = preselect != null ? preselect : posted != null ? posted : view.current();
        AiraPage page = InteropAiraPageFactory.base(request, group.getSmallGroupName() + " - InteropHub")
                .applicationSubtitle("Work group")
                .mainClass("aira-main")
                .build();
        response.setContentType("text/html;charset=UTF-8");
        response.setHeader("Cache-Control", "private, no-store");
        response.setHeader("X-Robots-Tag", "noindex");
        response.setHeader("Referrer-Policy", "no-referrer");
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--standard aira-stack\">");
            out.println("      <div class=\"aira-page-header\"><div>");
            out.println("        <p class=\"aira-meta\">" + esc(view.initiative().getInitiativeName()) + "</p>");
            out.println("        <h1 class=\"aira-page-title\">Join the " + esc(group.getSmallGroupName()) + "</h1>");
            out.println("        <p class=\"aira-page-intro\">Tell us whether you'd like to take part. You can come back"
                    + " to this page at any time to see where you stand or change your answer.</p>");
            out.println("      </div></div>");
            TimeZoneLine.write(out, request, timeZone, who.signedIn() != null);
            String notice = trim(request.getParameter("notice"));
            if (notice != null && error == null) {
                out.println("      <div class=\"aira-alert aira-alert--success\" role=\"status\"><p>" + esc(notice)
                        + "</p></div>");
            }
            if (error != null) {
                out.println("      <div class=\"aira-alert aira-alert--error\" role=\"alert\"><p>" + esc(error)
                        + "</p></div>");
                if (signInEmail != null) {
                    signInForm(out, contextPath, csrf, group.getEsSmallGroupId(), who.token(), signInEmail,
                            "Email me a sign-in link");
                }
            }
            if (who.signedIn() != null && who.tokenInvitation() != null
                    && !who.tokenInvitation().getEmailNormalized().equals(
                            EsNormalizer.normalizeEmail(who.signedIn().getEmail()))) {
                out.println("      <div class=\"aira-alert aira-alert--warning\" role=\"status\"><p>This invitation was"
                        + " sent to " + esc(who.tokenInvitation().getEmail()) + ", but you're signed in as "
                        + esc(who.signedIn().getEmail()) + ". Your answer will be saved for "
                        + esc(who.signedIn().getEmail()) + ".</p></div>");
            }
            if (view.canManage()) {
                out.println("      <div class=\"aira-alert aira-alert--info\" role=\"status\"><p>"
                        + (view.accepting() ? "You run this work group. This is the page people use to answer."
                                : "Participation is not open, so only the people who run this work group can see"
                                        + " this page. Open it from the Small Group page.")
                        + " <a class=\"aira-inline-link\" href=\"" + esc(contextPath + "/es/initiatives/"
                                + view.initiative().getInitiativeCode() + "/small-groups/" + group.getEsSmallGroupId())
                        + "\">Manage this Small Group</a></p></div>");
            }
            about(out, contextPath, view, zone);
            if (view.accepting()) {
                stepOne(out, request, contextPath, csrf, who, view, selected,
                        preselect != null && preselect != view.current(), zone);
                if (view.visitor() != null) {
                    otherChoices(out, contextPath, csrf, who, view);
                }
                if (view.level() != null && who.signedIn() == null && view.visitor() != null) {
                    out.println("      <section class=\"aira-section-card\" id=\"sign-in\" aria-labelledby=\"sign-in-title\">");
                    out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                            + " id=\"sign-in-title\">Next: sign in to see your meetings and assignments</h2></div>");
                    out.println("        <div class=\"aira-section-card__body aira-stack\">");
                    out.println("          <p>Your meetings, the group's Topic Reference and its review rounds need an"
                            + " InteropHub account. We'll email a sign-in link to " + esc(view.visitor().email())
                            + "; it brings you back to this page.</p>");
                    signInForm(out, contextPath, csrf, group.getEsSmallGroupId(), who.token(), view.visitor().email(),
                            "Email me a sign-in link");
                    out.println("        </div>");
                    out.println("      </section>");
                } else if (who.signedIn() != null) {
                    if (view.level() == EsSmallGroupParticipant.Level.GROUP) {
                        stepTwo(out, contextPath, csrf, who, view, zone);
                    }
                    if (view.level() != null) {
                        stepThree(out, contextPath, view);
                    }
                }
            } else if (group.getStatus() == EsSmallGroup.Status.CLOSED
                    || group.getStatus() == EsSmallGroup.Status.CANCELLED) {
                out.println("      <div class=\"aira-alert aira-alert--info\" role=\"status\"><p>This work group has"
                        + " finished and isn't taking new members.</p></div>");
            }
            share(out, view);
            out.println("    </div>");
            out.println("    <script src=\"" + contextPath + "/js/initiative-dialogs.js?v=4\"></script>");
            out.println(InteropAiraPageFactory.headerSearchScriptTag(contextPath));
            page.writeEnd(out);
        }
    }

    /** Section 4.1: stop following the group topic, or opt out of all email. Both end any participation. */
    private void otherChoices(PrintWriter out, String contextPath, String csrf, Who who, View view) {
        Long groupId = view.group().getEsSmallGroupId();
        String topicName = view.topic() == null ? "the work group's topic" : view.topic().getTopicName();
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"other-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"other-title\">Other choices</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        out.println("          <p class=\"aira-meta\">Either one also takes you out of this work group if you're in"
                + " it. Your answer can still be changed here later.</p>");
        out.println("          <div class=\"aira-cluster\">");
        exitForm(out, contextPath, csrf, groupId, who.token(), Answer.STOPPED_FOLLOWING,
                "Stop following " + topicName);
        exitForm(out, contextPath, csrf, groupId, who.token(), Answer.OPTED_OUT, "Opt out of all InteropHub emails");
        out.println("          </div>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private void exitForm(PrintWriter out, String contextPath, String csrf, Long groupId, String token, Answer answer,
            String label) {
        out.println("            <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId, token)) + "\">");
        out.println("              <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
        out.println("              <input type=\"hidden\" name=\"answer\" value=\"" + answer.name() + "\">");
        out.println("              <button type=\"submit\" class=\"aira-button aira-button--tertiary\">" + esc(label)
                + "</button>");
        out.println("            </form>");
    }

    /** Section 4.1: the share link, without anyone's token. */
    private void share(PrintWriter out, View view) {
        if (!view.accepting()) {
            return;
        }
        String link = publicUrls.resolveExternalUrl(PATH + view.group().getEsSmallGroupId());
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"share-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"share-title\">Share this invitation</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack aira-stack--compact\">");
        out.println("          <p>Know someone who should take part? Send them this link. It asks for their own name"
                + " and email, so it never answers for you.</p>");
        out.println("          <p><a class=\"aira-inline-link\" href=\"" + esc(link) + "\">" + esc(link) + "</a> <button"
                + " class=\"aira-button aira-button--small aira-button--ghost\" type=\"button\" data-copy-value=\""
                + esc(link) + "\">Copy link</button></p>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private void signInForm(PrintWriter out, String contextPath, String csrf, Long groupId, String token, String email,
            String label) {
        out.println("      <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId, token)) + "\">");
        out.println("        <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
        out.println("        <input type=\"hidden\" name=\"intent\" value=\"signin\">");
        out.println("        <input type=\"hidden\" name=\"email\" value=\"" + esc(email) + "\">");
        out.println("        <p><button type=\"submit\" class=\"aira-button aira-button--secondary\">" + esc(label)
                + "</button></p>");
        out.println("      </form>");
    }

    private void about(PrintWriter out, String contextPath, View view, ZoneId zone) {
        EsSmallGroup group = view.group();
        out.println("      <section class=\"aira-section-card\" aria-labelledby=\"about-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"about-title\">About this work group</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        if (group.getDescription() != null && !group.getDescription().isBlank()) {
            out.println("          <p>" + esc(group.getDescription()) + "</p>");
        }
        String dates = dates(group);
        if (dates != null) {
            out.println("          <p>" + esc(dates) + "</p>");
        }
        if (view.topic() != null) {
            out.println("          <p>The group's meetings and notes are on its topic, <a class=\"aira-inline-link\""
                    + " href=\"" + esc(contextPath + "/es/topic/" + view.topic().getEsTopicId()) + "\">"
                    + esc(view.topic().getTopicName()) + "</a>.</p>");
        }
        out.println("          <h3 class=\"aira-subsection-title\">What the Group asks of you</h3>");
        out.println("          <p>The Group is focused and asks everyone to commit their time and be present. It works"
                + " because the same people are in the room each time. Missing one meeting is fine. If you can't"
                + " attend most of the meetings, please choose Reviewer instead: your expertise still counts, and you'll"
                + " review everything the group produces without needing to attend.</p>");
        if (group.getGroupRegistrationClosesAt() != null) {
            out.println("          <p><strong>" + (view.groupClosed() ? "Group registration closed " : "Group registration"
                    + " closes ") + esc(ReviewTimes.full(group.getGroupRegistrationClosesAt(), zone))
                    + ".</strong> Reviewers can sign up until the work group is finished.</p>");
        }
        out.println("        </div>");
        out.println("      </section>");
    }

    private void stepOne(PrintWriter out, HttpServletRequest request, String contextPath, String csrf, Who who,
            View view, Answer selected, boolean confirming, ZoneId zone) {
        Long groupId = view.group().getEsSmallGroupId();
        out.println("      <section class=\"aira-section-card\" id=\"step-1\" aria-labelledby=\"step-1-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"step-1-title\">Step 1. Tell us what you'd like to do</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        if (view.visitor() != null) {
            out.println("          <p><strong>" + esc(SmallGroupParticipationRules.standing(view.current()))
                    + "</strong></p>");
            if (who.signedIn() == null) {
                out.println("          <p class=\"aira-meta\">Answering as " + esc(view.visitor().email())
                        + (who.token() == null ? ". <a class=\"aira-inline-link\" href=\""
                                + esc(href(contextPath, groupId) + "?forget=1") + "\">Not you?</a>" : ".")
                        + "</p>");
            }
        }
        if (confirming) {
            out.println("          <p class=\"aira-alert aira-alert--info\">Please confirm your answer: check the"
                    + " choice below and press Save my answer.</p>");
        }
        out.println("          <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId, who.token()))
                + "\" class=\"aira-stack\">");
        out.println("            <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
        if (view.visitor() == null) {
            out.println("            <p>Tell us who you are. If you already have an InteropHub account, you can <a"
                    + " class=\"aira-inline-link\" href=\"" + esc(contextPath + "/home") + "\">sign in</a> instead.</p>");
            out.println("            <div class=\"aira-field-row\">");
            field(out, "firstName", "First name", request.getParameter("firstName"), "given-name", false);
            field(out, "lastName", "Last name", request.getParameter("lastName"), "family-name", false);
            out.println("            </div>");
            field(out, "email", "Email", request.getParameter("email"), "email", true);
            field(out, "organization", "Organization", request.getParameter("organization"), "organization", false);
        }
        out.println("            <fieldset class=\"aira-fieldset\">");
        out.println("              <legend class=\"aira-label\">Your answer</legend>");
        if (!view.offered().contains(Answer.GROUP)) {
            out.println("              <p class=\"aira-field-help\">"
                    + esc(SmallGroupParticipationService.closedText(view, zone)) + "</p>");
        }
        for (Answer choice : view.offered()) {
            String id = "answer-" + choice.name().toLowerCase(Locale.ROOT);
            out.println("              <label class=\"aira-radio\" for=\"" + id + "\"><input type=\"radio\""
                    + " name=\"answer\" id=\"" + id + "\" value=\"" + choice.name() + "\""
                    + (choice == selected ? " checked" : "") + " required> <span><strong>" + esc(title(choice))
                    + "</strong> " + esc(explanation(choice)) + "</span></label>");
        }
        out.println("            </fieldset>");
        out.println("            <p><button type=\"submit\" class=\"aira-button aira-button--primary\">Save my answer"
                + "</button></p>");
        out.println("          </form>");
        out.println("        </div>");
        out.println("      </section>");
    }

    private static void field(PrintWriter out, String name, String label, String value, String autocomplete,
            boolean required) {
        out.println("            <div class=\"aira-field\"><label class=\"aira-label\" for=\"" + name + "\">"
                + esc(label) + (required ? "" : " <span class=\"aira-meta\">(optional)</span>") + "</label>");
        out.println("              <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name + "\" type=\""
                + ("email".equals(name) ? "email" : "text") + "\" autocomplete=\"" + autocomplete + "\" value=\""
                + esc(value) + "\" maxlength=\"" + ("email".equals(name) ? 254 : 100) + "\""
                + (required ? " required" : "") + "></div>");
    }

    /**
     * Step 2 (Section 5.3): every meeting of the cycle in the viewer's zone, each with
     * I can attend / I can't attend, and the switch to Reviewer for two or more missed.
     */
    private void stepTwo(PrintWriter out, String contextPath, String csrf, Who who, View view, ZoneId zone) {
        SmallGroupMeetingService.Step step = meetings.step(who.signedIn(), view.group(), view.participant());
        SmallGroupMeetingRules.Summary summary = step.summary();
        Long groupId = view.group().getEsSmallGroupId();
        out.println("      <section class=\"aira-section-card\" id=\"step-2\" aria-labelledby=\"step-2-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"step-2-title\">Step 2. Your meetings</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        if (step.lines().isEmpty()) {
            out.println("          <p>The group's meetings haven't been scheduled yet. When they are, they'll be"
                    + " listed here so you can say which ones you can attend"
                    + (view.topic() == null ? "." : "; they'll also be on the group's topic, <a"
                            + " class=\"aira-inline-link\" href=\"" + esc(contextPath + "/es/topic/"
                                    + view.topic().getEsTopicId()) + "\">" + esc(view.topic().getTopicName())
                            + "</a>.") + "</p>");
            out.println("        </div>");
            out.println("      </section>");
            return;
        }
        out.println("          <p><strong>" + esc(SmallGroupMeetingRules.standing(summary)
                + sentSentence(who, step)) + "</strong></p>");
        out.println("          <p class=\"aira-meta\">Please answer for every meeting. You can change an answer"
                + " at any time until the meeting starts.</p>");
        out.println("          <div class=\"aira-table-wrap\">");
        out.println("          <table class=\"aira-table\">");
        out.println("            <thead><tr><th>Meeting</th><th>When</th><th>Your answer</th></tr></thead>");
        out.println("            <tbody>");
        boolean answeredAny = false;
        for (SmallGroupMeetingRules.Line line : step.lines()) {
            answeredAny |= line.answer() != null;
        }
        List<Long> meetingIds = new java.util.ArrayList<>();
        for (SmallGroupMeetingRules.Line line : step.lines()) {
            meetingIds.add(line.meeting().getEsMeetingId());
        }
        java.util.Map<Long, org.airahub.interophub.model.EsMeetingCalendarInvite> sent =
                invites.invitesFor(who.signedIn(), meetingIds);
        for (SmallGroupMeetingRules.Line line : step.lines()) {
            meetingRow(out, contextPath, csrf, who, groupId, line, zone, answeredAny,
                    sent.get(line.meeting().getEsMeetingId()));
        }
        out.println("            </tbody>");
        out.println("          </table>");
        out.println("          </div>");
        if (step.offerSwitch()) {
            out.println("          <div class=\"aira-alert aira-alert--warning\" role=\"status\">");
            out.println("            <p>You said you can't attend " + summary.cantAttend() + " of "
                    + summary.counted() + " meetings. This group depends on everyone being present. You may be"
                    + " better placed as a Reviewer, where you'll review everything the group produces without"
                    + " needing to attend.</p>");
            out.println("            <div class=\"aira-cluster\">");
            out.println("              <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId,
                    who.token())) + "\">");
            out.println("                <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
            out.println("                <input type=\"hidden\" name=\"answer\" value=\"REVIEWER\">");
            out.println("                <button type=\"submit\" class=\"aira-button aira-button--primary\">Switch me"
                    + " to Reviewer</button>");
            out.println("              </form>");
            out.println("              <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId,
                    who.token())) + "\">");
            out.println("                <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
            out.println("                <input type=\"hidden\" name=\"intent\" value=\"keep\">");
            out.println("                <button type=\"submit\" class=\"aira-button aira-button--secondary\">Keep me"
                    + " in the group</button>");
            out.println("              </form>");
            out.println("            </div>");
            out.println("          </div>");
        } else if (summary.missesMany()) {
            out.println("          <p>You chose to stay in the group though you can't attend " + summary.cantAttend()
                    + " of " + summary.counted() + " meetings. The organizer knows, and may get in touch.</p>");
        } else if (summary.cantAttend() == 1) {
            out.println("          <p>Missing one meeting is fine; please catch up from the notes.</p>");
        }
        invitesBlock(out, contextPath, csrf, who, view, step);
        out.println("        </div>");
        out.println("      </section>");
    }

    /**
     * Email me the calendar invites (Sections 5.1 and 7.5), when InteropHub sends
     * the invites for any of the group's meetings still ahead.
     */
    private void invitesBlock(PrintWriter out, String contextPath, String csrf, Who who, View view,
            SmallGroupMeetingService.Step step) {
        java.time.Instant now = java.time.Instant.now();
        boolean managed = false;
        for (SmallGroupMeetingRules.Line line : step.lines()) {
            managed |= line.meeting().isCalendarManagedByInteropHub()
                    && !SmallGroupMeetingRules.started(line.meeting(), now);
        }
        Long seriesId = view.group().getEsTopicMeetingId();
        if (!managed || who.signedIn() == null || seriesId == null) {
            return;
        }
        boolean requested = invites.request(seriesId, who.signedIn()).isPresent();
        out.println("          <div class=\"aira-stack\" id=\"calendar-invites\">");
        out.println("          <h3 class=\"aira-subsection-title\">Calendar invites</h3>");
        if (requested) {
            out.println("          <p>We email a calendar invite to <strong>" + esc(who.signedIn().getEmail())
                    + "</strong> for each meeting you can attend, and take it back if you say you can't."
                    + " The invites are updated if a meeting moves.</p>");
        } else {
            out.println("          <p>InteropHub can email you a calendar invite for each meeting you can attend."
                    + " Unlike Add to my calendar, an emailed invite is updated if the meeting moves.</p>");
        }
        out.println("          <form method=\"post\" action=\"" + esc(pagePath(contextPath, view.group()
                .getEsSmallGroupId(), who.token())) + "\">");
        out.println("            <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
        out.println("            <input type=\"hidden\" name=\"intent\" value=\"invites\">");
        out.println("            <input type=\"hidden\" name=\"invites\" value=\"" + (requested ? "off" : "on") + "\">");
        out.println("            <button type=\"submit\" class=\"aira-button " + (requested
                ? "aira-button--secondary aira-button--small\">Stop emailing me the invites"
                : "aira-button--primary\">Email me the calendar invites") + "</button>");
        out.println("          </form>");
        out.println("          </div>");
    }

    /**
     * " We've sent 5 invites." after the step's standing (Section 5.1), when
     * InteropHub has invites standing for the person's meetings ahead.
     */
    private String sentSentence(Who who, SmallGroupMeetingService.Step step) {
        if (who.signedIn() == null) {
            return "";
        }
        java.time.Instant now = java.time.Instant.now();
        List<Long> ahead = new java.util.ArrayList<>();
        for (SmallGroupMeetingRules.Line line : step.lines()) {
            if (!SmallGroupMeetingRules.started(line.meeting(), now)) {
                ahead.add(line.meeting().getEsMeetingId());
            }
        }
        int count = 0;
        for (org.airahub.interophub.model.EsMeetingCalendarInvite invite : invites.invitesFor(who.signedIn(), ahead)
                .values()) {
            if (invite.getState() == org.airahub.interophub.model.EsMeetingCalendarInvite.State.SENT) {
                count++;
            }
        }
        return count == 0 ? "" : count == 1 ? " We've sent 1 invite." : " We've sent " + count + " invites.";
    }

    private void meetingRow(PrintWriter out, String contextPath, String csrf, Who who, Long groupId,
            SmallGroupMeetingRules.Line line, ZoneId zone, boolean answeredAny,
            org.airahub.interophub.model.EsMeetingCalendarInvite invite) {
        EsMeeting meeting = line.meeting();
        SmallGroupMeetingRules.State state = line.state();
        out.println("              <tr>");
        out.println("                <td class=\"aira-table__cell--primary\"><a class=\"aira-inline-link\" href=\""
                + esc(contextPath + "/es/agenda?meetingId=" + meeting.getEsMeetingId()) + "\">"
                + esc(meeting.getMeetingName()) + "</a></td>");
        out.println("                <td>" + esc(MeetingTimeFormatter.forViewer(meeting.getScheduledStart(),
                meeting.getScheduledEnd(), meeting.getTimezoneId(), zone)) + "</td>");
        out.println("                <td>");
        if (state == SmallGroupMeetingRules.State.HELD) {
            out.println("                  <span class=\"aira-meta\">Already held</span>");
        } else if (SmallGroupMeetingRules.started(meeting, java.time.Instant.now())) {
            out.println("                  <span class=\"aira-meta\">" + (state
                    == SmallGroupMeetingRules.State.CAN_ATTEND ? "You said you can attend"
                            : "You said you can't attend") + "</span>");
        } else {
            if (state == SmallGroupMeetingRules.State.MOVED) {
                out.println("                  <p><span class=\"aira-badge aira-badge--warning\">Moved: please answer"
                        + " again</span></p>");
            } else if (state == SmallGroupMeetingRules.State.UNANSWERED && answeredAny) {
                out.println("                  <p><span class=\"aira-badge aira-badge--info\">New: can you"
                        + " attend?</span></p>");
            }
            out.println("                  <form method=\"post\" action=\"" + esc(pagePath(contextPath, groupId,
                    who.token())) + "\" class=\"aira-cluster\">");
            out.println("                    <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\">");
            out.println("                    <input type=\"hidden\" name=\"intent\" value=\"meeting\">");
            out.println("                    <input type=\"hidden\" name=\"meetingId\" value=\""
                    + meeting.getEsMeetingId() + "\">");
            out.println("                    " + attendButton("yes", "I can attend",
                    state == SmallGroupMeetingRules.State.CAN_ATTEND));
            out.println("                    " + attendButton("no", "I can't attend",
                    state == SmallGroupMeetingRules.State.CANT_ATTEND));
            out.println("                  </form>");
            String inviteStatus = org.airahub.interophub.service.MeetingInviteRules.status(invite);
            if (inviteStatus != null) {
                out.println("                  <p class=\"aira-meta\">" + esc(inviteStatus) + "</p>");
            }
            if (state == SmallGroupMeetingRules.State.CAN_ATTEND && EsMeetingCalendarServlet.offeredInList(meeting)) {
                out.println("                  <p><a class=\"aira-inline-link\" href=\""
                        + esc(EsMeetingCalendarServlet.href(contextPath, meeting.getEsMeetingId()))
                        + "\" download title=\"Download an .ics file for your calendar\">Add to my calendar</a></p>");
            }
        }
        out.println("                </td>");
        out.println("              </tr>");
    }

    /** The chosen answer shows as pressed; the other stays available to change to. */
    private static String attendButton(String value, String label, boolean chosen) {
        return "<button type=\"submit\" name=\"attend\" value=\"" + value + "\" class=\"aira-button aira-button--small "
                + (chosen ? "aira-button--primary" : "aira-button--secondary") + "\" aria-pressed=\"" + chosen
                + "\">" + (chosen ? "&#10003; " : "") + esc(label) + "</button>";
    }

    private void stepThree(PrintWriter out, String contextPath, View view) {
        out.println("      <section class=\"aira-section-card\" id=\"step-3\" aria-labelledby=\"step-3-title\">");
        out.println("        <div class=\"aira-section-card__header\"><h2 class=\"aira-section-card__title\""
                + " id=\"step-3-title\">Step 3. Your assignments</h2></div>");
        out.println("        <div class=\"aira-section-card__body aira-stack\">");
        if (view.guide() != null) {
            out.println("          <p>Start by reading the group's plan in its Topic Reference.</p>");
            out.println("          <p><a class=\"aira-button aira-button--primary\" href=\""
                    + esc(SmallGroupPageRenderer.guideHref(contextPath, view.guide())) + "\">Open "
                    + esc(view.guide().title()) + "</a></p>");
            out.println("          <p class=\"aira-meta\">When the group's review round opens, its questions will"
                    + " appear here and in <a class=\"aira-inline-link\" href=\"" + esc(contextPath
                            + MyReviewsPageServlet.PATH) + "\">My reviews</a>.</p>");
        } else {
            out.println("          <p>Nothing to do yet. When the group's plan and first review round are ready, they"
                    + " will appear here.</p>");
        }
        out.println("        </div>");
        out.println("      </section>");
    }

    static String title(Answer choice) {
        return switch (choice) {
            case GROUP -> "Group:";
            case REVIEWER -> "Reviewer:";
            case FOLLOWING -> "Just keep following:";
            case DECLINED -> "No thanks:";
            default -> choice.getLabel() + ":";
        };
    }

    static String explanation(Answer choice) {
        return switch (choice) {
            case GROUP -> "I can commit to the cycle and attend the meetings.";
            case REVIEWER -> "I can't commit that much time, but I will review the outputs.";
            case FOLLOWING -> "I can't commit to attend or review, but I'd like to stay informed.";
            case DECLINED -> "Not for this group.";
            default -> "";
        };
    }

    private static String dates(EsSmallGroup group) {
        StringBuilder text = new StringBuilder();
        if (group.getCycleStartDate() != null) {
            text.append("The cycle starts ").append(day(group.getCycleStartDate()));
            if (group.getCloseoutDate() != null) {
                text.append(" and ends ").append(day(group.getCloseoutDate()));
            }
            text.append(".");
        } else if (group.getCloseoutDate() != null) {
            text.append("The cycle ends ").append(day(group.getCloseoutDate())).append(".");
        }
        if (group.getWorkingDayDate() != null) {
            text.append(text.length() == 0 ? "" : " ").append("The working day is ")
                    .append(day(group.getWorkingDayDate())).append(".");
        }
        return text.length() == 0 ? null : text.toString();
    }

    private static String day(LocalDate date) {
        return date.format(DAY);
    }

    private void missing(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(HttpServletResponse.SC_NOT_FOUND);
        AiraPage page = InteropAiraPageFactory.base(request, "Work group not found - InteropHub")
                .applicationSubtitle("Work group")
                .mainClass("aira-main")
                .build();
        response.setContentType("text/html;charset=UTF-8");
        try (PrintWriter out = response.getWriter()) {
            page.writeStart(out);
            out.println("    <div class=\"aira-container--narrow aira-stack\">");
            out.println("      <h1 class=\"aira-page-title\">Work group not found</h1>");
            out.println("      <p>This work group isn't taking sign-ups, or the link is wrong. If someone sent you"
                    + " this link, please ask them about it.</p>");
            out.println("    </div>");
            out.println(InteropAiraPageFactory.headerSearchScriptTag(request.getContextPath()));
            page.writeEnd(out);
        }
    }

    private static String trim(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
