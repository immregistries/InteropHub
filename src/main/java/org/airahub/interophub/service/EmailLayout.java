package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Renders an {@link EmailMessage} into InteropHub's one email layout: an
 * email-safe 600px table HTML part and a plain-text part with the same content
 * in the same order (email template design, Section 2.1). All escaping happens
 * here.
 *
 * <p>
 * The colours are the aira-web tokens copied in as values: email clients
 * can't load aira.css, and nothing here belongs in the shared CSS.
 */
public final class EmailLayout {

    /** The navy band, primary buttons and text (--aira-navy). */
    static final String NAVY = "#1c3c50";
    /** Confirm buttons (--aira-green-accessible, the green that passes contrast with white text). */
    static final String GREEN = "#3f732b";
    static final String TEXT_MUTED = "#58646c";
    static final String BORDER = "#e4e7e8";
    static final String SURFACE_MUTED = "#f8fafb";
    static final String PAGE_BACKGROUND = "#f2f2f2";
    static final String FONT = "'Open Sans', 'Segoe UI', Arial, Helvetica, sans-serif";

    private static final String AIRA_SITE = "https://www.immregistries.org";
    private static final Pattern URL = Pattern.compile("https?://[^\\s<>\"]+");

    /** Links and footer values that depend on settings and the recipient. Any may be null. */
    public record Context(String logoUrl, String manageUrl, String unsubscribeUrl, String footerAddress) {
    }

    public record Rendered(String html, String text) {
    }

    private EmailLayout() {
    }

    public static Rendered render(EmailMessage message, Context context) {
        return new Rendered(html(message, context), text(message, context));
    }

    // ------------------------------------------------------------------
    // Plain text
    // ------------------------------------------------------------------

    static String text(EmailMessage m, Context c) {
        StringBuilder out = new StringBuilder();
        if (notBlank(m.contextLine())) {
            out.append(m.contextLine().strip()).append("\n");
        }
        if (notBlank(m.heading())) {
            out.append(m.heading().strip()).append("\n");
        }
        if (out.length() > 0) {
            out.append("\n");
        }
        for (String paragraph : m.paragraphs()) {
            out.append(paragraph).append("\n\n");
        }
        if (!m.details().isEmpty()) {
            for (EmailMessage.Detail detail : m.details()) {
                out.append(detail.label()).append(": ").append(detail.value()).append("\n");
            }
            out.append("\n");
        }
        if (m.primaryAction() != null) {
            out.append(m.primaryAction().label()).append(":\n").append(m.primaryAction().url()).append("\n\n");
        }
        for (EmailMessage.Action action : m.secondaryActions()) {
            out.append(action.label()).append(":\n").append(action.url()).append("\n\n");
        }
        for (String paragraph : m.closingParagraphs()) {
            out.append(paragraph).append("\n\n");
        }
        if (notBlank(m.signature())) {
            out.append(m.signature().strip()).append("\n\n");
        }
        out.append("--\n");
        out.append(m.footerReason()).append("\n");
        if (m.showManageLink() && c.manageUrl() != null) {
            out.append("Manage email: ").append(c.manageUrl()).append("\n");
        }
        if (m.optOut() != null && c.unsubscribeUrl() != null) {
            out.append(m.optOut().label()).append(": ").append(c.unsubscribeUrl()).append("\n");
        }
        out.append(footerOrganizationLine(c)).append(" ").append(AIRA_SITE).append("\n");
        return out.toString();
    }

    private static String footerOrganizationLine(Context c) {
        return notBlank(c.footerAddress()) ? "AIRA · " + c.footerAddress().strip() + " ·" : "AIRA ·";
    }

    // ------------------------------------------------------------------
    // HTML
    // ------------------------------------------------------------------

