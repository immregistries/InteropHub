package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import jakarta.mail.Multipart;
import jakarta.mail.Part;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.Properties;
import org.airahub.interophub.model.HubSetting;
import org.junit.jupiter.api.Test;

/** The email layout, signed preference links and multipart MIME of the email template design (wave 1). */
class EmailTemplateTest {

    private static final byte[] SECRET = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
    private static final EmailLayout.Context CONTEXT = new EmailLayout.Context(
            "https://hub.example/hub/image/email-logo.png", "https://hub.example/hub/es/unsubscribe?t=abc",
            "https://hub.example/hub/es/unsubscribe?t=abc&scope=all", "1155 F Street NW, Washington, DC");

    // ------------------------------------------------------------------
    // Layout
    // ------------------------------------------------------------------

    @Test
    void signInEmailHasButtonLinkInBothPartsAndNoOptOut() {
        EmailMessage message = EmailTemplates.magicLinkMessage(EmailReason.MAGIC_LINK, "pat@example.org",
                "https://hub.example/hub/magic?token=xyz");
        assertEquals(EmailCategory.ACCOUNT, message.category());
        assertFalse(message.showManageLink(), "account emails can't be turned off");
        EmailLayout.Rendered rendered = EmailLayout.render(message,
                new EmailLayout.Context("https://hub.example/hub/image/email-logo.png", null, null, null));

        assertTrue(rendered.html().contains("href=\"https://hub.example/hub/magic?token=xyz\""));
        assertTrue(rendered.html().contains("bgcolor=\"#1c3c50\""), "navy header and button");
        assertTrue(rendered.html().contains("alt=\"AIRA\""));
        assertFalse(rendered.html().contains("Manage email"));
        assertTrue(rendered.text().startsWith("Sign in to InteropHub\n\n"), rendered.text());
        assertTrue(rendered.text().contains("Sign in to InteropHub:\nhttps://hub.example/hub/magic?token=xyz\n"),
                "the link sits on its own line in the text part: " + rendered.text());
        assertTrue(rendered.text().indexOf("magic?token=xyz") < rendered.text().indexOf("If you didn't ask"),
                "fine print comes after the button");
        assertTrue(rendered.text().contains("--\nYou got this email because someone asked to sign in"));
        assertFalse(rendered.text().contains("Manage email"));
        assertTrue(rendered.text().endsWith("AIRA · https://www.immregistries.org\n"), rendered.text());
    }

    @Test
    void htmlEscapesEverythingAndLinksBareUrls() {
        EmailMessage message = EmailMessage.builder(null, "pat@example.org", "A <b>subject</b>")
                .contextLine("Topic & Space")
                .heading("<script>alert(1)</script>")
                .paragraph("Read https://hub.example/hub/x?a=1&b=2. Then reply.\nSecond line")
                .detail("When", "Tuesday \"soon\"")
                .secondaryAction("Stop <following>", "https://hub.example/hub/s?x=\"1\"")
                .build();
        String html = EmailLayout.render(message, CONTEXT).html();

        assertFalse(html.contains("<script>"));
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"));
        assertTrue(html.contains("<title>A &lt;b&gt;subject&lt;/b&gt;</title>"));
        assertTrue(html.contains("Topic &amp; Space"));
        assertTrue(html.contains("<a href=\"https://hub.example/hub/x?a=1&amp;b=2\""), "URL linked, without the period");
        assertTrue(html.contains("&amp;b=2</a>. Then reply.<br>"), html);
        assertTrue(html.contains("Tuesday &quot;soon&quot;"));
        assertTrue(html.contains("href=\"https://hub.example/hub/s?x=&quot;1&quot;\""));
        assertTrue(html.contains("Stop &lt;following&gt;"));
    }

