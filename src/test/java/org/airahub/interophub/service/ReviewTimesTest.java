package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReviewTimesTest {
    private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");

    private static LocalDateTime stored(ZonedDateTime at) {
        return at.withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime();
    }

    @Test
    void timesSpellOutTheMonthInTheReadersZone() {
        LocalDateTime close = stored(ZonedDateTime.of(2026, 12, 5, 22, 0, 0, 0, ZoneId.of("UTC")));
        assertEquals("Saturday, 5 December 2026, 5:00 PM EST", ReviewTimes.full(close, NEW_YORK));
        assertEquals("5 December 2026, 3:00 PM MST", ReviewTimes.shortTime(close, ZoneId.of("America/Denver")));
        assertEquals("Saturday, 5 December 2026", ReviewTimes.day(close, NEW_YORK));
        assertEquals("", ReviewTimes.full(null, NEW_YORK));
    }

    @Test
    void dateTimeInputsRoundTripThroughTheApiFormat() {
        LocalDateTime close = stored(ZonedDateTime.of(2026, 12, 5, 17, 0, 0, 0, NEW_YORK));
        assertEquals("2026-12-05T17:00", ReviewTimes.inputValue(close, NEW_YORK));
        assertEquals("2026-12-05T22:00:00.000Z", ReviewTimes.inputToApi("2026-12-05T17:00", NEW_YORK));
        assertNull(ReviewTimes.inputToApi("  ", NEW_YORK));
        assertThrows(IllegalArgumentException.class, () -> ReviewTimes.inputToApi("next Friday", NEW_YORK));
    }

    @Test
    void wordings() {
        assertEquals("Round 2", ReviewTimes.roundList(List.of(2)));
        assertEquals("Rounds 2 and 3", ReviewTimes.roundList(List.of(2, 3)));
        assertEquals("Rounds 1, 2 and 3", ReviewTimes.roundList(List.of(1, 2, 3)));
        assertEquals("This round asks 3 questions, 2 of them required.", ReviewTimes.questionSentence(3, 2));
        assertEquals("This round asks 1 question, and it is required.", ReviewTimes.questionSentence(1, 1));
        assertEquals("This round asks 2 questions, none of them required.", ReviewTimes.questionSentence(2, 0));
        assertNull(ReviewTimes.questionSentence(0, 0));
        assertEquals("Complete (after close)", ReviewTimes.statusLabel(ReviewStatus.COMPLETE, true));
        assertEquals("Choose any", ReviewTimes.typeLabel("choose_any"));
    }

    @Test
    void anchorsAreTheHostedGuidesHeadingIds() {
        String html = "<h1 id=\"top\">Guide</h1><p>x</p><h2 id=\"secure-transport\">Secure <em>transport</em></h2>"
                + "<h3 class='x' id='consent'>Consent &amp; use</h3><h2>No id</h2><h2 id=\"_hidden\">Bad</h2>"
                + "<h4 id=\"consent\">Duplicate</h4>";
        List<GuideAnchors.Heading> headings = GuideAnchors.headings(html.getBytes(StandardCharsets.UTF_8));
        assertEquals(3, headings.size());
        assertEquals("secure-transport", headings.get(1).anchor());
        assertEquals("Secure transport", headings.get(1).text());
        assertEquals("Consent & use", headings.get(2).text());
        assertEquals(3, headings.get(2).level());
        assertEquals(List.of(), GuideAnchors.headings(null));
    }

    @Test
    void anchorsComeFromPandocSectionsAndExplicitAnchorsInReadingOrder() {
        String html = "<nav><h2 id=\"guide-rail-title\">On this page</h2></nav>"
                + "<div id=\"document-start\" class=\"guide-anchor\" data-guide-anchor=\"document-start\"></div>"
                + "<section id=\"status-and-scope\" class=\"level2\">\n<h2>Status and scope</h2>"
                + "<section id=\"in-brief\" class=\"level3\"><h3>In brief</h3></section></section>";
        List<GuideAnchors.Heading> headings = GuideAnchors.headings(html.getBytes(StandardCharsets.UTF_8));
        assertEquals(List.of("document-start", "status-and-scope", "in-brief"),
                headings.stream().map(GuideAnchors.Heading::anchor).toList());
        assertEquals("Status and scope", headings.get(1).text());
        assertEquals(3, headings.get(2).level());
    }
}
