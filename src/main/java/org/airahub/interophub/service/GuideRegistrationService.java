package org.airahub.interophub.service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import org.airahub.interophub.model.User;
import org.airahub.interophub.service.GuideRows.AllowInsert;
import org.airahub.interophub.service.GuideRows.AllowRow;
import org.airahub.interophub.service.GuideRows.AllowToggle;
import org.airahub.interophub.service.GuideRows.Disposition;
import org.airahub.interophub.service.GuideRows.DocumentRow;
import org.airahub.interophub.service.GuideRows.Person;
import org.airahub.interophub.service.GuideRows.RegistrationPlan;
import org.airahub.interophub.service.GuideRows.TopicRow;
import org.airahub.interophub.service.GuideRows.UrlBinding;
import org.json.JSONArray;
import org.json.JSONObject;

/**
 * Guide registration. The same checks serve {@code POST /api/guides},
 * {@code PATCH /api/guide/{documentKey}}, and the topic registration page.
 */
public class GuideRegistrationService {
    private final Store store;

    public GuideRegistrationService() {
        this(new HibernateGuideRegistrationStore());
    }

    GuideRegistrationService(Store store) {
        this.store = store;
    }

    public JSONObject create(User user, Long tokenId, String source, boolean dryRun, String topicCode,
            String documentKey, String title, String repositoryUrl, List<UrlInput> urls) {
        return create(user, tokenId, source, dryRun, topicCode, documentKey, title, repositoryUrl, urls, null);
    }

    public JSONObject create(User user, Long tokenId, String source, boolean dryRun, String topicCode,
            String documentKey, String title, String repositoryUrl, List<UrlInput> urls, String hosting) {
        requireSource(source);
        String key = GuideUrlRules.documentKey(documentKey);
        if (store.documentByKey(key) != null) {
            throw GuideApiException.duplicate("documentKey", "That document key is already registered.");
        }
        TopicRow topic = store.topicByCode(topicCode == null ? "" : topicCode.trim());
        if (topic == null) {
            throw GuideApiException.invalidField("topicCode", "Topic was not found.");
        }
        if (!store.canEdit(user, topic)) {
            throw GuideApiException.notEditor(store.canView(user, topic) ? topic.name : null);
        }
        String normalizedTitle = GuideUrlRules.title(title);
        String repository = GuideUrlRules.repositoryUrl(repositoryUrl);
        String mode = GuideHtmlRules.hosting(hosting);
        List<UrlInput> effectiveUrls = urls;
        if (GuideHtmlRules.HUB.equals(mode)) {
            if (urls != null && !urls.isEmpty()) {
                throw GuideApiException.invalidField("urls",
                        "A hosted guide uses its InteropHub view URLs. Omit urls when hosting is HUB.");
            }
            effectiveUrls = hubInputs(store.publicBaseUrl(), key);
        } else if (effectiveUrls == null || effectiveUrls.isEmpty()) {
            throw GuideApiException.invalidField("urls", "Add at least one URL.");
        }
        DocumentRow document = new DocumentRow();
        document.documentKey = key;
        document.topicId = topic.id;
        document.title = normalizedTitle;
        document.repositoryUrl = repository;
        document.active = true;
        document.hosting = mode;
        document.createdByUserId = user.getUserId();
        LocalDateTime now = LocalDateTime.now();
        document.createdAt = now;
        document.updatedAt = now;
        RegistrationPlan plan = new RegistrationPlan();
        plan.creating = true;
        plan.document = document;
        plan.topicId = topic.id;
        plan.userId = user.getUserId();
        plan.tokenId = tokenId;
        plan.source = source;
        plan.urls = bindUrls(effectiveUrls, null, true, plan, user, mode, key);
        document.urls = plan.urls;
        plan.changesJson = createChanges(document).toString();
        if (!dryRun) {
            store.persist(plan);
        }
        return response(user, topic, document, plan, dryRun);
    }

    public JSONObject update(User user, Long tokenId, String source, boolean dryRun, String documentKey,
            boolean hasTitle, String title, boolean hasRepository, String repositoryUrl, boolean hasUrls,
            List<UrlInput> urls, boolean hasActive, Boolean active) {
        return update(user, tokenId, source, dryRun, documentKey, hasTitle, title, hasRepository, repositoryUrl,
                hasUrls, urls, hasActive, active, false, null);
    }

