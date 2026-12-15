package org.airahub.interophub.service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EmailSendLogDao;
import org.airahub.interophub.dao.EsInitiativeDao;
import org.airahub.interophub.dao.EsSmallGroupCampaignDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSmallGroupInvitationDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EmailSendLog;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeManager;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupCampaign;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Candidate;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Choice;
import org.airahub.interophub.service.SmallGroupCampaignAudience.Source;

/**
 * Small Group invitation campaigns (Small Group design, Section 8.1; piece 5a).
 * Staff choose an audience and a note, preview, and send. Sending creates the
 * campaign and an invitation row per person, waiting for its email; the sender
 * ({@link #processDue()}, run by the campaign scheduler and kicked right after a
 * send) emails each person their own invitation link, marks them invited, and moves
 * a roster Prospect to Invited. People added to a campaign later wait the same way
 * and get the same email.
 */
public class SmallGroupCampaignService {

    private static final Logger LOGGER = Logger.getLogger(SmallGroupCampaignService.class.getName());
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", Locale.US);
    static final String PAGE_PATH = "/es/work-group/";
    static final int NOTE_LIMIT = 4000;

    /** What a send would do: the people, those left out, and the email the first person would get. */
    public record Preview(SmallGroupCampaignAudience.Result result, EmailMessage sample) {
    }

    /** A campaign with its creator and how far it has got. */
    public record Summary(EsSmallGroupCampaign campaign, String createdBy, int invited, int waiting, int answered,
            int bounced) {
    }

    private final EsSmallGroupCampaignDao campaignDao = new EsSmallGroupCampaignDao();
    private final EsSmallGroupInvitationDao invitationDao = new EsSmallGroupInvitationDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final UserDao userDao = new UserDao();
    private final InitiativeService initiatives = new InitiativeService();

    // ------------------------------------------------------------------
    // Staff: preview, send, add people
    // ------------------------------------------------------------------

    public Preview preview(User staff, EsInitiative initiative, EsSmallGroup group, Choice choice, String note) {
        requireAccepting(group);
        SmallGroupCampaignAudience.Result result = resolve(initiative, group, choice);
        Candidate first = result.recipients().isEmpty() ? null : result.recipients().get(0);
        String to = first == null ? staff.getEmail() : first.email();
        String firstName = first == null ? staff.getFirstName() : firstName(first);
        EmailMessage sample = message(initiative, group, to, firstName,
                userFor(first == null ? null : first.userId(), to), "sample", cleanNote(note), staff);
        return new Preview(result, sample);
    }

    /** Creates the campaign and queues its emails; returns how many people it invites. */
    public int send(User staff, EsInitiative initiative, EsSmallGroup group, Choice choice, String note) {
        requireAccepting(group);
        if (choice.isEmpty()) {
            throw new IllegalArgumentException("Choose who to invite.");
        }
        SmallGroupCampaignAudience.Result result = resolve(initiative, group, choice);
        if (result.recipients().isEmpty()) {
            throw new IllegalArgumentException("No one is left to invite"
                    + (result.skippedSentence() == null ? "." : ": " + result.skippedSentence() + "."));
        }
        EsSmallGroupCampaign campaign = new EsSmallGroupCampaign();
        campaign.setEsSmallGroupId(group.getEsSmallGroupId());
        campaign.setAudienceJson(choice.withoutBadEmails().toJson());
        campaign.setOrganizerNote(cleanNote(note));
        campaign.setSendAt(LocalDateTime.now());
        campaign.setCreatedByUserId(staff.getUserId());
        campaign = campaignDao.save(campaign);
        queue(campaign, group, result.recipients());
        record(initiative, group, staff, "Invited " + ReviewTimes.count(result.recipients().size(), "person",
                "people") + " to the " + group.getSmallGroupName() + " small group"
                + (result.skippedSentence() == null ? "." : " (left out: " + result.skippedSentence() + ")."));
        SmallGroupCampaignScheduler.kick();
        return result.recipients().size();
    }

