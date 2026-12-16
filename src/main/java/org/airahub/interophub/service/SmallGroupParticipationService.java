package org.airahub.interophub.service;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import org.airahub.interophub.dao.EsInitiativeDao;
import org.airahub.interophub.dao.EsInitiativeTimelineEntryDao;
import org.airahub.interophub.dao.EsSmallGroupDao;
import org.airahub.interophub.dao.EsSmallGroupInvitationDao;
import org.airahub.interophub.dao.EsSmallGroupParticipantDao;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsInitiative;
import org.airahub.interophub.model.EsInitiativeManager;
import org.airahub.interophub.model.EsInitiativeMember;
import org.airahub.interophub.model.EsInitiativeOrganization;
import org.airahub.interophub.model.EsInitiativeTimelineEntry;
import org.airahub.interophub.model.EsSmallGroup;
import org.airahub.interophub.model.EsSmallGroupInvitation;
import org.airahub.interophub.model.EsSmallGroupInvitation.Answer;
import org.airahub.interophub.model.EsSmallGroupParticipant;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.Organization;
import org.airahub.interophub.model.User;

/**
 * A Small Group's participation page, step 1 (Small Group design, Sections 5.1,
 * 5.2, 5.4, 5.5 and 8.3): a person says what they want to do, and the answer sets
 * their participant row, level and roster status. Step 1 needs no sign-in: a
 * per-person invitation token, or the share link's email, identifies the person.
 * An answer made without signing in uses the pending-account rule
 * ({@link PersonPickerService#findOrCreateAccount}), so signing in later never
 * asks them to register.
 */
public class SmallGroupParticipationService {

    /**
     * Who is answering. {@code account}: their InteropHub account, if one is known.
     * {@code signedIn}: they are signed in as that account. {@code mayChange}: they may
     * change an answer already recorded for this email (signed in, holding the
     * invitation token, or answering again from the browser session that answered).
     */
    public record Visitor(User account, boolean signedIn, String email, String firstName, String lastName,
            String organization, boolean mayChange) {

        public static Visitor signedIn(User user) {
            return new Visitor(user, true, user.getEmail(), user.getFirstName(), user.getLastName(),
                    user.getOrganization(), true);
        }

        String emailNormalized() {
            return EsNormalizer.normalizeEmail(email);
        }
    }

    /** One person's view of a Small Group's participation page. {@code visitor} is null for an anonymous visitor. */
    public record View(EsSmallGroup group, EsInitiative initiative, EsTopic topic, Visitor visitor, Answer current,
            EsSmallGroupParticipant.Level level, boolean accepting, boolean groupClosed, List<Answer> offered,
            Organizer organizer, SmallGroupQueries.GuideChoice guide, boolean canManage,
            EsSmallGroupParticipant participant) {
    }

    /** Who to contact about joining the Group after registration closes. */
    public record Organizer(String name, String email) {
    }

    /** What the page says after an answer, and the invitation that holds it. */
    public record Result(String notice, Long invitationId) {
    }

    /** Thrown when a share-link visitor tries to change an answer already recorded for an email. */
    public static class SignInNeeded extends IllegalArgumentException {
        public SignInNeeded(String message) {
            super(message);
        }
    }

    private static final SecureRandom RANDOM = new SecureRandom();

    private final EsSmallGroupDao groupDao = new EsSmallGroupDao();
    private final EsSmallGroupInvitationDao invitationDao = new EsSmallGroupInvitationDao();
    private final EsSmallGroupParticipantDao participantDao = new EsSmallGroupParticipantDao();
    private final UserDao userDao = new UserDao();
    private final InitiativeService initiatives = new InitiativeService();
    private final SmallGroupService smallGroups = new SmallGroupService();

