package org.airahub.interophub.servlet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.List;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicSpaceGroup;
import org.junit.jupiter.api.Test;

class WelcomeServletTest {

    private final List<EsTopicSpaceGroup> groups = List.of(group(1L, "About AIRA"), group(2L, "Direction"),
            group(3L, "Programs & Services"));

    @Test
    void listsSpacesByGroupWithUngroupedOnesLastAsOther() {
        EsTopicSpace loose = space("loose", null);
        EsTopicSpace standards = space("standards", 3L);
        EsTopicSpace about = space("about", 1L);

        var sections = WelcomeServlet.spaceSections(groups, List.of(loose, standards, about));

        assertEquals(List.of("About AIRA", "Programs & Services", "Other"),
                sections.stream().map(AdminSpacesServlet.SpaceSection::name).toList());
        assertEquals(List.of(loose), sections.get(2).spaces());
    }

    @Test
    void hasNoHeadingWhenEverySpaceIsInOneGroup() {
        EsTopicSpace standards = space("standards", 3L);
        EsTopicSpace bridges = space("bridges", 3L);

        var sections = WelcomeServlet.spaceSections(groups, List.of(standards, bridges));

        assertEquals(1, sections.size());
        assertNull(sections.get(0).name());
        assertEquals(List.of(standards, bridges), sections.get(0).spaces());
        assertNull(WelcomeServlet.spaceSections(groups, List.of(space("loose", null))).get(0).name());
    }

    @Test
    void hasNoSectionsWithoutSpaces() {
        assertTrue(WelcomeServlet.spaceSections(groups, List.of()).isEmpty());
    }

    @Test
    void mapGivesEachGroupItsOwnColorAndSizeAndKeepsOtherGray() {
        EsTopicSpace about = space("about", 1L);
        about.setEsTopicSpaceId(9L);
        about.setVisibility(EsTopicSpace.Visibility.PRIVATE);
        about.setDescription("Who <AIRA> is");
        String html = map(List.of(about, space("standards", 3L), space("bridges", 3L), space("loose", null)));

        // "Direction" is empty, so Programs & Services is the second region but keeps the third color.
        assertTrue(html.contains("aira-map__region aira-map__region--1\" style=\"--aira-map-span: 1\""));
        assertTrue(html.contains("aira-map__region aira-map__region--3\" style=\"--aira-map-span: 2\""));
        assertTrue(html.contains("aira-map__region\" style=\"--aira-map-span: 1\""));
        assertTrue(html.contains("Programs &amp; Services</h3>"));
        assertFalse(html.contains("Direction"));
        assertTrue(html.contains("href=\"/hub/spaces/about/topics\" aria-labelledby=\"space-9-title\""
                + " aria-describedby=\"space-9-description\""));
        assertTrue(html.contains(">Who &lt;AIRA&gt; is</span>"));
        assertEquals(2, html.split(">Private</span>", -1).length);
    }

    @Test
    void mapShowsCardsAloneForOneGroupAndAMessageForNone() {
        String oneGroup = map(List.of(space("standards", 3L), space("bridges", 3L)));
        assertTrue(oneGroup.contains("aira-map__cards"));
        assertFalse(oneGroup.contains("aira-map__region"));
        assertFalse(oneGroup.contains("aira-map-card__popover"));

        assertTrue(map(List.of()).contains("No Topic Spaces are currently available."));
    }

    private String map(List<EsTopicSpace> spaces) {
        StringWriter html = new StringWriter();
        PrintWriter out = new PrintWriter(html);
        TopicSpaceMapRenderer.render(out, "/hub", WelcomeServlet.spaceSections(groups, spaces), groups);
        out.flush();
        return html.toString();
    }

    private static EsTopicSpaceGroup group(Long id, String name) {
        EsTopicSpaceGroup group = new EsTopicSpaceGroup();
        group.setEsTopicSpaceGroupId(id);
        group.setGroupName(name);
        return group;
    }

    private static EsTopicSpace space(String code, Long groupId) {
        EsTopicSpace space = new EsTopicSpace();
        space.setSpaceCode(code);
        space.setSpaceName(code);
        space.setEsTopicSpaceGroupId(groupId);
        return space;
    }
}
