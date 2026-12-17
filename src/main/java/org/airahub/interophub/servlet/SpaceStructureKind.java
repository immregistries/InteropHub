package org.airahub.interophub.servlet;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.Supplier;
import org.airahub.interophub.dao.EsNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicNeighborhoodDao;
import org.airahub.interophub.dao.EsTopicPathDefinitionDao;
import org.airahub.interophub.dao.EsTopicStageDefinitionDao;
import org.airahub.interophub.model.EsNeighborhood;
import org.airahub.interophub.model.EsTopicPathDefinition;
import org.airahub.interophub.model.EsTopicSpace;
import org.airahub.interophub.model.EsTopicStageDefinition;

/**
 * One kind of Topic Space structure list: neighborhoods, stages or advancement paths. The three are the same
 * shape (code, name, description, display order, active, one Topic Space), so one set of pages
 * ({@link AdminSpaceStructurePages}) serves all three through this description of the differences.
 *
 * @param <T> the entity
 */
final class SpaceStructureKind<T> {

    /** Reads and writes the space's own "what this concept means" text, for kinds that have one. */
    record Concept(Function<EsTopicSpace, String> getter, BiConsumer<EsTopicSpace, String> setter,
            String defaultText) {
    }

    /** Data access for one kind. */
    interface Store<T> {
        Optional<T> findById(Long id);

        List<T> findAllBySpace(Long spaceId);

        Optional<T> findByNameInSpace(String name, Long spaceId);

        Optional<T> findByNameInSpaceExcludingId(String name, Long spaceId, Long excludeId);

        /** Topic count per item id. */
        Map<Long, Long> usageCounts();

        void save(T item);
    }

    final AdminSpacesServlet.Tab tab;
    final String singular;
    final String plural;
    final String usageLabel;
    final String bulkPlaceholder;
    final Concept concept;
    final Store<T> store;
    final Supplier<T> factory;
    final Function<T, Long> id;
    final Function<T, Long> spaceId;
    final BiConsumer<T, Long> setSpaceId;
    final Function<T, String> code;
    final BiConsumer<T, String> setCode;
    final Function<T, String> name;
    final BiConsumer<T, String> setName;
    final Function<T, String> description;
    final BiConsumer<T, String> setDescription;
    final Function<T, Integer> displayOrder;
    final BiConsumer<T, Integer> setDisplayOrder;
    final Function<T, Boolean> active;
    final BiConsumer<T, Boolean> setActive;
    /** Called once on a new item, with the creating admin's user id (neighborhoods record who made them). */
    final BiConsumer<T, Long> onCreate;

    @SuppressWarnings("checkstyle:ParameterNumber")
    private SpaceStructureKind(AdminSpacesServlet.Tab tab, String singular, String plural, String usageLabel,
            String bulkPlaceholder, Concept concept, Store<T> store, Supplier<T> factory, Function<T, Long> id,
            Function<T, Long> spaceId, BiConsumer<T, Long> setSpaceId, Function<T, String> code,
            BiConsumer<T, String> setCode, Function<T, String> name, BiConsumer<T, String> setName,
            Function<T, String> description, BiConsumer<T, String> setDescription,
            Function<T, Integer> displayOrder, BiConsumer<T, Integer> setDisplayOrder, Function<T, Boolean> active,
            BiConsumer<T, Boolean> setActive, BiConsumer<T, Long> onCreate) {
        this.tab = tab;
        this.singular = singular;
        this.plural = plural;
        this.usageLabel = usageLabel;
        this.bulkPlaceholder = bulkPlaceholder;
        this.concept = concept;
        this.store = store;
        this.factory = factory;
        this.id = id;
        this.spaceId = spaceId;
        this.setSpaceId = setSpaceId;
        this.code = code;
        this.setCode = setCode;
        this.name = name;
        this.setName = setName;
        this.description = description;
        this.setDescription = setDescription;
        this.displayOrder = displayOrder;
        this.setDisplayOrder = setDisplayOrder;
        this.active = active;
        this.setActive = setActive;
        this.onCreate = onCreate;
    }

    /** "neighborhood", "stage", "advancement path": for use inside a sentence. */
    String singularLower() {
        return singular.toLowerCase(java.util.Locale.ROOT);
    }

    String pluralLower() {
        return plural.toLowerCase(java.util.Locale.ROOT);
    }

    static final SpaceStructureKind<EsNeighborhood> NEIGHBORHOODS;
    static final SpaceStructureKind<EsTopicStageDefinition> STAGES;
    static final SpaceStructureKind<EsTopicPathDefinition> PATHS;