    /**
     * {@code signedIn}: the signed-in user, or null (decides whether they run the group).
     * {@code visitor}: who the page is for, or null when not known yet.
     */
    public Optional<View> view(User signedIn, Visitor visitor, Long smallGroupId) {
        EsSmallGroup group = smallGroupId == null ? null : groupDao.findById(smallGroupId).orElse(null);
        if (group == null) {
            return Optional.empty();
        }
        EsInitiative initiative = new EsInitiativeDao().findById(group.getEsInitiativeId()).orElse(null);
        if (initiative == null) {
            return Optional.empty();
        }
        boolean canManage = signedIn != null
                && InitiativeAccess.canEditSmallGroup(initiatives.access(signedIn, initiative));
        boolean accepting = SmallGroupParticipationRules.accepting(group.isParticipationOpen(), group.getStatus());
        if (!accepting && !canManage && group.getStatus() != EsSmallGroup.Status.CLOSED
                && group.getStatus() != EsSmallGroup.Status.CANCELLED) {
            // Not open yet: it isn't announced, so it isn't shown.
            return Optional.empty();
        }
        Person person = visitor == null ? Person.NONE : person(visitor, group, initiative);
        boolean groupClosed = SmallGroupParticipationRules.groupClosed(group.getGroupRegistrationClosesAt(),
                LocalDateTime.now());
        Answer current = SmallGroupParticipationRules.current(
                person.invitation == null ? null : person.invitation.getAnswer(), person.level());
        EsTopic topic = initiatives.findTopic(group.getEsTopicId()).orElse(null);
        return Optional.of(new View(group, initiative, topic, visitor, current, person.level(), accepting,
                groupClosed, SmallGroupParticipationRules.offered(groupClosed, person.level()),
                organizer(group, initiative), smallGroups.guide(group).orElse(null), canManage,
                person.level() == null ? null : person.participant));
    }

    /** The invitation a token names, if it belongs to this Small Group. */
    public Optional<EsSmallGroupInvitation> byToken(Long smallGroupId, String token) {
        if (smallGroupId == null || token == null || token.isBlank()) {
            return Optional.empty();
        }
        return invitationDao.findByToken(token.trim())
                .filter(invitation -> smallGroupId.equals(invitation.getEsSmallGroupId()));
    }

    public Optional<EsSmallGroupInvitation> byId(Long smallGroupId, Long invitationId) {
        if (smallGroupId == null || invitationId == null) {
            return Optional.empty();
        }
        return invitationDao.findById(invitationId)
                .filter(invitation -> smallGroupId.equals(invitation.getEsSmallGroupId()));
    }

    /** The person an invitation is for, with names from their account or roster row. */
    public Visitor visitorFor(EsSmallGroupInvitation invitation, boolean mayChange) {
        User account = invitation.getUserId() == null ? null
                : userDao.findById(invitation.getUserId()).orElse(null);
        if (account == null) {
            account = userDao.findByEmailNormalized(invitation.getEmailNormalized())
                    .filter(user -> user.getStatus() != User.UserStatus.DELETED).orElse(null);
        }
        String first = account == null ? null : account.getFirstName();
        String last = account == null ? null : account.getLastName();
        String organization = account == null ? null : account.getOrganization();
        if (first == null && last == null && invitation.getEsInitiativeMemberId() != null) {
            for (EsSmallGroup group : groupDao.findByIds(List.of(invitation.getEsSmallGroupId()))) {
                for (EsInitiativeMember member : initiatives.members(group.getEsInitiativeId())) {
                    if (member.getEsInitiativeMemberId().equals(invitation.getEsInitiativeMemberId())) {
                        first = member.getContactFirstName();
                        last = member.getContactLastName();
                    }
                }
            }
        }
        return new Visitor(account, false, invitation.getEmail(), first, last, organization, mayChange);
    }

    /** Notes the first time a person sees the page. */
    public void seen(View view, EsSmallGroupInvitation.Source source) {
        if (view == null || view.visitor() == null || !view.accepting()) {
            return;
        }
        Visitor visitor = view.visitor();
        if (visitor.emailNormalized() == null) {
            return;
        }
        EsSmallGroupInvitation invitation = invitationDao
                .findByGroupAndEmail(view.group().getEsSmallGroupId(), visitor.emailNormalized()).orElse(null);
        if (invitation == null) {
            invitation = newInvitation(view.group(), visitor, source);
        } else if (invitation.getFirstSeenAt() != null) {
            return;
        }
        invitation.setFirstSeenAt(LocalDateTime.now());
        invitationDao.save(invitation);
    }

