package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class TimeZoneServletTest {

    @Test
    void returnsOnlyToPagesInsideInteropHub() {
        assertEquals("/hub/es/meetings?space=ivc", TimeZoneServlet.safeReturn("/hub", "/hub/es/meetings?space=ivc"));
        assertEquals("/hub/home", TimeZoneServlet.safeReturn("/hub", "https://evil.example/hub/"));
        assertEquals("/hub/home", TimeZoneServlet.safeReturn("/hub", "//evil.example/hub/"));
        assertEquals("/hub/home", TimeZoneServlet.safeReturn("/hub", "/other/page"));
        assertEquals("/hub/home", TimeZoneServlet.safeReturn("/hub", null));
        assertEquals("/home", TimeZoneServlet.safeReturn("", "//evil.example"));
        assertEquals("/es/meetings", TimeZoneServlet.safeReturn("", "/es/meetings"));
    }
}