    public JSONObject update(User user, Long tokenId, String source, boolean dryRun, String documentKey,
            boolean hasTitle, String title, boolean hasRepository, String repositoryUrl, boolean hasUrls,
            List<UrlInput> urls, boolean hasActive, Boolean active, boolean hasHosting, String hosting) {
        return update(user, tokenId, source, dryRun, documentKey, hasTitle, title, hasRepository, repositoryUrl,
                hasUrls, urls, hasActive, active, hasHosting, hosting, false, null);
    }

    /**
     * {@code audience}: {@link GuideAudience#TOPIC} or {@link GuideAudience#SMALL_GROUP}
     * (Small Group design 3.3). A group-only guide must be hosted on InteropHub,
     * because only InteropHub can hold it to its readers.
     */
    public JSONObject update(User user, Long tokenId, String source, boolean dryRun, String documentKey,
            boolean hasTitle, String title, boolean hasRepository, String repositoryUrl, boolean hasUrls,
            List<UrlInput> urls, boolean hasActive, Boolean active, boolean hasHosting, String hosting,
            boolean hasAudience, String audience) {
        requireSource(source);
        String key = GuideUrlRules.documentKey(documentKey);
        DocumentRow current = store.documentByKey(key);
        if (current == null) {
            throw GuideApiException.notFound("That guide was not found.");
        }
        TopicRow topic = store.topicById(current.topicId);
        if (topic == null || !store.canEdit(user, topic)) {
            throw GuideApiException.notEditor(topic != null && store.canView(user, topic) ? topic.name : null);
        }
        DocumentRow next = copy(current);
        if (hasTitle) {
            next.title = GuideUrlRules.title(title);
        }
        if (hasRepository) {
            next.repositoryUrl = GuideUrlRules.repositoryUrl(repositoryUrl);
        }
        if (hasActive) {
            if (active == null) {
                throw GuideApiException.invalidField("isActive", "isActive must be true or false.");
            }
            next.active = active;
        }
        if (hasHosting) {
            if (hosting == null || hosting.isBlank()) {
                throw GuideApiException.invalidField("hosting", "Hosting must be EXTERNAL or HUB.");
            }
            next.hosting = GuideHtmlRules.hosting(hosting);
        }
        if (next.hosting == null || next.hosting.isBlank()) {
            next.hosting = GuideHtmlRules.EXTERNAL;
        }
        if (hasAudience) {
            next.audience = GuideAudience.parse(audience);
        }
        if (GuideAudience.groupOnly(next) && !GuideHtmlRules.HUB.equals(next.hosting)) {
            throw GuideApiException.invalidField("audience",
                    "Only a guide hosted on InteropHub can be kept for its Small Group.");
        }
        RegistrationPlan plan = new RegistrationPlan();
        plan.creating = false;
        plan.document = next;
        plan.topicId = topic.id;
        plan.userId = user.getUserId();
        plan.tokenId = tokenId;
        plan.source = source;
        boolean becomingHub = GuideHtmlRules.HUB.equals(next.hosting);
        if (becomingHub) {
            if (hasUrls) {
                throw GuideApiException.invalidField("urls",
                        "A hosted guide uses its InteropHub view URLs. Omit urls when hosting is HUB.");
            }
            plan.urls = bindUrls(hubInputs(store.publicBaseUrl(), next.documentKey), current, next.active, plan, user,
                    next.hosting, next.documentKey);
        } else if (hasUrls) {
            plan.urls = bindUrls(urls, current, next.active, plan, user, next.hosting, next.documentKey);
        } else if (hasHosting && GuideHtmlRules.HUB.equals(current.hosting)) {
            plan.urls = bindUrls(List.of(), current, next.active, plan, user, next.hosting, next.documentKey);
        } else {
            plan.urls = retoggle(current, next.active, plan);
        }
        next.urls = plan.urls;
        next.updatedAt = LocalDateTime.now();
        boolean urlsReplaced = becomingHub || hasUrls || (hasHosting && GuideHtmlRules.HUB.equals(current.hosting));
        JSONObject changes = updateChanges(current, next, urlsReplaced);
        plan.changesJson = changes.isEmpty() ? null : changes.toString();
        boolean writes = plan.changesJson != null || !plan.inserts.isEmpty() || !plan.toggles.isEmpty();
        if (!dryRun && writes) {
            store.persist(plan);
        }
        return response(user, topic, next, plan, dryRun);
    }