    /**
     * Adds people to a campaign: its audience again (picking up anyone new) plus
     * these emails. They get the campaign's email. Returns how many were added.
     */
    public int addPeople(User staff, EsInitiative initiative, EsSmallGroup group, Long campaignId,
            List<String> emails) {
        requireAccepting(group);
        EsSmallGroupCampaign campaign = campaign(group, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("That invitation was not found."));
        Choice choice = Choice.fromJson(campaign.getAudienceJson()).withEmails(emails);
        SmallGroupCampaignAudience.Result result = resolve(initiative, group, choice);
        if (result.recipients().isEmpty()) {
            throw new IllegalArgumentException("No one new to invite"
                    + (result.skippedSentence() == null ? "." : ": " + result.skippedSentence() + "."));
        }
        campaign.setAudienceJson(choice.withoutBadEmails().toJson());
        campaignDao.save(campaign);
        queue(campaign, group, result.recipients());
        record(initiative, group, staff, "Added " + ReviewTimes.count(result.recipients().size(), "person", "people")
                + " to the invitation sent " + ReviewTimes.date(campaign.getCreatedAt()) + " for the "
                + group.getSmallGroupName() + " small group.");
        SmallGroupCampaignScheduler.kick();
        return result.recipients().size();
    }

    /** What adding these people to a campaign would do. */
    public Preview previewAdd(User staff, EsInitiative initiative, EsSmallGroup group, Long campaignId,
            List<String> emails) {
        EsSmallGroupCampaign campaign = campaign(group, campaignId)
                .orElseThrow(() -> new IllegalArgumentException("That invitation was not found."));
        return preview(staff, initiative, group, Choice.fromJson(campaign.getAudienceJson()).withEmails(emails),
                campaign.getOrganizerNote());
    }

    public Optional<EsSmallGroupCampaign> campaign(EsSmallGroup group, Long campaignId) {
        if (group == null || campaignId == null) {
            return Optional.empty();
        }
        return campaignDao.findById(campaignId)
                .filter(campaign -> group.getEsSmallGroupId().equals(campaign.getEsSmallGroupId()));
    }

    public List<Summary> summaries(EsSmallGroup group) {
        List<EsSmallGroupCampaign> campaigns = campaignDao.findBySmallGroupId(group.getEsSmallGroupId());
        if (campaigns.isEmpty()) {
            return List.of();
        }
        Map<Long, int[]> counts = new HashMap<>();
        for (EsSmallGroupInvitation invitation : invitationDao.findBySmallGroupId(group.getEsSmallGroupId())) {
            if (invitation.getEsSmallGroupCampaignId() == null) {
                continue;
            }
            int[] row = counts.computeIfAbsent(invitation.getEsSmallGroupCampaignId(), id -> new int[4]);
            if (invitation.getInvitedAt() != null) {
                row[0]++;
            } else if (invitation.getBouncedAt() == null && invitation.getAnswer() == null) {
                row[1]++;
            }
            if (invitation.getAnswer() != null) {
                row[2]++;
            }
            if (invitation.getBouncedAt() != null) {
                row[3]++;
            }
        }
        Set<Long> creatorIds = new HashSet<>();
        for (EsSmallGroupCampaign campaign : campaigns) {
            creatorIds.add(campaign.getCreatedByUserId());
        }
        Map<Long, String> names = new HashMap<>();
        for (User user : userDao.findByIds(creatorIds)) {
            names.put(user.getUserId(), senderName(user));
        }
        List<Summary> summaries = new ArrayList<>();
        for (EsSmallGroupCampaign campaign : campaigns) {
            int[] row = counts.getOrDefault(campaign.getEsSmallGroupCampaignId(), new int[4]);
            summaries.add(new Summary(campaign, names.get(campaign.getCreatedByUserId()), row[0], row[1], row[2],
                    row[3]));
        }
        return summaries;
    }

    // ------------------------------------------------------------------
    // The sender
    // ------------------------------------------------------------------

    /** Sends every due campaign's waiting emails. Run on one thread only (the campaign scheduler). */
    public void processDue() {
        LocalDateTime now = LocalDateTime.now();
        EsSmallGroupDao groupDao = new EsSmallGroupDao();
        for (EsSmallGroupCampaign campaign : campaignDao.findDue(now)) {
            EsSmallGroup group = groupDao.findById(campaign.getEsSmallGroupId()).orElse(null);
            if (group == null
                    || !SmallGroupParticipationRules.accepting(group.isParticipationOpen(), group.getStatus())) {
                // Waits until the page is open again; nothing is sent for a closed page.
                continue;
            }
            EsInitiative initiative = new EsInitiativeDao().findById(group.getEsInitiativeId()).orElse(null);
            User sender = userDao.findById(campaign.getCreatedByUserId()).orElse(null);
            if (initiative == null || sender == null) {
                continue;
            }
            for (EsSmallGroupInvitation invitation : invitationDao.findUnsentByCampaignId(
                    campaign.getEsSmallGroupCampaignId())) {
                sendOne(campaign, initiative, group, sender, invitation);
            }
            if (campaign.getSentAt() == null) {
                campaign.setSentAt(LocalDateTime.now());
                campaignDao.save(campaign);
            }
        }
    }

