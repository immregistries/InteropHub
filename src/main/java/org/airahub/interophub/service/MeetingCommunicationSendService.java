package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EmailSendLogDao;
import org.airahub.interophub.dao.EsMeetingCommunicationDao;
import org.airahub.interophub.dao.EsMeetingDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.HubSettingDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.CommunicationRecipientPreview;
import org.airahub.interophub.model.CommunicationRenderedEmail;
import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeetingCommunication;
import org.airahub.interophub.model.HubSetting;
import org.airahub.interophub.model.RecipientGroup;

/**
 * Executes the actual email dispatch for a meeting communication.
 *
 * Two entry points:
 * - {@link #sendNow(Long)} — immediate send triggered by a user action.
 * - {@link #processDue()} — called by the background scheduler to send all
 * communications whose scheduledSendAt has passed.
 */
public class MeetingCommunicationSendService {

    private static final Logger LOGGER = Logger.getLogger(MeetingCommunicationSendService.class.getName());

    private final EsMeetingCommunicationDao communicationDao;
    private final EsMeetingDao meetingDao;
    private final MeetingCommunicationRecipientResolver resolver;
    private final MeetingCommunicationRenderer renderer;
    private final EmailService emailService;
    private final EmailSendLogDao emailSendLogDao;
    private final EsSubscriptionDao esSubscriptionDao;
    private final HubSettingDao hubSettingDao;

    public MeetingCommunicationSendService() {
        this.communicationDao = new EsMeetingCommunicationDao();
        this.meetingDao = new EsMeetingDao();
        this.resolver = new MeetingCommunicationRecipientResolver();
        this.renderer = new MeetingCommunicationRenderer();
        this.emailService = new EmailService();
        this.emailSendLogDao = new EmailSendLogDao();
        this.esSubscriptionDao = new EsSubscriptionDao();
        this.hubSettingDao = new HubSettingDao();
    }

