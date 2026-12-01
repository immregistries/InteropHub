package org.airahub.interophub.servlet;

import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.PrintWriter;
import java.util.List;
import java.util.Optional;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.AuthFlowService;
import org.airahub.interophub.service.PeopleSearch;
import org.airahub.interophub.service.PersonDirectory;
import org.airahub.interophub.service.PersonPicker;
import org.airahub.interophub.service.PersonPickerContext;
import org.airahub.interophub.service.PersonPickerContexts;
import org.airahub.interophub.service.PersonPickerService;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * JSON search endpoint for the universal person picker
 * (docs/tasks/universal-person-picker.md, Section 6).
 *
 * GET /people/picker?context=topic-followers&targetId=123&q=ada
 */
public class PersonPickerSearchServlet extends HttpServlet {

    private final AuthFlowService authFlowService = new AuthFlowService();
    private final PersonPickerService pickerService = new PersonPickerService();

    @Override
    protected void doGet(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setContentType("application/json;charset=UTF-8");
        response.setHeader("Cache-Control", "no-store");

        PersonPickerContext context = PersonPickerContexts.forKey(request.getParameter("context"));
        Long targetId = parseLong(request.getParameter("targetId"));
        Optional<User> actor = authFlowService.findAuthenticatedUser(request);
        boolean allowed = context != null && actor.isPresent() && context.canUse(actor.get(), targetId);
        if (!allowed) {
            response.setStatus(HttpServletResponse.SC_FORBIDDEN);
            try (PrintWriter out = response.getWriter()) {
                out.print("{\"ok\":false,\"results\":[]}");
            }
            return;
        }
        boolean showContact = PersonPicker.mayShowContactDetails(true);

        List<PersonDirectory.Result> results = pickerService.search(context, targetId, request.getParameter("q"),
                actor.get());
        JSONArray array = new JSONArray();
        for (PersonDirectory.Result result : results) {
            PeopleSearch.Hit hit = result.hit();
            JSONObject json = new JSONObject();
            json.put("source", hit.source().name());
            json.put("sourceLabel", result.sourceLabel());
            json.put("userId", hit.userId() == null ? JSONObject.NULL : hit.userId());
            json.put("name", orEmpty(hit.name()));
            json.put("firstName", orEmpty(hit.firstName()));
            json.put("lastName", orEmpty(hit.lastName()));
            json.put("email", showContact ? orEmpty(hit.email()) : "");
            json.put("organization", showContact ? orEmpty(hit.organization()) : "");
            json.put("alreadyIn", result.alreadyIn() == null ? JSONObject.NULL : result.alreadyIn());
            json.put("signals", new JSONArray(result.signals()));
            json.put("spaceAccess", result.spaceAccess().name());
            array.put(json);
        }
        JSONObject payload = new JSONObject();
        payload.put("ok", true);
        payload.put("results", array);
        try (PrintWriter out = response.getWriter()) {
            out.print(payload.toString());
        }
    }

    private static Long parseLong(String value) {
        try {
            return value == null || value.isBlank() ? null : Long.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
