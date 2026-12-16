package org.airahub.interophub.service;

import java.time.ZoneId;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * The time zones a person can view InteropHub in, and which one a page uses
 * (Small Group design Section 7A): the profile's zone, else the zone chosen for
 * this visit, else the InteropHub default until the browser's zone is detected.
 */
public final class ViewerTimeZones {

    /** Where the zone a page shows came from. */
    public enum Source {
        /** {@code users.timezone_id}. */
        PROFILE,
        /** Chosen or detected during this visit, not signed in. */
        VISIT,
        /** Nothing set yet: the InteropHub default, until the browser's zone is detected. */
        DEFAULT
    }

    /** The zone to show times in, and where it came from. */
    public record Choice(String zoneId, Source source) {
        public ZoneId zone() {
            return ZoneId.of(zoneId);
        }

        public String label() {
            return ViewerTimeZones.label(zoneId);
        }
    }

    private static final Map<String, String> COMMON = buildCommon();
    private static final List<String> ALL = buildAll();

    private ViewerTimeZones() {
    }

    /** The common zones, first in the picker, with their labels. */
    public static Map<String, String> common() {
        return COMMON;
    }

    /** Every IANA region zone (such as {@code America/New_York}), sorted. */
    public static List<String> all() {
        return ALL;
    }

    /** True for an IANA region zone the picker offers. */
    public static boolean isValid(String zoneId) {
        String id = normalize(zoneId);
        return id != null && Collections.binarySearch(ALL, id) >= 0;
    }

    /** The zone id trimmed, or null when blank. */
    public static String normalize(String zoneId) {
        if (zoneId == null) {
            return null;
        }
        String trimmed = zoneId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /** "Eastern Time (America/New_York)". */
    public static String label(String zoneId) {
        String id = normalize(zoneId);
        if (id == null) {
            return "";
        }
        String common = COMMON.get(id);
        if (common != null) {
            return common;
        }
        try {
            return ZoneId.of(id).getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " (" + id + ")";
        } catch (Exception ex) {
            return id;
        }
    }

    /** The zone a page shows: the profile's, else this visit's, else the default. */
    public static Choice resolve(String profileZoneId, String visitZoneId) {
        if (isValid(profileZoneId)) {
            return new Choice(normalize(profileZoneId), Source.PROFILE);
        }
        if (isValid(visitZoneId)) {
            return new Choice(normalize(visitZoneId), Source.VISIT);
        }
        return new Choice(MeetingTimeFormatter.DEFAULT_TIMEZONE, Source.DEFAULT);
    }

    private static Map<String, String> buildCommon() {
        Map<String, String> labels = new LinkedHashMap<>();
        labels.put("America/New_York", "Eastern Time (America/New_York)");
        labels.put("America/Chicago", "Central Time (America/Chicago)");
        labels.put("America/Denver", "Mountain Time (America/Denver)");
        labels.put("America/Phoenix", "Mountain Time, no daylight saving (America/Phoenix)");
        labels.put("America/Los_Angeles", "Pacific Time (America/Los_Angeles)");
        labels.put("America/Anchorage", "Alaska Time (America/Anchorage)");
        labels.put("Pacific/Honolulu", "Hawaii Time (Pacific/Honolulu)");
        labels.put("America/Puerto_Rico", "Atlantic Time (America/Puerto_Rico)");
        labels.put("Pacific/Guam", "Chamorro Time (Pacific/Guam)");
        labels.put("America/Sao_Paulo", "Brasilia Time (America/Sao_Paulo)");
        labels.put("America/Santiago", "Chile Time (America/Santiago)");
        labels.put("Europe/London", "UK Time (Europe/London)");
        labels.put("Europe/Paris", "Central European Time (Europe/Paris)");
        labels.put("Africa/Johannesburg", "South Africa Time (Africa/Johannesburg)");
        labels.put("Asia/Kolkata", "India Time (Asia/Kolkata)");
        labels.put("Asia/Tokyo", "Japan Time (Asia/Tokyo)");
        labels.put("Australia/Sydney", "Sydney Time (Australia/Sydney)");
        labels.put("Pacific/Auckland", "New Zealand Time (Pacific/Auckland)");
        return Collections.unmodifiableMap(labels);
    }

    private static List<String> buildAll() {
        Set<String> ids = new TreeSet<>();
        for (String id : ZoneId.getAvailableZoneIds()) {
            int slash = id.indexOf('/');
            if (slash <= 0 || id.startsWith("Etc/") || id.startsWith("SystemV/")) {
                continue;
            }
            String area = id.substring(0, slash);
            if (Set.of("Africa", "America", "Antarctica", "Arctic", "Asia", "Atlantic", "Australia", "Europe",
                    "Indian", "Pacific").contains(area)) {
                ids.add(id);
            }
        }
        return Collections.unmodifiableList(new ArrayList<>(ids));
    }
}
