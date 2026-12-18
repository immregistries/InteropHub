package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseIntOrNull;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;
import static org.airahub.interophub.servlet.AdminSpacePage.printError;
import static org.airahub.interophub.servlet.AdminSpacePage.printSuccess;
import static org.airahub.interophub.servlet.AdminSpacePage.required;
import static org.airahub.interophub.servlet.AdminSpacePage.trimToNull;

import java.io.IOException;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.EsNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.dao.EsTopicNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicPathDefinitionDao;
import org.airahub.interophub.dao.EsTopicStageDefinitionDao;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicStageDefinition;
import org.airahub.interophub.service.TopicEditService;

/**
 * Topics inside a Topic Space:
 * <ul>
 * <li>{@code /admin/spaces/{code}/topics}: the space's topics, filtered by neighborhood, stage, path and status,
 * each with links to its Manage, Edit and public pages;</li>
 * <li>{@code /admin/spaces/{code}/add-topic}: add a topic to this space. Neighborhood, stage and path choices
 * are this space's own; the form doesn't ask for the space.</li>
 * </ul>
 * Editing a topic stays at {@code /es/topic-edit/{id}}, which topic champions can use too.
 */
final class AdminSpaceTopicPages implements AdminSpacePage.Handler {

    /** Filter value for "no stage" / "no path". */
    static final String NONE = "none";

