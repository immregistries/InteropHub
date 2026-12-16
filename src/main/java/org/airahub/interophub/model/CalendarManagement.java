package org.airahub.interophub.model;

/**
 * Who sends a meeting's calendar invites (Small Group design, Section 7.1).
 * A meeting is one or the other, never both.
 */
public enum CalendarManagement {
    /** Invites come from someone's Outlook or another tool; InteropHub sends none. */
    EXTERNAL("Outside InteropHub"),
    /** InteropHub is the only source of invites. */
    INTEROPHUB("InteropHub");

    private final String label;

    CalendarManagement(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    /** Parses a stored or submitted value; anything unknown is {@code null}. */
    public static CalendarManagement parse(String raw) {
        if (raw == null) {
            return null;
        }
        try {
            return valueOf(raw.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
