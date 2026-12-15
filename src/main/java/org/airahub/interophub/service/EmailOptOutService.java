package org.airahub.interophub.service;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EmailSendLogDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EmailSendLog;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.EsTopic;

/**
 * What the signed preference links do (email template design, Section 4.3):
 * turn off one scope ({@code all} or {@code topic:<id>}) for an address, and
 * email someone a fresh signed link to their preferences page.
 */
public class EmailOptOutService {

    private static final Logger LOGGER = Logger.getLogger(EmailOptOutService.class.getName());

    /** At most one preferences-link email per address in this time. */
    static final Duration LINK_RESEND_GAP = Duration.ofMinutes(10);

    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final EmailSendLogDao emailSendLogDao = new EmailSendLogDao();
    private final UserDao userDao = new UserDao();
    private final EsTopicDao topicDao = new EsTopicDao();

    /** A scope parsed from a link: {@code all}, or a topic and its name. */
    public record Scope(String value, Long esTopicId, String description) {
        public boolean isAll() {
            return esTopicId == null;
        }
    }

    /** The scope a link names, or empty when it isn't one this page knows. */
    public Optional<Scope> parseScope(String raw) {
        if (raw == null) {
            return Optional.empty();
        }
        String scope = raw.trim();
        if (EmailMessage.OptOut.ALL.equals(scope)) {
            return Optional.of(new Scope(scope, null, "all InteropHub email you can turn off"));
        }
        if (scope.startsWith("topic:")) {
            try {
                long topicId = Long.parseLong(scope.substring("topic:".length()));
                String name = topicDao.findById(topicId).map(EsTopic::getTopicName).orElse(null);
                if (name == null) {
                    return Optional.empty();
                }
                return Optional.of(new Scope(scope, topicId, "following " + name));
            } catch (NumberFormatException ex) {
                return Optional.empty();
            }
        }
        return Optional.empty();
    }

    /** Turns off a scope for an address. True when something changed. */
    public boolean apply(String emailNormalized, Scope scope) {
        if (scope.isAll()) {
            return unsubscribeAll(emailNormalized);
        }
        Optional<EsSubscription> subscription = subscriptionDao.findByEmailNormalizedAndTopic(emailNormalized,
                scope.esTopicId());
        if (subscription.isEmpty()
                || subscription.get().getStatus() == EsSubscription.SubscriptionStatus.UNSUBSCRIBED) {
            return false;
        }
        return subscriptionDao.unsubscribeFromTopic(subscription.get().getEsSubscriptionId()) > 0;
    }

    /** Whether a scope is already off for an address. */
    public boolean isAlreadyOff(String emailNormalized, Scope scope) {
        if (scope.isAll()) {
            return subscriptionDao.hasGeneralUnsubscribed(emailNormalized);
        }
        return subscriptionDao.findByEmailNormalizedAndTopic(emailNormalized, scope.esTopicId())
                .map(s -> s.getStatus() == EsSubscription.SubscriptionStatus.UNSUBSCRIBED)
                .orElse(true);
    }

    /**
     * Unsubscribes every subscription and marks the general subscription
     * unsubscribed, creating it when the address has none: every send path
     * checks {@code hasGeneralUnsubscribed}, so without that row "unsubscribe
     * from everything" wouldn't stop emails to someone who only follows topics.
     */
    public boolean unsubscribeAll(String emailNormalized) {
        int changed = subscriptionDao.unsubscribeAllByEmailNormalized(emailNormalized);
        Optional<EsSubscription> general = subscriptionDao.findGeneralByEmailNormalized(emailNormalized);
        if (general.isEmpty()) {
            EsSubscription row = new EsSubscription();
            row.setEmail(emailNormalized);
            row.setEmailNormalized(emailNormalized);
            row.setSubscriptionType(EsSubscription.SubscriptionType.GENERAL_ES);
            row.setStatus(EsSubscription.SubscriptionStatus.UNSUBSCRIBED);
            row.setUnsubscribedAt(LocalDateTime.now());
            subscriptionDao.saveOrUpdate(row);
            changed++;
        }
        return changed > 0;
    }

    /**
     * Emails a signed preferences link to an address InteropHub already
     * knows (a user or a subscription), at most once per
     * {@link #LINK_RESEND_GAP}. Says nothing about whether the address is
     * known, so the form can't be used to find out.
     */
    public void sendPreferencesLink(String emailNormalized) {
        if (emailNormalized == null || !emailNormalized.contains("@")) {
            return;
        }
        boolean known = userDao.findByEmailNormalized(emailNormalized).isPresent()
                || !subscriptionDao.findByEmailNormalized(emailNormalized).isEmpty();
        if (!known) {
            return;
        }
        Optional<EmailSendLog> last = emailSendLogDao.findMostRecentByEmailAndReason(emailNormalized,
                EmailReason.PREFERENCES_LINK);
        if (last.isPresent() && last.get().getSentAt() != null
                && last.get().getSentAt().isAfter(LocalDateTime.now().minus(LINK_RESEND_GAP))) {
            return;
        }
        try {
            EmailMessage message = preferencesLinkMessage(emailNormalized,
                    new EmailPreferenceLinks().manageUrl(emailNormalized));
            EmailService.SendResult result = new EmailService().send(message);
            EmailSendLog entry = new EmailSendLog();
            entry.setEmailReason(EmailReason.PREFERENCES_LINK);
            entry.setRecipientEmail(emailNormalized);
            entry.setRecipientEmailNormalized(emailNormalized);
            userDao.findByEmailNormalized(emailNormalized).ifPresent(u -> entry.setUserId(u.getUserId()));
            entry.setSubject(message.subject());
            entry.setBodyText(result.getBodyText());
            entry.setSmtpMessageId(result.getSmtpMessageId());
            entry.setSmtpProvider(result.getSmtpProvider());
            emailSendLogDao.log(entry);
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Could not send a preferences link to " + emailNormalized, ex);
        }
    }

    public static EmailMessage preferencesLinkMessage(String to, String manageUrl) {
        return EmailMessage.builder(EmailReason.PREFERENCES_LINK, to, "Manage your InteropHub email")
                .category(EmailCategory.ACCOUNT)
                .preheader("Your link to choose which InteropHub emails you get.")
                .heading("Manage your InteropHub email")
                .paragraph("Someone asked for a link to the email preferences for this address. Use the button "
                        + "below to choose which InteropHub emails you get.")
                .primaryAction("Manage email", manageUrl)
                .closingParagraph("If you didn't ask for this, you can ignore this email. Nothing has changed.")
                .signature("InteropHub")
                .footerReason("You got this email because someone asked for a link to manage this address's "
                        + "InteropHub email.")
                .build();
    }
}