    private final EsTopicDao topicDao = new EsTopicDao();
    private final EsNeighborhoodDao neighborhoodDao = new EsNeighborhoodDao();
    private final EsTopicNeighborhoodDao topicNeighborhoodDao = new EsTopicNeighborhoodDao();
    private final EsTopicStageDefinitionDao stageDao = new EsTopicStageDefinitionDao();
    private final EsTopicPathDefinitionDao pathDao = new EsTopicPathDefinitionDao();
    private final TopicEditService topicEditService = new TopicEditService();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.tab == AdminSpacesServlet.Tab.ADD_TOPIC) {
            EsTopic blank = new EsTopic();
            blank.setPriorityIis(0);
            blank.setPriorityEhr(0);
            blank.setPriorityCdc(0);
            blank.setStatus(EsTopic.EsTopicStatus.ACTIVE);
            renderAddForm(page, blank, Set.of(), null);
            return;
        }
        renderList(page);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.tab != AdminSpacesServlet.Tab.ADD_TOPIC) {
            page.notFound();
            return;
        }
        handleCreate(page);
    }

    // ---------------------------------------------------------------- the list

    /** The list's filters, from the query string. Null means "any". */
    record Filter(Long neighborhoodId, String stage, String path, String status) {
        static Filter from(AdminSpacePage page) {
            return new Filter(parseLong(page.param("neighborhood")), page.param("stage"), page.param("path"),
                    page.param("status"));
        }

        boolean isEmpty() {
            return neighborhoodId == null && stage == null && path == null && status == null;
        }
    }

    /** Whether a topic passes a stage or path filter ({@code null} any, {@link #NONE} unset, else an id). */
    static boolean matchesDefinition(String filter, Long definitionId) {
        if (filter == null) {
            return true;
        }
        if (NONE.equals(filter)) {
            return definitionId == null;
        }
        return definitionId != null && filter.equals(String.valueOf(definitionId));
    }

    private void renderList(AdminSpacePage page) throws IOException {
        Long spaceId = page.spaceId();
        Filter filter = Filter.from(page);
        List<EsTopic> allTopics = topicDao.findAllBySpaceIdOrderByTopicName(spaceId);
        List<EsNeighborhood> neighborhoods = neighborhoodDao.findAllOrderedBySpaceId(spaceId);
        Map<Long, EsTopicStageDefinition> stagesById = stageDao.findAllOrderedBySpaceId(spaceId).stream()
                .collect(Collectors.toMap(EsTopicStageDefinition::getEsTopicStageDefinitionId, Function.identity(),
                        (a, b) -> a, LinkedHashMap::new));
        Map<Long, EsTopicPathDefinition> pathsById = pathDao.findAllOrderedBySpaceId(spaceId).stream()
                .collect(Collectors.toMap(EsTopicPathDefinition::getEsTopicPathDefinitionId, Function.identity(),
                        (a, b) -> a, LinkedHashMap::new));
        Map<Long, List<String>> neighborhoodNames = topicNeighborhoodDao.findNeighborhoodNamesByTopicIds(
                allTopics.stream().map(EsTopic::getEsTopicId).toList());
        String neighborhoodFilterName = neighborhoods.stream()
                .filter(n -> n.getEsNeighborhoodId().equals(filter.neighborhoodId()))
                .map(EsNeighborhood::getNeighborhoodName).findFirst().orElse(null);

        List<EsTopic> topics = allTopics.stream()
                .filter(t -> filter.neighborhoodId() == null || neighborhoodNames
                        .getOrDefault(t.getEsTopicId(), List.of()).contains(neighborhoodFilterName))
                .filter(t -> matchesDefinition(filter.stage(), t.getEsTopicStageDefinitionId()))
                .filter(t -> matchesDefinition(filter.path(), t.getEsTopicPathDefinitionId()))
                .filter(t -> filter.status() == null
                        || (t.getStatus() != null && t.getStatus().name().equals(filter.status())))
                .toList();

        String contextPath = page.contextPath();
        Long createdId = parseLong(page.param("created"));
        EsTopic created = createdId == null ? null
                : allTopics.stream().filter(t -> createdId.equals(t.getEsTopicId())).findFirst().orElse(null);

        page.render(null, "<script src=\"" + contextPath + "/js/table-filter.js\" defer></script>", out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Topics</h2>");
            if (created != null) {
                out.println("            <div class=\"aira-alert aira-alert--success\"><p>Topic added: "
                        + "<a class=\"aira-inline-link\" href=\"" + contextPath + "/es/topic-manage/"
                        + created.getEsTopicId() + "\">" + escapeHtml(orEmpty(created.getTopicName()))
                        + "</a>.</p></div>");
            }

            out.println("            <form class=\"aira-form\" method=\"get\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.TOPICS)) + "\">");
            out.println("              <div class=\"aira-action-group\">");
            printFilterSelect(out, "neighborhood", "Neighborhood",
                    filter.neighborhoodId() == null ? null : String.valueOf(filter.neighborhoodId()), false,
                    neighborhoods.stream().collect(Collectors.toMap(n -> String.valueOf(n.getEsNeighborhoodId()),
                            n -> orEmpty(n.getNeighborhoodName()), (a, b) -> a, LinkedHashMap::new)));
            printFilterSelect(out, "stage", "Stage", filter.stage(), true,
                    stagesById.values().stream().collect(Collectors.toMap(
                            s -> String.valueOf(s.getEsTopicStageDefinitionId()), s -> orEmpty(s.getStageName()),
                            (a, b) -> a, LinkedHashMap::new)));
            printFilterSelect(out, "path", "Advancement Path", filter.path(), true,
                    pathsById.values().stream().collect(Collectors.toMap(
                            p -> String.valueOf(p.getEsTopicPathDefinitionId()), p -> orEmpty(p.getPathName()),
                            (a, b) -> a, LinkedHashMap::new)));
            Map<String, String> statuses = new LinkedHashMap<>();
            for (EsTopic.EsTopicStatus status : EsTopic.EsTopicStatus.values()) {
                statuses.put(status.name(), status.name());
            }
            printFilterSelect(out, "status", "Status", filter.status(), false, statuses);
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--secondary\" type=\"submit\">"
                    + "Filter</button>");
            if (!filter.isEmpty()) {
                out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.TOPICS)) + "\">Clear filters</a>");
            }
            out.println("              </div>");
            out.println("            </form>");

            out.println("            <div class=\"aira-field\">");
            out.println("              <label for=\"topicFilter\">Find a topic</label>");
            out.println("              <input class=\"aira-input\" id=\"topicFilter\" type=\"search\" autocomplete=\"off\""
                    + " placeholder=\"Name or code\" data-table-filter=\"topicTable\""
                    + " data-filter-status=\"topicFilterStatus\" />");
            out.println("              <p class=\"aira-meta\" id=\"topicFilterStatus\" aria-live=\"polite\">"
                    + topics.size() + (filter.isEmpty() ? "" : " of " + allTopics.size())
                    + (topics.size() == 1 && filter.isEmpty() ? " topic" : " topics") + "</p>");
            out.println("            </div>");

            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\" id=\"topicTable\">");
            out.println("              <thead><tr><th>Topic</th><th>Neighborhoods</th><th>Stage</th><th>Path</th>"
                    + "<th>Status</th><th>Open</th></tr></thead>");
            out.println("              <tbody>");
            for (EsTopic topic : topics) {
                Long topicId = topic.getEsTopicId();
                EsTopicStageDefinition stage = stagesById.get(topic.getEsTopicStageDefinitionId());
                EsTopicPathDefinition path = pathsById.get(topic.getEsTopicPathDefinitionId());
                String filterText = (orEmpty(topic.getTopicName()) + " " + orEmpty(topic.getTopicCode()))
                        .toLowerCase(Locale.ROOT);
                out.println("                <tr data-filter-text=\"" + escapeHtml(filterText) + "\">");
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath
                        + "/es/topic-manage/" + topicId + "\">" + escapeHtml(orEmpty(topic.getTopicName()))
                        + "</a></td>");
                out.println("                  <td>" + escapeHtml(String.join(", ",
                        neighborhoodNames.getOrDefault(topicId, List.of()))) + "</td>");
                out.println("                  <td>" + escapeHtml(stage == null ? "" : orEmpty(stage.getStageName()))
                        + "</td>");
                out.println("                  <td>" + escapeHtml(path == null ? "" : orEmpty(path.getPathName()))
                        + "</td>");
                out.println("                  <td>" + escapeHtml(topic.getStatus() == null ? ""
                        : topic.getStatus().name()) + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath
                        + "/es/topic-edit/" + topicId + "\">Edit</a> &middot; <a class=\"aira-inline-link\" href=\""
                        + contextPath + "/es/topic/" + topicId + "\">Public</a></td>");
                out.println("                </tr>");
            }
            if (topics.isEmpty()) {
                out.println("                <tr><td colspan=\"6\">" + (filter.isEmpty()
                        ? "No topics in this Topic Space yet." : "No topics match these filters.") + "</td></tr>");
            } else {
                out.println("                <tr data-filter-empty hidden><td colspan=\"6\">No topics match.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.ADD_TOPIC)) + "\">Add Topic</a>");
            if (page.globalAdmin) {
                out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.IMPORT)) + "\">Import Topics</a>");
            }
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private void printFilterSelect(PrintWriter out, String name, String label, String selected, boolean withNone,
            Map<String, String> options) {
        String id = "filter-" + name;
        out.println("                <div class=\"aira-field\">");
        out.println("                  <label for=\"" + id + "\">" + escapeHtml(label) + "</label>");
        out.println("                  <select class=\"aira-select\" id=\"" + id + "\" name=\"" + name + "\">");
        out.println("                    <option value=\"\">Any</option>");
        if (withNone) {
            out.println("                    <option value=\"" + NONE + "\"" + (NONE.equals(selected) ? " selected" : "")
                    + ">Not assigned</option>");
        }
        for (Map.Entry<String, String> option : options.entrySet()) {
            out.println("                    <option value=\"" + escapeHtml(option.getKey()) + "\""
                    + (option.getKey().equals(selected) ? " selected" : "") + ">" + escapeHtml(option.getValue())
                    + "</option>");
        }
        out.println("                  </select>");
        out.println("                </div>");
    }

    // ---------------------------------------------------------------- add a topic

    private void handleCreate(AdminSpacePage page) throws IOException {
        Long spaceId = page.spaceId();
        String topicCode = page.param("topicCode");
        String topicName = page.param("topicName");
        String description = page.param("description");
        String topicSummary = page.param("topicSummary");
        String topicEmoji = page.param("topicEmoji");
        Set<Long> neighborhoodIds = parseIds(page.request.getParameterValues("esNeighborhoodId"));
        String priorityIis = page.param("priorityIis");
        String priorityEhr = page.param("priorityEhr");
        String priorityCdc = page.param("priorityCdc");
        Long stageId = parseLong(page.param("esTopicStageDefinitionId"));
        Long pathId = parseLong(page.param("esTopicPathDefinitionId"));
        String policyStatus = page.param("policyStatus");
        String topicType = page.param("topicType");
        String confluenceUrl = page.param("confluenceUrl");
        String statusRaw = page.param("status");

        try {
            if (!Boolean.TRUE.equals(page.space.getIsActive())) {
                throw new IllegalArgumentException("Only active Topic Spaces may receive new topics.");
            }
            Map<String, Object> fields = new LinkedHashMap<>();
            fields.put("topicCode", topicCode);
            fields.put("topicName", topicName);
            fields.put("description", description);
            fields.put("topicSummary", topicSummary);
            fields.put("searchKeywords", page.param("searchKeywords"));
            fields.put("topicEmoji", topicEmoji);
            fields.put("neighborhoods", neighborhoodNames(spaceId, neighborhoodIds));
            fields.put("priorityIis", priorityIis);
            fields.put("priorityEhr", priorityEhr);
            fields.put("priorityCdc", priorityCdc);
            fields.put("stage", stageName(spaceId, stageId));
            fields.put("path", pathName(spaceId, pathId));
            fields.put("policyStatus", policyStatus);
            fields.put("topicType", topicType);
            fields.put("confluenceUrl", confluenceUrl);
            fields.put("status", statusRaw);
            EsTopic saved = topicEditService.create(page.adminUser, page.space, fields, "WEB").topic();
            page.redirect(AdminSpacesServlet.Tab.TOPICS, null, "created=" + saved.getEsTopicId());
        } catch (Exception ex) {
            EsTopic values = new EsTopic();
            values.setTopicCode(topicCode);
            values.setTopicName(topicName);
            values.setDescription(description);
            values.setTopicSummary(topicSummary);
            values.setTopicEmoji(topicEmoji);
            values.setEsTopicStageDefinitionId(stageId);
            values.setEsTopicPathDefinitionId(pathId);
            values.setPolicyStatus(policyStatus);
            values.setTopicType(topicType);
            values.setConfluenceUrl(confluenceUrl);
            values.setPriorityIis(parseIntOrNull(priorityIis));
            values.setPriorityEhr(parseIntOrNull(priorityEhr));
            values.setPriorityCdc(parseIntOrNull(priorityCdc));
            try {
                values.setStatus(statusRaw == null ? null : EsTopic.EsTopicStatus.valueOf(statusRaw));
            } catch (IllegalArgumentException ignored) {
                values.setStatus(null);
            }
            renderAddForm(page, values, neighborhoodIds, ex.getMessage());
        }
    }

    private void renderAddForm(AdminSpacePage page, EsTopic topic, Set<Long> neighborhoodIds,
            String errorMessage) throws IOException {
        Long spaceId = page.spaceId();
        List<EsNeighborhood> neighborhoods = neighborhoodDao.findAllActiveBySpaceId(spaceId);
        List<EsTopicStageDefinition> stages = stageDao.findAllOrderedBySpaceId(spaceId).stream()
                .filter(s -> Boolean.TRUE.equals(s.getIsActive())).toList();
        List<EsTopicPathDefinition> paths = pathDao.findAllOrderedBySpaceId(spaceId).stream()
                .filter(p -> Boolean.TRUE.equals(p.getIsActive())).toList();
        List<String> policyStatuses = topicDao.findDistinctPolicyStatuses();
        List<String> topicTypes = topicDao.findDistinctTopicTypes();

        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Add Topic</h2>");
            out.println("            <p class=\"aira-meta\">The topic is added to " + escapeHtml(page.spaceName())
                    + ". After it's saved, edit it from its Manage page.</p>");
            printError(out, errorMessage);
            out.println("            <form class=\"aira-form\" action=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.ADD_TOPIC)) + "\" method=\"post\">");
            printInput(out, "topicCode", "Topic Code (required)", topic.getTopicCode(), "text",
                    " required maxlength=\"80\"");
            printInput(out, "topicName", "Topic Name (required)", topic.getTopicName(), "text", " required");
            printTextarea(out, "description", "Description", topic.getDescription(), 5);
            printInput(out, "topicSummary", "Topic Summary (one sentence)", topic.getTopicSummary(), "text",
                    " maxlength=\"300\"");
            printInput(out, "topicEmoji", "Topic Emoji", topic.getTopicEmoji(), "text",
                    " maxlength=\"64\" placeholder=\"e.g. 🧠\"");

            out.println("              <fieldset class=\"aira-field\">");
            out.println("                <legend>Neighborhoods</legend>");
            if (neighborhoods.isEmpty()) {
                out.println("                <p class=\"aira-meta\">This Topic Space has no active neighborhoods. <a"
                        + " class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.NEIGHBORHOODS))
                        + "\">Manage neighborhoods</a></p>");
            }
            for (EsNeighborhood neighborhood : neighborhoods) {
                Long id = neighborhood.getEsNeighborhoodId();
                out.println("                <label class=\"aira-radio\"><input type=\"checkbox\""
                        + " name=\"esNeighborhoodId\" value=\"" + id + "\""
                        + (neighborhoodIds.contains(id) ? " checked" : "") + " /> "
                        + escapeHtml(orEmpty(neighborhood.getNeighborhoodName())) + "</label>");
            }
            out.println("              </fieldset>");

            printInput(out, "priorityIis", "Priority IIS (required)", String.valueOf(orZero(topic.getPriorityIis())),
                    "number", " required");
            printInput(out, "priorityEhr", "Priority EHR (required)", String.valueOf(orZero(topic.getPriorityEhr())),
                    "number", " required");
            printInput(out, "priorityCdc", "Priority CDC (required)", String.valueOf(orZero(topic.getPriorityCdc())),
                    "number", " required");

            Map<String, String> stageOptions = new LinkedHashMap<>();
            stages.forEach(s -> stageOptions.put(String.valueOf(s.getEsTopicStageDefinitionId()),
                    orEmpty(s.getStageName())));
            printSelect(out, "esTopicStageDefinitionId", "Stage", stageOptions,
                    topic.getEsTopicStageDefinitionId() == null ? null
                            : String.valueOf(topic.getEsTopicStageDefinitionId()));
            Map<String, String> pathOptions = new LinkedHashMap<>();
            paths.forEach(p -> pathOptions.put(String.valueOf(p.getEsTopicPathDefinitionId()),
                    orEmpty(p.getPathName())));
            printSelect(out, "esTopicPathDefinitionId", "Advancement Path", pathOptions,
                    topic.getEsTopicPathDefinitionId() == null ? null
                            : String.valueOf(topic.getEsTopicPathDefinitionId()));

            printDatalistInput(out, "policyStatus", "Policy Status", topic.getPolicyStatus(), policyStatuses);
            printDatalistInput(out, "topicType", "Topic Type", topic.getTopicType(), topicTypes);
            printInput(out, "confluenceUrl", "Confluence URL", topic.getConfluenceUrl(), "url", "");

            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"status\">Status (required)</label>");
            out.println("                <select class=\"aira-select\" id=\"status\" name=\"status\" required>");
            for (EsTopic.EsTopicStatus status : EsTopic.EsTopicStatus.values()) {
                out.println("                  <option value=\"" + status.name() + "\""
                        + (topic.getStatus() == status ? " selected" : "") + ">" + status.name() + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");

            out.println("              <p class=\"aira-field-help\">To give this topic a meeting series, start one"
                    + " from <a class=\"aira-inline-link\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.MEETINGS, "new")) + "\">Meeting Series</a> or the"
                    + " topic's edit page after adding it.</p>");

            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Add Topic"
                    + "</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.TOPICS)) + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void printInput(PrintWriter out, String name, String label, String value, String type, String extra) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name + "\" type=\""
                + type + "\"" + extra + " value=\"" + escapeHtml(orEmpty(value)) + "\" />");
        out.println("              </div>");
    }

    private void printTextarea(PrintWriter out, String name, String label, String value, int rows) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"" + name + "\" name=\"" + name
                + "\" rows=\"" + rows + "\">" + escapeHtml(orEmpty(value)) + "</textarea>");
        out.println("              </div>");
    }

    private void printSelect(PrintWriter out, String name, String label, Map<String, String> options,
            String selected) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <select class=\"aira-select\" id=\"" + name + "\" name=\"" + name + "\">");
        out.println("                  <option value=\"\">— Not assigned —</option>");
        for (Map.Entry<String, String> option : options.entrySet()) {
            out.println("                  <option value=\"" + escapeHtml(option.getKey()) + "\""
                    + (option.getKey().equals(selected) ? " selected" : "") + ">" + escapeHtml(option.getValue())
                    + "</option>");
        }
        out.println("                </select>");
        out.println("              </div>");
    }

    private void printDatalistInput(PrintWriter out, String name, String label, String value, List<String> values) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name
                + "\" type=\"text\" list=\"" + name + "List\" value=\"" + escapeHtml(orEmpty(value)) + "\" />");
        out.println("                <datalist id=\"" + name + "List\">");
        for (String option : values) {
            out.println("                  <option value=\"" + escapeHtml(option) + "\" />");
        }
        out.println("                </datalist>");
        out.println("              </div>");
    }

    // ---------------------------------------------------------------- helpers

    private Set<Long> parseIds(String[] values) {
        Set<Long> ids = new LinkedHashSet<>();
        if (values != null) {
            for (String value : values) {
                Long id = parseLong(trimToNull(value));
                if (id != null) {
                    ids.add(id);
                }
            }
        }
        return ids;
    }

    private List<String> neighborhoodNames(Long spaceId, Set<Long> ids) {
        List<String> names = new ArrayList<>();
        Set<Long> found = new LinkedHashSet<>();
        for (EsNeighborhood neighborhood : neighborhoodDao.findAllActiveBySpaceId(spaceId)) {
            if (ids.contains(neighborhood.getEsNeighborhoodId())) {
                names.add(neighborhood.getNeighborhoodName());
                found.add(neighborhood.getEsNeighborhoodId());
            }
        }
        if (found.size() != ids.size()) {
            throw new IllegalArgumentException("Choose only active neighborhoods of this Topic Space.");
        }
        return names;
    }

    private String stageName(Long spaceId, Long stageId) {
        if (stageId == null) {
            return null;
        }
        return stageDao.findAllOrderedBySpaceId(spaceId).stream()
                .filter(s -> stageId.equals(s.getEsTopicStageDefinitionId()))
                .map(EsTopicStageDefinition::getStageName).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Stage must belong to this Topic Space."));
    }

    private String pathName(Long spaceId, Long pathId) {
        if (pathId == null) {
            return null;
        }
        return pathDao.findAllOrderedBySpaceId(spaceId).stream()
                .filter(p -> pathId.equals(p.getEsTopicPathDefinitionId()))
                .map(EsTopicPathDefinition::getPathName).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Advancement Path must belong to this Topic Space."));
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }
}
