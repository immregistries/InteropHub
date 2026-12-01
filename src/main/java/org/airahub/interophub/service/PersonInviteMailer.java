package org.airahub.interophub.service;

import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EmailSendLogDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.model.EmailSendLog;
import org.airahub.interophub.model.User;

/**
 * Sends a person picker context's "you've been added" email
 * (docs/tasks/universal-person-picker.md, Section 6): skips addresses that
 * unsubscribed from all InteropHub email, sends, and records the send in
 * {@code email_send_log} under the context's reason code. Never throws; a
 * failed send is logged and reported as false.
 */
public class PersonInviteMailer {

    private static final Logger LOGGER = Logger.getLogger(PersonInviteMailer.class.getName());

    private final EmailService emailService = new EmailService();
    private final EmailSendLogDao emailSendLogDao = new EmailSendLogDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();

    public boolean send(String reason, User recipient, String subject, String body) {
        if (recipient == null || recipient.getEmail() == null) {
            return false;
        }
        try {
            if (subscriptionDao.hasGeneralUnsubscribed(recipient.getEmailNormalized())) {
                return false;
            }
            EmailService.SendResult result = emailService.send(recipient.getEmail(), subject, body);
            EmailSendLog entry = new EmailSendLog();
            entry.setEmailReason(reason);
            entry.setRecipientEmail(recipient.getEmail());
            entry.setRecipientEmailNormalized(recipient.getEmailNormalized());
            entry.setUserId(recipient.getUserId());
            entry.setSubject(subject);
            entry.setBodyText(body);
            entry.setSmtpMessageId(result.getSmtpMessageId());
            entry.setSmtpProvider(result.getSmtpProvider());
            emailSendLogDao.log(entry);
            return true;
        } catch (Exception ex) {
            LOGGER.log(Level.WARNING, "Failed to send " + reason + " email to " + recipient.getEmail(), ex);
            return false;
        }
    }
}