    /**
     * Immediately sends a communication (must be in SCHEDULED or DRAFT status).
     * Uses an atomic CAS claim to prevent double-sends in concurrent environments.
     *
     * @throws IllegalArgumentException if the communication or meeting is not found
     * @throws IllegalStateException    if the communication cannot be claimed for
     *                                  sending
     */
    public void sendNow(Long esMeetingCommunicationId) {
        EsMeetingCommunication communication = communicationDao.findById(esMeetingCommunicationId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Communication not found: " + esMeetingCommunicationId));

        // Ensure it is in a sendable state before claiming
        EsMeetingCommunication.CommunicationStatus status = communication.getStatus();
        if (status != EsMeetingCommunication.CommunicationStatus.SCHEDULED
                && status != EsMeetingCommunication.CommunicationStatus.DRAFT) {
            throw new IllegalStateException(
                    "Cannot send communication in status: " + status);
        }

        // Transition to SCHEDULED first if it is still DRAFT, so the CAS works
        if (status == EsMeetingCommunication.CommunicationStatus.DRAFT) {
            communication.setStatus(EsMeetingCommunication.CommunicationStatus.SCHEDULED);
            communication = communicationDao.saveOrUpdate(communication);
        }

        send(communication);
    }

    /**
     * Called by the background scheduler. Finds all due communications and sends
     * each one via {@link #send(EsMeetingCommunication)}.
     */
    public void processDue() {
        List<EsMeetingCommunication> due = communicationDao.findDueToSend(LocalDateTime.now(ZoneOffset.UTC));
        for (EsMeetingCommunication communication : due) {
            try {
                send(communication);
            } catch (Exception ex) {
                LOGGER.log(Level.SEVERE,
                        "Failed to process due communication id=" + communication.getEsMeetingCommunicationId(),
                        ex);
            }
        }
    }

    // ---------------------------------------------------------------------------
    // Core send logic
    // ---------------------------------------------------------------------------

    private void send(EsMeetingCommunication communication) {
        // Atomic CAS: transition SCHEDULED -> SENDING (returns 0 if already taken)
        int claimed = communicationDao.claimForSending(communication.getEsMeetingCommunicationId());
        if (claimed == 0) {
            LOGGER.info("Communication id=" + communication.getEsMeetingCommunicationId()
                    + " was already claimed by another thread/node — skipping.");
            return;
        }

        EsMeeting meeting = meetingDao.findById(communication.getEsMeetingId())
                .orElseThrow(() -> new IllegalArgumentException(
                        "Meeting not found for communication: " + communication.getEsMeetingCommunicationId()));

        List<CommunicationRecipientPreview> recipients = resolver.resolve(communication, meeting);
        String emailReason = renderer.handlerFor(communication.getCommunicationType()).emailReason();

        String baseUrl = hubSettingDao.findActive()
                .map(HubSetting::getExternalBaseUrl)
                .filter(u -> u != null && !u.isBlank())
                .map(u -> u.endsWith("/") ? u.substring(0, u.length() - 1) : u)
                .orElse("");

        // Group members with meetings added or moved get a line about them
        // (Small Group design, Section 5.3); not in a cancellation notice.
        SmallGroupMeetingEmailLine meetingLine = new SmallGroupMeetingEmailLine();
        boolean smallGroupSeries = communication.getCommunicationType()
                != EsMeetingCommunication.CommunicationType.CANCELLED
                && meetingLine.anyFor(meeting.getEsTopicMeetingId());
        UserDao userDao = new UserDao();

        boolean localhostMode = new PublicUrlService().isLocalhostMode();
        Set<RecipientGroup> localhostSentGroups = localhostMode
                ? EnumSet.noneOf(RecipientGroup.class)
                : null;
        int localhostSkippedCount = 0;

        int successCount = 0;
        int failCount = 0;
        StringBuilder errors = new StringBuilder();

        for (CommunicationRecipientPreview recipient : recipients) {
            try {
                if (esSubscriptionDao.hasGeneralUnsubscribed(recipient.getEmailNormalized())) {
                    continue;
                }

                // In localhost mode, send only one email per recipient group so
                // a test run produces a small number of representative samples
                // rather than flooding the test inbox.
                if (localhostMode) {
                    RecipientGroup group = recipient.getPrimaryGroup();
                    if (localhostSentGroups.contains(group)) {
                        localhostSkippedCount++;
                        successCount++; // count as success so we don't mark FAILED
                        continue;
                    }
                    localhostSentGroups.add(group);
                }

                CommunicationRenderedEmail rendered = renderer.render(communication, meeting, recipient, baseUrl);

                Long logId = emailSendLogDao.preInsert(
                        emailReason,
                        recipient.getEmail(),
                        recipient.getEmailNormalized(),
                        recipient.getUserId(),
                        rendered.getSubject(),
                        communication.getEsMeetingCommunicationId());

                // Staff-written text in the layout, with a signed opt-out link and
                // one-click List-Unsubscribe (email template design, Section 2.2).
                String bodyText = rendered.getBodyText();
                if (smallGroupSeries && recipient.getUserId() != null) {
                    bodyText = SmallGroupMeetingEmailLine.withLine(bodyText, meetingLine.lineFor(
                            userDao.findById(recipient.getUserId()).orElse(null), meeting.getEsTopicMeetingId(),
                            baseUrl));
                }
                EmailMessage message = EmailMessage.plainText(emailReason, recipient.getEmail(),
                        rendered.getSubject(), bodyText)
                        .optOut(EmailMessage.OptOut.all())
                        .footerReason(footerReason(recipient.getPrimaryGroup()))
                        .build();
                EmailService.SendResult result = emailService.send(message);

                emailSendLogDao.updateAfterSend(logId, result.getBodyText(),
                        result.getSmtpMessageId(), result.getSmtpProvider());

                successCount++;
            } catch (Exception ex) {
                failCount++;
                String msg = "Failed to send to " + recipient.getEmailNormalized() + ": " + ex.getMessage();
                LOGGER.log(Level.WARNING, msg, ex);
                if (errors.length() < 2000) {
                    errors.append(msg).append("\n");
                }
            }
        }

        if (localhostMode && localhostSkippedCount > 0) {
            LOGGER.info("[LOCALHOST MODE] Communication id=" + communication.getEsMeetingCommunicationId()
                    + " — skipped " + localhostSkippedCount + " duplicate-group recipients;"
                    + " sent " + (successCount - localhostSkippedCount) + " representative sample(s).");
        }

        if (failCount == 0) {
            communicationDao.markSent(communication.getEsMeetingCommunicationId(), LocalDateTime.now(ZoneOffset.UTC));
            LOGGER.info("Communication id=" + communication.getEsMeetingCommunicationId()
                    + " sent to " + successCount + " recipients.");
        } else if (successCount == 0) {
            communicationDao.markFailed(
                    communication.getEsMeetingCommunicationId(), errors.toString());
            LOGGER.severe("Communication id=" + communication.getEsMeetingCommunicationId()
                    + " failed — 0/" + (successCount + failCount) + " emails delivered.");
        } else {
            // Partial success: mark as SENT but record the errors
            communicationDao.markSent(communication.getEsMeetingCommunicationId(), LocalDateTime.now(ZoneOffset.UTC));
            LOGGER.warning("Communication id=" + communication.getEsMeetingCommunicationId()
                    + " partially sent: " + successCount + " ok, " + failCount + " failed. Errors: "
                    + errors);
        }
    }

    /** The footer's "why you got this" line for a recipient's group. */
    static String footerReason(RecipientGroup group) {
        if (group == null) {
            return "You got this email about an InteropHub meeting because of your activity on InteropHub.";
        }
        return switch (group) {
            case TOPIC_SUBSCRIBER -> "You got this email because you follow a topic on this meeting's agenda.";
            case TOPIC_CHAMPION -> "You got this email because you champion or support a topic on this meeting's agenda.";
            case AGENDA_PRESENTER -> "You got this email because you are presenting at this meeting.";
            case GENERAL_MEETING_MEMBER -> "You got this email because you take part in this meeting series on InteropHub.";
        };
    }
}
