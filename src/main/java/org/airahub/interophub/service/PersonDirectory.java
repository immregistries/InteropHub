package org.airahub.interophub.service;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.dao.EsSubscriptionDao;
import org.airahub.interophub.dao.EsTopicMeetingMemberDao;
import org.airahub.interophub.dao.UserDao;
import org.airahub.interophub.model.EsSubscription;
import org.airahub.interophub.model.EsTopicMeetingMember;
import org.airahub.interophub.model.User;

/**
 * Search for the universal person picker. Generalizes {@link PeopleDirectory}:
 * the context's own roster first, then InteropHub accounts, then people known
 * only by email (topic follows and meeting registrations), ranked and deduped
 * by {@link PeopleSearch#rank}. Every word of the query must match some field,
 * so "ada love" finds Ada Lovelace.
 */
public class PersonDirectory {

    private static final int SOURCE_LIMIT = 15;
    private static final int RESULT_LIMIT = 20;

    /** One search result, with what the picker needs to show and decide. */
    public record Result(PeopleSearch.Hit hit, String sourceLabel, String alreadyIn, List<String> signals,
            PersonPicker.SpaceAccess spaceAccess) {
    }

    private final UserDao userDao = new UserDao();
    private final EsSubscriptionDao subscriptionDao = new EsSubscriptionDao();
    private final EsTopicMeetingMemberDao seriesMemberDao = new EsTopicMeetingMemberDao();

    public List<Result> search(PersonPickerContext context, Long targetId, String query,
            PersonPickerService.Gate gate) {
        List<String> words = PersonPicker.queryWords(query);
        if (!PeopleSearch.eligible(query) || words.isEmpty()) {
            return List.of();
        }
        String dbWord = PersonPicker.databaseWord(words);
        List<PeopleSearch.Candidate> candidates = new ArrayList<>();
        Set<Long> rosterUserIds = new HashSet<>();

        int roster = 0;
        for (PeopleSearch.Candidate candidate : context.roster(targetId)) {
            if (candidate.userId() != null) {
                rosterUserIds.add(candidate.userId());
            }
            if (roster < SOURCE_LIMIT && PersonPicker.matchesAll(words, candidate.email(), candidate.accountDisplay(),
                    candidate.accountFirst(), candidate.accountLast(), candidate.firstName(), candidate.lastName(),
                    candidate.organization())) {
                candidates.add(candidate);
                roster++;
            }
        }

        int preferred = 0;
        for (PeopleSearch.Candidate candidate : context.preferred(targetId)) {
            if (preferred < SOURCE_LIMIT && PersonPicker.matchesAll(words, candidate.email(),
                    candidate.accountDisplay(), candidate.accountFirst(), candidate.accountLast(),
                    candidate.firstName(), candidate.lastName(), candidate.organization())) {
                candidates.add(candidate);
                preferred++;
            }
        }
        Map<Long, List<String>> notes = context.notes(targetId);

        Map<Long, User> users = new HashMap<>();
        int accounts = 0;
        for (User user : userDao.searchUsers(dbWord)) {
            if (user.getStatus() == User.UserStatus.DELETED) {
                continue;
            }
            users.put(user.getUserId(), user);
            if (!PersonPicker.matchesAll(words, user.getEmail(), user.getDisplayName(), user.getFirstName(),
                    user.getLastName(), user.getOrganization())) {
                continue;
            }
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.ACCOUNT, null, user.getUserId(),
                    user.getEmail(), user.getDisplayName(), user.getFirstName(), user.getLastName(), null, null,
                    user.getOrganization()));
            if (++accounts >= SOURCE_LIMIT) {
                break;
            }
        }

        int known = 0;
        for (EsSubscription subscription : subscriptionDao.searchTopicContacts(dbWord, SOURCE_LIMIT * 3)) {
            if (!PersonPicker.matchesAll(words, subscription.getEmail(), subscription.getContactFirstName(),
                    subscription.getContactLastName(), subscription.getContactOrganization())) {
                continue;
            }
            User account = account(users, subscription.getUserId());
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.KNOWN, null, subscription.getUserId(),
                    subscription.getEmail(), account == null ? null : account.getDisplayName(),
                    account == null ? null : account.getFirstName(), account == null ? null : account.getLastName(),
                    subscription.getContactFirstName(), subscription.getContactLastName(),
                    subscription.getContactOrganization()));
            if (++known >= SOURCE_LIMIT) {
                break;
            }
        }
        for (EsTopicMeetingMember registrant : seriesMemberDao.searchByEmail(dbWord, SOURCE_LIMIT)) {
            if (!PersonPicker.matchesAll(words, registrant.getEmail())) {
                continue;
            }
            User account = account(users, registrant.getUserId());
            candidates.add(new PeopleSearch.Candidate(PeopleSearch.Source.KNOWN, null, registrant.getUserId(),
                    registrant.getEmail(), account == null ? null : account.getDisplayName(),
                    account == null ? null : account.getFirstName(), account == null ? null : account.getLastName(),
                    null, null, null));
        }

        List<Result> results = new ArrayList<>();
        for (PeopleSearch.Hit hit : PeopleSearch.rank(candidates)) {
            boolean inRoster = hit.source() == PeopleSearch.Source.ROSTER;
            if (!inRoster && hit.userId() != null && rosterUserIds.contains(hit.userId())) {
                continue; // same person under another email; the roster row already covers them
            }
            User account = account(users, hit.userId());
            List<String> signals = new ArrayList<>();
            if (hit.userId() == null) {
                signals.add("No InteropHub account yet");
            } else if (account != null && !Boolean.TRUE.equals(account.getEmailVerified())) {
                signals.add("Account not yet verified");
            }
            PersonPicker.SpaceAccess access = gate == null ? PersonPicker.SpaceAccess.MEMBER
                    : PersonPicker.spaceAccess(true,
                            hit.userId() != null && gate.memberUserIds().contains(hit.userId()),
                            gate.actorMayGrant());
            if (!inRoster && access == PersonPicker.SpaceAccess.BLOCKED) {
                signals.add("Not in this private topic space; ask a space admin");
            } else if (!inRoster && access == PersonPicker.SpaceAccess.CONFIRM) {
                signals.add("Not yet in the " + gate.space().getSpaceName() + " topic space");
            }
            if (hit.userId() != null && notes.containsKey(hit.userId())) {
                signals.addAll(notes.get(hit.userId()));
            }
            String sourceLabel = hit.source() == PeopleSearch.Source.PREFERRED ? context.preferredLabel()
                    : hit.sourceLabel();
            results.add(new Result(hit, inRoster ? context.rosterLabel() : sourceLabel,
                    inRoster ? context.rosterLabel() : null, signals, access));
            if (results.size() >= RESULT_LIMIT) {
                break;
            }
        }
        return results;
    }

    private User account(Map<Long, User> users, Long userId) {
        if (userId == null) {
            return null;
        }
        if (users.containsKey(userId)) {
            return users.get(userId);
        }
        User user = userDao.findById(userId).filter(row -> row.getStatus() != User.UserStatus.DELETED).orElse(null);
        users.put(userId, user);
        return user;
    }
}