    public TopicRow editableTopic(User user, long topicId) {
        TopicRow topic = store.topicById(topicId);
        if (topic == null || !store.canView(user, topic)) {
            return null;
        }
        if (!store.canEdit(user, topic)) {
            return null;
        }
        return topic;
    }

    public TopicRow viewableTopic(User user, long topicId) {
        TopicRow topic = store.topicById(topicId);
        if (topic == null || !store.canView(user, topic)) {
            return null;
        }
        return topic;
    }

    public boolean canEdit(User user, TopicRow topic) {
        return store.canEdit(user, topic);
    }

    public List<DocumentRow> documentsForTopic(long topicId) {
        return store.documentsByTopic(topicId);
    }

    public DocumentRow document(String documentKey) {
        try {
            return store.documentByKey(GuideUrlRules.documentKey(documentKey));
        } catch (GuideApiException ex) {
            return null;
        }
    }

    private JSONObject response(User user, TopicRow topic, DocumentRow document, RegistrationPlan plan, boolean dryRun) {
        boolean canView = store.canView(user, topic);
        boolean canEdit = store.canEdit(user, topic);
        return GuideResponses.document(document, topic, canView, canEdit, store.personOf(user), store.dispositions(),
                ApiTime.format(LocalDateTime.now()), store.topicUrl(topic.id), plan.added, plan.removed, dryRun);
    }

    /** Keeps the current URLs and enables or disables the rows this registration owns. */
    private List<UrlBinding> retoggle(DocumentRow current, boolean documentActive, RegistrationPlan plan) {
        List<UrlBinding> kept = new ArrayList<>();
        Map<String, AllowRow> allowByUrl = new LinkedHashMap<>();
        for (AllowRow row : store.allowlist()) {
            allowByUrl.put(row.baseUrl, row);
        }
        int sort = 0;
        for (UrlBinding previous : current.urls) {
            UrlBinding copy = copyBinding(previous);
            copy.sortOrder = sort++;
            AllowRow allow = allowByUrl.get(previous.url);
            if (previous.ownsAllowlist && previous.allowId != null && allow != null && allow.enabled != documentActive) {
                plan.toggles.add(new AllowToggle(previous.allowId, documentActive));
                if (documentActive) {
                    plan.added.add(previous.url);
                } else {
                    plan.removed.add(previous.url);
                }
            }
            kept.add(copy);
        }
        return kept;
    }

    private UrlBinding bindOne(String url, String label, int sort, UrlBinding previous, AllowRow existing,
            boolean documentActive, RegistrationPlan plan) {
        UrlBinding binding = new UrlBinding(url, label);
        binding.sortOrder = sort;
        if (previous != null && previous.ownsAllowlist && previous.allowId != null) {
            binding.ownsAllowlist = true;
            binding.allowId = previous.allowId;
            if (existing != null && existing.enabled != documentActive) {
                plan.toggles.add(new AllowToggle(previous.allowId, documentActive));
                if (documentActive) {
                    plan.added.add(url);
                } else {
                    plan.removed.add(url);
                }
            }
            return binding;
        }
        if (existing == null) {
            binding.ownsAllowlist = true;
            binding.insertNew = true;
            plan.inserts.add(new AllowInsert(url, documentActive));
            if (documentActive) {
                plan.added.add(url);
            }
            return binding;
        }
        if (!existing.enabled && documentActive) {
            binding.ownsAllowlist = true;
            binding.allowId = existing.allowId;
            plan.toggles.add(new AllowToggle(existing.allowId, true));
            plan.added.add(url);
            return binding;
        }
        binding.ownsAllowlist = false;
        binding.allowId = existing.allowId;
        return binding;
    }

    private static void disableRemoved(Map<String, UrlBinding> previous, List<UrlBinding> kept,
            Map<String, AllowRow> allowByUrl, RegistrationPlan plan) {
        Set<Long> keptAllowIds = new LinkedHashSet<>();
        for (UrlBinding binding : kept) {
            if (binding.ownsAllowlist && binding.allowId != null) {
                keptAllowIds.add(binding.allowId);
            }
        }
        Set<Long> disabled = new LinkedHashSet<>();
        for (UrlBinding old : previous.values()) {
            if (!old.ownsAllowlist || old.allowId == null || keptAllowIds.contains(old.allowId)
                    || !disabled.add(old.allowId)) {
                continue;
            }
            AllowRow allow = null;
            for (AllowRow row : allowByUrl.values()) {
                if (old.allowId.equals(row.allowId)) {
                    allow = row;
                    break;
                }
            }
            if (allow != null && allow.enabled) {
                plan.toggles.add(new AllowToggle(old.allowId, false));
                plan.removed.add(allow.baseUrl);
            }
        }
    }