    /**
     * Records the person's answer and applies it. {@code source} is how they reached
     * the page, kept when this is their first contact with the group.
     */
    public Result answer(User signedIn, Visitor visitor, Long smallGroupId, Answer answer,
            EsSmallGroupInvitation.Source source) {
        if (visitor == null || visitor.emailNormalized() == null
                || !PersonNames.looksLikeEmail(visitor.emailNormalized())) {
            throw new IllegalArgumentException("Enter your email address.");
        }
        View view = view(signedIn, visitor, smallGroupId).orElseThrow(
                () -> new IllegalArgumentException("That work group was not found."));
        if (!view.accepting()) {
            throw new IllegalArgumentException("This work group isn't taking answers.");
        }
        if (answer == null || (!SmallGroupParticipationRules.CHOICES.contains(answer)
                && !SmallGroupParticipationRules.EXITS.contains(answer))) {
            throw new IllegalArgumentException("Choose what you'd like to do.");
        }
        EsSmallGroup group = view.group();
        EsInitiative initiative = view.initiative();
        Person person = person(visitor, group, initiative);
        if (!visitor.mayChange() && (person.level() != null
                || (person.invitation != null && person.invitation.getAnswer() != null))) {
            throw new SignInNeeded("We already have an answer for " + visitor.email().trim() + ". To change it,"
                    + " sign in with that email address.");
        }
        SmallGroupParticipationRules.Plan plan = SmallGroupParticipationRules.plan(answer, person.level(),
                person.member == null ? null : person.member.getMemberStatus(), view.groupClosed());
        if (plan.refused()) {
            throw new IllegalArgumentException(closedText(view,
                    ReviewTimes.zone(signedIn != null ? signedIn : visitor.account())));
        }
        User actor = visitor.account();
        if (actor == null) {
            actor = new PersonPickerService().findOrCreateAccount(visitor.email(), visitor.firstName(),
                    visitor.lastName(), visitor.organization());
            if (actor == null) {
                throw new IllegalArgumentException("That email address can't be used. Please contact the people who"
                        + " run this work group.");
            }
        }
        String name = person.member != null ? person.member.displayName()
                : PersonNames.display(actor.getDisplayName(), first(actor.getFirstName(), visitor.firstName()),
                        first(actor.getLastName(), visitor.lastName()), null, null, visitor.email());
        String joinedNote = "Answered " + answer.getLabel() + " for the " + group.getSmallGroupName()
                + " small group.";
        EsInitiativeMember member = person.member;
        if (plan.onRoster() && member == null) {
            member = initiatives.placePerson(actor, initiative, "participant", null, actor.getUserId(),
                    visitor.email(), first(actor.getFirstName(), visitor.firstName()),
                    first(actor.getLastName(), visitor.lastName()),
                    organizationId(initiative, first(visitor.organization(), actor.getOrganization())), null, null,
                    null, null, EsInitiativeMember.MemberStatus.JOINED, EsInitiativeMember.MemberSource.INVITATION,
                    joinedNote).member();
        }
        switch (plan.participant()) {
            case ADD -> smallGroups.addParticipant(actor, initiative, group, member.getEsInitiativeMemberId(),
                    person.participant == null ? null : person.participant.getParticipantRole(), plan.level(),
                    joinedNote, false);
            case CHANGE_LEVEL -> smallGroups.updateLevel(actor, initiative, group,
                    person.participant.getEsSmallGroupParticipantId(), plan.level(), false);
            case REMOVE -> smallGroups.removeParticipant(actor, initiative, group,
                    person.participant.getEsSmallGroupParticipantId(), null, false);
            case NONE -> {
            }
        }
        if (plan.memberStatus() != null && member != null
                && plan.participant() != SmallGroupParticipationRules.ParticipantChange.ADD) {
            // Adding a participant marks them Joined itself.
            initiatives.changeMemberStatus(actor, initiative, member.getEsInitiativeMemberId(), plan.memberStatus(),
                    joinedNote);
        }
        if (plan.followTopic()) {
            smallGroups.followGroupTopic(actor, group, visitor.email(), actor.getUserId(),
                    first(actor.getFirstName(), visitor.firstName()), first(actor.getLastName(), visitor.lastName()),
                    first(visitor.organization(), actor.getOrganization()));
        }
        if (answer == Answer.STOPPED_FOLLOWING) {
            unfollowGroupTopic(group, actor.getUserId(), visitor.emailNormalized());
        } else if (answer == Answer.OPTED_OUT) {
            new EmailOptOutService().unsubscribeAll(visitor.emailNormalized());
        }
        Answer previous = SmallGroupParticipationRules.current(
                person.invitation == null ? null : person.invitation.getAnswer(), person.level());
        EsSmallGroupInvitation invitation = person.invitation == null ? newInvitation(group, visitor, source)
                : person.invitation;
        boolean changed = invitation.getAnswer() != answer || previous != answer;
        invitation.setUserId(actor.getUserId());
        if (member != null) {
            invitation.setEsInitiativeMemberId(member.getEsInitiativeMemberId());
        }
        if (invitation.getFirstSeenAt() == null) {
            invitation.setFirstSeenAt(LocalDateTime.now());
        }
        if (changed) {
            invitation.setAnswer(answer);
            invitation.setAnsweredAt(LocalDateTime.now());
        }
        invitation = invitationDao.save(invitation);
        if (previous != answer) {
            record(initiative, group, actor, SmallGroupParticipationRules.timelineText(name, previous, answer));
        }
        return new Result(SmallGroupParticipationRules.notice(answer), invitation.getEsSmallGroupInvitationId());
    }

