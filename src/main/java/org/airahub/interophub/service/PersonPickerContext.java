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
}
