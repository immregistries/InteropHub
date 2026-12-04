package org.airahub.interophub.service;

/** Looks up a person picker context by its key. Add new contexts here. */
public final class PersonPickerContexts {

    private PersonPickerContexts() {
    }

    public static PersonPickerContext forKey(String key) {
        if (key == null) {
            return null;
        }
        return switch (key) {
            case TopicFollowerPickerContext.KEY -> new TopicFollowerPickerContext();
            case TopicSpaceMemberPickerContext.KEY -> new TopicSpaceMemberPickerContext();
            case ReviewRoundPickerContext.KEY -> new ReviewRoundPickerContext();
            default -> null;
        };
    }
}
