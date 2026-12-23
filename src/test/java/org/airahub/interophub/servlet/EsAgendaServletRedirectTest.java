package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;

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