    @Test
    void footerHasWhyManageUnsubscribeAndAddress() {
        EmailMessage message = EmailMessage.plainText(EmailReason.MEETING_COMMUNICATION_REMINDER, "pat@example.org",
                "Reminder", "Hello,\n\nThe meeting is tomorrow.").optOut(EmailMessage.OptOut.all()).build();
        EmailLayout.Rendered rendered = EmailLayout.render(message, CONTEXT);

        assertTrue(rendered.html().contains(">Manage email</a>"));
        assertTrue(rendered.html().contains(">Unsubscribe from InteropHub email</a>"));
        assertTrue(rendered.html().contains("href=\"https://hub.example/hub/es/unsubscribe?t=abc&amp;scope=all\""));
        assertTrue(rendered.html().contains("AIRA &middot; 1155 F Street NW, Washington, DC &middot;"));
        assertTrue(rendered.text().contains("--\n" + EmailMessage.GENERIC_FOOTER_REASON + "\n"
                + "Manage email: https://hub.example/hub/es/unsubscribe?t=abc\n"
                + "Unsubscribe from InteropHub email: https://hub.example/hub/es/unsubscribe?t=abc&scope=all\n"
                + "AIRA · 1155 F Street NW, Washington, DC · https://www.immregistries.org\n"),
                rendered.text());
    }

    @Test
    void plainTextWrapperKeepsTheOldTextAsParagraphs() {
        String old = "Hi Pat,\r\n\r\nYou've been added.\n  Topic: Indiana\n\n\n\nView the topic:\n  https://hub.example/hub/es/topic/77\n";
        EmailMessage message = EmailMessage.plainText(null, "pat@example.org", "Added", old).build();

        assertEquals(List.of("Hi Pat,", "You've been added.\n  Topic: Indiana",
                "View the topic:\n  https://hub.example/hub/es/topic/77"), message.paragraphs());
        assertTrue(message.showManageLink());
        String text = EmailLayout.render(message, CONTEXT).text();
        assertTrue(text.startsWith("Hi Pat,\n\nYou've been added.\n  Topic: Indiana\n\nView the topic:\n"
                + "  https://hub.example/hub/es/topic/77\n\n--\n"), text);
    }

    @Test
    void confirmButtonIsGreenAndAtMostThreeSecondaryActions() {
        EmailMessage.Builder builder = EmailMessage.builder(null, "pat@example.org", "Join?")
                .heading("Join the group?").confirmAction("Yes, I'll join", "https://hub.example/hub/join");
        String html = EmailLayout.render(builder.build(), CONTEXT).html();
        assertTrue(html.contains("bgcolor=\"" + EmailLayout.GREEN + "\""));
        builder.secondaryAction("a", "https://a").secondaryAction("b", "https://b").secondaryAction("c", "https://c");
        try {
            builder.secondaryAction("d", "https://d");
            throw new AssertionError("a fourth secondary action should be refused");
        } catch (IllegalStateException expected) {
            // fine
        }
    }

    // ------------------------------------------------------------------
    // Categories
    // ------------------------------------------------------------------

    @Test
    void everyReasonHasACategoryAndAPreviewSample() throws Exception {
        for (Field field : EmailReason.class.getDeclaredFields()) {
            if (!Modifier.isStatic(field.getModifiers()) || field.getType() != String.class) {
                continue;
            }
            String reason = (String) field.get(null);
            assertTrue(EmailCategory.knownReasons().contains(reason), reason + " has no category");
            Optional<EmailPreviewCatalog.Sample> sample = EmailPreviewCatalog.sample(reason, "admin@example.org",
                    "https://hub.example/hub/", "https://hub.example/hub/es/unsubscribe?t=abc");
            assertTrue(sample.isPresent(), reason + " has no preview sample");
            assertEquals(reason, sample.get().message().reason());
            assertNotNull(EmailLayout.render(sample.get().message(), CONTEXT).html());
        }
        assertTrue(EmailPreviewCatalog.sample(EmailPreviewCatalog.SAMPLE_CALENDAR_INVITE, "admin@example.org",
                "https://hub.example/hub", "x").isPresent());
        assertEquals(EmailCategory.NOTICES, EmailCategory.forReason("SOMETHING_NEW"));
        assertFalse(EmailCategory.ACCOUNT.canTurnOff());
        assertTrue(EmailCategory.MEETING_UPDATES.countsTowardDailyLimit());
        assertFalse(EmailCategory.DIGESTS.countsTowardDailyLimit());
    }

