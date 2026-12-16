package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ViewerTimeZonesTest {

    @Test
    void theProfileWinsThenTheVisitThenTheDefault() {
        assertEquals(new ViewerTimeZones.Choice("America/Denver", ViewerTimeZones.Source.PROFILE),
                ViewerTimeZones.resolve("America/Denver", "Europe/London"));
        assertEquals(new ViewerTimeZones.Choice("Europe/London", ViewerTimeZones.Source.VISIT),
                ViewerTimeZones.resolve(null, " Europe/London "));
        assertEquals(new ViewerTimeZones.Choice("Europe/London", ViewerTimeZones.Source.VISIT),
                ViewerTimeZones.resolve("Not/AZone", "Europe/London"));
        assertEquals(new ViewerTimeZones.Choice("America/New_York", ViewerTimeZones.Source.DEFAULT),
                ViewerTimeZones.resolve("", null));
    }

    @Test
    void anyIanaRegionZoneIsAccepted() {
        assertTrue(ViewerTimeZones.isValid("America/Boise"));
        assertTrue(ViewerTimeZones.isValid("Pacific/Guam"));
        assertTrue(ViewerTimeZones.isValid("Asia/Manila"));
        assertFalse(ViewerTimeZones.isValid("UTC"));
        assertFalse(ViewerTimeZones.isValid("Etc/GMT+5"));
        assertFalse(ViewerTimeZones.isValid("EST"));
        assertFalse(ViewerTimeZones.isValid(null));
        for (String id : ViewerTimeZones.common().keySet()) {
            assertTrue(ViewerTimeZones.isValid(id), id);
        }
    }

    @Test
    void labelsNameTheZoneAndItsId() {
        assertEquals("Eastern Time (America/New_York)", ViewerTimeZones.label("America/New_York"));
        assertEquals("Mountain Time (America/Boise)", ViewerTimeZones.label("America/Boise"));
        assertEquals("", ViewerTimeZones.label(null));
    }
}
