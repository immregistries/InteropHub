package org.airahub.interophub.servlet;

import static org.airahub.interophub.servlet.AdminSpacePage.activeBadge;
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
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import org.airahub.interophub.dao.EsTopicSpaceDao;

/**
 * Neighborhoods, Stages and Advancement Paths inside a Topic Space, drawn by one set of pages:
 * <ul>
 * <li>{@code /admin/spaces/{code}/{tab}}: the list, the concept text (stages and paths) and the bulk load;</li>
 * <li>{@code .../{tab}/new}: add one;</li>
 * <li>{@code .../{tab}/{id}}: details; {@code .../{tab}/{id}/edit}: edit.</li>
 * </ul>
 * The space comes from the URL: forms never ask for it, and an item can't be moved to another space here.
 *
 * @param <T> the entity, described by {@link SpaceStructureKind}
 */
final class AdminSpaceStructurePages<T> implements AdminSpacePage.Handler {

    private static final String NEW = "new";
    private static final String EDIT = "edit";

    private final SpaceStructureKind<T> kind;
    private final EsTopicSpaceDao topicSpaceDao = new EsTopicSpaceDao();

    AdminSpaceStructurePages(SpaceStructureKind<T> kind) {
        this.kind = kind;
    }

    // ---------------------------------------------------------------- GET

    @Override
    public void get(AdminSpacePage page) throws IOException {
        List<String> rest = page.rest;
        if (rest.isEmpty()) {
            renderList(page, listMessage(page), null, false);
            return;
        }
        if (rest.size() == 1 && NEW.equals(rest.get(0))) {
            T blank = kind.factory.get();
            kind.setSpaceId.accept(blank, page.spaceId());
            kind.setActive.accept(blank, Boolean.TRUE);
            kind.setDisplayOrder.accept(blank, nextDisplayOrder(page.spaceId()));
            renderForm(page, blank, true, null);
            return;
        }
        T item = findInSpace(page, rest.get(0));
        if (item == null) {
            page.notFound();
            return;
        }
        if (rest.size() == 2) {
            if (!EDIT.equals(rest.get(1))) {
                page.notFound();
                return;
            }
            renderForm(page, item, false, null);
            return;
        }
        renderDetails(page, item);
    }

    private String listMessage(AdminSpacePage page) {
        if (page.request.getParameter("saved") != null) {
            return kind.singular + " saved.";
        }
        if (page.request.getParameter("bulkSaved") != null) {
            Integer count = parseIntOrNull(page.request.getParameter("count"));
            return count == null ? kind.singular + " block imported."
                    : count + " " + (count == 1 ? kind.singularLower() : kind.pluralLower()) + " imported.";
        }
        if (page.request.getParameter("conceptSaved") != null) {
            return kind.singular + " meaning saved.";
        }
        return null;
    }

    // ---------------------------------------------------------------- POST

    @Override
    public void post(AdminSpacePage page) throws IOException {
        List<String> rest = page.rest;
        if (rest.isEmpty()) {
            String action = page.param("action");
            if ("bulkUpsert".equalsIgnoreCase(action)) {
                handleBulkUpsert(page);
                return;
            }
            if ("saveConceptDescription".equalsIgnoreCase(action) && kind.concept != null) {
                kind.concept.setter().accept(page.space, page.param("conceptDescription"));
                topicSpaceDao.saveOrUpdate(page.space);
                page.redirect(kind.tab, null, "conceptSaved=1");
                return;
            }
            page.notFound();
            return;
        }
        if (rest.size() == 1 && NEW.equals(rest.get(0))) {
            handleSave(page, kind.factory.get(), true);
            return;
        }
        T item = findInSpace(page, rest.get(0));
        if (item == null || (rest.size() == 2 && !EDIT.equals(rest.get(1)))) {
            page.notFound();
            return;
        }
        handleSave(page, item, false);
    }

