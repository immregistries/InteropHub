package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Proxy;
import java.util.Map;
import jakarta.servlet.http.HttpServletRequest;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

class MyReviewsPageServletTest {

    @Test
    void answerFormsBecomeContractAnswerBodies() {
        JSONObject choice = MyReviewsPageServlet.answerBody(request(Map.of("type", new String[] {"choose_any"},
                "choice", new String[] {"a", "other"}, "otherText", new String[] {" Both "},
                "note", new String[] {"  "})));
        assertEquals("[\"a\",\"other\"]", choice.getJSONArray("choices").toString());
        assertEquals("Both", choice.getString("otherText"));
        assertFalse(choice.has("note"), "a blank note is no note");

        JSONObject noOther = MyReviewsPageServlet.answerBody(request(Map.of("type", new String[] {"yes_no"},
                "choice", new String[] {"yes"}, "otherText", new String[] {"left over"})));
        assertFalse(noOther.has("otherText"), "other text goes only with the other choice");

        JSONObject text = MyReviewsPageServlet.answerBody(request(Map.of("type", new String[] {"long_text"},
                "text", new String[] {"Per visit."}, "note", new String[] {"Mostly."})));
        assertEquals("Per visit.", text.getString("text"));
        assertEquals("Mostly.", text.getString("note"));
        assertFalse(text.has("choices"));
    }

    private static HttpServletRequest request(Map<String, String[]> parameters) {
        return (HttpServletRequest) Proxy.newProxyInstance(MyReviewsPageServletTest.class.getClassLoader(),
                new Class<?>[] {HttpServletRequest.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getParameter" -> parameters.containsKey((String) args[0])
                            ? parameters.get((String) args[0])[0] : null;
                    case "getParameterValues" -> parameters.get((String) args[0]);
                    default -> null;
                });
    }
}