    private void sendOne(EsSmallGroupCampaign campaign, EsInitiative initiative, EsSmallGroup group, User sender,
            EsSmallGroupInvitation invitation) {
        try {
            if (subscriptionDao.hasGeneralUnsubscribed(invitation.getEmailNormalized())) {
                // Opted out since the campaign was made: left waiting, never sent.
                return;
            }
            if (invitation.getToken() == null) {
                invitation.setToken(SmallGroupParticipationService.newToken());
                invitation = invitationDao.save(invitation);
            }
            User recipient = userFor(invitation.getUserId(), invitation.getEmailNormalized());
            String firstName = recipient != null ? recipient.getFirstName() : rosterFirstName(initiative, invitation);
            EmailMessage message = message(initiative, group, invitation.getEmail(), firstName, recipient,
                    invitation.getToken(), campaign.getOrganizerNote(), sender);
            EmailService.SendResult result = new EmailService().send(message);
            invitation.setInvitedAt(LocalDateTime.now());
            invitationDao.save(invitation);
            log(message, recipient, invitation, result);
            markInvited(initiative, group, sender, invitation);
        } catch (EmailService.EmailSendException ex) {
            String code = ex.getSmtpReplyCode();
            if (code != null && code.startsWith("5")) {
                // The server refused the address: it won't work on a retry.
                invitation.setBouncedAt(LocalDateTime.now());
                invitationDao.save(invitation);
            }
            LOGGER.log(Level.WARNING, "Could not send the Small Group invitation to " + invitation.getEmail(), ex);
        } catch (RuntimeException ex) {
            LOGGER.log(Level.WARNING, "Could not send the Small Group invitation to " + invitation.getEmail(), ex);
        }
    }

    /** Section 8.3: being sent an invitation moves a Prospect to Invited, with a timeline entry. */
    private void markInvited(EsInitiative initiative, EsSmallGroup group, User sender,
            EsSmallGroupInvitation invitation) {
        if (invitation.getEsInitiativeMemberId() == null) {
            return;
        }
        for (EsInitiativeMember member : initiatives.members(initiative.getEsInitiativeId())) {
            if (member.getEsInitiativeMemberId().equals(invitation.getEsInitiativeMemberId())
                    && member.getMemberStatus() == EsInitiativeMember.MemberStatus.PROSPECT) {
                initiatives.changeMemberStatus(sender, initiative, member.getEsInitiativeMemberId(),
                        EsInitiativeMember.MemberStatus.INVITED,
                        "Sent an invitation to the " + group.getSmallGroupName() + " small group.");
            }
        }
    }

    private void log(EmailMessage message, User recipient, EsSmallGroupInvitation invitation,
            EmailService.SendResult result) {
        EmailSendLog entry = new EmailSendLog();
        entry.setEmailReason(EmailReason.SMALL_GROUP_INVITATION);
        entry.setRecipientEmail(invitation.getEmail());
        entry.setRecipientEmailNormalized(invitation.getEmailNormalized());
        entry.setUserId(recipient == null ? null : recipient.getUserId());
        entry.setSubject(message.subject());
        entry.setBodyText(result.getBodyText());
        entry.setSmtpMessageId(result.getSmtpMessageId());
        entry.setSmtpProvider(result.getSmtpProvider());
        new EmailSendLogDao().log(entry);
    }

    // ------------------------------------------------------------------
    // The email
    // ------------------------------------------------------------------

