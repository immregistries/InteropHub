package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.logging.Logger;
import org.airahub.interophub.dao.EsTopicSpaceMemberDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceMember;
import org.airahub.interophub.model.User;

/**
 * Shared server side of the universal person picker
 * (docs/tasks/universal-person-picker.md, Section 6): the private-space gate,
 * the one pending-account rule, and preparing submitted people for a screen
 * to add. The screen then does its own add (follow, join space, ...) for each
 * {@link PersonPicker.AddStatus#READY} person.
 */
public class PersonPickerService {

    private static final Logger LOGGER = Logger.getLogger(PersonPickerService.class.getName());

    /** The private space a target sits in, its active members, and whether the actor may grant access. */
    public record Gate(EsTopicSpace space, boolean actorMayGrant, Set<Long> memberUserIds) {
    }

    /** One submitted person after preparation. {@code account} is set when status is READY. */
    public record Prepared(PersonPicker.Person person, User account, PersonPicker.Outcome outcome) {

        public boolean ready() {
            return outcome.status() == PersonPicker.AddStatus.READY;
        }
    }

    private final UserDao userDao;
    private final AuthService authService;
    private final EsTopicSpaceMemberDao memberDao;
    private final TopicSpaceAccessService accessService;
    private final PersonDirectory directory;

    public PersonPickerService() {
        this.userDao = new UserDao();
        this.authService = new AuthService();
        this.memberDao = new EsTopicSpaceMemberDao();
        this.accessService = new TopicSpaceAccessService();
        this.directory = new PersonDirectory();
    }

    public List<PersonDirectory.Result> search(PersonPickerContext context, Long targetId, String query,
            User actor) {
        return directory.search(context, targetId, query, gate(context, targetId, actor));
    }

    /** The private-space gate for a target, or null when the target is not in a private space. */
    public Gate gate(PersonPickerContext context, Long targetId, User actor) {
        EsTopicSpace space = context.privateSpace(targetId);
        if (space == null) {
            return null;
        }
        Set<Long> members = new HashSet<>();
        for (EsTopicSpaceMember member : memberDao.findAllBySpaceId(space.getEsTopicSpaceId())) {
            members.add(member.getUserId());
        }
        return new Gate(space, accessService.canAdministerSpace(actor, space.getEsTopicSpaceId()), members);
    }

    /**
     * Resolves each submitted person to an account, applies the
     * already-there check and the private-space rule, creates pending
     * accounts, and grants confirmed whole-space access. Accounts are only
     * created for people who pass the checks.
     */
    public List<Prepared> prepare(PersonPickerContext context, Long targetId, List<PersonPicker.Person> people,
            User actor) {
        Gate gate = gate(context, targetId, actor);
        Set<Long> rosterUserIds = new HashSet<>();
        Set<String> rosterEmails = new HashSet<>();
        for (PeopleSearch.Candidate candidate : context.roster(targetId)) {
            if (candidate.userId() != null) {
                rosterUserIds.add(candidate.userId());
            }
            String email = EsNormalizer.normalizeEmail(candidate.email());
            if (email != null) {
                rosterEmails.add(email);
            }
        }

        List<Prepared> prepared = new ArrayList<>();
        for (PersonPicker.Person person : people) {
            User account = null;
            String email = EsNormalizer.normalizeEmail(person.email());
            if (person.userId() != null) {
                account = userDao.findById(person.userId())
                        .filter(user -> user.getStatus() != User.UserStatus.DELETED).orElse(null);
                if (account == null) {
                    prepared.add(fail(person, null, PersonPicker.AddStatus.INVALID, "account not found"));
                    continue;
                }
                email = account.getEmailNormalized();
            } else {
                if (!PersonNames.looksLikeEmail(email)) {
                    prepared.add(fail(person, null, PersonPicker.AddStatus.INVALID, "not a valid email address"));
                    continue;
                }
                Optional<User> existing = userDao.findByEmailNormalized(email);
                if (existing.isPresent() && existing.get().getStatus() == User.UserStatus.DELETED) {
                    prepared.add(fail(person, null, PersonPicker.AddStatus.INVALID, "that account was deleted"));
                    continue;
                }
                account = existing.orElse(null);
            }
            String label = account != null ? displayName(account) : person.label();

            if ((account != null && rosterUserIds.contains(account.getUserId()))
                    || (email != null && rosterEmails.contains(email))) {
                prepared.add(fail(person, label, PersonPicker.AddStatus.ALREADY_IN, null));
                continue;
            }

            PersonPicker.SpaceAccess access = gate == null ? PersonPicker.SpaceAccess.MEMBER
                    : PersonPicker.spaceAccess(true,
                            account != null && gate.memberUserIds().contains(account.getUserId()),
                            gate.actorMayGrant());
            if (access == PersonPicker.SpaceAccess.BLOCKED) {
                prepared.add(fail(person, label, PersonPicker.AddStatus.BLOCKED,
                        "not in this private topic space; ask a space admin"));
                continue;
            }
            if (access == PersonPicker.SpaceAccess.CONFIRM && !person.spaceConfirmed()) {
                prepared.add(fail(person, label, PersonPicker.AddStatus.NEEDS_CONFIRM,
                        "whole-space access was not confirmed"));
                continue;
            }

            if (account == null) {
                account = findOrCreateAccount(person.email(), person.firstName(), person.lastName(),
                        person.organization());
                if (account == null) {
                    prepared.add(fail(person, label, PersonPicker.AddStatus.INVALID, "could not create an account"));
                    continue;
                }
            }
            if (access == PersonPicker.SpaceAccess.CONFIRM) {
                grantSpaceMembership(gate.space(), account, actor);
            }
            prepared.add(new Prepared(person, account,
                    new PersonPicker.Outcome(label, PersonPicker.AddStatus.READY, null)));
        }
        return prepared;
    }

