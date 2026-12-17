package org.airahub.interophub.servlet;

import java.io.IOException;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.airahub.interophub.dao.EsTopicDao;
import org.airahub.interophub.model.EsTopic;
import org.airahub.interophub.service.GuideBuildService;
import org.airahub.interophub.service.GuideBuildService.GuideStatus;

/**
 * Guides inside a Topic Space ({@code /admin/spaces/{code}/guides}): the status of every active Topic Reference
 * registered on one of this space's topics, as each last reported it. Approved URL prefixes, inactive
 * registrations and the full status view stay on the page for all spaces ({@code /admin/es/guides}).
 */
final class AdminSpaceGuidesPage implements AdminSpacePage.Handler {

    private final EsTopicDao topicDao = new EsTopicDao();
    private final GuideBuildService buildService = new GuideBuildService();

    @Override
    public void get(AdminSpacePage page) throws IOException {
        Set<Long> topicIds = topicDao.findAllBySpaceIdOrderByTopicName(page.spaceId()).stream()
                .map(EsTopic::getEsTopicId)
                .collect(Collectors.toSet());
        GuideBuildService.StatusReport report = buildService.status();
        List<GuideStatus> guides = report.guides.stream()
                .filter(guide -> guide.topicId != null && topicIds.contains(guide.topicId))
                .toList();
        String contextPath = page.contextPath();
        page.render(null, null, out -> {
            out.println("          <section class=\"aira-panel\">");
            out.println("            <h2 class=\"aira-section-title\">Guides</h2>");
            out.println("            <p class=\"aira-meta\">Topic References registered on this Topic Space's topics,"
                    + " and what each last reported when it was published. A guide is managed from its topic. Approved"
                    + " URL prefixes, inactive registrations and every space's guides are on <a"
                    + " class=\"aira-inline-link\" href=\"" + contextPath + GuideStatusRenderer.PATH
                    + "\">Guide prefixes and status</a>.</p>");
            out.println("          </section>");
            GuideStatusRenderer.guideTable(out, contextPath, report, guides, "Guides (" + guides.size() + ")");
        });
    }

    @Override
    public void post(AdminSpacePage page) throws IOException {
        page.notFound();
    }
}
