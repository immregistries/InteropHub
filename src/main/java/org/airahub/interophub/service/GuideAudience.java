package org.airahub.interophub.service;

import java.util.Locale;
import java.util.function.BooleanSupplier;
import org.airahub.interophub.dao.SmallGroupQueries;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRows.DocumentRow;

/**
 * Who can read a guide document and its comments (Small Group design, Section 3.3).
 * {@link #TOPIC} is everyone who can view the topic. {@link #SMALL_GROUP} narrows
 * that to the Small Group linked to the guide ({@code es_small_group.guide_document_id}):
 * its active participants, the initiative's managers, and the topic's editors (its
 * champions and support, Topic Space admins, and global admins).
 */
public final class GuideAudience {
    public static final String TOPIC = "TOPIC";
    public static final String SMALL_GROUP = "SMALL_GROUP";

    private GuideAudience() {
    }

    /** The stored value, read leniently: anything but SMALL_GROUP is TOPIC. */
    public static String of(String stored) {
        return SMALL_GROUP.equals(stored) ? SMALL_GROUP : TOPIC;
    }

    /** A value from a form or the API. */
    public static String parse(String value) {
        String normalized = value == null ? "" : value.trim().toUpperCase(Locale.ROOT);
        if (TOPIC.equals(normalized) || SMALL_GROUP.equals(normalized)) {
            return normalized;
        }
        throw GuideApiException.invalidField("audience", "Audience must be TOPIC or SMALL_GROUP.");
    }

    public static boolean groupOnly(DocumentRow document) {
        return document != null && SMALL_GROUP.equals(document.audience);
    }

    /**
     * The reader rule. {@code inGroup} is asked only for a group-only guide that the
     * viewer cannot edit, so the lookup runs only when it decides the answer.
     */
    public static boolean canRead(DocumentRow document, boolean canViewTopic, boolean canEditTopic,
            BooleanSupplier inGroup) {
        if (!canViewTopic) {
            return false;
        }
        if (!groupOnly(document) || canEditTopic) {
            return true;
        }
        return inGroup != null && inGroup.getAsBoolean();
    }

    /** An active participant of, or a manager of the initiative of, a Small Group linked to this guide. */
    static boolean inSmallGroup(User user, DocumentRow document) {
        if (user == null || user.getUserId() == null || document == null || document.id == null) {
            return false;
        }
        String email = user.getEmailNormalized() == null ? null
                : user.getEmailNormalized().trim().toLowerCase(Locale.ROOT);
        return SmallGroupQueries.isGuideReader(document.id, user.getUserId(), email);
    }
}