    /** The existing unfollow: the follow is kept as Unsubscribed, as the topic page's toggle does. */
    private void unfollowGroupTopic(EsSmallGroup group, Long userId, String emailNormalized) {
        org.airahub.interophub.dao.EsSubscriptionDao subscriptions = new org.airahub.interophub.dao.EsSubscriptionDao();
        subscriptions.findByUserOrEmailAndTopic(userId, emailNormalized, group.getEsTopicId()).ifPresent(follow -> {
            follow.setStatus(org.airahub.interophub.model.EsSubscription.SubscriptionStatus.UNSUBSCRIBED);
            follow.setUnsubscribedAt(LocalDateTime.now());
            subscriptions.saveOrUpdate(follow);
        });
    }

    /**
     * The account a sign-in link goes to for this visitor: theirs, or a pending
     * account (Section 5.5), so they are not asked to register. Null for an email
     * that can't be used.
     */
    public User accountForSignIn(Visitor visitor) {
        if (visitor == null) {
            return null;
        }
        if (visitor.account() != null) {
            return visitor.account();
        }
        return new PersonPickerService().findOrCreateAccount(visitor.email(), visitor.firstName(),
                visitor.lastName(), visitor.organization());
    }

    /**
     * Staff: a personal invitation link's token for one person (Section 5.5). Reuses
     * the person's invitation and its token when they have one.
     */
    public String inviteToken(User staff, EsInitiative initiative, EsSmallGroup group, String email) {
        String normalized = EsNormalizer.normalizeEmail(email);
        if (normalized == null || !PersonNames.looksLikeEmail(normalized)) {
            throw new IllegalArgumentException("Enter an email address.");
        }
        if (group == null || initiative == null || !initiative.getEsInitiativeId().equals(group.getEsInitiativeId())) {
            throw new IllegalArgumentException("That Small Group was not found.");
        }
        EsSmallGroupInvitation invitation = invitationDao.findByGroupAndEmail(group.getEsSmallGroupId(), normalized)
                .orElse(null);
        if (invitation == null) {
            invitation = new EsSmallGroupInvitation();
            invitation.setEsSmallGroupId(group.getEsSmallGroupId());
            invitation.setEmail(email.trim());
            invitation.setEmailNormalized(normalized);
            invitation.setSource(EsSmallGroupInvitation.Source.STAFF_LINK);
            EsSmallGroupInvitation created = invitation;
            userDao.findByEmailNormalized(normalized).ifPresent(user -> created.setUserId(user.getUserId()));
            for (EsInitiativeMember member : initiatives.members(initiative.getEsInitiativeId())) {
                if (normalized.equals(member.getEmailNormalized())) {
                    invitation.setEsInitiativeMemberId(member.getEsInitiativeMemberId());
                }
            }
        }
        if (invitation.getToken() == null) {
            invitation.setToken(newToken());
        }
        return invitationDao.save(invitation).getToken();
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** "Registration for the working group closed on ...". */
    public static String closedText(View view, java.time.ZoneId zone) {
        StringBuilder text = new StringBuilder("Registration for the working group closed on ")
                .append(ReviewTimes.full(view.group().getGroupRegistrationClosesAt(), zone))
                .append(". If you'd like to join the group, please contact ");
        Organizer organizer = view.organizer();
        if (organizer == null) {
            text.append("the people who run it directly.");
        } else {
            text.append(organizer.name());
            if (organizer.email() != null) {
                text.append(" (").append(organizer.email()).append(")");
            }
            text.append(" directly.");
        }
        return text.toString();
    }

    /** The person's roster row, participant row and invitation, matched by account or email. */
    private Person person(Visitor visitor, EsSmallGroup group, EsInitiative initiative) {
        String normalized = visitor.emailNormalized();
        Long userId = visitor.account() == null ? null : visitor.account().getUserId();
        EsInitiativeMember member = null;
        for (EsInitiativeMember candidate : initiatives.members(initiative.getEsInitiativeId())) {
            if (SmallGroupSeriesComparison.samePerson(candidate.getEmailNormalized(), candidate.getUserId(),
                    normalized, userId)) {
                member = candidate;
                break;
            }
        }
        EsSmallGroupParticipant participant = member == null ? null
                : participantDao.findByGroupAndMember(group.getEsSmallGroupId(), member.getEsInitiativeMemberId())
                        .orElse(null);
        EsSmallGroupInvitation invitation = invitationDao.findByGroupAndEmail(group.getEsSmallGroupId(), normalized)
                .orElse(null);
        return new Person(member, participant, invitation);
    }

    private record Person(EsInitiativeMember member, EsSmallGroupParticipant participant,
            EsSmallGroupInvitation invitation) {
        static final Person NONE = new Person(null, null, null);

        EsSmallGroupParticipant.Level level() {
            if (participant == null || participant.getParticipantStatus() != EsSmallGroupParticipant.Status.ACTIVE) {
                return null;
            }
            return SmallGroupParticipantRules.levelOf(participant.getParticipationLevel());
        }
    }

    private EsSmallGroupInvitation newInvitation(EsSmallGroup group, Visitor visitor,
            EsSmallGroupInvitation.Source source) {
        EsSmallGroupInvitation invitation = new EsSmallGroupInvitation();
        invitation.setEsSmallGroupId(group.getEsSmallGroupId());
        invitation.setEmail(visitor.email().trim());
        invitation.setEmailNormalized(visitor.emailNormalized());
        invitation.setUserId(visitor.account() == null ? null : visitor.account().getUserId());
        invitation.setSource(source == null ? EsSmallGroupInvitation.Source.TOPIC_PAGE : source);
        return invitation;
    }

    /** The initiative organization whose name matches what the person typed, case ignored; null for none. */
    private Long organizationId(EsInitiative initiative, String typed) {
        if (typed == null || typed.isBlank()) {
            return null;
        }
        String wanted = typed.trim().toLowerCase(Locale.ROOT);
        List<EsInitiativeOrganization> participations = initiatives.organizations(initiative.getEsInitiativeId());
        Set<Long> ids = new HashSet<>();
        for (EsInitiativeOrganization participation : participations) {
            ids.add(participation.getOrganizationId());
        }
        for (Organization organization : initiatives.organizationsByIds(ids)) {
            if (organization.getOrganizationName() != null
                    && wanted.equals(organization.getOrganizationName().trim().toLowerCase(Locale.ROOT))) {
                return organization.getOrganizationId();
            }
        }
        return null;
    }

    /** The person who created the Small Group, or else the initiative's first admin manager. */
    private Organizer organizer(EsSmallGroup group, EsInitiative initiative) {
        User user = group.getCreatedByUserId() == null ? null : userDao.findById(group.getCreatedByUserId()).orElse(null);
        if (user == null) {
            for (EsInitiativeManager manager : initiatives.managers(initiative.getEsInitiativeId())) {
                if (manager.getManagerRole() == EsInitiativeManager.ManagerRole.ADMIN && manager.getUserId() != null) {
                    user = userDao.findById(manager.getUserId()).orElse(null);
                    if (user != null) {
                        break;
                    }
                }
            }
        }
        if (user == null) {
            return null;
        }
        String name = PersonNames.display(user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                user.getEmail());
        return new Organizer(name, user.getEmail());
    }

    private static String first(String preferred, String fallback) {
        return preferred != null && !preferred.isBlank() ? preferred : fallback;
    }

    private void record(EsInitiative initiative, EsSmallGroup group, User actor, String text) {
        EsInitiativeTimelineEntry entry = new EsInitiativeTimelineEntry();
        entry.setEsInitiativeId(initiative.getEsInitiativeId());
        entry.setSubjectType(EsInitiativeTimelineEntry.SubjectType.SMALL_GROUP);
        entry.setSubjectId(group.getEsSmallGroupId());
        entry.setEntryType(EsInitiativeTimelineEntry.EntryType.COMMENT);
        entry.setNoteText(text);
        entry.setCreatedByUserId(actor == null ? null : actor.getUserId());
        new EsInitiativeTimelineEntryDao().save(entry);
    }
}
