package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;

import org.airahub.interophub.model.EsMeeting;
import org.airahub.interophub.model.EsMeeting.MeetingStatus;
import org.airahub.interophub.model.EsMeetingAgendaItem;
import org.airahub.interophub.model.EsMeetingAgendaItem.AgendaItemStatus;
import org.junit.jupiter.api.Test;

class EsAgendaServletRedirectTest {

    @Test
    void theAnchorComesAfterEveryParameter() {
        assertEquals("/hub/es/agenda?meetingId=5&saved=1&edit=true&suggest=FINAL_AGENDA#agenda-item-9",
                EsAgendaServlet.agendaUrl("/hub", 5L, "saved=1", true, "FINAL_AGENDA",
                        EsAgendaServlet.agendaItemAnchor(9L)));
        assertEquals("/hub/es/agenda?meetingId=5&saved=1",
                EsAgendaServlet.agendaUrl("/hub", 5L, "saved=1", false, null, null));
        assertNull(EsAgendaServlet.agendaItemAnchor(null));
    }

    @Test
    void aCancelledItemGoesToTheRowThatTookItsPlace() {
        List<EsMeetingAgendaItem> items = List.of(item(1, AgendaItemStatus.ACCEPTED),
                item(2, AgendaItemStatus.CANCELLED), item(3, AgendaItemStatus.CANCELLED),
                item(4, AgendaItemStatus.DRAFT), item(5, AgendaItemStatus.CANCELLED));
        assertEquals("agenda-item-4", EsAgendaServlet.nearestShownItemAnchor(items, 2L));
        assertEquals("agenda-item-4", EsAgendaServlet.nearestShownItemAnchor(items, 5L));
        assertEquals("agenda-items", EsAgendaServlet.nearestShownItemAnchor(
                List.of(item(1, AgendaItemStatus.CANCELLED)), 1L));
    }

    @Test
    void onlyAConfirmationFades() {
        String saved = notice("Changes saved.", null);
        assertTrue(saved.contains("aira-toast--success") && saved.contains("data-fades"));
        String error = notice(null, "No <b>");
        assertTrue(error.contains("aira-toast--error") && error.contains("No &lt;b&gt;"));
        assertFalse(error.contains("data-fades"));
        assertFalse(notice(null, null).contains("agenda-notice"));
    }

    @Test
    void finalizeIsOfferedOnceEveryActiveItemIsAccepted() {
        List<EsMeetingAgendaItem> waiting = List.of(item(1, AgendaItemStatus.ACCEPTED),
                item(2, AgendaItemStatus.NEEDS_REVISION), item(3, AgendaItemStatus.CANCELLED));
        assertEquals("1 of 2 items accepted", EsAgendaServlet.acceptedProgressText(waiting));
        assertTrue(progress(MeetingStatus.DRAFT, waiting).contains(" hidden>"));

        List<EsMeetingAgendaItem> ready = List.of(item(1, AgendaItemStatus.ACCEPTED),
                item(2, AgendaItemStatus.POSTPONED));
        assertEquals("1 of 1 item accepted", EsAgendaServlet.acceptedProgressText(ready));
        assertFalse(progress(MeetingStatus.PROPOSED, ready).contains(" hidden>"));
        assertFalse(progress(MeetingStatus.FINALIZED, ready).contains("Finalize"));
        assertFalse(EsAgendaServlet.allActiveItemsAccepted(List.of(item(1, AgendaItemStatus.CANCELLED))));
    }

    @Test
    void acceptIsAButtonAndTheOtherChangesAreInTheMenu() {
        EsMeetingAgendaItem draft = item(1, AgendaItemStatus.DRAFT);
        draft.setTitle("A \"B\"");
        String html = EsAgendaServlet.itemStatusFormHtml("/hub", draft, true);
        assertTrue(html.indexOf("value=\"ACCEPTED\"") < html.indexOf(" popover>"));
        assertTrue(html.indexOf("value=\"POSTPONED\"") > html.indexOf(" popover>"));
        assertTrue(html.contains("name=\"edit\"") && html.contains("Accept A &quot;B&quot;"));
        assertFalse(EsAgendaServlet.itemStatusFormHtml("/hub", item(1, AgendaItemStatus.ACCEPTED), false)
                .contains("value=\"ACCEPTED\""));
        assertFalse(EsAgendaServlet.itemStatusFormHtml("/hub", item(1, AgendaItemStatus.COVERED), false)
                .contains("<form"));
    }

    @Test
    void aPostponedItemGivesItsTimeToTheNextOne() {
        List<EsMeetingAgendaItem> items = List.of(item(1, AgendaItemStatus.ACCEPTED),
                item(2, AgendaItemStatus.POSTPONED), item(3, AgendaItemStatus.DRAFT));
        items.forEach(i -> i.setTimeMinutes(10));
        ZoneId zone = ZoneId.of("America/New_York");
        assertEquals(Map.of(1L, "11:00 AM–11:10 AM", 3L, "11:10 AM–11:20 AM"), EsAgendaServlet.itemTimeRanges(
                items, LocalDateTime.of(2027, 1, 5, 11, 0), zone, zone));
    }

    @Test
    void plannedTimeSaysWhenTheAgendaIsTooLong() {
        EsMeeting meeting = new EsMeeting();
        assertEquals("", EsAgendaServlet.plannedTimeHtml(List.of(), meeting));
        meeting.setScheduledStart(LocalDateTime.of(2027, 1, 5, 11, 0));
        meeting.setScheduledEnd(LocalDateTime.of(2027, 1, 5, 12, 0));
        EsMeetingAgendaItem item = item(1, AgendaItemStatus.ACCEPTED);
        item.setTimeMinutes(55);
        assertEquals("55 of 60 min planned", EsAgendaServlet.plannedTimeHtml(List.of(item), meeting));
        item.setTimeMinutes(70);
        assertTrue(EsAgendaServlet.plannedTimeHtml(List.of(item), meeting).contains("70 of 60 min planned, 10 min over"));
    }

    @Test
    void theSummaryLineShowsOnlyWhatApplies() {
        EsMeeting meeting = new EsMeeting();
        meeting.setStatus(MeetingStatus.FINALIZED);
        String bare = EsAgendaServlet.meetingSummaryHtml(meeting, "", "", null, null, null);
        assertTrue(bare.contains("Finalized"));
        assertFalse(bare.contains("<a ") || bare.contains("attendee"));
        meeting.setOnlineMeetingUrl("https://example.org/?a=1&b=2");
        String full = EsAgendaServlet.meetingSummaryHtml(meeting, "Tuesday", "11:00 AM EST",
                EsAgendaServlet.rsvpSummaryText(null), 1, "/hub/attend/x");
        assertTrue(full.contains("a=1&amp;b=2") && full.contains("Will you attend?"));
        assertTrue(full.contains("1 attendee<") && full.contains("/hub/attend/x"));
    }

    private static String progress(MeetingStatus status, List<EsMeetingAgendaItem> items) {
        EsMeeting meeting = new EsMeeting();
        meeting.setStatus(status);
        return EsAgendaServlet.progressLineHtml("/hub", meeting, items, true, false);
    }

    private static String notice(String saved, String error) {
        StringWriter html = new StringWriter();
        PrintWriter out = new PrintWriter(html);
        EsAgendaServlet.renderNotice(out, saved, error);
        out.flush();
        return html.toString();
    }

    private static EsMeetingAgendaItem item(long id, AgendaItemStatus status) {
        EsMeetingAgendaItem item = new EsMeetingAgendaItem();
        item.setEsMeetingAgendaItemId(id);
        item.setStatus(status);
        return item;
    }
}