    private void handleSave(AdminSpacePage page, T item, boolean creating) throws IOException {
        String code = page.param("code");
        String name = page.param("name");
        String description = page.param("description");
        String displayOrderRaw = page.param("displayOrder");
        boolean isActive = page.request.getParameter("isActive") != null;
        Long spaceId = page.spaceId();
        try {
            if (creating) {
                requireActiveSpace(page);
            }
            String normalizedName = required(name, kind.singular + " name");
            if (kind.store.findByNameInSpaceExcludingId(normalizedName, spaceId, creating ? null : kind.id.apply(item))
                    .isPresent()) {
                throw new IllegalArgumentException(kind.singular + " name must be unique within this Topic Space.");
            }
            Integer displayOrder = parseIntOrNull(required(displayOrderRaw, "Display order"));
            if (displayOrder == null) {
                throw new IllegalArgumentException("Display order must be a valid number.");
            }
            kind.setSpaceId.accept(item, spaceId);
            kind.setCode.accept(item, required(code, kind.singular + " code"));
            kind.setName.accept(item, normalizedName);
            kind.setDescription.accept(item, description);
            kind.setDisplayOrder.accept(item, displayOrder);
            kind.setActive.accept(item, isActive);
            kind.onCreate.accept(item, page.adminUser.getUserId());
            kind.store.save(item);
            page.redirect(kind.tab, null, "saved=1");
        } catch (IllegalArgumentException ex) {
            kind.setCode.accept(item, code);
            kind.setName.accept(item, name);
            kind.setDescription.accept(item, description);
            kind.setDisplayOrder.accept(item, parseIntOrNull(displayOrderRaw));
            kind.setActive.accept(item, isActive);
            renderForm(page, item, creating, ex.getMessage());
        }
    }

    /**
     * Each line is {@code Name: Description}. A name already in the space gets the new description (and is made
     * active); a new name is added at the end with a generated code.
     */
    private void handleBulkUpsert(AdminSpacePage page) throws IOException {
        String block = page.request.getParameter("bulkBlock");
        if (trimToNull(block) == null) {
            renderList(page, "Paste at least one " + kind.singularLower() + " line to import.", block, true);
            return;
        }
        try {
            requireActiveSpace(page);
        } catch (IllegalArgumentException ex) {
            renderList(page, ex.getMessage(), block, true);
            return;
        }

        List<Line> lines;
        try {
            lines = parseBlock(block, kind.singular);
        } catch (IllegalArgumentException ex) {
            renderList(page, ex.getMessage(), block, true);
            return;
        }

        Long spaceId = page.spaceId();
        Set<String> usedCodes = new HashSet<>();
        int nextDisplayOrder = 0;
        for (T existing : kind.store.findAllBySpace(spaceId)) {
            String existingCode = trimToNull(kind.code.apply(existing));
            if (existingCode != null) {
                usedCodes.add(existingCode.toLowerCase(Locale.ROOT));
            }
            Integer order = kind.displayOrder.apply(existing);
            if (order != null && order >= nextDisplayOrder) {
                nextDisplayOrder = order + 1;
            }
        }

        for (Line line : lines) {
            T item = kind.store.findByNameInSpace(line.name(), spaceId).orElse(null);
            if (item == null) {
                item = kind.factory.get();
                kind.setSpaceId.accept(item, spaceId);
                kind.setDisplayOrder.accept(item, nextDisplayOrder++);
            }
            kind.setName.accept(item, line.name());
            kind.setDescription.accept(item, line.description());
            kind.setActive.accept(item, Boolean.TRUE);
            if (trimToNull(kind.code.apply(item)) == null) {
                kind.setCode.accept(item, generateUniqueCode(line.name(), kind.singularLower(), usedCodes));
            }
            if (kind.displayOrder.apply(item) == null) {
                kind.setDisplayOrder.accept(item, nextDisplayOrder++);
            }
            kind.onCreate.accept(item, page.adminUser.getUserId());
            kind.store.save(item);
        }
        page.redirect(kind.tab, null, "bulkSaved=1&count=" + lines.size());
    }