    // ------------------------------------------------------------------
    // Signed links
    // ------------------------------------------------------------------

    @Test
    void signedTokensVerifyOnlyForTheirAddressAndKey() {
        EmailLinkSigner signer = new EmailLinkSigner(SECRET);
        String token = signer.token(" Pat@Example.org ");
        assertEquals(Optional.of("pat@example.org"), signer.verify(token));
        assertTrue(token.matches("[A-Za-z0-9_-]+\\.[A-Za-z0-9_-]+"), "URL-safe: " + token);

        String otherAddress = signer.token("lee@example.org");
        String forged = otherAddress.substring(0, otherAddress.indexOf('.')) + token.substring(token.indexOf('.'));
        assertEquals(Optional.empty(), signer.verify(forged), "signature of one address doesn't open another");
        assertEquals(Optional.empty(), new EmailLinkSigner("another-secret-of-enough-length".getBytes(
                StandardCharsets.UTF_8)).verify(token));
        assertEquals(Optional.empty(), signer.verify(null));
        assertEquals(Optional.empty(), signer.verify("nodot"));
        assertEquals(Optional.empty(), signer.verify("!!!.???"));
        assertEquals(Optional.empty(), signer.verify(token + "x"));
    }

    @Test
    void preferenceUrlsCarryTheTokenAndScope() {
        EmailLinkSigner signer = new EmailLinkSigner(SECRET);
        String url = EmailPreferenceLinks.unsubscribeUrl("https://hub.example/hub", signer, "pat@example.org",
                "topic:77");
        assertTrue(url.startsWith("https://hub.example/hub/es/unsubscribe?t=" + signer.token("pat@example.org")));
        assertTrue(url.endsWith("&scope=topic%3A77"), url);
        HubSetting settings = new HubSetting();
        settings.setExternalBaseUrl(" https://hub.example/hub/ ");
        assertEquals("https://hub.example/hub", EmailPreferenceLinks.baseUrl(settings));
    }

    // ------------------------------------------------------------------
    // Senders and MIME
    // ------------------------------------------------------------------

    @Test
    void fromAddressMustBeTheDefaultOrAnAllowedSender() {
        HubSetting settings = new HubSetting();
        settings.setSmtpFromEmail("informatics-noreply@immregistries.org");
        settings.setSmtpFromName("InteropHub");
        settings.setEmailAllowedSenders("meetings@immregistries.org, other@immregistries.org");

        EmailMessage plain = EmailMessage.builder(null, "pat@example.org", "s").paragraph("p").build();
        assertEquals("informatics-noreply@immregistries.org", EmailService.resolveFromAddress(settings, plain));
        assertEquals("InteropHub", EmailService.resolveFromName(settings, plain));

        EmailMessage meetings = EmailMessage.builder(null, "pat@example.org", "s").paragraph("p")
                .fromAddress("Meetings@immregistries.org").fromName("Sabrina via InteropHub").build();
        assertEquals("Meetings@immregistries.org", EmailService.resolveFromAddress(settings, meetings));
        assertEquals("Sabrina via InteropHub", EmailService.resolveFromName(settings, meetings));

        EmailMessage notAllowed = EmailMessage.builder(null, "pat@example.org", "s").paragraph("p")
                .fromAddress("someone@gmail.com").build();
        assertEquals("informatics-noreply@immregistries.org", EmailService.resolveFromAddress(settings, notAllowed));
    }