    EmailMessage message(EsInitiative initiative, EsSmallGroup group, String to, String firstName, User recipient,
            String token, String note, User sender) {
        ZoneId zone = ReviewTimes.zone(recipient);
        boolean groupOpen = !SmallGroupParticipationRules.groupClosed(group.getGroupRegistrationClosesAt(),
                LocalDateTime.now());
        String pageUrl = new PublicUrlService().resolveExternalUrl(PAGE_PATH + group.getEsSmallGroupId()
                + "?t=" + token);
        return EmailTemplates.smallGroupInvitationMessage(new EmailTemplates.SmallGroupInvite(to, firstName,
                group.getSmallGroupName(), initiative.getInitiativeName(), group.getDescription(),
                day(group.getCycleStartDate()),
                group.getGroupRegistrationClosesAt() == null ? null
                        : ReviewTimes.full(group.getGroupRegistrationClosesAt(), zone),
                pageUrl, groupOpen, note, senderName(sender), sender == null ? null : sender.getEmail()));
    }

    static String day(LocalDate date) {
        return date == null ? null : date.format(DAY);
    }

    static String senderName(User user) {
        if (user == null) {
            return null;
        }
        String name = PersonNames.join(user.getFirstName(), user.getLastName());
        if (name == null && user.getDisplayName() != null && !user.getDisplayName().isBlank()) {
            name = user.getDisplayName().trim();
        }
        return name;
    }

    // ------------------------------------------------------------------
    // The audience
    // ------------------------------------------------------------------

    SmallGroupCampaignAudience.Result resolve(EsInitiative initiative, EsSmallGroup group, Choice choice) {
        List<EsInitiativeMember> members = initiatives.members(initiative.getEsInitiativeId());
        List<Candidate> candidates = new ArrayList<>();
        // Topic followers: the active ones, and the unfollowed ones to count.
        if (!choice.topicIds().isEmpty()) {
            Map<String, EsSubscription> byPerson = new LinkedHashMap<>();
            for (EsSubscription follow : subscriptionDao.findTopicFollowsByTopicIds(choice.topicIds())) {
                String key = follow.getEmailNormalized() != null ? follow.getEmailNormalized()
                        : "user:" + follow.getUserId();
                EsSubscription existing = byPerson.get(key);
                if (existing == null || (!active(existing) && active(follow))) {
                    byPerson.put(key, follow);
                }
            }
            for (EsSubscription follow : byPerson.values()) {
                candidates.add(new Candidate(Source.TOPIC, follow.getEmail(), follow.getUserId(), null,
                        follow.getContactFirstName(), follow.getContactLastName(), !active(follow)));
            }
        }
        for (EsInitiativeMember member : members) {
            if (choice.statuses().contains(member.getMemberStatus())) {
                candidates.add(new Candidate(Source.ROSTER, member.getEmail(), member.getUserId(),
                        member.getEsInitiativeMemberId(), member.getContactFirstName(), member.getContactLastName(),
                        false));
            }
        }
        for (String email : choice.emails()) {
            candidates.add(new Candidate(Source.INDIVIDUAL, email, null, null, null, null, false));
        }
        candidates = withPeople(candidates, members);
        return SmallGroupCampaignAudience.resolve(candidates, facts(initiative, group, candidates, members));
    }

    private static boolean active(EsSubscription follow) {
        return follow.getStatus() != EsSubscription.SubscriptionStatus.UNSUBSCRIBED;
    }

    /** Fills in each candidate's account, roster row and names, matched by email. */
    private List<Candidate> withPeople(List<Candidate> candidates, List<EsInitiativeMember> members) {
        Set<String> emails = new LinkedHashSet<>();
        for (Candidate candidate : candidates) {
            if (candidate.emailNormalized() != null) {
                emails.add(candidate.emailNormalized());
            }
        }
        Map<String, User> users = new HashMap<>();
        for (User user : userDao.findByEmailsNormalized(emails)) {
            if (user.getStatus() != User.UserStatus.DELETED) {
                users.put(user.getEmailNormalized(), user);
            }
        }
        Map<String, EsInitiativeMember> roster = new HashMap<>();
        for (EsInitiativeMember member : members) {
            if (member.getEmailNormalized() != null) {
                roster.putIfAbsent(member.getEmailNormalized(), member);
            }
        }
        List<Candidate> filled = new ArrayList<>();
        for (Candidate candidate : candidates) {
            String email = candidate.emailNormalized();
            User user = email == null ? null : users.get(email);
            EsInitiativeMember member = email == null ? null : roster.get(email);
            Long userId = candidate.userId() != null ? candidate.userId() : user == null ? null : user.getUserId();
            Long memberId = candidate.memberId() != null ? candidate.memberId()
                    : member == null ? null : member.getEsInitiativeMemberId();
            String first = firstNonBlank(user == null ? null : user.getFirstName(), candidate.firstName(),
                    member == null ? null : member.getContactFirstName());
            String last = firstNonBlank(user == null ? null : user.getLastName(), candidate.lastName(),
                    member == null ? null : member.getContactLastName());
            filled.add(new Candidate(candidate.source(), candidate.email() == null ? null : candidate.email().trim(),
                    userId, memberId, first, last, candidate.unfollowed()));
        }
        return filled;
    }