    /** One line of a bulk block. */
    record Line(String name, String description) {
    }

    /** Parses a bulk block; blank lines are skipped. Throws with the problem line when a line has no name. */
    static List<Line> parseBlock(String block, String singular) {
        java.util.ArrayList<Line> lines = new java.util.ArrayList<>();
        for (String raw : block.split("\\r?\\n")) {
            String line = trimToNull(raw);
            if (line == null) {
                continue;
            }
            int colon = line.indexOf(':');
            if (colon <= 0) {
                throw new IllegalArgumentException("Each line must use '" + singular
                        + ": Description' format. Problem line: " + line);
            }
            String name = trimToNull(line.substring(0, colon));
            if (name == null) {
                throw new IllegalArgumentException(singular + " name is required on every line.");
            }
            lines.add(new Line(name, trimToNull(line.substring(colon + 1))));
        }
        return lines;
    }

    static String generateUniqueCode(String name, String fallback, Set<String> usedCodes) {
        String base = name == null ? fallback
                : name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("(^-+|-+$)", "");
        if (base.isBlank()) {
            base = fallback.replaceAll("[^a-z0-9]+", "-");
        }
        if (base.length() > 70) {
            base = base.substring(0, 70);
        }
        String candidate = base;
        int suffix = 2;
        while (usedCodes.contains(candidate.toLowerCase(Locale.ROOT))) {
            String suffixText = "-" + suffix;
            candidate = base.length() + suffixText.length() > 80
                    ? base.substring(0, 80 - suffixText.length()) + suffixText
                    : base + suffixText;
            suffix++;
        }
        usedCodes.add(candidate.toLowerCase(Locale.ROOT));
        return candidate;
    }

    // ---------------------------------------------------------------- pages

    private void renderList(AdminSpacePage page, String message, String bulkBlock, boolean isError)
            throws IOException {
        Long spaceId = page.spaceId();
        List<T> items = kind.store.findAllBySpace(spaceId);
        Map<Long, Long> usageCounts = kind.store.usageCounts();

        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(kind.plural) + "</h2>");
            if (isError) {
                printError(out, message);
            } else {
                printSuccess(out, message);
            }

            out.println("            <div class=\"aira-table-wrap\">");
            out.println("            <table class=\"aira-table\">");
            out.println("              <thead><tr><th>Name</th><th>Code</th><th>Display Order</th><th>Active</th>"
                    + "<th>" + escapeHtml(kind.usageLabel) + "</th></tr></thead>");
            out.println("              <tbody>");
            for (T item : items) {
                Long itemId = kind.id.apply(item);
                out.println("                <tr>");
                out.println("                  <td><a class=\"aira-inline-link\" href=\""
                        + escapeHtml(page.href(kind.tab, String.valueOf(itemId))) + "\">"
                        + escapeHtml(orEmpty(kind.name.apply(item))) + "</a></td>");
                out.println("                  <td>" + escapeHtml(orEmpty(kind.code.apply(item))) + "</td>");
                out.println("                  <td>" + orZero(kind.displayOrder.apply(item)) + "</td>");
                out.println("                  <td>" + activeBadge(Boolean.TRUE.equals(kind.active.apply(item)))
                        + "</td>");
                out.println("                  <td>" + usageCounts.getOrDefault(itemId, 0L) + "</td>");
                out.println("                </tr>");
            }
            if (items.isEmpty()) {
                out.println("                <tr><td colspan=\"5\">No " + escapeHtml(kind.pluralLower())
                        + " in this Topic Space yet.</td></tr>");
            }
            out.println("              </tbody>");
            out.println("            </table>");
            out.println("            </div>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--primary\" href=\""
                    + escapeHtml(page.href(kind.tab, NEW)) + "\">Add " + escapeHtml(kind.singular) + "</a>");
            out.println("            </div>");
            out.println("          </section>");