    private static JSONObject createChanges(DocumentRow document) {
        JSONObject changes = new JSONObject();
        diff(changes, "documentKey", null, document.documentKey);
        diff(changes, "title", null, document.title);
        diff(changes, "repositoryUrl", null, document.repositoryUrl);
        diff(changes, "isActive", null, document.active);
        diff(changes, "hosting", null, document.hosting);
        diff(changes, "urls", null, urlArray(document.urls));
        return changes;
    }

    private static JSONObject updateChanges(DocumentRow before, DocumentRow after, boolean urlsReplaced) {
        JSONObject changes = new JSONObject();
        diff(changes, "title", before.title, after.title);
        diff(changes, "repositoryUrl", before.repositoryUrl, after.repositoryUrl);
        diff(changes, "isActive", before.active, after.active);
        diff(changes, "hosting", before.hosting, after.hosting);
        diff(changes, "audience", before.audience, after.audience);
        if (urlsReplaced && !sameUrls(before.urls, after.urls)) {
            diff(changes, "urls", urlArray(before.urls), urlArray(after.urls));
        }
        return changes;
    }

    private static boolean sameUrls(List<UrlBinding> left, List<UrlBinding> right) {
        return Objects.equals(urlArray(left).toString(), urlArray(right).toString());
    }

    private static JSONArray urlArray(List<UrlBinding> urls) {
        JSONArray array = new JSONArray();
        for (UrlBinding binding : urls) {
            JSONObject row = new JSONObject();
            row.put("url", binding.url);
            row.put("label", binding.label);
            array.put(row);
        }
        return array;
    }

    private static void diff(JSONObject changes, String field, Object oldValue, Object newValue) {
        if (Objects.equals(jsonValue(oldValue), jsonValue(newValue))) {
            return;
        }
        JSONObject diff = new JSONObject();
        diff.put("old", jsonValue(oldValue));
        diff.put("new", jsonValue(newValue));
        changes.put(field, diff);
    }

    private static Object jsonValue(Object value) {
        if (value == null) {
            return JSONObject.NULL;
        }
        return value;
    }

    private static DocumentRow copy(DocumentRow current) {
        DocumentRow copy = new DocumentRow();
        copy.id = current.id;
        copy.documentKey = current.documentKey;
        copy.topicId = current.topicId;
        copy.title = current.title;
        copy.repositoryUrl = current.repositoryUrl;
        copy.active = current.active;
        copy.hosting = current.hosting;
        copy.audience = current.audience;
        copy.createdByUserId = current.createdByUserId;
        copy.createdAt = current.createdAt;
        copy.updatedAt = current.updatedAt;
        copy.urls = new ArrayList<>();
        for (UrlBinding binding : current.urls) {
            copy.urls.add(copyBinding(binding));
        }
        return copy;
    }

    private static UrlBinding copyBinding(UrlBinding binding) {
        UrlBinding copy = new UrlBinding(binding.url, binding.label);
        copy.sortOrder = binding.sortOrder;
        copy.allowId = binding.allowId;
        copy.ownsAllowlist = binding.ownsAllowlist;
        return copy;
    }

    private static void requireSource(String source) {
        if (!"API".equals(source) && !"WEB".equals(source)) {
            throw GuideApiException.invalidRequest("The change source is invalid.");
        }
    }

    private static List<UrlInput> hubInputs(String publicBase, String documentKey) {
        List<UrlInput> inputs = new ArrayList<>();
        for (String[] view : GuideUrlRules.hubViews(publicBase, documentKey)) {
            inputs.add(new UrlInput(view[0], view[1]));
        }
        return inputs;
    }