    @Test
    void mimeIsAlternativeTextThenHtmlWithOptOutHeaders() throws Exception {
        EmailMessage message = EmailMessage.builder(EmailReason.MEETING_COMMUNICATION_REMINDER, "pat@example.org",
                "Reminder – tomorrow").paragraph("See you there.").optOut(EmailMessage.OptOut.all())
                .replyTo("sabrina@immregistries.org").build();
        MimeMessage mime = roundTrip(build(message));

        assertTrue(mime.getContentType().startsWith("multipart/alternative"), mime.getContentType());
        Multipart alternative = (Multipart) mime.getContent();
        assertEquals(2, alternative.getCount());
        assertTrue(alternative.getBodyPart(0).isMimeType("text/plain"));
        assertTrue(alternative.getBodyPart(1).isMimeType("text/html"));
        assertTrue(((String) alternative.getBodyPart(0).getContent()).contains("See you there."));
        assertEquals("<https://hub.example/hub/es/unsubscribe?t=abc&scope=all>", mime.getHeader("List-Unsubscribe")[0]);
        assertEquals("List-Unsubscribe=One-Click", mime.getHeader("List-Unsubscribe-Post")[0]);
        assertEquals("auto-generated", mime.getHeader("Auto-Submitted")[0]);
        assertEquals("sabrina@immregistries.org", ((InternetAddress) mime.getReplyTo()[0]).getAddress());
        assertEquals("Reminder – tomorrow", mime.getSubject());
    }

    @Test
    void mimeWithoutOptOutOrAutomationHasNeitherHeader() throws Exception {
        EmailMessage message = EmailMessage.builder(null, "pat@example.org", "Hello").paragraph("Hi.")
                .autoSubmitted(false).build();
        MimeMessage mime = roundTrip(build(message));
        assertEquals(null, mime.getHeader("List-Unsubscribe"));
        assertEquals(null, mime.getHeader("Auto-Submitted"));
    }

    @Test
    void calendarInviteIsAThirdAlternativeAndAnAttachmentInsideMixed() throws Exception {
        String ics = "BEGIN:VCALENDAR\r\nMETHOD:REQUEST\r\nEND:VCALENDAR\r\n";
        EmailMessage message = EmailMessage.builder(null, "pat@example.org", "Invitation").paragraph("Join us.")
                .calendarInvite("request", ics)
                .attachment("agenda.txt", "text/plain", "Agenda".getBytes(StandardCharsets.UTF_8)).build();
        MimeMessage mime = roundTrip(build(message));

        assertTrue(mime.getContentType().startsWith("multipart/mixed"), mime.getContentType());
        Multipart mixed = (Multipart) mime.getContent();
        assertEquals(3, mixed.getCount());
        Multipart alternative = (Multipart) mixed.getBodyPart(0).getContent();
        assertEquals(3, alternative.getCount());
        Part calendar = alternative.getBodyPart(2);
        assertTrue(calendar.isMimeType("text/calendar"));
        assertTrue(calendar.getContentType().contains("method=REQUEST"), calendar.getContentType());
        assertEquals("invite.ics", mixed.getBodyPart(1).getFileName());
        assertEquals(Part.ATTACHMENT, mixed.getBodyPart(1).getDisposition());
        assertEquals("agenda.txt", mixed.getBodyPart(2).getFileName());
    }

    private static MimeMessage build(EmailMessage message) throws Exception {
        EmailLayout.Rendered rendered = EmailLayout.render(message, CONTEXT);
        return EmailMimeBuilder.build(Session.getInstance(new Properties()), message, rendered,
                new InternetAddress("informatics-noreply@immregistries.org", "InteropHub", "UTF-8"),
                message.to(), CONTEXT.unsubscribeUrl());
    }

    /** Writes and re-reads the message, the way a receiving server sees it. */
    private static MimeMessage roundTrip(MimeMessage mime) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        mime.writeTo(bytes);
        return new MimeMessage(Session.getInstance(new Properties()), new ByteArrayInputStream(bytes.toByteArray()));
    }
}