    /**
     * The one pending-account rule (decision 1, 2026-11-30): reuse the
     * non-deleted account with this normalized email, otherwise create an
     * ACTIVE, unverified account. Returns null for an invalid email or a
     * deleted account.
     */
    public User findOrCreateAccount(String rawEmail, String firstName, String lastName, String organization) {
        String email = EsNormalizer.normalizeEmail(rawEmail);
        if (!PersonNames.looksLikeEmail(email)) {
            return null;
        }
        Optional<User> existing = userDao.findByEmailNormalized(email);
        if (existing.isPresent()) {
            return existing.get().getStatus() == User.UserStatus.DELETED ? null : existing.get();
        }
        LOGGER.info("Creating a pending account for a person added through the person picker.");
        return authService.registerUser(rawEmail.trim(), firstName, lastName, organization, null);
    }

    /** Adds (or restores) an ACTIVE, MANUAL MEMBER row after an admin confirmed whole-space access. */
    public void grantSpaceMembership(EsTopicSpace space, User person, User actor) {
        EsTopicSpaceMember member = memberDao.findBySpaceIdAndUserId(space.getEsTopicSpaceId(), person.getUserId())
                .orElse(null);
        if (member != null && member.getMemberStatus() == EsTopicSpaceMember.MemberStatus.ACTIVE) {
            return;
        }
        if (member == null) {
            member = new EsTopicSpaceMember();
            member.setEsTopicSpaceId(space.getEsTopicSpaceId());
            member.setUserId(person.getUserId());
            member.setRole(EsTopicSpaceMember.MemberRole.MEMBER);
        } else {
            member.setStatusChangedAt(LocalDateTime.now());
            member.setStatusChangedByUserId(actor == null ? null : actor.getUserId());
        }
        member.setMemberStatus(EsTopicSpaceMember.MemberStatus.ACTIVE);
        member.setMemberSource(EsTopicSpaceMember.MemberSource.MANUAL);
        memberDao.saveOrUpdate(member);
    }

    private static Prepared fail(PersonPicker.Person person, String label, PersonPicker.AddStatus status,
            String note) {
        return new Prepared(person, null,
                new PersonPicker.Outcome(label != null ? label : person.label(), status, note));
    }

    private static String displayName(User user) {
        String name = PersonNames.display(user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                user.getEmail());
        return name == null || name.isBlank() ? user.getEmail() : name;
    }
}