    private List<UrlBinding> bindUrls(List<UrlInput> inputs, DocumentRow current, boolean documentActive,
            RegistrationPlan plan, User user, String hosting, String documentKey) {
        boolean admin = store.globalAdmin(user);
        List<AllowRow> allowlist = store.allowlist();
        Map<String, AllowRow> allowByUrl = new LinkedHashMap<>();
        for (AllowRow row : allowlist) {
            allowByUrl.put(row.baseUrl, row);
        }
        Map<String, UrlBinding> previous = new LinkedHashMap<>();
        if (current != null) {
            for (UrlBinding binding : current.urls) {
                previous.put(binding.url, binding);
            }
        }
        boolean localhostMode = store.localhostMode();
        List<String> prefixes = store.enabledPrefixes();
        List<UrlBinding> bindings = new ArrayList<>();
        Set<String> seenUrls = new LinkedHashSet<>();
        Set<String> seenLabels = new LinkedHashSet<>();
        int sort = 0;
        for (UrlInput input : inputs == null ? List.<UrlInput>of() : inputs) {
            GuideUrlRules.Normalized normalized = GuideUrlRules.normalize(input.url(), localhostMode);
            String label = GuideUrlRules.label(input.label());
            if (!seenUrls.add(normalized.url())) {
                throw GuideApiException.invalidField("urls", "Each guide URL may be listed once.");
            }
            if (!seenLabels.add(label)) {
                throw GuideApiException.invalidField("urls", "Each URL label must be unique.");
            }
            Long owner = store.documentIdForUrl(normalized.url());
            if (owner != null && (current == null || current.id == null || !owner.equals(current.id))) {
                throw GuideApiException.duplicate("urls", "That URL is already registered.");
            }
            boolean ownHub = GuideUrlRules.isOwnHubView(normalized.url(), store.publicBaseUrl(), documentKey,
                    localhostMode);
            if (GuideHtmlRules.HUB.equals(hosting)) {
                if (!ownHub) {
                    throw GuideApiException.invalidField("urls",
                            "A hosted guide can only use its InteropHub view URLs.");
                }
            } else if (ownHub) {
                throw GuideApiException.invalidField("urls",
                        "InteropHub view URLs are registered only when hosting is HUB.");
            } else if (!GuideUrlRules.approved(normalized.url(), normalized.devApproved(), admin, prefixes)) {
                throw GuideApiException.urlNotApproved();
            }
            if (GuideHtmlRules.HUB.equals(hosting)) {
                UrlBinding binding = new UrlBinding(normalized.url(), label);
                binding.sortOrder = sort++;
                bindings.add(binding);
            } else {
                bindings.add(bindOne(normalized.url(), label, sort++, previous.get(normalized.url()),
                        allowByUrl.get(normalized.url()), documentActive, plan));
            }
        }
        if (GuideHtmlRules.HUB.equals(hosting) && !bindings.isEmpty()) {
            attachHubPrefix(bindings.get(0), allowByUrl, documentActive, plan, documentKey, localhostMode);
        }
        disableRemoved(previous, bindings, allowByUrl, plan);
        return bindings;
    }

    /**
     * One allowlist row for every label of this document. The latest guide URL
     * owns it so leaving HUB, or becoming inactive, disables it with the other
     * owned rows. latest and main stay the guide URLs.
     */
    private void attachHubPrefix(UrlBinding owner, Map<String, AllowRow> allowByUrl, boolean documentActive,
            RegistrationPlan plan, String documentKey, boolean localhostMode) {
        String prefix = GuideUrlRules.normalize(
                GuideUrlRules.hubViewPrefix(store.publicBaseUrl(), documentKey), localhostMode).url();
        AllowRow existing = allowByUrl.get(prefix);
        owner.ownsAllowlist = true;
        owner.ownedAllowUrl = prefix;
        if (existing == null) {
            owner.insertNew = true;
            plan.inserts.add(new AllowInsert(prefix, documentActive));
            if (documentActive) {
                plan.added.add(prefix);
            }
            return;
        }
        owner.allowId = existing.allowId;
        if (existing.enabled != documentActive) {
            plan.toggles.add(new AllowToggle(existing.allowId, documentActive));
            if (documentActive) {
                plan.added.add(prefix);
            } else {
                plan.removed.add(prefix);
            }
        }
    }

    public record UrlInput(String url, String label) {
    }

    interface Store {
        TopicRow topicByCode(String code);

        TopicRow topicById(long id);

        DocumentRow documentByKey(String key);

        List<DocumentRow> documentsByTopic(long topicId);

        Long documentIdForUrl(String url);

        List<String> enabledPrefixes();

        List<AllowRow> allowlist();

        boolean canEdit(User user, TopicRow topic);

        boolean canView(User user, TopicRow topic);

        boolean globalAdmin(User user);

        boolean localhostMode();

        Person personOf(User user);

        List<Disposition> dispositions();

        String topicUrl(long topicId);

        String publicBaseUrl();

        void persist(RegistrationPlan plan);
    }
}
