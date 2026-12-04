package org.airahub.interophub.service;

import java.util.List;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.User;

/**
 * What one screen supplies to the universal person picker
 * (docs/tasks/universal-person-picker.md, Section 6): who may use it, who is
 * already in the target, and whether the target sits in a private topic
 * space. Search, ranking, pending accounts and the private-space rule are
 * shared in {@link PersonDirectory} and {@link PersonPickerService}; adding
 * the person stays with the screen, which owns its own options (role,
 * reason, notify).
 */
public interface PersonPickerContext {

    /** Stable key used in the search URL, e.g. {@code topic-followers}. */
    String key();

    /** True when the actor may pick people for this target. */
    boolean canUse(User actor, Long targetId);

    /** Label for people already in the target, e.g. "Follows this topic". */
    String rosterLabel();

    /** Everyone already in the target, as search candidates with source ROSTER. */
    List<PeopleSearch.Candidate> roster(Long targetId);

    /**
     * The private topic space the target sits in, or null when the target is
     * public or is the space itself (adding a space member is the grant).
     */
    EsTopicSpace privateSpace(Long targetId);

    /**
     * People to offer first after the roster, such as the topic's followers when
     * picking reviewers (rounds design 4.0.1), as candidates with source PREFERRED.
     */
    default List<PeopleSearch.Candidate> preferred(Long targetId) {
        return List.of();
    }

    /** Label for {@link #preferred} people, e.g. "Follows this topic". */
    default String preferredLabel() {
        return PeopleSearch.Source.PREFERRED.label();
    }

    /**
     * Notes the context attaches to matches, by user id, such as a reviewer's
     * negative signals (rounds design 4.0). Shown only to people who may use the context.
     */
    default java.util.Map<Long, List<String>> notes(Long targetId) {
        return java.util.Map.of();
    }
}