            if (kind.concept != null) {
                renderConcept(out, page);
            }

            out.println("          <section class=\"aira-panel\">");
            out.println("            <h3 class=\"aira-subsection-title\">Bulk Load " + escapeHtml(kind.plural)
                    + "</h3>");
            out.println("            <p class=\"aira-meta\">Paste one " + escapeHtml(kind.singularLower())
                    + " per line as <strong>Name: Description</strong>. A name already in this Topic Space gets the"
                    + " new description; a new name is added at the end.</p>");
            out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(page.href(kind.tab))
                    + "\" method=\"post\">");
            out.println("              <input type=\"hidden\" name=\"action\" value=\"bulkUpsert\" />");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"bulkBlock\">" + escapeHtml(kind.singular) + " block</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"bulkBlock\" name=\"bulkBlock\""
                    + " rows=\"8\" placeholder=\"" + escapeHtml(kind.bulkPlaceholder) + "\">"
                    + escapeHtml(orEmpty(bulkBlock)) + "</textarea>");
            out.println("              </div>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--secondary\" type=\"submit\">"
                    + "Import " + escapeHtml(kind.singular) + " Block</button>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void renderConcept(PrintWriter out, AdminSpacePage page) {
        String current = trimToNull(kind.concept.getter().apply(page.space));
        out.println("          <section class=\"aira-panel\">");
        out.println("            <h3 class=\"aira-subsection-title\">What \"" + escapeHtml(kind.singular)
                + "\" Means in This Topic Space</h3>");
        out.println("            <p class=\"aira-meta\">" + (current == null
                ? "No custom meaning set. The standard description (shown greyed out) is used instead."
                : "Custom meaning set for this Topic Space.") + "</p>");
        out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(page.href(kind.tab))
                + "\" method=\"post\">");
        out.println("              <input type=\"hidden\" name=\"action\" value=\"saveConceptDescription\" />");
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"conceptDescription\">" + escapeHtml(kind.singular)
                + " meaning (leave blank to use the standard description)</label>");
        out.println("                <textarea class=\"aira-textarea\" id=\"conceptDescription\""
                + " name=\"conceptDescription\" rows=\"3\" placeholder=\""
                + escapeHtml(kind.concept.defaultText()) + "\">" + escapeHtml(orEmpty(current)) + "</textarea>");
        out.println("              </div>");
        out.println("              <div class=\"aira-action-group\">");
        out.println("                <button class=\"aira-button aira-button--secondary\" type=\"submit\">Save "
                + escapeHtml(kind.singular) + " Meaning</button>");
        out.println("              </div>");
        out.println("            </form>");
        out.println("          </section>");
    }

    private void renderDetails(AdminSpacePage page, T item) throws IOException {
        Long itemId = kind.id.apply(item);
        long usage = kind.store.usageCounts().getOrDefault(itemId, 0L);
        String name = orEmpty(kind.name.apply(item));
        page.render(name, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(name) + "</h2>");
            out.println("            <p><strong>Code:</strong> " + escapeHtml(orEmpty(kind.code.apply(item))) + "</p>");
            out.println("            <p><strong>Description:</strong> "
                    + escapeHtml(orEmpty(kind.description.apply(item))) + "</p>");
            out.println("            <p><strong>Display Order:</strong> " + orZero(kind.displayOrder.apply(item))
                    + "</p>");
            out.println("            <p><strong>Active:</strong> "
                    + activeBadge(Boolean.TRUE.equals(kind.active.apply(item))) + "</p>");
            out.println("            <p><strong>" + escapeHtml(kind.usageLabel) + ":</strong> " + usage + "</p>");
            out.println("            <div class=\"aira-action-group\">");
            out.println("              <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(page.href(kind.tab, itemId + "/" + EDIT)) + "\">Edit "
                    + escapeHtml(kind.singular) + "</a>");
            out.println("            </div>");
            out.println("          </section>");
        });
    }

    private void renderForm(AdminSpacePage page, T item, boolean creating, String errorMessage) throws IOException {
        Long itemId = kind.id.apply(item);
        String leaf = creating ? "Add " + kind.singular : "Edit " + orEmpty(kind.name.apply(item));
        String action = creating ? page.href(kind.tab, NEW) : page.href(kind.tab, itemId + "/" + EDIT);
        page.render(leaf, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">" + escapeHtml(leaf) + "</h2>");
            printError(out, errorMessage);
            out.println("            <form class=\"aira-form\" action=\"" + escapeHtml(action) + "\" method=\"post\">");
            printTextField(out, "name", kind.singular + " Name (required)", kind.name.apply(item), true);
            printTextField(out, "code", kind.singular + " Code (required)", kind.code.apply(item), true);
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"description\">Description</label>");
            out.println("                <textarea class=\"aira-textarea\" id=\"description\" name=\"description\""
                    + " rows=\"5\">" + escapeHtml(orEmpty(kind.description.apply(item))) + "</textarea>");
            out.println("              </div>");
            out.println("              <div class=\"aira-field\">");
            out.println("                <label for=\"displayOrder\">Display Order (required)</label>");
            out.println("                <input class=\"aira-input\" id=\"displayOrder\" name=\"displayOrder\""
                    + " type=\"number\" required value=\"" + orZero(kind.displayOrder.apply(item)) + "\" />");
            out.println("              </div>");
            out.println("              <label class=\"aira-radio\"><input type=\"checkbox\" name=\"isActive\""
                    + (Boolean.TRUE.equals(kind.active.apply(item)) ? " checked" : "") + " /> Active</label>");
            out.println("              <div class=\"aira-action-group\">");
            out.println("                <button class=\"aira-button aira-button--primary\" type=\"submit\">"
                    + (creating ? "Add " + escapeHtml(kind.singular) : "Save") + "</button>");
            out.println("                <a class=\"aira-button aira-button--secondary\" href=\""
                    + escapeHtml(creating ? page.href(kind.tab) : page.href(kind.tab, String.valueOf(itemId)))
                    + "\">Cancel</a>");
            out.println("              </div>");
            out.println("            </form>");
            out.println("          </section>");
        });
    }

    private void printTextField(PrintWriter out, String name, String label, String value, boolean isRequired) {
        out.println("              <div class=\"aira-field\">");
        out.println("                <label for=\"" + name + "\">" + escapeHtml(label) + "</label>");
        out.println("                <input class=\"aira-input\" id=\"" + name + "\" name=\"" + name
                + "\" type=\"text\"" + (isRequired ? " required" : "") + " value=\"" + escapeHtml(orEmpty(value))
                + "\" />");
        out.println("              </div>");
    }

    // ---------------------------------------------------------------- helpers

    /** The item named by a path part, if it exists and belongs to this space. */
    private T findInSpace(AdminSpacePage page, String idPart) {
        Long itemId = parseLong(idPart);
        if (itemId == null) {
            return null;
        }
        T item = kind.store.findById(itemId).orElse(null);
        if (item == null || !page.spaceId().equals(kind.spaceId.apply(item))) {
            return null;
        }
        return item;
    }

    private int nextDisplayOrder(Long spaceId) {
        int next = 0;
        for (T existing : kind.store.findAllBySpace(spaceId)) {
            Integer order = kind.displayOrder.apply(existing);
            if (order != null && order >= next) {
                next = order + 1;
            }
        }
        return next;
    }

    private void requireActiveSpace(AdminSpacePage page) {
        if (!Boolean.TRUE.equals(page.space.getIsActive())) {
            throw new IllegalArgumentException("Only active Topic Spaces may receive new " + kind.pluralLower() + ".");
        }
    }

    private static int orZero(Integer value) {
        return value == null ? 0 : value;
    }
}