    static {
        EsNeighborhoodDao neighborhoodDao = new EsNeighborhoodDao();
        EsTopicNeighborhoodDao topicNeighborhoodDao = new EsTopicNeighborhoodDao();
        NEIGHBORHOODS = new SpaceStructureKind<>(AdminSpacesServlet.Tab.NEIGHBORHOODS, "Neighborhood",
                "Neighborhoods", "Active Topics", "Advanced Access: New technologies...", null,
                new Store<>() {
                    public Optional<EsNeighborhood> findById(Long id) {
                        return neighborhoodDao.findById(id);
                    }

                    public List<EsNeighborhood> findAllBySpace(Long spaceId) {
                        return neighborhoodDao.findAllOrderedBySpaceId(spaceId);
                    }

                    public Optional<EsNeighborhood> findByNameInSpace(String name, Long spaceId) {
                        return neighborhoodDao.findByNameInSpace(name, spaceId);
                    }

                    public Optional<EsNeighborhood> findByNameInSpaceExcludingId(String name, Long spaceId,
                            Long excludeId) {
                        return neighborhoodDao.findByNameInSpaceExcludingId(name, spaceId, excludeId);
                    }

                    public Map<Long, Long> usageCounts() {
                        return topicNeighborhoodDao.findActiveTopicCountsByNeighborhoodId();
                    }

                    public void save(EsNeighborhood item) {
                        neighborhoodDao.saveOrUpdate(item);
                    }
                },
                EsNeighborhood::new, EsNeighborhood::getEsNeighborhoodId,
                EsNeighborhood::getEsTopicSpaceId, EsNeighborhood::setEsTopicSpaceId,
                EsNeighborhood::getNeighborhoodCode, EsNeighborhood::setNeighborhoodCode,
                EsNeighborhood::getNeighborhoodName, EsNeighborhood::setNeighborhoodName,
                EsNeighborhood::getDescription, EsNeighborhood::setDescription,
                EsNeighborhood::getDisplayOrder, EsNeighborhood::setDisplayOrder,
                EsNeighborhood::getIsActive, EsNeighborhood::setIsActive,
                (item, userId) -> {
                    if (item.getCreatedByUserId() == null) {
                        item.setCreatedByUserId(userId);
                    }
                });

        EsTopicStageDefinitionDao stageDao = new EsTopicStageDefinitionDao();
        STAGES = new SpaceStructureKind<>(AdminSpacesServlet.Tab.STAGES, "Stage", "Stages", "Topics",
                "Draft: Description of draft stage",
                new Concept(EsTopicSpace::getStageConceptDescription, EsTopicSpace::setStageConceptDescription,
                        EsTopicSpace.DEFAULT_STAGE_CONCEPT_DESCRIPTION),
                new Store<>() {
                    public Optional<EsTopicStageDefinition> findById(Long id) {
                        return stageDao.findById(id);
                    }

                    public List<EsTopicStageDefinition> findAllBySpace(Long spaceId) {
                        return stageDao.findAllOrderedBySpaceId(spaceId);
                    }

                    public Optional<EsTopicStageDefinition> findByNameInSpace(String name, Long spaceId) {
                        return stageDao.findByNameInSpace(name, spaceId);
                    }

                    public Optional<EsTopicStageDefinition> findByNameInSpaceExcludingId(String name, Long spaceId,
                            Long excludeId) {
                        return stageDao.findByNameInSpaceExcludingId(name, spaceId, excludeId);
                    }

                    public Map<Long, Long> usageCounts() {
                        return stageDao.findTopicUsageCountsByDefinitionId();
                    }

                    public void save(EsTopicStageDefinition item) {
                        stageDao.saveOrUpdate(item);
                    }
                },
                EsTopicStageDefinition::new, EsTopicStageDefinition::getEsTopicStageDefinitionId,
                EsTopicStageDefinition::getEsTopicSpaceId, EsTopicStageDefinition::setEsTopicSpaceId,
                EsTopicStageDefinition::getStageCode, EsTopicStageDefinition::setStageCode,
                EsTopicStageDefinition::getStageName, EsTopicStageDefinition::setStageName,
                EsTopicStageDefinition::getStageDescription, EsTopicStageDefinition::setStageDescription,
                EsTopicStageDefinition::getDisplayOrder, EsTopicStageDefinition::setDisplayOrder,
                EsTopicStageDefinition::getIsActive, EsTopicStageDefinition::setIsActive,
                (item, userId) -> {
                });

        EsTopicPathDefinitionDao pathDao = new EsTopicPathDefinitionDao();
        PATHS = new SpaceStructureKind<>(AdminSpacesServlet.Tab.PATHS, "Advancement Path", "Advancement Paths",
                "Topics", "Draft: Description of draft path",
                new Concept(EsTopicSpace::getPathConceptDescription, EsTopicSpace::setPathConceptDescription,
                        EsTopicSpace.DEFAULT_PATH_CONCEPT_DESCRIPTION),
                new Store<>() {
                    public Optional<EsTopicPathDefinition> findById(Long id) {
                        return pathDao.findById(id);
                    }

                    public List<EsTopicPathDefinition> findAllBySpace(Long spaceId) {
                        return pathDao.findAllOrderedBySpaceId(spaceId);
                    }

                    public Optional<EsTopicPathDefinition> findByNameInSpace(String name, Long spaceId) {
                        return pathDao.findByNameInSpace(name, spaceId);
                    }

                    public Optional<EsTopicPathDefinition> findByNameInSpaceExcludingId(String name, Long spaceId,
                            Long excludeId) {
                        return pathDao.findByNameInSpaceExcludingId(name, spaceId, excludeId);
                    }

                    public Map<Long, Long> usageCounts() {
                        return pathDao.findTopicUsageCountsByDefinitionId();
                    }

                    public void save(EsTopicPathDefinition item) {
                        pathDao.saveOrUpdate(item);
                    }
                },
                EsTopicPathDefinition::new, EsTopicPathDefinition::getEsTopicPathDefinitionId,
                EsTopicPathDefinition::getEsTopicSpaceId, EsTopicPathDefinition::setEsTopicSpaceId,
                EsTopicPathDefinition::getPathCode, EsTopicPathDefinition::setPathCode,
                EsTopicPathDefinition::getPathName, EsTopicPathDefinition::setPathName,
                EsTopicPathDefinition::getPathDescription, EsTopicPathDefinition::setPathDescription,
                EsTopicPathDefinition::getDisplayOrder, EsTopicPathDefinition::setDisplayOrder,
                EsTopicPathDefinition::getIsActive, EsTopicPathDefinition::setIsActive,
                (item, userId) -> {
                });
    }
}
