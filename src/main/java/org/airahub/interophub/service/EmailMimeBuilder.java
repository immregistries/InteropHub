package org.airahub.interophub.service;

import jakarta.activation.DataHandler;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import jakarta.mail.util.ByteArrayDataSource;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/**
 * Builds the MIME message for an {@link EmailMessage} (email template design,
 * Section 3):
 * <ul>
 * <li>multipart/alternative with text/plain then text/html;</li>
 * <li>for a calendar invite, a third alternative part
 * {@code text/calendar; method=...};</li>
 * <li>all of that inside multipart/mixed when there are attachments or a
 * calendar invite (sent again as an invite.ics attachment).</li>
 * </ul>
 * Headers: List-Unsubscribe with one-click when the message has an opt-out,
 * and Auto-Submitted on automated ones.
 */
final class EmailMimeBuilder {

    private static final String UTF8 = StandardCharsets.UTF_8.name();

    private EmailMimeBuilder() {
    }

    static MimeMessage build(Session session, EmailMessage message, EmailLayout.Rendered rendered,
            InternetAddress from, String recipient, String unsubscribeUrl) throws MessagingException {
        MimeMessage mime = new MimeMessage(session);
        mime.setFrom(from);
        mime.setRecipient(Message.RecipientType.TO, new InternetAddress(recipient));
        if (message.replyTo() != null && !message.replyTo().isBlank()) {
            mime.setReplyTo(new InternetAddress[] { new InternetAddress(message.replyTo().trim()) });
        }
        mime.setSubject(message.subject(), UTF8);
        if (message.optOut() != null && unsubscribeUrl != null) {
            mime.setHeader("List-Unsubscribe", "<" + unsubscribeUrl + ">");
            mime.setHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        }
        if (message.autoSubmitted()) {
            mime.setHeader("Auto-Submitted", "auto-generated");
            mime.setHeader("X-Auto-Response-Suppress", "OOF, AutoReply");
        }

        MimeMultipart alternative = new MimeMultipart("alternative");
        MimeBodyPart text = new MimeBodyPart();
        text.setText(rendered.text(), UTF8, "plain");
        alternative.addBodyPart(text);
        MimeBodyPart html = new MimeBodyPart();
        html.setText(rendered.html(), UTF8, "html");
        alternative.addBodyPart(html);

        EmailMessage.CalendarInvite invite = message.calendarInvite();
        if (invite != null) {
            String method = invite.method().toUpperCase(Locale.ROOT);
            MimeBodyPart calendar = new MimeBodyPart();
            calendar.setDataHandler(new DataHandler(new ByteArrayDataSource(
                    invite.ics().getBytes(StandardCharsets.UTF_8),
                    "text/calendar; charset=UTF-8; method=" + method)));
            calendar.setHeader("Content-Type", "text/calendar; charset=UTF-8; method=" + method);
            calendar.setHeader("Content-Transfer-Encoding", "8bit");
            alternative.addBodyPart(calendar);
        }

        if (invite == null && message.attachments().isEmpty()) {
            mime.setContent(alternative);
        } else {
            MimeMultipart mixed = new MimeMultipart("mixed");
            MimeBodyPart body = new MimeBodyPart();
            body.setContent(alternative);
            mixed.addBodyPart(body);
            if (invite != null) {
                mixed.addBodyPart(attachment("invite.ics", "application/ics",
                        invite.ics().getBytes(StandardCharsets.UTF_8)));
            }
            for (EmailMessage.Attachment attachment : message.attachments()) {
                mixed.addBodyPart(attachment(attachment.filename(), attachment.contentType(), attachment.content()));
            }
            mime.setContent(mixed);
        }
        mime.saveChanges();
        return mime;
    }

    private static MimeBodyPart attachment(String filename, String contentType, byte[] content)
            throws MessagingException {
        MimeBodyPart part = new MimeBodyPart();
        part.setDataHandler(new DataHandler(new ByteArrayDataSource(content, contentType)));
        part.setFileName(filename);
        part.setDisposition(MimeBodyPart.ATTACHMENT);
        return part;
    }
}
