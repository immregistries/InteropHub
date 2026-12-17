package org.airahub.interophub.servlet;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.Optional;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.EmailCategory;
import org.airahub.interophub.service.EmailLayout;
import org.airahub.interophub.service.EmailMessage;
import org.airahub.interophub.service.EmailPreferenceLinks;
import org.airahub.interophub.service.EmailPreviewCatalog;
import org.airahub.interophub.service.EmailService;
import org.airahub.interophub.service.PublicUrlService;

/**
 * Admin preview of every email reason with sample data, HTML and plain text
 * side by side (email template design, Section 2.2), with a button that sends
 * the sample to the signed-in admin for checking in real mail clients.
 *
 * <p>
 * GET /admin/email-preview?reason=MAGIC_LINK; POST action=send&amp;reason=...
 */
public class AdminEmailPreviewServlet extends HttpServlet {

    private static final String PATH = "/admin/email-preview";

    private final EmailService emailService = new EmailService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> admin = AdminAccessGuard.requireAdmin(request, response);
        if (admin.isEmpty()) {
            return;
        }
        render(request, response, admin.get(), request.getParameter("reason"), null);
    }

    @Override
    protected void doPost(HttpServletRequest request, HttpServletResponse response) throws IOException {
        Optional<User> admin = AdminAccessGuard.requireAdmin(request, response);
        if (admin.isEmpty()) {
            return;
        }
        String reason = request.getParameter("reason");
        String notice;
        Optional<EmailPreviewCatalog.Sample> sample = sample(reason, recipient(admin.get()));
        if (sample.isEmpty()) {
            notice = "Unknown email reason.";
        } else {
            EmailMessage message = sample.get().message();
            try {
                EmailService.SendResult result = emailService.send(
                        message.withRecipient(recipient(admin.get()), "[Sample] " + message.subject()));
                notice = result.isSuppressed()
                        ? "Email sending is turned off in Hub Settings, so nothing was sent."
                        : "Sent the sample to " + recipient(admin.get()) + ".";
            } catch (Exception ex) {
                notice = "Could not send the sample: " + ex.getMessage();
            }
        }
        render(request, response, admin.get(), reason, notice);
    }

    private Optional<EmailPreviewCatalog.Sample> sample(String reason, String to) {
        String baseUrl = new PublicUrlService().resolveExternalBaseUrl();
        return EmailPreviewCatalog.sample(reason, to, baseUrl, new EmailPreferenceLinks().manageUrl(to));
    }

    private static String recipient(User admin) {
        return admin.getEmailNormalized() != null ? admin.getEmailNormalized() : admin.getEmail();
    }

    private void render(HttpServletRequest request, HttpServletResponse response, User admin, String reasonParam,
            String notice) throws IOException {
        String contextPath = request.getContextPath();
        String reason = reasonParam != null && !reasonParam.isBlank() ? reasonParam.trim()
                : EmailPreviewCatalog.reasons().get(0);
        Optional<EmailPreviewCatalog.Sample> sample = sample(reason, recipient(admin));

        AdminShellRenderer.render(request, response, "Email Preview - InteropHub", AdminSection.MESSAGING, PATH,
                out -> {
                    out.println("          <section class=\"aira-panel\">");
                    out.println("            <h2 class=\"aira-section-title\">Email Preview</h2>");
                    out.println("            <p class=\"aira-meta\">Every email InteropHub sends, with sample data, "
                            + "as HTML and as plain text. Links in the samples point at this server and are "
                            + "addressed to you.</p>");
                    if (notice != null) {
                        out.println("            <div class=\"aira-alert aira-alert--info\"><p>" + esc(notice)
                                + "</p></div>");
                    }
                    writePicker(out, contextPath, reason);
                    if (sample.isEmpty()) {
                        out.println("            <p>Unknown email reason.</p>");
                    } else {
                        writeSample(out, contextPath, sample.get());
                    }
                    out.println("          </section>");
                });
    }

    private void writePicker(PrintWriter out, String contextPath, String selected) {
        out.println("            <form class=\"aira-form\" method=\"get\" action=\"" + contextPath + PATH + "\">");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label class=\"aira-label\" for=\"reason\">Email</label>");
        out.println("                <select class=\"aira-select\" id=\"reason\" name=\"reason\" "
                + "onchange=\"this.form.submit()\">");
        EmailCategory current = null;
        for (String reason : EmailPreviewCatalog.reasons()) {
            EmailCategory category = EmailPreviewCatalog.categoryOf(reason);
            if (category != current) {
                if (current != null) {
                    out.println("                  </optgroup>");
                }
                out.println("                  <optgroup label=\"" + esc(category.label()) + "\">");
                current = category;
            }
            out.println("                    <option value=\"" + esc(reason) + "\""
                    + (reason.equals(selected) ? " selected" : "") + ">" + esc(reason) + "</option>");
        }
        if (current != null) {
            out.println("                  </optgroup>");
        }
        out.println("                </select>");
        out.println("              </div>");
        out.println("              <noscript><button class=\"aira-button aira-button--secondary\" type=\"submit\">"
                + "Show</button></noscript>");
        out.println("            </form>");
    }

    private void writeSample(PrintWriter out, String contextPath, EmailPreviewCatalog.Sample sample) {
        EmailMessage message = sample.message();
        EmailLayout.Rendered rendered = emailService.render(message);
        EmailService.InternetAddressView from = emailService.resolveFrom(message);

        out.println("            <dl class=\"aira-meta\">");
        line(out, "Category", sample.category().label()
                + (sample.category().canTurnOff() ? "" : " (can't be turned off)"));
        line(out, "Content", sample.source());
        line(out, "From", from.name() + " <" + from.address() + ">");
        if (message.replyTo() != null) {
            line(out, "Reply-To", message.replyTo());
        }
        line(out, "Subject", message.subject());
        line(out, "Headers", (message.optOut() != null ? "List-Unsubscribe (one-click); " : "")
                + (message.autoSubmitted() ? "Auto-Submitted: auto-generated" : "none")
                + (message.calendarInvite() != null ? "; text/calendar part and invite.ics" : ""));
        out.println("            </dl>");

        out.println("            <form method=\"post\" action=\"" + contextPath + PATH + "\">");
        out.println("              <input type=\"hidden\" name=\"reason\" value=\"" + esc(sample.reason()) + "\" />");
        out.println("              <button class=\"aira-button aira-button--primary\" type=\"submit\" name=\"action\""
                + " value=\"send\">Send this sample to me</button>");
        out.println("            </form>");

        out.println("            <div class=\"aira-split\">");
        out.println("              <div>");
        out.println("                <h3 class=\"aira-label\">HTML</h3>");
        // The email in a sandboxed frame: its own styles can't leak into this page, and no scripts run.
        out.println("                <iframe title=\"HTML part\" sandbox=\"allow-popups\" srcdoc=\""
                + esc(rendered.html()) + "\" style=\"width:100%;height:56rem;border:1px solid #cccccb;"
                + "background:#ffffff;\"></iframe>");
        out.println("              </div>");
        out.println("              <div>");
        out.println("                <h3 class=\"aira-label\">Plain text (what the email log keeps)</h3>");
        out.println("                <pre class=\"aira-code-block aira-code-block--wrap\">" + esc(rendered.text())
                + "</pre>");
        out.println("              </div>");
        out.println("            </div>");
    }

    private static void line(PrintWriter out, String label, String value) {
        out.println("              <div><dt style=\"display:inline;font-weight:600;\">" + esc(label)
                + ":</dt> <dd style=\"display:inline;margin:0;\">" + esc(value) + "</dd></div>");
    }

    private static String esc(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#39;");
    }
}
