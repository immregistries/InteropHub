package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TopicSpaceLinksTest {

    @Test
    void keepsTheSpaceWhenThereIsOne() {
        assertEquals("/es/topics?space=hl7-conformance", TopicSpaceLinks.topicsPath("hl7-conformance"));
        assertEquals("/es/topics?space=a%20b", TopicSpaceLinks.topicsPath(" a b "));
    }

    @Test
    void fallsBackToTheDefaultTopicsListWithoutASpace() {
        assertEquals("/es/topics", TopicSpaceLinks.topicsPath(null));
        assertEquals("/es/topics", TopicSpaceLinks.topicsPath("  "));
    }
}
