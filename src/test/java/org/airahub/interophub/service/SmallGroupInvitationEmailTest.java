package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SmallGroupInvitationEmailTest {

    private static EmailTemplates.SmallGroupInvite invite(boolean groupOpen, String closes) {
        return new EmailTemplates.SmallGroupInvite("pat@example.org", "Pat", "Cycle 1", "Indiana School Roster",
                "Agree on how schools query records.", "Tuesday, 12 January 2027", closes,
                "https://hub.example.org/hub/es/work-group/7?t=abc", groupOpen, "Hello there.\n\nSabrina",
                "Sabrina Sample", "sabrina@example.org");
    }

    @Test
    void theInvitationHasAButtonPerChoiceAndComesFromTheOrganizer() {
        EmailMessage message = EmailTemplates.smallGroupInvitationMessage(
                invite(true, "Friday, 15 January 2027, 5:00 PM EST"));
        assertEquals("Join the Cycle 1 work group? Answer by 15 January", message.subject());
        assertEquals(EmailCategory.ASKED_OF_YOU, message.category());
        assertEquals("https://hub.example.org/hub/es/work-group/7?t=abc&answer=GROUP", message.primaryAction().url());
        assertEquals("Be a reviewer", message.secondaryActions().get(0).label());
        assertEquals("https://hub.example.org/hub/es/work-group/7?t=abc", message.secondaryActions().get(2).url());
        assertEquals("Sabrina Sample via InteropHub", message.fromName());
        assertEquals("sabrina@example.org", message.replyTo());
        assertEquals("Hi Pat,", message.paragraphs().get(0));
        assertEquals("Hello there.", message.paragraphs().get(1));
        assertTrue(message.optOut() != null);
    }

    @Test
    void afterGroupRegistrationClosesOnlyReviewingAndFollowingAreOffered() {
        EmailMessage message = EmailTemplates.smallGroupInvitationMessage(
                invite(false, "Friday, 15 January 2027, 5:00 PM EST"));
        assertEquals("Join the Cycle 1 work group?", message.subject());
        assertEquals("Be a reviewer", message.primaryAction().label());
        assertEquals(2, message.secondaryActions().size());
    }
}
