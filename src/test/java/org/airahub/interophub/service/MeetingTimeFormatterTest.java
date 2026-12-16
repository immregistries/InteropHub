package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.time.ZoneId;
import org.junit.jupiter.api.Test;

class MeetingTimeFormatterTest {
    private static final ZoneId DENVER = ZoneId.of("America/Denver");
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    @Test
    void organizersSeeTheMeetingsOwnZoneWhenItDiffers() {
        LocalDateTime start = LocalDateTime.of(2027, 1, 8, 15, 0);
        assertEquals("Friday, 8 January 2027, 1:00 PM MST (3:00 PM EST, the meeting's time zone)",
                MeetingTimeFormatter.forOrganizer(start, null, "America/New_York", DENVER));
        assertEquals("Friday, 8 January 2027, 1:00 PM – 2:00 PM MST (3:00 PM – 4:00 PM EST, the meeting's time zone)",
                MeetingTimeFormatter.forOrganizer(start, start.plusHours(1), "America/New_York", DENVER));
        assertEquals("1:00 PM – 2:00 PM MST (3:00 PM – 4:00 PM EST, the meeting's time zone)",
                MeetingTimeFormatter.organizerTimes(start, start.plusHours(1), "America/New_York", DENVER));
    }

    @Test
    void theMeetingsZoneIsLeftOutWhenTheClocksAgree() {
        LocalDateTime start = LocalDateTime.of(2027, 1, 8, 15, 0);
        assertEquals("Friday, 8 January 2027, 3:00 PM EST",
                MeetingTimeFormatter.forOrganizer(start, null, "America/New_York", NEW_YORK));
        assertEquals("3:00 PM EST",
                MeetingTimeFormatter.organizerTimes(start, null, "America/Indiana/Indianapolis", NEW_YORK));
        assertEquals("Friday, 8 January 2027, 3:00 PM EST",
                MeetingTimeFormatter.forOrganizer(start, null, null, NEW_YORK));
        assertEquals("", MeetingTimeFormatter.forOrganizer(null, null, "America/New_York", NEW_YORK));
    }

    @Test
    void theMeetingsDayIsNamedWhenItDiffers() {
        LocalDateTime start = LocalDateTime.of(2027, 1, 12, 9, 0);
        assertEquals("Tuesday, 12 January 2027, 6:00 AM HST (9:00 AM MST, the meeting's time zone)",
                MeetingTimeFormatter.forOrganizer(start, null, "America/Denver", ZoneId.of("Pacific/Honolulu")));
        assertEquals("Monday, 11 January 2027, 5:00 PM HST (Tuesday, 12 January 2027, 2:00 PM AEDT, the meeting's time zone)",
                MeetingTimeFormatter.forOrganizer(LocalDateTime.of(2027, 1, 12, 14, 0), null, "Australia/Sydney",
                        ZoneId.of("Pacific/Honolulu")));
    }
}
