package org.airahub.interophub.dao;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class SmallGroupQueriesTest {

    @Test
    void readsTheReferenceTypeFromTheManifestDocument() {
        assertEquals("small-group", SmallGroupQueries.referenceType(
                "{\"schema\":1,\"document\":{\"id\":\"g\",\"referenceType\":\"small-group\",\"referenceTypeVersion\":1}}"));
    }

    @Test
    void aGuideWithNoTypeOrAnUnreadableManifestHasNone() {
        assertNull(SmallGroupQueries.referenceType("{\"schema\":1,\"document\":{\"id\":\"g\"}}"));
        assertNull(SmallGroupQueries.referenceType("{\"schema\":1}"));
        assertNull(SmallGroupQueries.referenceType("not json"));
        assertNull(SmallGroupQueries.referenceType(null));
    }
}
