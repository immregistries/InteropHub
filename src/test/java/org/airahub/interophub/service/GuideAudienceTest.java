package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.junit.jupiter.api.Test;

class GuideAudienceTest {

    @Test
    void storedValuesReadLenientlyAndFormValuesStrictly() {
        assertEquals(GuideAudience.TOPIC, GuideAudience.of(null));
        assertEquals(GuideAudience.TOPIC, GuideAudience.of("anything"));
        assertEquals(GuideAudience.SMALL_GROUP, GuideAudience.of("SMALL_GROUP"));
        assertEquals(GuideAudience.SMALL_GROUP, GuideAudience.parse(" small_group "));
        assertEquals(GuideAudience.TOPIC, GuideAudience.parse("TOPIC"));
        GuideApiException bad = assertThrows(GuideApiException.class, () -> GuideAudience.parse("GROUP"));
        assertEquals("audience", bad.getField());
        assertFalse(GuideAudience.groupOnly(new DocumentRow()));
    }

    @Test
    void groupOnlyNarrowsTopicAccessAndAsksForMembershipOnlyWhenItDecides() {
        DocumentRow topic = new DocumentRow();
        DocumentRow group = new DocumentRow();
        group.audience = GuideAudience.SMALL_GROUP;
        int[] asked = {0};

        assertTrue(GuideAudience.canRead(topic, true, false, () -> ++asked[0] > 0));
        assertFalse(GuideAudience.canRead(topic, false, true, () -> ++asked[0] > 0));
        assertTrue(GuideAudience.canRead(group, true, true, () -> ++asked[0] > 0));
        assertFalse(GuideAudience.canRead(group, false, false, () -> ++asked[0] > 0));
        assertEquals(0, asked[0]);

        assertTrue(GuideAudience.canRead(group, true, false, () -> true));
        assertFalse(GuideAudience.canRead(group, true, false, () -> false));
    }
}
