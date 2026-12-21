package org.airahub.interophub.servlet;

/**
 * The topic-management pages outside {@code /es/topic-manage}, in the order the
 * "Manage This Topic" rail lists them after the {@link TopicManageView}s. Each
 * lives at {@code pathPrefix + topicId}.
 */
enum TopicManagePage {
    EDIT("/es/topic-edit/", "Edit Topic"),
    GUIDE("/es/topic-guide/", "Topic Reference"),
    GUIDE_COMMENTS("/es/topic-guide-comments/", "Topic Reference comments"),
    GUIDE_REVIEWS(GuideReviewRoundsPageServlet.PATH, "Review rounds"),
    RESOURCES("/es/topic-resources/", "Orientation Resources"),
    STARTER_PACKETS("/es/starter-packets/", "Starter Packet");

    final String pathPrefix;
    final String label;

    TopicManagePage(String pathPrefix, String label) {
        this.pathPrefix = pathPrefix;
        this.label = label;
    }
}
