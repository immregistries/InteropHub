package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** In-memory shapes shared by the guide services and their stores. */
public final class GuideRows {
    private GuideRows() {
    }

    public static final class Person {
        final long userId;
        final String displayName;
        final String organization;

        Person(long userId, String displayName, String organization) {
            this.userId = userId;
            this.displayName = displayName;
            this.organization = organization;
        }
    }

    public static final class Disposition {
        final String code;
        final String label;

        Disposition(String code, String label) {
            this.code = code;
            this.label = label;
        }
    }

    public static final class UrlBinding {
        public String url;
        public String label;
        int sortOrder;
        Long allowId;
        boolean ownsAllowlist;
        boolean insertNew;
        /** Allowlist base when it is not the guide URL itself. */
        String ownedAllowUrl;
        boolean insertEnabled = true;

        UrlBinding() {
        }

        public UrlBinding(String url, String label) {
            this.url = url;
            this.label = label;
        }
    }

    public static final class TopicRow {
        public long id;
        public String code;
        public String name;
        public String visibility;
    }

    public static final class DocumentRow {
        Long id;
        public String documentKey;
        long topicId;
        public String title;
        public String repositoryUrl;
        public boolean active;
        public String hosting = "EXTERNAL";
        /** {@link GuideAudience#TOPIC} or {@link GuideAudience#SMALL_GROUP}. */
        public String audience = GuideAudience.TOPIC;
        long createdByUserId;
        LocalDateTime createdAt;
        LocalDateTime updatedAt;
        public List<UrlBinding> urls = new ArrayList<>();

        /** The registration's id, for pages outside this package (null before it is saved). */
        public Long id() {
            return id;
        }
    }

    public static final class AllowRow {
        Long allowId;
        String baseUrl;
        boolean enabled;
    }

    public static final class CommentRow {
        Long id;
        long documentId;
        Long parentId;
        String anchor;
        Integer blockIndex;
        String snippet;
        String text;
        String state;
        String dispositionCode;
        String changeNote;
        long userId;
        String sourceNote;
        LocalDateTime createdAt;
        LocalDateTime editedAt;
        LocalDateTime updatedAt;
        LocalDateTime deletedAt;
        Long deletedByUserId;
        LocalDateTime withdrawnAt;
        LocalDateTime disposedAt;
        Long disposedByUserId;
        LocalDateTime closedAt;
        Long closedByUserId;
        /** The label it was written on, or null when the guide did not say or the address was not recognized. */
        String madeOnLabel;
        /** Set only on a review summary (contract 11.3); never changes. */
        Long reviewRoundId;

        boolean deleted() {
            return deletedAt != null;
        }

        boolean reviewSummary() {
            return reviewRoundId != null;
        }

        boolean withdrawn() {
            return withdrawnAt != null || "WITHDRAWN".equals(state);
        }
    }

    /** A review round as a comment thread needs it: its number and whether it is finished. */
    public record RoundRef(long id, int number, String state) {
        boolean finished() {
            return "SUPERSEDED".equals(state) || "CANCELLED".equals(state);
        }
    }

    public static final class AuditRow {
        Long commentId;
        long userId;
        Long tokenId;
        LocalDateTime at;
        String field;
        String oldValue;
        String newValue;
    }

    public static final class FlagRow {
        Long id;
        long documentId;
        String anchor;
        String note;
        long createdByUserId;
        LocalDateTime createdAt;
        LocalDateTime updatedAt;
        LocalDateTime clearedAt;
        Long clearedByUserId;
        String madeOnLabel;

        boolean cleared() {
            return clearedAt != null;
        }
    }

    /** One es_guide_label row: an author's display state and comment mode for a label. */
    public static final class LabelRow {
        public Long id;
        public long documentId;
        public String label;
        public String display = GuideLabels.UNLISTED;
        public String commentMode = GuideLabels.OPEN;
        public LocalDateTime commentModeSetAt;
        public Long updatedByUserId;
        public LocalDateTime updatedAt;
    }

    /** One hosted upload. {@code storedFileId} stays inside the service. */
    public static final class HostedVersion {
        public Long id;
        public long documentId;
        public String label;
        public long storedFileId;
        public long sizeBytes;
        public long uploadedByUserId;
        public String uploadedByName;
        public LocalDateTime uploadedAt;
    }

    /** One es_guide_build row. {@code manifestJson} is null when no usable JSON was received. */
    public static final class BuildRow {
        public Long id;
        public long documentId;
        public Long hostedVersionId;
        public String source;
        public String label;
        public Integer manifestSchema;
        public String processVersion;
        public String documentVersion;
        public String documentStatus;
        public LocalDateTime builtAt;
        public String sourceCommit;
        public Integer warningCount;
        public String manifestJson;
        public String manifestError;
        public long receivedByUserId;
        public String receivedByName;
        public LocalDateTime receivedAt;
    }

    public static final class AllowInsert {
        final String url;
        final boolean enabled;

        AllowInsert(String url, boolean enabled) {
            this.url = url;
            this.enabled = enabled;
        }
    }

    public static final class AllowToggle {
        final long allowId;
        final boolean enabled;

        AllowToggle(long allowId, boolean enabled) {
            this.allowId = allowId;
            this.enabled = enabled;
        }
    }

    public static final class RegistrationPlan {
        boolean creating;
        DocumentRow document;
        List<UrlBinding> urls = new ArrayList<>();
        List<AllowInsert> inserts = new ArrayList<>();
        List<AllowToggle> toggles = new ArrayList<>();
        List<String> added = new ArrayList<>();
        List<String> removed = new ArrayList<>();
        String changesJson;
        long topicId;
        long userId;
        Long tokenId;
        String source;
    }
}