    private SmallGroupCampaignAudience.Facts facts(EsInitiative initiative, EsSmallGroup group,
            List<Candidate> candidates, List<EsInitiativeMember> members) {
        Set<Long> managerIds = new HashSet<>();
        for (EsInitiativeManager manager : initiatives.managers(initiative.getEsInitiativeId())) {
            if (manager.getUserId() != null) {
                managerIds.add(manager.getUserId());
            }
        }
        Set<String> managerEmails = new HashSet<>();
        for (User user : userDao.findByIds(managerIds)) {
            managerEmails.add(user.getEmailNormalized());
        }
        Map<Long, EsInitiativeMember> membersById = new HashMap<>();
        for (EsInitiativeMember member : members) {
            membersById.put(member.getEsInitiativeMemberId(), member);
        }
        Set<String> participantEmails = new HashSet<>();
        Set<Long> participantUsers = new HashSet<>();
        for (EsSmallGroupParticipant participant : participantDao.findBySmallGroupId(group.getEsSmallGroupId())) {
            EsInitiativeMember member = membersById.get(participant.getEsInitiativeMemberId());
            if (member != null && participant.getParticipantStatus() == EsSmallGroupParticipant.Status.ACTIVE) {
                if (member.getEmailNormalized() != null) {
                    participantEmails.add(member.getEmailNormalized());
                }
                if (member.getUserId() != null) {
                    participantUsers.add(member.getUserId());
                }
            }
        }
        Set<String> answeredEmails = new HashSet<>();
        Set<Long> answeredUsers = new HashSet<>();
        Set<String> invitedEmails = new HashSet<>();
        Set<Long> invitedUsers = new HashSet<>();
        for (EsSmallGroupInvitation invitation : invitationDao.findBySmallGroupId(group.getEsSmallGroupId())) {
            if (invitation.getAnswer() != null) {
                answeredEmails.add(invitation.getEmailNormalized());
                if (invitation.getUserId() != null) {
                    answeredUsers.add(invitation.getUserId());
                }
            }
            if (invitation.getInvitedAt() != null || (invitation.getEsSmallGroupCampaignId() != null
                    && invitation.getBouncedAt() == null)) {
                // Sent, or waiting in a campaign already: not queued twice.
                invitedEmails.add(invitation.getEmailNormalized());
                if (invitation.getUserId() != null) {
                    invitedUsers.add(invitation.getUserId());
                }
            }
        }
        Set<String> emails = new HashSet<>();
        for (Candidate candidate : candidates) {
            if (candidate.emailNormalized() != null) {
                emails.add(candidate.emailNormalized());
            }
        }
        Set<String> optedOut = subscriptionDao.findGeneralUnsubscribedEmails(emails);
        Set<String> unfollowedEmails = new HashSet<>();
        Set<Long> unfollowedUsers = new HashSet<>();
        List<Long> groupTopics = new ArrayList<>();
        if (group.getEsTopicId() != null) {
            groupTopics.add(group.getEsTopicId());
        }
        if (initiative.getPrimaryEsTopicId() != null && !groupTopics.contains(initiative.getPrimaryEsTopicId())) {
            groupTopics.add(initiative.getPrimaryEsTopicId());
        }
        for (EsSubscription follow : subscriptionDao.findTopicFollowsByTopicIds(groupTopics)) {
            if (!active(follow)) {
                if (follow.getEmailNormalized() != null) {
                    unfollowedEmails.add(follow.getEmailNormalized());
                }
                if (follow.getUserId() != null) {
                    unfollowedUsers.add(follow.getUserId());
                }
            }
        }
        return new SmallGroupCampaignAudience.Facts() {
            @Override
            public boolean runsInitiative(Long userId, String email) {
                return (userId != null && managerIds.contains(userId)) || managerEmails.contains(email);
            }

            @Override
            public boolean answered(Long userId, String email) {
                return answeredEmails.contains(email) || participantEmails.contains(email)
                        || (userId != null && (answeredUsers.contains(userId) || participantUsers.contains(userId)));
            }

            @Override
            public boolean optedOutOfAllEmail(String email) {
                return optedOut.contains(email);
            }

            @Override
            public boolean unfollowedGroup(Long userId, String email) {
                return unfollowedEmails.contains(email) || (userId != null && unfollowedUsers.contains(userId));
            }

            @Override
            public boolean alreadyInvited(Long userId, String email) {
                return invitedEmails.contains(email) || (userId != null && invitedUsers.contains(userId));
            }
        };
    }

