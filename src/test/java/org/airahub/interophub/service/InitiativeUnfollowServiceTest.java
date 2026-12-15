package org.airahub.interophub.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.airahub.interophub.model.EsInitiative;
import org.junit.jupiter.api.Test;

class InitiativeUnfollowServiceTest {

    private static InitiativeUnfollowService.Membership membership(String name) {
        EsInitiative initiative = new EsInitiative();
        initiative.setInitiativeName(name);
        return new InitiativeUnfollowService.Membership(initiative, null);
    }

    @Test
    void theQuestionNamesTheInitiativesTheUnfollowWouldLeave() {
        assertEquals("This will remove you from the Indiana initiative, including any of its work groups. Continue?",
                InitiativeUnfollowService.question(List.of(membership("Indiana"))));
        assertEquals("This will remove you from the A, B and C initiatives, including any of their work groups."
                + " Continue?", InitiativeUnfollowService.question(
                        List.of(membership("A"), membership("B"), membership("C"))));
    }
}