    static String html(EmailMessage m, Context c) {
        StringBuilder h = new StringBuilder(8192);
        h.append("<!DOCTYPE html>\n");
        h.append("<html lang=\"en\" xmlns=\"http://www.w3.org/1999/xhtml\" xmlns:o=\"urn:schemas-microsoft-com:office:office\">\n");
        h.append("<head>\n");
        h.append("<meta charset=\"UTF-8\">\n");
        h.append("<meta name=\"viewport\" content=\"width=device-width, initial-scale=1\">\n");
        h.append("<meta name=\"x-apple-disable-message-reformatting\">\n");
        h.append("<meta name=\"color-scheme\" content=\"light only\">\n");
        h.append("<meta name=\"supported-color-schemes\" content=\"light only\">\n");
        h.append("<title>").append(esc(m.subject())).append("</title>\n");
        h.append("<!--[if mso]><style>table,td,a,p,h1{font-family:Arial,Helvetica,sans-serif !important;}</style><![endif]-->\n");
        h.append("<style>:root{color-scheme:light only;}"
                + "@media (max-width:620px){.ih-pad{padding-left:20px !important;padding-right:20px !important;}}</style>\n");
        h.append("</head>\n");
        h.append("<body style=\"margin:0;padding:0;background-color:").append(PAGE_BACKGROUND)
                .append(";-webkit-text-size-adjust:100%;\">\n");
        if (notBlank(m.preheader())) {
            // Hidden summary for inbox lists, padded so the body text doesn't follow it there.
            h.append("<div style=\"display:none;font-size:1px;line-height:1px;max-height:0;max-width:0;opacity:0;"
                    + "overflow:hidden;mso-hide:all;\">").append(esc(m.preheader()))
                    .append("&#8199;&#847;".repeat(40)).append("</div>\n");
        }
        h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "style=\"background-color:").append(PAGE_BACKGROUND).append(";\">\n");
        h.append("<tr><td align=\"center\" style=\"padding:24px 8px;\">\n");
        h.append("<!--[if mso]><table role=\"presentation\" width=\"600\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr><td><![endif]-->\n");
        h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                + "style=\"max-width:600px;width:100%;background-color:#ffffff;border:1px solid ").append(BORDER)
                .append(";\">\n");

        header(h, c);
        content(h, m);
        footer(h, m, c);

        h.append("</table>\n");
        h.append("<!--[if mso]></td></tr></table><![endif]-->\n");
        h.append("</td></tr>\n</table>\n</body>\n</html>\n");
        return h.toString();
    }

    private static void header(StringBuilder h, Context c) {
        h.append("<tr><td class=\"ih-pad\" bgcolor=\"").append(NAVY).append("\" style=\"background-color:").append(NAVY)
                .append(";padding:16px 32px;\">\n");
        h.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\"><tr>\n");
        if (notBlank(c.logoUrl())) {
            h.append("<td style=\"padding-right:14px;vertical-align:middle;\"><img src=\"").append(escAttr(c.logoUrl()))
                    .append("\" width=\"105\" height=\"36\" alt=\"AIRA\" style=\"display:block;border:0;outline:none;"
                            + "color:#ffffff;font-family:")
                    .append(FONT).append(";font-size:16px;font-weight:bold;\"></td>\n");
            h.append("<td style=\"border-left:1px solid #5f7b8c;padding-left:14px;vertical-align:middle;\">");
        } else {
            h.append("<td style=\"vertical-align:middle;\">");
        }
        h.append("<span style=\"color:#ffffff;font-family:").append(FONT)
                .append(";font-size:20px;font-weight:600;line-height:24px;\">InteropHub</span></td>\n");
        h.append("</tr></table>\n</td></tr>\n");
    }

    private static void content(StringBuilder h, EmailMessage m) {
        h.append("<tr><td class=\"ih-pad\" style=\"padding:28px 32px 8px 32px;font-family:").append(FONT)
                .append(";color:").append(NAVY).append(";\">\n");
        if (notBlank(m.contextLine())) {
            h.append("<p style=\"margin:0 0 6px 0;font-size:13px;line-height:18px;color:").append(TEXT_MUTED)
                    .append(";\">").append(esc(m.contextLine().strip())).append("</p>\n");
        }
        if (notBlank(m.heading())) {
            h.append("<h1 style=\"margin:0 0 18px 0;font-size:22px;line-height:28px;font-weight:600;color:")
                    .append(NAVY).append(";\">").append(esc(m.heading().strip())).append("</h1>\n");
        }
        for (String paragraph : m.paragraphs()) {
            h.append("<p style=\"margin:0 0 16px 0;font-size:16px;line-height:24px;color:").append(NAVY).append(";\">")
                    .append(richText(paragraph)).append("</p>\n");
        }
        if (!m.details().isEmpty()) {
            h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" "
                    + "style=\"margin:4px 0 20px 0;background-color:").append(SURFACE_MUTED)
                    .append(";border:1px solid ").append(BORDER).append(";\">\n");
            boolean first = true;
            for (EmailMessage.Detail detail : m.details()) {
                String top = first ? "12px" : "4px";
                String bottom = "4px";
                h.append("<tr><td valign=\"top\" style=\"padding:").append(top).append(" 12px ").append(bottom)
                        .append(" 16px;width:30%;font-size:14px;line-height:20px;color:").append(TEXT_MUTED)
                        .append(";font-family:").append(FONT).append(";\">").append(esc(detail.label())).append("</td>");
                h.append("<td valign=\"top\" style=\"padding:").append(top).append(" 16px ").append(bottom)
                        .append(" 0;font-size:14px;line-height:20px;color:").append(NAVY).append(";font-weight:600;"
                                + "font-family:").append(FONT).append(";\">").append(richText(detail.value()))
                        .append("</td></tr>\n");
                first = false;
            }
            h.append("<tr><td colspan=\"2\" style=\"font-size:0;line-height:0;height:8px;\">&nbsp;</td></tr>\n");
            h.append("</table>\n");
        }
        if (m.primaryAction() != null) {
            button(h, m.primaryAction());
        }
        if (!m.secondaryActions().isEmpty()) {
            h.append("<p style=\"margin:0 0 16px 0;font-size:15px;line-height:24px;\">\n");
            List<String> links = new ArrayList<>();
            for (EmailMessage.Action action : m.secondaryActions()) {
                links.add(link(action.url(), esc(action.label()), NAVY));
            }
            h.append(String.join("<br>\n", links)).append("\n</p>\n");
        }
        for (String paragraph : m.closingParagraphs()) {
            h.append("<p style=\"margin:0 0 16px 0;font-size:14px;line-height:21px;color:").append(TEXT_MUTED)
                    .append(";\">").append(richText(paragraph)).append("</p>\n");
        }
        if (notBlank(m.signature())) {
            h.append("<p style=\"margin:8px 0 16px 0;font-size:16px;line-height:24px;color:").append(NAVY).append(";\">")
                    .append(richText(m.signature())).append("</p>\n");
        }
        h.append("</td></tr>\n");
    }

    /** A table-cell button: Outlook desktop draws the cell colour even where it ignores padding on links. */
    private static void button(StringBuilder h, EmailMessage.Action action) {
        String colour = action.confirm() ? GREEN : NAVY;
        h.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" border=\"0\" style=\"margin:8px 0 20px 0;\">"
                + "<tr><td align=\"center\" bgcolor=\"").append(colour).append("\" style=\"background-color:")
                .append(colour).append(";border-radius:4px;\">");
        h.append("<a href=\"").append(escAttr(action.url())).append("\" target=\"_blank\" style=\"display:inline-block;"
                + "padding:12px 24px;font-family:").append(FONT).append(";font-size:16px;line-height:20px;"
                        + "font-weight:600;color:#ffffff;text-decoration:none;border:1px solid ")
                .append(colour).append(";border-radius:4px;\">").append(esc(action.label())).append("</a>");
        h.append("</td></tr></table>\n");
    }

    private static void footer(StringBuilder h, EmailMessage m, Context c) {
        h.append("<tr><td class=\"ih-pad\" bgcolor=\"").append(SURFACE_MUTED).append("\" style=\"background-color:")
                .append(SURFACE_MUTED).append(";border-top:1px solid ").append(BORDER)
                .append(";padding:16px 32px 20px 32px;font-family:").append(FONT).append(";font-size:13px;"
                        + "line-height:20px;color:").append(TEXT_MUTED).append(";\">\n");
        h.append("<p style=\"margin:0 0 8px 0;\">").append(esc(m.footerReason())).append("</p>\n");
        List<String> links = new ArrayList<>();
        if (m.showManageLink() && c.manageUrl() != null) {
            links.add(link(c.manageUrl(), "Manage email", TEXT_MUTED));
        }
        if (m.optOut() != null && c.unsubscribeUrl() != null) {
            links.add(link(c.unsubscribeUrl(), esc(m.optOut().label()), TEXT_MUTED));
        }
        if (!links.isEmpty()) {
            h.append("<p style=\"margin:0 0 8px 0;\">").append(String.join(" &middot; ", links)).append("</p>\n");
        }
        h.append("<p style=\"margin:0;\">AIRA");
        if (notBlank(c.footerAddress())) {
            h.append(" &middot; ").append(esc(c.footerAddress().strip()));
        }
        h.append(" &middot; ").append(link(AIRA_SITE, "immregistries.org", TEXT_MUTED)).append("</p>\n");
        h.append("</td></tr>\n");
    }

    private static String link(String url, String escapedLabel, String colour) {
        return "<a href=\"" + escAttr(url) + "\" target=\"_blank\" style=\"color:" + colour
                + ";text-decoration:underline;\">" + escapedLabel + "</a>";
    }

    /** Escapes plain text, turns line breaks into br and bare URLs into links. */
    static String richText(String text) {
        StringBuilder out = new StringBuilder();
        Matcher matcher = URL.matcher(text);
        int last = 0;
        while (matcher.find()) {
            String url = matcher.group();
            int end = matcher.end();
            // Sentence punctuation after a URL isn't part of it.
            while (!url.isEmpty() && ".,;:!?)]'".indexOf(url.charAt(url.length() - 1)) >= 0) {
                url = url.substring(0, url.length() - 1);
                end--;
            }
            out.append(escWithBreaks(text.substring(last, matcher.start())));
            out.append(link(url, esc(url), NAVY));
            last = end;
        }
        out.append(escWithBreaks(text.substring(last)));
        return out.toString();
    }

    private static String escWithBreaks(String text) {
        return esc(text).replace("\r\n", "\n").replace("\n", "<br>\n");
    }

    static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }

    private static String escAttr(String value) {
        return esc(value);
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }
}
