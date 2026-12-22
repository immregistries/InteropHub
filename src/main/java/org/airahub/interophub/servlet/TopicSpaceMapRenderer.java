package org.airahub.interophub.servlet;

import java.io.PrintWriter;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceGroup;

/**
 * The map of Topic Spaces on the home page: a colored region per space group, holding a card per space
 * (the shared {@code aira-map} component; the page also needs {@code AiraDefaults.MAP_SCRIPT_PATH}).
 */
final class TopicSpaceMapRenderer {

    /** Region colors in aira-web: {@code aira-map__region--1} to {@code --6}. */
    private static final int REGION_COLORS = 6;

    private static final String PRIVATE_LOCK = " <svg class=\"aira-map-card__lock\" viewBox=\"0 0 16 16\""
            + " fill=\"currentColor\" aria-hidden=\"true\">"
            + "<path d=\"M4 7V5a4 4 0 0 1 8 0v2h1v8H3V7h1zm2 0h4V5a2 2 0 0 0-4 0v2z\"/></svg>"
            + "<span class=\"aira-visually-hidden\">Private</span>";

    private TopicSpaceMapRenderer() {
    }

    /**
     * @param sections the viewer's spaces from {@link WelcomeServlet#spaceSections}; a section with no name
     *                 is shown as cards alone, without a region
     * @param groups   every space group in order, so a group has the same color whoever is looking
     */
    static void render(PrintWriter out, String contextPath, List<AdminSpacesServlet.SpaceSection> sections,
            List<EsTopicSpaceGroup> groups) {
        if (sections.isEmpty()) {
            out.println("            <p class=\"aira-meta\">No Topic Spaces are currently available.</p>");
            return;
        }
        if (sections.size() == 1 && sections.get(0).name() == null) {
            renderCards(out, contextPath, sections.get(0).spaces());
            return;
        }
        out.println("            <div class=\"aira-map\">");
        for (int i = 0; i < sections.size(); i++) {
            AdminSpacesServlet.SpaceSection section = sections.get(i);
            String titleId = "space-group-" + (i + 1);
            out.println("            <section class=\"aira-map__region" + colorModifier(section.name(), groups)
                    + "\" style=\"--aira-map-span: " + section.spaces().size() + "\" aria-labelledby=\"" + titleId
                    + "\">");
            out.println("              <h3 class=\"aira-map__title\" id=\"" + titleId + "\">"
                    + escapeHtml(section.name()) + "</h3>");
            renderCards(out, contextPath, section.spaces());
            out.println("            </section>");
        }
        out.println("            </div>");
    }

    /** The group's color by its place in the full group list; none (gray) for spaces with no group. */
    private static String colorModifier(String groupName, List<EsTopicSpaceGroup> groups) {
        for (int i = 0; i < groups.size(); i++) {
            if (groups.get(i).getGroupName().equals(groupName)) {
                return " aira-map__region--" + (i % REGION_COLORS + 1);
            }
        }
        return "";
    }

    private static void renderCards(PrintWriter out, String contextPath, List<EsTopicSpace> spaces) {
        out.println("              <div class=\"aira-map__cards\">");
        for (EsTopicSpace space : spaces) {
            String id = "space-" + space.getEsTopicSpaceId();
            String description = space.getDescription() == null ? "" : escapeHtml(space.getDescription().trim());
            boolean isPrivate = space.getVisibility() == EsTopicSpace.Visibility.PRIVATE;
            out.println("                <a class=\"aira-map-card\" href=\"" + spaceHref(contextPath, space)
                    + "\" aria-labelledby=\"" + id + "-title\""
                    + (description.isEmpty() ? "" : " aria-describedby=\"" + id + "-description\"") + ">"
                    + "<span class=\"aira-map-card__title\" id=\"" + id + "-title\">"
                    + escapeHtml(space.getSpaceName()) + (isPrivate ? PRIVATE_LOCK : "") + "</span>"
                    + (description.isEmpty() ? ""
                            : "<span class=\"aira-map-card__description\" id=\"" + id + "-description\">"
                                    + description + "</span><span class=\"aira-map-card__popover\" aria-hidden=\"true\">"
                                    + description + "</span>")
                    + "</a>");
        }
        out.println("              </div>");
    }

    private static String spaceHref(String contextPath, EsTopicSpace space) {
        return contextPath + "/spaces/"
                + URLEncoder.encode(space.getSpaceCode(), StandardCharsets.UTF_8).replace("+", "%20") + "/topics";
    }

    private static String escapeHtml(String value) {
        return value == null ? ""
                : value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }
}
