package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.activeBadge;
import static org.airahub.interophub.servlet.AdminSpacePage.escapeHtml;
import static org.airahub.interophub.servlet.AdminSpacePage.orEmpty;
import static org.airahub.interophub.servlet.AdminSpacePage.parseIntOrNull;
import static org.airahub.interophub.servlet.AdminSpacePage.parseLong;
import static org.airahub.interophub.servlet.AdminSpacePage.printSuccess;

import java.io.IOException;
import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.model.EsTopicBoardDefinition;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicStageDefinition;
import org.airahub.interophub.service.TopicBoardRules;
import org.airahub.interophub.service.TopicBoardService;

/**
 * Topic Boards inside a Topic Space: {@code /admin/spaces/{code}/boards} lists the space's boards,
 * {@code .../boards/new} adds one and {@code .../boards/{id}} edits one. The board's space is the space in the
 * URL, so its stage and path options are always this space's.
 */
final class AdminSpaceBoardPages implements AdminSpacePage.Handler {

    private static final String NEW = "new";

    private final TopicBoardService topicBoardService = new TopicBoardService();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            renderList(page, page.request.getParameter("saved") != null ? "Topic Board saved." : null);
            return;
        }
        if (NEW.equals(page.rest.get(0))) {
            renderEdit(page, newBoardData(page), true, null, null);
            return;
        }
        TopicBoardService.BoardEditData data = loadInSpace(page, page.rest.get(0));
        if (data == null) {
            page.notFound();
            return;
        }
        String notice = page.request.getParameter("primarySet") != null
                ? "This board is now the primary board for this Topic Space."
                : null;
        renderEdit(page, data, false, null, notice);
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        if (page.rest.isEmpty()) {
            page.notFound();
            return;
        }
        boolean creating = NEW.equals(page.rest.get(0));
        Long boardId = null;
        if (!creating) {
            if (loadInSpace(page, page.rest.get(0)) == null) {
                page.notFound();
                return;
            }
            boardId = parseLong(page.rest.get(0));
        }

        if (!creating && "makePrimary".equalsIgnoreCase(page.param("action"))) {
            try {
                topicBoardService.makePrimaryForSpace(boardId);
                page.redirect(AdminSpacesServlet.Tab.BOARDS, String.valueOf(boardId), "primarySet=1");
            } catch (TopicBoardService.ValidationException ex) {
                renderEdit(page, postedData(page, boardId, creating), creating, ex.getMessage(), null);
            }
            return;
        }

        try {
            TopicBoardService.BoardEditData posted = postedData(page, boardId, creating);
            EsTopicBoardDefinition board = posted.board();
            EsTopicBoardDefinition saved = topicBoardService.saveBoard(new TopicBoardService.BoardSaveRequest(
                    boardId, board.getBoardCode(), board.getBoardName(), board.getBoardDescription(), page.spaceId(),
                    board.getCuratorTopicId(), Boolean.TRUE.equals(board.getShowUnassignedStage()),
                    Boolean.TRUE.equals(board.getShowUnassignedPath()), Boolean.TRUE.equals(board.getIsActive()),
                    posted.selectedStageOrder(), posted.selectedPathOrder()), creating);
            page.redirect(AdminSpacesServlet.Tab.BOARDS, null, "saved=1&board=" + saved.getEsTopicBoardDefinitionId());
        } catch (TopicBoardService.ValidationException ex) {
            renderEdit(page, postedData(page, boardId, creating), creating, ex.getMessage(), null);
        }
    }

    // ---------------------------------------------------------------- data

    /** A board's edit data, if the board exists and belongs to this space. */
    private TopicBoardService.BoardEditData loadInSpace(AdminSpacePage page, String idPart) {
        Long boardId = parseLong(idPart);
        if (boardId == null) {
            return null;
        }
        try {
            TopicBoardService.BoardEditData data = topicBoardService.loadBoardEditData(boardId);
            return page.spaceId().equals(data.board().getEsTopicSpaceId()) ? data : null;
        } catch (TopicBoardService.ValidationException ex) {
            return null;
        }
    }

    private TopicBoardService.BoardEditData newBoardData(AdminSpacePage page) {
        TopicBoardService.BoardEditData blank = topicBoardService.loadBoardEditData(null);
        blank.board().setEsTopicSpaceId(page.spaceId());
        return new TopicBoardService.BoardEditData(blank.board(), blank.topicSpaces(), blank.curatorCandidates(),
                topicBoardService.loadOptions(page.spaceId()), Map.of(), Map.of());
    }

    /** The posted form as edit data, with stage and path choices limited to this space's active ones. */
    private TopicBoardService.BoardEditData postedData(AdminSpacePage page, Long boardId, boolean creating) {
        TopicBoardService.BoardEditData base = creating ? newBoardData(page)
                : topicBoardService.loadBoardEditData(boardId);
        EsTopicBoardDefinition board = base.board();
        board.setBoardName(page.param("boardName"));
        board.setBoardDescription(page.param("boardDescription"));
        if (creating) {
            board.setBoardCode(page.param("boardCode"));
        }
        board.setEsTopicSpaceId(page.spaceId());
        board.setCuratorTopicId(parseLong(page.param("curatorTopicId")));
        board.setShowUnassignedStage(page.request.getParameter("showUnassignedStage") != null);
        board.setShowUnassignedPath(page.request.getParameter("showUnassignedPath") != null);
        board.setIsActive(page.request.getParameter("isActive") != null);

        TopicBoardService.OptionsBundle options = topicBoardService.loadOptions(page.spaceId());
        Set<Long> stageIds = TopicBoardRules.filterCompatibleDefinitionIds(
                parseIdSet(page.request.getParameterValues("stageId")), options.activeStageIds());
        Set<Long> pathIds = TopicBoardRules.filterCompatibleDefinitionIds(
                parseIdSet(page.request.getParameterValues("pathId")), options.activePathIds());
        return new TopicBoardService.BoardEditData(board, base.topicSpaces(), base.curatorCandidates(), options,
                orderMap(stageIds, "stageOrder_", page), orderMap(pathIds, "pathOrder_", page));
    }

    private Map<Long, Integer> orderMap(Set<Long> ids, String prefix, AdminSpacePage page) {
        Map<Long, Integer> result = new LinkedHashMap<>();
        for (Long id : ids) {
            Integer order = parseIntOrNull(page.request.getParameter(prefix + id));
            result.put(id, order == null ? 0 : order);
        }
        return result;
    }

    private Set<Long> parseIdSet(String[] values) {
        if (values == null) {
            return Set.of();
        }
        return Arrays.stream(values).map(AdminSpacePage::parseLong).filter(Objects::nonNull)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    // ---------------------------------------------------------------- pages

    private void renderList(AdminSpacePage page, String message) throws IOException {
        List<TopicBoardService.AdminBoardRow> rows = topicBoardService.listBoardDefinitionsForSpace(page.spaceId());
        Long primaryId = page.space.getPrimaryEsTopicBoardDefinitionId();
        String contextPath = page.contextPath();
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Topic Boards</h2>");
            out.println("            <p class=\"aira-meta\">Board layouts of this Topic Space's stages and paths, each"
                    + " at its own link. The primary board is shown on the Topic Space overview page.</p>");
            printSuccess(out, message);
            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Board Name</th><th>Board Code</th><th>Curator Topic</th>"
                    + "<th>Primary</th><th>Active</th><th>View</th></tr></thead>");
            out.println("              <tbody>");
            for (TopicBoardService.AdminBoardRow row : rows) {
                boolean primary = row.boardDefinitionId().equals(primaryId);
                out.println("                <tr>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(AdminSpacesServlet.Tab.BOARDS, String.valueOf(row.boardDefinitionId())))
                        + "\">" + escapeHtml(row.boardName()) + "</a></td>");
                out.println("                  <td>" + escapeHtml(row.boardCode()) + "</td>");
                out.println("                  <td>" + escapeHtml(row.curatorTopicName()) + "</td>");
                out.println("                  <td>" + (primary ? "<span class=\"aira-badge aira-badge--success\">"
                        + "Primary</span>" : "") + "</td>");
                out.println("                  <td>" + activeBadge(row.active()) + "</td>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\"" + contextPath + "/es/board/"
                        + URLEncoder.encode(row.boardCode(), StandardCharsets.UTF_8).replace("+", "%20")
                        + "\" target=\"_blank\" rel=\"noopener\">Open</a></td>");
                out.println("                </tr>");
            }
            if (rows.isEmpty()) {
                out.println("                <tr><td colspan=\"6\">No Topic Boards in this Topic Space yet.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.BOARDS, NEW)) + "\">Add Topic Board</a>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private void renderEdit(AdminSpacePage page, TopicBoardService.BoardEditData data, boolean creating,
            String errorMessage, String noticeMessage) throws IOException {
        EsTopicBoardDefinition board = data.board();
        Long boardId = board.getEsTopicBoardDefinitionId();
        boolean isPrimary = !creating && boardId != null
                && boardId.equals(page.space.getPrimaryEsTopicBoardDefinitionId());
        String leaf = creating ? "Add Topic Board" : orEmpty(board.getBoardName());
        String action = page.href(AdminSpacesServlet.Tab.BOARDS, creating ? NEW : String.valueOf(boardId));

        page.render(leaf, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(creating ? "Add Topic Board"
                    : "Edit Topic Board") + "</h2>");
            out.println("            <p class=\"aira-meta\">Choose which of this Topic Space's stages and paths the"
                    + " board shows, and in what order.</p>");
            if (errorMessage != null && !errorMessage.isBlank()) {
                out.println("            <div class=\"aira-alert aira-alert--danger\"><p>" + escapeHtml(errorMessage)
                        + "</p></div>");
            }
            printSuccess(out, noticeMessage);

            out.println("            <form class=\"aira-form\" method=\"post\" action=\"" + escapeHtml(action) + "\">");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"boardName\">Board name</label>");
            out.println("                <input class=\"aira-input\" id=\"boardName\" name=\"boardName\" required"
                    + " value=\"" + escapeHtml(orEmpty(board.getBoardName())) + "\" />");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"boardCode\">Board code</label>");
            if (creating) {
                out.println("                <input class=\"aira-input\" id=\"boardCode\" name=\"boardCode\" required"
                        + " value=\"" + escapeHtml(orEmpty(board.getBoardCode())) + "\" />");
            } else {
                out.println("                <input class=\"aira-input\" id=\"boardCode\" value=\""
                        + escapeHtml(orEmpty(board.getBoardCode())) + "\" readonly aria-readonly=\"true\" />");
                out.println("                <p class=\"aira-field-help\">Board code is stable and used in saved"
                        + " links.</p>");
            }
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"boardDescription\">Description</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"boardDescription\""
                    + " name=\"boardDescription\" rows=\"3\">" + escapeHtml(orEmpty(board.getBoardDescription()))
                    + "</textarea>");
            out.println("              </div>");

            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"curatorTopicId\">Curator topic (optional)</label>");
            out.println("                <select class=\"aira-select\" id=\"curatorTopicId\" name=\"curatorTopicId\">");
            out.println("                  <option value=\"\">- None -</option>");
            for (EsTopic topic : data.curatorCandidates()) {
                if (topic.getEsTopicId() == null) {
                    continue;
                }
                boolean selected = topic.getEsTopicId().equals(board.getCuratorTopicId());
                out.println("                  <option value=\"" + topic.getEsTopicId() + "\""
                        + (selected ? " selected" : "") + ">" + escapeHtml(orEmpty(topic.getTopicName()))
                        + "</option>");
            }
            out.println("                </select>");
            out.println("              </div>");

            printCheckbox(out, "showUnassignedStage", board.getShowUnassignedStage(), "Show Not assigned stage");
            printCheckbox(out, "showUnassignedPath", board.getShowUnassignedPath(), "Show Not assigned path");
            printCheckbox(out, "isActive", board.getIsActive(), "Active");

            out.println("              <section class=\"aira-panel\">");
            out.println("                <h3 class=\"aira-subsection-title\">Included stages</h3>");
            renderStageOptions(out, data.options().activeStages(), data.selectedStageOrder());
            out.println("              </section>");
            out.println("              <section class=\"aira-panel\">");
            out.println("                <h3 class=\"aira-subsection-title\">Included paths</h3>");
            renderPathOptions(out, data.options().activePaths(), data.selectedPathOrder());
            out.println("              </section>");

            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">Save Board"
                    + "</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(AdminSpacesServlet.Tab.BOARDS)) + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");

            if (!creating) {
                out.println("            <section class=\"aira-panel\">");
                out.println("              <h3 class=\"aira-subsection-title\">Primary board</h3>");
                if (isPrimary) {
                    out.println("              <p class=\"aira-meta\">This is the primary board shown on the Topic"
                            + " Space overview page.</p>");
                } else {
                    out.println("              <p class=\"aira-meta\">Show this board on the Topic Space overview page"
                            + " instead of whichever board is primary now.</p>");
                    out.println("              <form method=\"post\" action=\"" + escapeHtml(action) + "\">");
                    out.println("                <button class=\"aira-button aira-button--secondary\" type=\"submit\""
                            + " name=\"action\" value=\"makePrimary\">Make primary board for this Topic Space"
                            + "</button>");
                    out.println("              </form>");
                }
                out.println("            </section>");
            }
            out.println("          </section>");
        });
    }

    private void printCheckbox(PrintWriter out, String name, Boolean checked, String label) {
        out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"" + name + "\""
                + (Boolean.TRUE.equals(checked) ? " checked" : "") + " /> " + escapeHtml(label) + "</label>");
    }

    private void renderStageOptions(PrintWriter out, List<EsTopicStageDefinition> stages,
            Map<Long, Integer> selectedOrder) {
        if (stages.isEmpty()) {
            out.println("                <p class=\"aira-meta\">This Topic Space has no active stages.</p>");
            return;
        }
        printOptionsHeader(out, "Stage");
        for (EsTopicStageDefinition stage : stages) {
            printOptionRow(out, "stage", stage.getEsTopicStageDefinitionId(), stage.getStageName(),
                    stage.getDisplayOrder(), selectedOrder);
        }
        printOptionsFooter(out);
    }

    private void renderPathOptions(PrintWriter out, List<EsTopicPathDefinition> paths,
            Map<Long, Integer> selectedOrder) {
        if (paths.isEmpty()) {
            out.println("                <p class=\"aira-meta\">This Topic Space has no active paths.</p>");
            return;
        }
        printOptionsHeader(out, "Path");
        for (EsTopicPathDefinition path : paths) {
            printOptionRow(out, "path", path.getEsTopicPathDefinitionId(), path.getPathName(), path.getDisplayOrder(),
                    selectedOrder);
        }
        printOptionsFooter(out);
    }

    private void printOptionsHeader(PrintWriter out, String label) {
        out.println("                <div class=\"aira-table-wrap\">");
        out.println("                <table class=\"aira-table\">");
        out.println("                  <thead><tr><th>Include</th><th>" + label + "</th><th>Order</th></tr></thead>");
        out.println("                  <tbody>");
    }

    private void printOptionRow(PrintWriter out, String prefix, Long id, String name, Integer defaultOrder,
            Map<Long, Integer> selectedOrder) {
        boolean selected = selectedOrder.containsKey(id);
        int order = selectedOrder.getOrDefault(id, defaultOrder == null ? 0 : defaultOrder);
        out.println("                    <tr>");
        out.println("                      <td><input type=\"checkbox\" name=\"" + prefix + "Id\" value=\"" + id + "\""
                + (selected ? " checked" : "") + " aria-label=\"Include " + escapeHtml(orEmpty(name)) + "\" /></td>");
        out.println("                      <td>" + escapeHtml(orEmpty(name)) + "</td>");
        out.println("                      <td><input class=\"aira-input\" type=\"number\" name=\"" + prefix + "Order_"
                + id + "\" value=\"" + order + "\" aria-label=\"Order of " + escapeHtml(orEmpty(name)) + "\" /></td>");
        out.println("                    </tr>");
    }

    private void printOptionsFooter(PrintWriter out) {
        out.println("                  </tbody>");
        out.println("                </table>");
        out.println("                </div>");
    }
}