    /** Ties each person to the campaign, making their invitation where they have none; each waits for its email. */
    private void queue(EsSmallGroupCampaign campaign, EsSmallGroup group, List<Candidate> recipients) {
        for (Candidate candidate : recipients) {
            EsSmallGroupInvitation invitation = invitationDao
                    .findByGroupAndEmail(group.getEsSmallGroupId(), candidate.emailNormalized()).orElse(null);
            if (invitation == null) {
                invitation = new EsSmallGroupInvitation();
                invitation.setEsSmallGroupId(group.getEsSmallGroupId());
                invitation.setEmail(candidate.email());
                invitation.setEmailNormalized(candidate.emailNormalized());
                invitation.setSource(EsSmallGroupInvitation.Source.CAMPAIGN);
            }
            if (invitation.getUserId() == null) {
                invitation.setUserId(candidate.userId());
            }
            if (invitation.getEsInitiativeMemberId() == null) {
                invitation.setEsInitiativeMemberId(candidate.memberId());
            }
            if (invitation.getToken() == null) {
                invitation.setToken(SmallGroupParticipationService.newToken());
            }
            invitation.setEsSmallGroupCampaignId(campaign.getEsSmallGroupCampaignId());
            invitationDao.save(invitation);
        }
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private static void requireAccepting(EsSmallGroup group) {
        if (!SmallGroupParticipationRules.accepting(group.isParticipationOpen(), group.getStatus())) {
            throw new IllegalArgumentException("Open the participation page before inviting people.");
        }
    }

    static String cleanNote(String note) {
        if (note == null || note.isBlank()) {
            return null;
        }
        String text = note.strip();
        if (text.length() > NOTE_LIMIT) {
            throw new IllegalArgumentException("Keep the note under " + NOTE_LIMIT + " characters.");
        }
        return text;
    }

    private User userFor(Long userId, String emailNormalized) {
        User user = userId == null ? null : userDao.findById(userId).orElse(null);
        if (user == null && emailNormalized != null) {
            user = userDao.findByEmailNormalized(EsNormalizer.normalizeEmail(emailNormalized)).orElse(null);
        }
        return user == null || user.getStatus() == User.UserStatus.DELETED ? null : user;
    }

    private String rosterFirstName(EsInitiative initiative, EsSmallGroupInvitation invitation) {
        if (invitation.getEsInitiativeMemberId() == null) {
            return null;
        }
        for (EsInitiativeMember member : initiatives.members(initiative.getEsInitiativeId())) {
            if (member.getEsInitiativeMemberId().equals(invitation.getEsInitiativeMemberId())) {
                return member.getContactFirstName();
            }
        }
        return null;
    }

    private static String firstName(Candidate candidate) {
        return candidate.firstName();
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return null;
    }

    private void record(EsInitiative initiative, EsSmallGroup group, User actor, String text) {
        org.airahub.interophub.model.EsInitiativeTimelineEntry entry =
                new org.airahub.interophub.model.EsInitiativeTimelineEntry();
        entry.setEsInitiativeId(initiative.getEsInitiativeId());
        entry.setSubjectType(org.airahub.interophub.model.EsInitiativeTimelineEntry.SubjectType.SMALL_GROUP);
        entry.setSubjectId(group.getEsSmallGroupId());
        entry.setEntryType(org.airahub.interophub.model.EsInitiativeTimelineEntry.EntryType.COMMENT);
        entry.setNoteText(text);
        entry.setCreatedByUserId(actor == null ? null : actor.getUserId());
        new org.airahub.interophub.dao.EsInitiativeTimelineEntryDao().save(entry);
    }
}
