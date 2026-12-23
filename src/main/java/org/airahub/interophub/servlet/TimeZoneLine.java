package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import java.io.PrintWriter;
import java.util.Map;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.ViewerTimeZones;

/**
 * The viewer's time zone on pages that list or schedule meetings (Small Group
 * design Section 7A): which zone to use, and the line "Times are shown in
 * <b>Eastern Time (America/New_York)</b>. [Change]" with its picker. Changes go
 * to {@link TimeZoneServlet}, which saves them to the profile (or keeps them for
 * the visit when not signed in) and returns to the page.
 */
public final class TimeZoneLine {

    /** Session attribute: the zone chosen or detected during this visit. */
    static final String SESSION_ZONE = "interophub.timezoneId";
    /** Session attribute: the zone just set from the browser, to say so once. */
    static final String SESSION_DETECTED_NOTICE = "interophub.timezone.detectedNotice";
    /** Session attribute: the zone just chosen with Change, to confirm once. */
    static final String SESSION_SAVED_NOTICE = "interophub.timezone.savedNotice";

    private TimeZoneLine() {
    }

    /**
     * The zone this request shows times in. A signed-in person with no zone in their
     * profile who chose or was given one earlier in the visit (before signing in)
     * has it saved to their profile now.
     */
    public static ViewerTimeZones.Choice resolve(HttpServletRequest request, User viewer) {
        HttpSession session = request.getSession(false);
        String visit = session == null ? null
                : session.getAttribute(SESSION_ZONE) instanceof String s ? s : null;
        ViewerTimeZones.Choice choice = ViewerTimeZones.resolve(viewer == null ? null : viewer.getTimezoneId(),
                visit);
        if (viewer != null && choice.source() == ViewerTimeZones.Source.VISIT) {
            viewer.setTimezoneId(choice.zoneId());
            new UserDao().saveOrUpdate(viewer);
            return new ViewerTimeZones.Choice(choice.zoneId(), ViewerTimeZones.Source.PROFILE);
        }
        return choice;
    }

    /** Whether the line will say, this once, that the zone was just set or changed. */
    static boolean hasNotice(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && (session.getAttribute(SESSION_DETECTED_NOTICE) != null
                || session.getAttribute(SESSION_SAVED_NOTICE) != null);
    }

    /** The line, its picker and the browser detection, returning to this page after a change. */
    public static void write(PrintWriter out, HttpServletRequest request, ViewerTimeZones.Choice choice,
            boolean signedIn) {
        String contextPath = request.getContextPath();
        String returnTo = request.getRequestURI()
                + (request.getQueryString() == null ? "" : "?" + request.getQueryString());
        String csrf = CsrfTokenSupport.getOrCreateToken(request);
        HttpSession session = request.getSession(true);
        String detected = take(session, SESSION_DETECTED_NOTICE);
        String saved = take(session, SESSION_SAVED_NOTICE);

        out.println("          <div class=\"aira-cluster\" data-tz-line data-tz-url=\""
                + esc(contextPath + "/timezone") + "\" data-csrf=\"" + esc(csrf) + "\""
                + (choice.source() == ViewerTimeZones.Source.DEFAULT ? " data-tz-detect" : "") + ">");
        String label = "<strong>" + esc(choice.label()) + "</strong>";
        String text;
        if (detected != null && detected.equals(choice.zoneId())) {
            text = "We've set your time zone to " + label + " from your browser.";
        } else if (saved != null && saved.equals(choice.zoneId())) {
            text = "Times are now shown in " + label
                    + (signedIn ? ", saved to your profile." : " for this visit.");
        } else {
            text = "Times are shown in " + label + ".";
        }
        out.println("            <p class=\"aira-muted\" role=\"status\" style=\"margin:0\">" + text + "</p>");
        out.println("            <button class=\"aira-button aira-button--small aira-button--link\" type=\"button\""
                + " data-tz-open=\"tz-picker\">Change<span class=\"aira-visually-hidden\"> time zone</span></button>");
        out.println("          </div>");

        out.println("          <dialog class=\"aira-dialog\" id=\"tz-picker\" aria-labelledby=\"tz-picker-title\">");
        out.println("            <form class=\"aira-stack aira-stack--compact\" method=\"post\" action=\""
                + esc(contextPath + "/timezone") + "\">");
        out.println("              <h3 class=\"aira-dialog__title\" id=\"tz-picker-title\">Time zone</h3>");
        out.println("              <p class=\"aira-muted\" style=\"margin:0\">"
                + (signedIn ? "Your choice is saved to your profile and used across InteropHub, including emails."
                        : "Your choice is kept for this visit, and saved to your profile when you sign in.")
                + "</p>");
        out.println("              <input type=\"hidden\" name=\"csrfToken\" value=\"" + esc(csrf) + "\" />");
        out.println("              <input type=\"hidden\" name=\"returnTo\" value=\"" + esc(returnTo) + "\" />");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"tz-picker-filter\">Find a time zone</label>");
        out.println("                <input class=\"aira-input\" id=\"tz-picker-filter\" type=\"search\""
                + " autocomplete=\"off\" placeholder=\"City, region or name\" data-tz-filter />");
        out.println("              </div>");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"tz-picker-select\">Time zone</label>");
        out.println("                <select class=\"aira-select\" id=\"tz-picker-select\" name=\"timezoneId\" size=\"10\""
                + " required data-tz-select>");
        out.println("                  <optgroup label=\"Common time zones\">");
        for (Map.Entry<String, String> entry : ViewerTimeZones.common().entrySet()) {
            option(out, entry.getKey(), entry.getValue(), choice.zoneId());
        }
        out.println("                  </optgroup>");
        out.println("                  <optgroup label=\"All time zones\">");
        for (String id : ViewerTimeZones.all()) {
            if (!ViewerTimeZones.common().containsKey(id)) {
                option(out, id, id.replace('_', ' '), choice.zoneId());
            }
        }
        out.println("                  </optgroup>");
        out.println("                </select>");
        out.println("              </div>");
        out.println("              <div class=\"aira-dialog__actions aira-form-actions aira-form-actions--end\">");
        out.println("                <button class=\"aira-button aira-button--ghost\" type=\"button\" data-tz-close>Cancel</button>");
        out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Use this time zone</button>");
        out.println("              </div>");
        out.println("            </form>");
        out.println("          </dialog>");
        out.println("          <script src=\"" + esc(contextPath) + "/js/time-zone.js?v=1\" defer></script>");
    }

    private static void option(PrintWriter out, String id, String text, String selected) {
        out.println("                    <option value=\"" + esc(id) + "\"" + (id.equals(selected) ? " selected" : "")
                + ">" + esc(text) + "</option>");
    }

    private static String take(HttpSession session, String attribute) {
        Object value = session.getAttribute(attribute);
        if (value != null) {
            session.removeAttribute(attribute);
        }
        return value instanceof String s ? s : null;
    }

    private static String esc(String value) {
        return InitiativeHtml.esc(value);
    }
}
