package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * One email, as content rather than markup (email template design, Section
 * 2.2). {@link EmailLayout} turns it into the HTML and plain-text parts and
 * {@link EmailService#send(EmailMessage)} sends it. Composers build these
 * instead of strings; nothing here holds HTML.
 *
 * <p>
 * Paragraph text is plain: a single line break stays a line break, and bare
 * http(s) URLs become links in the HTML part.
 */
public final class EmailMessage {

    /** A label and value row in the details box (date, time, topic, role). */
    public record Detail(String label, String value) {
    }

    /** A link with a label. A primary action marked confirm is drawn green instead of navy. */
    public record Action(String label, String url, boolean confirm) {
        public Action(String label, String url) {
            this(label, url, false);
        }
    }

    /** A file sent along with the email. */
    public record Attachment(String filename, String contentType, byte[] content) {
    }

    /**
     * A calendar invite or cancellation: sent as a third alternative part
     * (text/calendar with this method) and again as an .ics attachment.
     */
    public record CalendarInvite(String method, String ics) {
    }

    /**
     * What "Unsubscribe from this" turns off: {@code all} (every InteropHub
     * email a person can turn off) or {@code topic:<es_topic_id>}. The label
     * is the footer link text, such as "Stop following Indiana School Interop".
     */
    public record OptOut(String scope, String label) {
        public static final String ALL = "all";

        public static OptOut all() {
            return new OptOut(ALL, "Unsubscribe from InteropHub email");
        }

        public static OptOut topic(long esTopicId, String topicName) {
            return new OptOut("topic:" + esTopicId,
                    "Stop following " + (topicName == null || topicName.isBlank() ? "this topic" : topicName));
        }
    }

    /** The footer line for emails that don't say why they were sent. */
    public static final String GENERIC_FOOTER_REASON = "You got this email from InteropHub, AIRA's site for "
            + "immunization interoperability work.";

    private static final Pattern BLANK_LINES = Pattern.compile("\\r?\\n[ \\t]*\\r?\\n+");

    private final String reason;
    private final EmailCategory category;
    private final String to;
    private final String subject;
    private final String preheader;
    private final String contextLine;
    private final String heading;
    private final List<String> paragraphs;
    private final List<String> closingParagraphs;
    private final List<Detail> details;
    private final Action primaryAction;
    private final List<Action> secondaryActions;
    private final String signature;
    private final String footerReason;
    private final boolean showManageLink;
    private final OptOut optOut;
    private final String fromName;
    private final String fromAddress;
    private final String replyTo;
    private final boolean autoSubmitted;
    private final List<Attachment> attachments;
    private final CalendarInvite calendarInvite;

    private EmailMessage(Builder b) {
        this.reason = b.reason;
        this.category = b.category != null ? b.category : EmailCategory.forReason(b.reason);
        this.to = b.to;
        this.subject = b.subject;
        this.preheader = b.preheader;
        this.contextLine = b.contextLine;
        this.heading = b.heading;
        this.paragraphs = List.copyOf(b.paragraphs);
        this.closingParagraphs = List.copyOf(b.closingParagraphs);
        this.details = List.copyOf(b.details);
        this.primaryAction = b.primaryAction;
        this.secondaryActions = List.copyOf(b.secondaryActions);
        this.signature = b.signature;
        this.footerReason = b.footerReason != null ? b.footerReason : GENERIC_FOOTER_REASON;
        this.showManageLink = b.showManageLink != null ? b.showManageLink : this.category.canTurnOff();
        this.optOut = b.optOut;
        this.fromName = b.fromName;
        this.fromAddress = b.fromAddress;
        this.replyTo = b.replyTo;
        this.autoSubmitted = b.autoSubmitted;
        this.attachments = List.copyOf(b.attachments);
        this.calendarInvite = b.calendarInvite;
    }

    public static Builder builder(String reason, String to, String subject) {
        return new Builder(reason, to, subject);
    }

    /**
     * Wraps a plain-text body written for the old
     * {@code send(to, subject, text)} in the layout: blank lines split
     * paragraphs, everything else is kept as written, and the generic footer
     * with a Manage email link is added. Also how staff-written messages
     * (meeting communications) enter the layout.
     */
    public static Builder plainText(String reason, String to, String subject, String bodyText) {
        Builder builder = new Builder(reason, to, subject).showManageLink(true);
        for (String paragraph : splitParagraphs(bodyText)) {
            builder.paragraph(paragraph);
        }
        return builder;
    }

    /** Splits plain text on blank lines, trimming each piece's ends and dropping empty ones. */
    static List<String> splitParagraphs(String text) {
        List<String> result = new ArrayList<>();
        if (text == null) {
            return result;
        }
        for (String piece : BLANK_LINES.split(text.replace("\r\n", "\n").strip())) {
            String cleaned = piece.strip();
            if (!cleaned.isEmpty()) {
                result.add(cleaned);
            }
        }
        return result;
    }

    public String reason() {
        return reason;
    }

    public EmailCategory category() {
        return category;
    }

    public String to() {
        return to;
    }

    public String subject() {
        return subject;
    }

    public String preheader() {
        return preheader;
    }

    public String contextLine() {
        return contextLine;
    }

    public String heading() {
        return heading;
    }

    public List<String> paragraphs() {
        return paragraphs;
    }

    /** Fine print after the actions, such as "If you didn't ask for this, ignore it". */
    public List<String> closingParagraphs() {
        return closingParagraphs;
    }

    public List<Detail> details() {
        return details;
    }

    public Action primaryAction() {
        return primaryAction;
    }

    public List<Action> secondaryActions() {
        return secondaryActions;
    }

    public String signature() {
        return signature;
    }

    public String footerReason() {
        return footerReason;
    }

    public boolean showManageLink() {
        return showManageLink;
    }

    public OptOut optOut() {
        return optOut;
    }

    public String fromName() {
        return fromName;
    }

    public String fromAddress() {
        return fromAddress;
    }

    public String replyTo() {
        return replyTo;
    }

    public boolean autoSubmitted() {
        return autoSubmitted;
    }

    public List<Attachment> attachments() {
        return attachments;
    }

    public CalendarInvite calendarInvite() {
        return calendarInvite;
    }

    /** A copy of this message sent to someone else (the preview page's "send to me"). */
    public EmailMessage withRecipient(String newTo, String newSubject) {
        Builder b = toBuilder();
        b.to = newTo;
        b.subject = newSubject;
        return b.build();
    }

    private Builder toBuilder() {
        Builder b = new Builder(reason, to, subject);
        b.category = category;
        b.preheader = preheader;
        b.contextLine = contextLine;
        b.heading = heading;
        b.paragraphs.addAll(paragraphs);
        b.closingParagraphs.addAll(closingParagraphs);
        b.details.addAll(details);
        b.primaryAction = primaryAction;
        b.secondaryActions.addAll(secondaryActions);
        b.signature = signature;
        b.footerReason = footerReason;
        b.showManageLink = showManageLink;
        b.optOut = optOut;
        b.fromName = fromName;
        b.fromAddress = fromAddress;
        b.replyTo = replyTo;
        b.autoSubmitted = autoSubmitted;
        b.attachments.addAll(attachments);
        b.calendarInvite = calendarInvite;
        return b;
    }

    public static final class Builder {
        private final String reason;
        private String to;
        private String subject;
        private EmailCategory category;
        private String preheader;
        private String contextLine;
        private String heading;
        private final List<String> paragraphs = new ArrayList<>();
        private final List<String> closingParagraphs = new ArrayList<>();
        private final List<Detail> details = new ArrayList<>();
        private Action primaryAction;
        private final List<Action> secondaryActions = new ArrayList<>();
        private String signature;
        private String footerReason;
        private Boolean showManageLink;
        private OptOut optOut;
        private String fromName;
        private String fromAddress;
        private String replyTo;
        private boolean autoSubmitted = true;
        private final List<Attachment> attachments = new ArrayList<>();
        private CalendarInvite calendarInvite;

        private Builder(String reason, String to, String subject) {
            this.reason = reason;
            this.to = to;
            this.subject = subject;
        }

        public Builder category(EmailCategory value) {
            this.category = value;
            return this;
        }

        /** The short summary inbox lists show after the subject. */
        public Builder preheader(String value) {
            this.preheader = value;
            return this;
        }

        /** The small line above the heading, such as "Indiana School Interop · Small Group 1". */
        public Builder contextLine(String value) {
            this.contextLine = value;
            return this;
        }

        public Builder heading(String value) {
            this.heading = value;
            return this;
        }

        public Builder paragraph(String value) {
            if (value != null && !value.isBlank()) {
                this.paragraphs.add(value.strip());
            }
            return this;
        }

        /** A paragraph after the button and links, before the signature. */
        public Builder closingParagraph(String value) {
            if (value != null && !value.isBlank()) {
                this.closingParagraphs.add(value.strip());
            }
            return this;
        }

        public Builder detail(String label, String value) {
            if (value != null && !value.isBlank()) {
                this.details.add(new Detail(label, value));
            }
            return this;
        }

        public Builder primaryAction(String label, String url) {
            this.primaryAction = new Action(label, url, false);
            return this;
        }

        /** A green primary button, only for "confirm" actions. */
        public Builder confirmAction(String label, String url) {
            this.primaryAction = new Action(label, url, true);
            return this;
        }

        /** Up to three plain links under the button. */
        public Builder secondaryAction(String label, String url) {
            if (secondaryActions.size() >= 3) {
                throw new IllegalStateException("An email has at most 3 secondary actions.");
            }
            this.secondaryActions.add(new Action(label, url, false));
            return this;
        }

        /** Who this is from, such as "Sabrina, AIRA" or "InteropHub". */
        public Builder signature(String value) {
            this.signature = value;
            return this;
        }

        /** The one footer line that says why the person got this email. */
        public Builder footerReason(String value) {
            this.footerReason = value;
            return this;
        }

        /** Whether the footer has a Manage email link; by default, when the category can be turned off. */
        public Builder showManageLink(boolean value) {
            this.showManageLink = value;
            return this;
        }

        /** Adds "Unsubscribe from this" to the footer and the List-Unsubscribe headers. */
        public Builder optOut(OptOut value) {
            this.optOut = value;
            return this;
        }

        /** "Sabrina via InteropHub"; the default is the From name in hub settings. */
        public Builder fromName(String value) {
            this.fromName = value;
            return this;
        }

        /** Must be one of the allowed senders in hub settings, or the default From address is used. */
        public Builder fromAddress(String value) {
            this.fromAddress = value;
            return this;
        }

        public Builder replyTo(String value) {
            this.replyTo = value;
            return this;
        }

        /** Adds Auto-Submitted: auto-generated; true by default, false for a message a person wrote. */
        public Builder autoSubmitted(boolean value) {
            this.autoSubmitted = value;
            return this;
        }

        public Builder attachment(String filename, String contentType, byte[] content) {
            this.attachments.add(new Attachment(filename, contentType, content));
            return this;
        }

        /** method is REQUEST or CANCEL; ics is the whole VCALENDAR text. */
        public Builder calendarInvite(String method, String ics) {
            this.calendarInvite = new CalendarInvite(method, ics);
            return this;
        }

        public EmailMessage build() {
            if (subject == null || subject.isBlank()) {
                throw new IllegalArgumentException("Email subject is required.");
            }
            if (paragraphs.isEmpty() && heading == null && primaryAction == null) {
                throw new IllegalArgumentException("Email body is required.");
            }
            return new EmailMessage(this);
        }
    }
}
