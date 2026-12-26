package pro.sketchware.core.project;

import android.util.Log;
import android.util.Pair;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.LayoutBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ProjectLibraryBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.ViewBeans;
import pro.sketchware.util.io.EncryptedFileUtil;

/**
 * In-memory store for all editable project data: views, blocks, variables, lists, MoreBlocks,
 * components, events, and FAB configuration.
 *
 * <p>Data is loaded from encrypted files in {@code .sketchware/data/{sc_id}/} and optionally from
 * backup files in {@code .sketchware/mysc/backup/{sc_id}/}. All maps are keyed by the XML filename
 * (for views) or Java filename (for logic data).
 *
 * <p>Obtain instances through {@link ProjectDataManager#getProjectDataManager(String)}.
 *
 * @see ProjectDataManager
 * @see EncryptedFileUtil
 */
public class ProjectDataStore {
    private final ProjectLoadState logicLoadState = new ProjectLoadState();
    private final ProjectLoadState viewLoadState = new ProjectLoadState();

    public boolean canSave() {
        if (!logicLoadState.canSave() || !viewLoadState.canSave()) return false;
        // A section without an activity name (e.g. @_events) cannot be read back.
        for (var sections :
                List.of(eventMap, blockMap, variableMap, listMap, componentMap, moreBlockMap)) {
            if (sections.containsKey("") || sections.containsKey(null)) return false;
        }
        return true;
    }

    public IOException getLoadFailure() {
        return logicLoadState.getFailure() != null
                ? logicLoadState.getFailure()
                : viewLoadState.getFailure();
    }

    public String projectId;
    public EncryptedFileUtil fileUtil;
    public HashMap<String, ArrayList<ViewBean>> viewMap;
    public HashMap<String, HashMap<String, ArrayList<BlockBean>>> blockMap;
    public HashMap<String, ArrayList<Pair<Integer, String>>> variableMap;
    public HashMap<String, ArrayList<Pair<Integer, String>>> listMap;
    public HashMap<String, ArrayList<Pair<String, String>>> moreBlockMap;
    public HashMap<String, ArrayList<ComponentBean>> componentMap;
    public HashMap<String, ArrayList<EventBean>> eventMap;
    public HashMap<String, ViewBean> fabMap;
    public static final Gson gson =
            new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
    public BuildConfig buildConfig;

    /**
     * Creates a new data store for the given project, initializing all maps to empty.
     *
     * @param projectId the project identifier (e.g. {@code "601"})
     */
    public ProjectDataStore(String projectId) {
        clearAllData();
        this.projectId = projectId;
        fileUtil = new EncryptedFileUtil();
        buildConfig = new BuildConfig();
    }

    /**
     * Returns a flattened, depth-first ordered list of views starting from root views. Root views
     * are sorted by their {@link ViewBean#index}, then child views of container types are
     * recursively appended.
     *
     * @param list all views in a layout file (unsorted)
     * @return views ordered for code generation (root first, then children depth-first)
     */
    public static ArrayList<ViewBean> getSortedRootViews(ArrayList<ViewBean> list) {
        ArrayList<ViewBean> sortedViews = new ArrayList<>();
        for (ViewBean viewBean : list) {
            if (viewBean.parent.equals("root")) sortedViews.add(viewBean);
        }
        sortedViews.sort(Comparator.comparingInt(v -> v.index));

        for (ViewBean viewBean : list) {
            int viewType = viewBean.type;
            if ((viewType == ViewBean.VIEW_TYPE_LAYOUT_HSCROLLVIEW
                            || viewType == ViewBean.VIEW_TYPE_LAYOUT_RELATIVE
                            || viewType == ViewBeans.VIEW_TYPE_LAYOUT_CARDVIEW
                            || viewType == ViewBeans.VIEW_TYPE_LAYOUT_COLLAPSINGTOOLBARLAYOUT
                            || viewType == ViewBeans.VIEW_TYPE_LAYOUT_TEXTINPUTLAYOUT
                            || viewType == ViewBeans.VIEW_TYPE_LAYOUT_SWIPEREFRESHLAYOUT
                            || viewType == ViewBeans.VIEW_TYPE_LAYOUT_RADIOGROUP
                            || viewType == ViewBean.VIEW_TYPE_LAYOUT_LINEAR
                            || viewType == ViewBean.VIEW_TYPE_LAYOUT_VSCROLLVIEW)
                    && viewBean.parent.equals("root"))
                sortedViews.addAll(getChildViews(list, viewBean));
        }
        return sortedViews;
    }

    /**
     * Recursively collects and sorts child views of the given parent, depth-first.
     *
     * @param list all views in a layout file
     * @param parentBean the parent view whose children to collect
     * @return sorted child views (including nested children of container types)
     */
    public static ArrayList<ViewBean> getChildViews(ArrayList<ViewBean> list, ViewBean parentBean) {
        ArrayList<ViewBean> childViews = new ArrayList<>();
        for (ViewBean viewBean : list) {
            if (viewBean.parent.equals(parentBean.id)) childViews.add(viewBean);
        }
        childViews.sort(Comparator.comparingInt(v -> v.index));

        for (ViewBean viewBean : list) {
            if (viewBean.parent.equals(parentBean.id)) {
                int viewType = viewBean.type;
                if (viewType == ViewBean.VIEW_TYPE_LAYOUT_LINEAR
                        || viewType == ViewBean.VIEW_TYPE_LAYOUT_HSCROLLVIEW
                        || viewType == ViewBean.VIEW_TYPE_LAYOUT_RELATIVE
                        || viewType == ViewBeans.VIEW_TYPE_LAYOUT_CARDVIEW
                        || viewType == ViewBeans.VIEW_TYPE_LAYOUT_COLLAPSINGTOOLBARLAYOUT
                        || viewType == ViewBeans.VIEW_TYPE_LAYOUT_TEXTINPUTLAYOUT
                        || viewType == ViewBeans.VIEW_TYPE_LAYOUT_SWIPEREFRESHLAYOUT
                        || viewType == ViewBeans.VIEW_TYPE_LAYOUT_RADIOGROUP
                        || viewType == ViewBean.VIEW_TYPE_LAYOUT_VSCROLLVIEW)
                    childViews.addAll(getChildViews(list, viewBean));
            }
        }
        return childViews;
    }

    /**
     * Returns the component at the given index for the specified Java file.
     *
     * @param fileName the Java filename key (e.g. {@code "MainActivity.java"})
     * @param componentIndex the component's position in the list
     * @return the component bean, or {@code null} if the file has no components
     */
    public ComponentBean getComponent(String fileName, int componentIndex) {
        return !componentMap.containsKey(fileName)
                ? null
                : componentMap.get(fileName).get(componentIndex);
    }

    /**
     * Collects all identifiers (variable names, list names, MoreBlock names, view IDs, component
     * IDs) defined in the given file. Used for name collision detection when adding new
     * identifiers.
     *
     * @param fileBean the project file descriptor
     * @return list of all identifier strings
     */
    public ArrayList<String> getAllIdentifiers(ProjectFileBean fileBean) {
        String xmlName = fileBean.getXmlName();
        String javaName = fileBean.getJavaName();
        ArrayList<String> identifiers = new ArrayList<>();
        for (Pair<Integer, String> var : getVariables(javaName)) identifiers.add(var.second);
        for (Pair<Integer, String> listVar : getListVariables(javaName))
            identifiers.add(listVar.second);
        for (Pair<String, String> moreBlock : getMoreBlocks(javaName))
            identifiers.add(moreBlock.first);
        for (ViewBean view : getViews(xmlName)) identifiers.add(view.id);
        for (ComponentBean comp : getComponents(javaName)) identifiers.add(comp.componentId);
        return identifiers;
    }

    /**
     * Returns all events that target the given component in the specified file.
     *
     * @param fileName the Java filename key
     * @param componentBean the component to filter events for
     * @return matching events, or an empty list if none found
     */
    public ArrayList<EventBean> getComponentEvents(String fileName, ComponentBean componentBean) {
        if (!eventMap.containsKey(fileName)) return new ArrayList<>();
        ArrayList<EventBean> filteredEvents = new ArrayList<>();
        for (EventBean eventBean : eventMap.get(fileName)) {
            if (eventBean.eventType == EventBean.EVENT_TYPE_COMPONENT
                    && eventBean.targetType == componentBean.type
                    && eventBean.targetId.equals(componentBean.componentId))
                filteredEvents.add(eventBean);
        }
        return filteredEvents;
    }

    /**
     * Returns the block chain for a specific event/MoreBlock in the given file.
     *
     * @param fileName the Java filename key (e.g. {@code "MainActivity.java"})
     * @param blockKey the event or MoreBlock identifier (e.g. {@code "onCreate"}, {@code
     *     "btn1_onClick"}, {@code "myFunc_moreBlock_blocks"})
     * @return the list of blocks in the chain, or an empty list
     */
    public ArrayList<BlockBean> getBlocks(String fileName, String blockKey) {
        if (!blockMap.containsKey(fileName)) return new ArrayList<>();
        HashMap<String, ArrayList<BlockBean>> blockEntryMap = blockMap.get(fileName);
        if (blockEntryMap == null || !blockEntryMap.containsKey(blockKey)) return new ArrayList<>();
        return blockEntryMap.get(blockKey);
    }

    /** Deletes the view and logic backup files for this project. */
    public void deleteBackupFiles() {
        String backupDir = SketchwarePaths.getBackupPath(projectId);
        fileUtil.deleteFileByPath(backupDir + File.separator + "view");
        fileUtil.deleteFileByPath(backupDir + File.separator + "logic");
    }

    private boolean loadLogicIfPresent(ProjectMetadataFile file) {
        return ProjectMetadataFile.loadIfPresent(
                file, fileUtil, logicLoadState, this::readLogicData);
    }

    private boolean loadViewIfPresent(ProjectMetadataFile file) {
        return ProjectMetadataFile.loadIfPresent(file, fileUtil, viewLoadState, this::readViewData);
    }

    /**
     * Synchronizes this data store with the file manager by removing orphaned references: views for
     * deleted layout files, events/blocks for deleted activities, invalid custom view references,
     * and stale intentSetScreen targets.
     *
     * @param fileManager the project file manager containing current file list
     */
    public void syncWithFileManager(ProjectFileManager fileManager) {
        var history = ViewHistoryManager.forProject(projectId);
        if (history != null) history.discardInvalidRows(fileManager);
        for (ProjectFileBean projectFileBean : fileManager.getActivities()) {
            if (!projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB))
                removeFab(projectFileBean);
            if (!projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                removeDrawer(projectFileBean);
            }
        }
        var layouts = viewMap.entrySet().iterator();
        while (layouts.hasNext()) {
            var entry = layouts.next();
            var layout = fileManager.getFileByXmlName(entry.getKey());
            if (layout == null) {
                ViewHistoryManager.discardHistory(projectId, entry.getKey());
                layouts.remove();
                continue;
            }
            for (ViewBean view : entry.getValue()) {
                if (!ViewReferences.hasCustomView(view)
                        || fileManager.hasRowLayout(view.customView)) continue;
                String previousRow = view.customView;
                view.customView = "";
                clearRowBinding(layout, view, previousRow, null);
            }
        }
        variableMap.entrySet().removeIf(entry -> !fileManager.hasJavaName(entry.getKey()));
        listMap.entrySet().removeIf(entry -> !fileManager.hasJavaName(entry.getKey()));
        moreBlockMap.entrySet().removeIf(entry -> !fileManager.hasJavaName(entry.getKey()));
        componentMap.entrySet().removeIf(entry -> !fileManager.hasJavaName(entry.getKey()));
        eventMap.entrySet().removeIf(entry -> !fileManager.hasJavaName(entry.getKey()));
        ArrayList<String> blockKeysToRemove = new ArrayList<>();
        for (Map.Entry<String, HashMap<String, ArrayList<BlockBean>>> entry : blockMap.entrySet()) {
            String key = entry.getKey();
            if (!fileManager.hasJavaName(key)) {
                blockKeysToRemove.add(key);
                continue;
            }
            for (Map.Entry<String, ArrayList<BlockBean>> blockEntry : entry.getValue().entrySet()) {
                for (BlockBean blockBean : blockEntry.getValue()) {
                    if (blockBean.opCode.equals("intentSetScreen")) {
                        boolean activityExists = false;
                        for (ProjectFileBean activity : fileManager.getActivities()) {
                            if (activity.getActivityName().equals(blockBean.parameters.get(1))) {
                                activityExists = true;
                                break;
                            }
                        }
                        if (!activityExists) blockBean.parameters.set(1, "");
                    }
                }
            }
        }
        for (String key : blockKeysToRemove) blockMap.remove(key);
    }

    public void syncMedia(ResourceManager resources) {
        syncSounds(resources, null);
        syncFonts(resources, null);
    }

    public void syncFonts(ResourceManager resources, Map<BlockBean, String> previous) {
        resetMissingMedia(
                Set.of("setTypeface"),
                new HashSet<>(resources.getFontNames()),
                "default_font",
                previous);
    }

    public void syncSounds(ResourceManager resources, Map<BlockBean, String> previous) {
        resetMissingMedia(
                Set.of("mediaplayerCreate", "soundpoolLoad"),
                new HashSet<>(resources.getSoundNames()),
                "",
                previous);
    }

    private void resetMissingMedia(
            Set<String> operations,
            Set<String> names,
            String fallback,
            Map<BlockBean, String> previous) {
        for (var file : blockMap.values()) {
            for (var blocks : file.values()) {
                for (var block : blocks) {
                    if (!operations.contains(block.opCode) || block.parameters.size() < 2) continue;
                    String name = block.parameters.get(1);
                    if (fallback.equals(name) || names.contains(name)) continue;
                    if (previous != null) previous.put(block, name);
                    block.parameters.set(1, fallback);
                }
            }
        }
    }

    /**
     * Removes a view and all its associated events and block references. For custom view files,
     * also cleans up onBindCustomView block references across all files that use this custom view.
     *
     * @param fileBean the file containing the view
     * @param targetBean the view to remove
     */
    public void removeView(ProjectFileBean fileBean, ViewBean targetBean) {
        removeView(fileBean, targetBean, null);
    }

    public void removeViews(
            ProjectFileBean fileBean, List<ViewBean> views, RemovedViewLogic removedLogic) {
        removedLogic.clear();
        for (int i = views.size() - 1; i >= 0; i--) {
            removeView(fileBean, views.get(i), removedLogic);
        }
    }

    private void removeView(
            ProjectFileBean fileBean, ViewBean targetBean, RemovedViewLogic removedLogic) {
        if (!viewMap.containsKey(fileBean.getXmlName())) return;
        ArrayList<ViewBean> views = viewMap.get(fileBean.getXmlName());
        for (int i = views.size() - 1; i >= 0; i--) {
            if (views.get(i).id.equals(targetBean.id)) {
                views.remove(i);
                break;
            }
        }
        if (fileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
            removePageTargetEvents(
                    fileBean.getEventJavaName(),
                    targetBean.id,
                    targetBean.customView,
                    removedLogic);
        } else if (fileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER) {
            removeEvents(
                    fileBean.getEventJavaName(),
                    event ->
                            targetBean.id.equals(event.targetId)
                                    && event.eventType == fileBean.getViewEventType(),
                    targetBean.customView,
                    removedLogic);
        }
        updateViewReferences(
                fileBean,
                ViewReferences.replacements(this, fileBean, targetBean.id, null),
                removedLogic);
    }

    public void removeDrawer(ProjectFileBean activity) {
        ViewHistoryManager.discardHistory(projectId, activity.getDrawerXmlName());
        removeEvents(
                activity.getJavaName(),
                event -> event.eventType == EventBean.EVENT_TYPE_DRAWER_VIEW);
        var views = viewMap.remove(activity.getDrawerXmlName());
        if (views == null) return;
        var drawer =
                new ProjectFileBean(
                        ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, activity.getDrawerName());
        var names = new HashMap<String, String>();
        for (ViewBean view : views) {
            names.putAll(ViewReferences.replacements(this, drawer, view.id, null));
        }
        updateViewReferences(drawer, names, null);
    }

    public void clearRowBinding(
            ProjectFileBean layout, ViewBean list, String previousRow, RemovedViewLogic history) {
        if (layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW) return;
        String opcode = ViewReferences.customViewOpcode(list.type);
        if (opcode == null) return;
        String file = layout.getEventJavaName();
        int type = layout.getViewEventType();
        removeEvents(
                file,
                event ->
                        event.eventType == type
                                && list.id.equals(event.targetId)
                                && "onBindCustomView".equals(event.eventName),
                previousRow,
                history);
        if (ViewReferences.hasCustomView(list)) return;

        var names = ViewReferences.replacements(this, layout, list.id, null);
        for (var entry : getBlockMap(file).entrySet()) {
            if (type == EventBean.EVENT_TYPE_VIEW && entry.getKey().endsWith("_onBindCustomView"))
                continue;
            var blocks = entry.getValue();
            var detached = new HashSet<String>();
            for (var block : blocks) {
                if (!opcode.equals(block.opCode) || block.parameters.isEmpty()) continue;
                String target = block.parameters.get(0);
                BlockBean field = null;
                if (target.startsWith("@")) {
                    field = RemovedViewLogic.findBlock(blocks, target.substring(1));
                    if (field == null || !"getVar".equals(field.opCode)) continue;
                }
                if (!names.containsKey(field == null ? target : field.spec)) continue;
                if (history != null)
                    history.rememberReference(file, entry.getKey(), block, 0, field);
                if (field != null) detached.add(target);
                block.parameters.set(0, "");
            }
            if (detached.isEmpty()) continue;
            for (var block : blocks) {
                if (block.parameters != null) detached.removeAll(block.parameters);
            }
            blocks.removeIf(block -> detached.contains("@" + block.id));
        }
    }

    public void renameViewReferences(ProjectFileBean layout, ViewBean view) {
        for (var child : getViews(layout.getXmlName())) {
            if (view.preId.equals(child.parent)) child.parent = view.id;
        }
        if (layout.fileType != ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW) {
            String file = layout.getEventJavaName();
            int type = layout.getViewEventType();
            var blocks = getBlockMap(file);
            for (EventBean event : getEvents(file)) {
                if (event.eventType != type || !view.preId.equals(event.targetId)) continue;
                var body = blocks.remove(event.getEventKey());
                event.targetId = view.id;
                if (body != null) blocks.put(event.getEventKey(), body);
            }
        }
        var names = ViewReferences.replacements(this, layout, view.preId, view.id);
        updateViewReferences(layout, names, null);
        if (layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW) {
            var history = ViewHistoryManager.forProject(projectId);
            if (history != null) history.renameRowViews(layout.fileName, names);
        }
    }

    private void updateViewReferences(
            ProjectFileBean layout, Map<String, String> names, RemovedViewLogic history) {
        if (layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW) {
            for (String xml : viewMap.keySet()) {
                for (var adapter : getCustomViewBeans(xml)) {
                    if (!layout.fileName.equals(adapter.customView)) continue;
                    boolean drawer = xml.startsWith("_drawer_");
                    String screen =
                            xml.substring(
                                    drawer ? "_drawer_".length() : 0,
                                    xml.length() - ".xml".length());
                    String file = ProjectFileBean.getJavaName(screen);
                    int type =
                            drawer ? EventBean.EVENT_TYPE_DRAWER_VIEW : EventBean.EVENT_TYPE_VIEW;
                    String key = EventBean.getEventKey(type, adapter.id, "onBindCustomView");
                    updateReferencesInStack(file, key, getBlocks(file, key), names, null, history);
                }
            }
            return;
        }

        boolean drawer = layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER;
        String file = layout.getEventJavaName();
        for (var entry : getBlockMap(file).entrySet()) {
            // A row has its own unqualified IDs. Drawer fields are qualified in both scopes.
            if (!drawer && entry.getKey().endsWith("_onBindCustomView")) continue;
            updateReferencesInStack(file, entry.getKey(), entry.getValue(), names, null, history);
        }
    }

    public void removeFirebaseComponents(ProjectLibraryBean libraryBean) {
        if (libraryBean.useYn.equals("Y")) return;
        for (String key : new ArrayList<>(componentMap.keySet())) {
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE_STORAGE);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH_PHONE);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE_CLOUD_MESSAGE);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH_GOOGLE_LOGIN);
        }
    }

    public void removeAdmobViewsAndComponents(
            ProjectLibraryBean libraryBean, ProjectFileManager fileManager) {
        if (libraryBean.useYn.equals("Y")) return;
        removeLibraryViews(fileManager, ViewBean.VIEW_TYPE_WIDGET_ADVIEW);
        for (String key : new ArrayList<>(componentMap.keySet())) {
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_INTERSTITIAL_AD);
            removeComponentsByType(key, ComponentBean.COMPONENT_TYPE_REWARDED_VIDEO_AD);
        }
    }

    /**
     * Parses the logic data file format, populating variables, lists, MoreBlocks, components,
     * events, and blocks maps. The format uses {@code @sectionName} as section delimiters.
     *
     * @param reader a reader over the decrypted logic file content
     * @throws IOException if reading fails
     */
    public void readLogicData(BufferedReader reader) throws IOException {
        logicLoadState.read(
                () -> {
                    HashMap<String, ArrayList<Pair<Integer, String>>> parsedVariableMap =
                            new HashMap<>();
                    HashMap<String, ArrayList<Pair<Integer, String>>> parsedListMap =
                            new HashMap<>();
                    HashMap<String, ArrayList<Pair<String, String>>> parsedMoreBlockMap =
                            new HashMap<>();
                    HashMap<String, ArrayList<ComponentBean>> parsedComponentMap = new HashMap<>();
                    HashMap<String, ArrayList<EventBean>> parsedEventMap = new HashMap<>();
                    HashMap<String, HashMap<String, ArrayList<BlockBean>>> parsedBlockMap =
                            new HashMap<>();
                    StringBuilder contentBuffer = new StringBuilder();
                    String sectionName = "";
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.isEmpty()) continue;
                        if (line.charAt(0) == '@') {
                            if (!sectionName.isEmpty()) {
                                parseLogicSection(
                                        sectionName,
                                        contentBuffer.toString(),
                                        parsedVariableMap,
                                        parsedListMap,
                                        parsedMoreBlockMap,
                                        parsedComponentMap,
                                        parsedEventMap,
                                        parsedBlockMap);
                                contentBuffer = new StringBuilder();
                            }
                            sectionName = line.substring(1);
                            if (sectionName.trim().isEmpty())
                                throw new IOException("Empty project section header");
                        } else {
                            if (sectionName.isEmpty() && !line.matches("[ \\t]*"))
                                throw new IOException("Project data before a section header");
                            contentBuffer.append(line);
                            contentBuffer.append("\n");
                        }
                    }
                    if (!sectionName.isEmpty())
                        parseLogicSection(
                                sectionName,
                                contentBuffer.toString(),
                                parsedVariableMap,
                                parsedListMap,
                                parsedMoreBlockMap,
                                parsedComponentMap,
                                parsedEventMap,
                                parsedBlockMap);
                    for (var entry : parsedEventMap.entrySet()) {
                        var blocks = parsedBlockMap.get(entry.getKey());
                        if (blocks != null) migrateDrawerEvents(entry.getValue(), blocks);
                    }
                    variableMap = parsedVariableMap;
                    listMap = parsedListMap;
                    moreBlockMap = parsedMoreBlockMap;
                    componentMap = parsedComponentMap;
                    eventMap = parsedEventMap;
                    blockMap = parsedBlockMap;
                });
    }

    private static void migrateDrawerEvents(
            List<EventBean> events, Map<String, ArrayList<BlockBean>> blocks) {
        Set<String> pageKeys = new HashSet<>();
        for (var event : events) {
            if (event.eventType != EventBean.EVENT_TYPE_DRAWER_VIEW) {
                pageKeys.add(event.getEventKey());
            }
        }
        for (var event : events) {
            if (event.eventType != EventBean.EVENT_TYPE_DRAWER_VIEW) continue;
            String key = event.getEventKey();
            if (blocks.containsKey(key)) continue;
            String oldKey =
                    EventBean.getEventKey(
                            EventBean.EVENT_TYPE_VIEW, event.targetId, event.eventName);
            var body = blocks.get(oldKey);
            if (body == null) continue;
            if (pageKeys.contains(oldKey)) {
                // Older projects used a single editable chain for both listeners.
                var copy = new ArrayList<BlockBean>(body.size());
                for (BlockBean block : body) copy.add(block.clone());
                blocks.put(key, copy);
            } else {
                blocks.put(key, blocks.remove(oldKey));
            }
        }
    }

    /**
     * Initializes a default FAB (Floating Action Button) view for the given file if one does not
     * already exist. The FAB is positioned at bottom-right with 16dp margins.
     *
     * @param fileName the Java filename key
     */
    public void initFab(String fileName) {
        if (fabMap.containsKey(fileName)) return;
        ViewBean viewBean = new ViewBean("_fab", ViewBean.VIEW_TYPE_WIDGET_FAB);
        LayoutBean layoutBean = viewBean.layout;
        layoutBean.marginLeft = 16;
        layoutBean.marginTop = 16;
        layoutBean.marginRight = 16;
        layoutBean.marginBottom = 16;
        layoutBean.layoutGravity = LayoutBean.GRAVITY_BOTTOM | LayoutBean.GRAVITY_RIGHT;
        fabMap.put(fileName, viewBean);
    }

    /**
     * Adds a new event to the specified file.
     *
     * @param fileName the Java filename key
     * @param eventType the event type
     * @param targetType the event target type
     * @param targetId the target ID (e.g. view ID or component ID)
     * @param eventName the event name
     */
    public void addEvent(
            String fileName, int eventType, int targetType, String targetId, String eventName) {
        addEventBean(fileName, new EventBean(eventType, targetType, targetId, eventName));
    }

    /**
     * Adds a new component to the specified file.
     *
     * @param fileName the Java filename key
     * @param componentType the component type index (see {@link ComponentBean} type constants)
     * @param componentId the component ID
     */
    public void addComponent(String fileName, int componentType, String componentId) {
        if (!componentMap.containsKey(fileName)) componentMap.put(fileName, new ArrayList<>());
        componentMap.get(fileName).add(new ComponentBean(componentType, componentId));
    }

    /**
     * Adds a new component with an extra parameter to the specified file.
     *
     * @param fileName the Java filename key
     * @param componentType the component type index
     * @param componentId the component ID
     * @param parameterValue additional configuration parameter
     */
    public void addComponentWithParam(
            String fileName, int componentType, String componentId, String parameterValue) {
        if (!componentMap.containsKey(fileName)) componentMap.put(fileName, new ArrayList<>());
        componentMap
                .get(fileName)
                .add(new ComponentBean(componentType, componentId, parameterValue));
    }

    static void updateReferencesInStack(
            String file,
            String key,
            List<BlockBean> blocks,
            Map<String, String> names,
            ClassInfo component,
            RemovedViewLogic history) {
        var removedIds = new HashSet<String>();
        for (int i = blocks.size() - 1; i >= 0; i--) {
            var block = blocks.get(i);
            String replacement = names.get(block.spec);
            if (replacement == null) continue;
            var type = block.getClassInfo();
            if (type == null) continue;
            boolean matches =
                    component == null ? type.isView() : type.isExactType(component.getClassName());
            if (!matches) continue;
            if (replacement.isEmpty()) {
                if (history != null) history.rememberBlock(file, key, i, block);
                removedIds.add("@" + block.id);
                blocks.remove(i);
            } else {
                block.spec = replacement;
            }
        }
        for (var block : blocks) {
            if (block.parameters == null || block.parameters.isEmpty()) continue;
            var slots = block.getParamClassInfo();
            for (int i = 0; i < block.parameters.size(); i++) {
                String value = block.parameters.get(i);
                String replacement = names.get(value);
                if (removedIds.contains(value)) {
                    replacement = "";
                } else {
                    if (replacement == null || i >= slots.size()) continue;
                    var slot = slots.get(i);
                    if (slot == null) continue;
                    boolean matches =
                            component == null ? slot.isView() : component.isAssignableFrom(slot);
                    if (!matches) continue;
                }
                if (history != null) history.rememberReference(file, key, block, i, null);
                block.parameters.set(i, replacement);
            }
        }
    }

    public void addEventBean(String fileName, EventBean eventBean) {
        if (!eventMap.containsKey(fileName)) eventMap.put(fileName, new ArrayList<>());
        eventMap.get(fileName).add(eventBean);
    }

    public void addView(String fileName, ViewBean viewBean) {
        if (!viewMap.containsKey(fileName)) viewMap.put(fileName, new ArrayList<>());
        viewMap.get(fileName).add(viewBean);
    }

    public void addMoreBlock(String fileName, String moreBlockName, String moreBlockSpec) {
        if (!moreBlockMap.containsKey(fileName)) moreBlockMap.put(fileName, new ArrayList<>());
        moreBlockMap.get(fileName).add(new Pair<>(moreBlockName, moreBlockSpec));
    }

    public void putBlocks(String fileName, String blockKey, ArrayList<BlockBean> blocks) {
        if (!blockMap.containsKey(fileName)) blockMap.put(fileName, new HashMap<>());
        blockMap.get(fileName).put(blockKey, blocks);
    }

    public final void serializeLogicData(StringBuilder buffer) {
        if (variableMap != null && !variableMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<Pair<Integer, String>>> entry :
                    variableMap.entrySet()) {
                ArrayList<Pair<Integer, String>> variables = entry.getValue();
                if (variables == null || variables.isEmpty()) continue;
                StringBuilder contentBuilder = new StringBuilder();
                for (Pair<Integer, String> varEntry : variables) {
                    contentBuilder
                            .append(varEntry.first)
                            .append(":")
                            .append(varEntry.second)
                            .append("\n");
                }
                buffer.append("@").append(entry.getKey()).append("_var").append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (listMap != null && !listMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<Pair<Integer, String>>> entry : listMap.entrySet()) {
                ArrayList<Pair<Integer, String>> listEntries = entry.getValue();
                if (listEntries == null || listEntries.isEmpty()) continue;
                StringBuilder contentBuilder = new StringBuilder();
                for (Pair<Integer, String> listEntry : listEntries) {
                    contentBuilder
                            .append(listEntry.first)
                            .append(":")
                            .append(listEntry.second)
                            .append("\n");
                }
                buffer.append("@").append(entry.getKey()).append("_list").append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (moreBlockMap != null && !moreBlockMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<Pair<String, String>>> entry :
                    moreBlockMap.entrySet()) {
                ArrayList<Pair<String, String>> moreBlocks = entry.getValue();
                if (moreBlocks == null || moreBlocks.isEmpty()) continue;
                StringBuilder contentBuilder = new StringBuilder();
                for (Pair<String, String> moreBlockEntry : moreBlocks) {
                    contentBuilder
                            .append(moreBlockEntry.first)
                            .append(":")
                            .append(moreBlockEntry.second)
                            .append("\n");
                }
                buffer.append("@").append(entry.getKey()).append("_func").append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (componentMap != null && !componentMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<ComponentBean>> entry : componentMap.entrySet()) {
                ArrayList<ComponentBean> components = entry.getValue();
                if (components == null || components.isEmpty()) continue;
                StringBuilder contentBuilder = new StringBuilder();
                for (ComponentBean componentBean : components) {
                    componentBean.clearClassInfo();
                    contentBuilder.append(gson.toJson(componentBean)).append("\n");
                }
                buffer.append("@").append(entry.getKey()).append("_components").append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (eventMap != null && !eventMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<EventBean>> entry : eventMap.entrySet()) {
                ArrayList<EventBean> events = entry.getValue();
                if (events == null || events.isEmpty()) continue;
                StringBuilder contentBuilder = new StringBuilder();
                for (EventBean eventBean : events) {
                    contentBuilder.append(gson.toJson(eventBean)).append("\n");
                    // An empty drawer section prevents re-importing the page's blocks on reload.
                    if (eventBean.eventType == EventBean.EVENT_TYPE_DRAWER_VIEW
                            && getBlocks(entry.getKey(), eventBean.getEventKey()).isEmpty()) {
                        buffer.append("@")
                                .append(entry.getKey())
                                .append("_")
                                .append(eventBean.getEventKey())
                                .append("\n\n");
                    }
                }
                buffer.append("@").append(entry.getKey()).append("_events").append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (blockMap != null && !blockMap.isEmpty()) {
            for (Map.Entry<String, HashMap<String, ArrayList<BlockBean>>> entry :
                    blockMap.entrySet()) {
                String key = entry.getKey();
                HashMap<String, ArrayList<BlockBean>> blockEntryMap = entry.getValue();
                if (blockEntryMap == null || blockEntryMap.isEmpty()) continue;
                for (Map.Entry<String, ArrayList<BlockBean>> blockEntry :
                        blockEntryMap.entrySet()) {
                    ArrayList<BlockBean> blocks = blockEntry.getValue();
                    if (blocks == null || blocks.isEmpty()) continue;
                    StringBuilder contentBuilder = new StringBuilder();
                    for (BlockBean blockBean : blocks) {
                        contentBuilder.append(gson.toJson(blockBean)).append("\n");
                    }
                    buffer.append("@")
                            .append(key)
                            .append("_")
                            .append(blockEntry.getKey())
                            .append("\n");
                    buffer.append(contentBuilder).append("\n");
                }
            }
        }
    }

    public String getMoreBlockSpec(String fileName, String moreBlockName) {
        if (!moreBlockMap.containsKey(fileName)) return "";
        ArrayList<Pair<String, String>> moreBlocks = moreBlockMap.get(fileName);
        if (moreBlocks == null) return "";
        for (Pair<String, String> moreBlockEntry : moreBlocks) {
            if (moreBlockEntry.first.equals(moreBlockName)) return moreBlockEntry.second;
        }
        return "";
    }

    public ArrayList<String> getComponentIdsByType(String fileName, int componentType) {
        ArrayList<String> componentIds = new ArrayList<>();
        if (!componentMap.containsKey(fileName)) return componentIds;
        ArrayList<ComponentBean> components = componentMap.get(fileName);
        if (components == null) return componentIds;
        for (ComponentBean componentBean : components) {
            if (componentBean.type == componentType) componentIds.add(componentBean.componentId);
        }
        return componentIds;
    }

    public ArrayList<ViewBean> getViewWithChildren(String fileName, ViewBean viewBean) {
        ArrayList<ViewBean> result = new ArrayList<>();
        result.add(viewBean);
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views != null) {
            result.addAll(getChildViews(views, viewBean));
        }
        return result;
    }

    public HashMap<String, ArrayList<BlockBean>> getBlockMap(String fileName) {
        return blockMap.containsKey(fileName) ? blockMap.get(fileName) : new HashMap<>();
    }

    public void clearAllData() {
        if (viewMap != null) viewMap.clear();
        if (blockMap != null) blockMap.clear();
        if (variableMap != null) variableMap.clear();
        if (listMap != null) listMap.clear();
        if (moreBlockMap != null) moreBlockMap.clear();
        if (componentMap != null) componentMap.clear();
        if (eventMap != null) eventMap.clear();
        viewMap = new HashMap<>();
        blockMap = new HashMap<>();
        variableMap = new HashMap<>();
        listMap = new HashMap<>();
        moreBlockMap = new HashMap<>();
        componentMap = new HashMap<>();
        eventMap = new HashMap<>();
        fabMap = new HashMap<>();
    }

    public void syncImages(ResourceManager resourceManager) {
        HashSet<String> imageNames = new HashSet<>(resourceManager.getImageNames());
        for (ArrayList<ViewBean> views : viewMap.values()) {
            for (ViewBean viewBean : views) {
                if (!imageNames.contains(viewBean.layout.backgroundResource))
                    viewBean.layout.backgroundResource = null;
                if (!imageNames.contains(viewBean.image.resName))
                    viewBean.image.resName = "default_image";
            }
        }
        for (ViewBean viewBean : fabMap.values()) {
            if (!imageNames.contains(viewBean.image.resName)) viewBean.image.resName = "NONE";
        }
        for (HashMap<String, ArrayList<BlockBean>> fileBlocks : blockMap.values()) {
            for (ArrayList<BlockBean> blocks : fileBlocks.values()) {
                for (BlockBean blockBean : blocks) {
                    if ("setImage".equals(blockBean.opCode)) {
                        if (!imageNames.contains(blockBean.parameters.get(1)))
                            blockBean.parameters.set(1, "default_image");
                        continue;
                    }
                    if ("setBgResource".equals(blockBean.opCode)
                            && !imageNames.contains(blockBean.parameters.get(1)))
                        blockBean.parameters.set(1, "NONE");
                }
            }
        }
    }

    public void removeFab(ProjectFileBean fileBean) {
        if (fabMap.containsKey(fileBean.getXmlName())) fabMap.remove(fileBean.getXmlName());
        removePageTargetEvents(fileBean.getJavaName(), "_fab", null, null);
    }

    public void removeMapViews(ProjectLibraryBean libraryBean, ProjectFileManager fileManager) {
        if (!libraryBean.isEnabled()) {
            removeLibraryViews(fileManager, ViewBean.VIEW_TYPE_WIDGET_MAPVIEW);
        }
    }

    private void removeLibraryViews(ProjectFileManager fileManager, int viewType) {
        var layouts = new ArrayList<>(fileManager.getActivities());
        layouts.addAll(fileManager.getCustomViews());
        for (ProjectFileBean layout : layouts) {
            var views = new ArrayList<>(getViews(layout.getXmlName()));
            for (ViewBean view : views) {
                if (view.type == viewType) {
                    removeView(layout, view);
                }
            }
        }
    }

    public void readViewData(BufferedReader reader) throws IOException {
        viewLoadState.read(
                () -> {
                    HashMap<String, ArrayList<ViewBean>> parsedViewMap = new HashMap<>();
                    HashMap<String, ViewBean> parsedFabMap = new HashMap<>();
                    StringBuilder contentBuffer = new StringBuilder();
                    String sectionName = "";
                    String line;
                    while ((line = reader.readLine()) != null) {
                        if (line.length() <= 0) continue;
                        if (line.charAt(0) == '@') {
                            if (sectionName.length() > 0) {
                                parseViewSection(
                                        sectionName,
                                        contentBuffer.toString(),
                                        parsedViewMap,
                                        parsedFabMap);
                                contentBuffer = new StringBuilder();
                            }
                            sectionName = line.substring(1);
                            if (sectionName.trim().isEmpty())
                                throw new IOException("Empty project section header");
                            continue;
                        }
                        if (sectionName.isEmpty() && !line.matches("[ \\t]*"))
                            throw new IOException("Project data before a section header");
                        contentBuffer.append(line);
                        contentBuffer.append("\n");
                    }
                    if (sectionName.length() > 0 && contentBuffer.length() > 0)
                        parseViewSection(
                                sectionName, contentBuffer.toString(), parsedViewMap, parsedFabMap);
                    viewMap = parsedViewMap;
                    fabMap = parsedFabMap;
                });
    }

    public void addListVariable(String fileName, int listType, String listName) {
        if (!listMap.containsKey(fileName)) listMap.put(fileName, new ArrayList<>());
        listMap.get(fileName).add(new Pair<>(listType, listName));
    }

    public void removeComponent(String fileName, ComponentBean componentBean) {
        if (!componentMap.containsKey(fileName)) return;
        ArrayList<ComponentBean> components = componentMap.get(fileName);
        if (!components.contains(componentBean)) return;
        components.remove(componentBean);
        removePageTargetEvents(fileName, componentBean.componentId, null, null);
        var names = Collections.singletonMap(componentBean.componentId, "");
        for (var entry : getBlockMap(fileName).entrySet()) {
            updateReferencesInStack(
                    fileName,
                    entry.getKey(),
                    entry.getValue(),
                    names,
                    componentBean.getClassInfo(),
                    null);
        }
        buildConfig.constVarComponent.handleDeleteComponent(componentBean.componentId);
    }

    public final void serializeViewData(StringBuilder buffer) {
        if (viewMap != null && !viewMap.isEmpty()) {
            for (Map.Entry<String, ArrayList<ViewBean>> entry : viewMap.entrySet()) {
                ArrayList<ViewBean> viewBeans = entry.getValue();
                if (viewBeans == null || viewBeans.isEmpty()) continue;
                ArrayList<ViewBean> sortedViews = getSortedRootViews(viewBeans);
                StringBuilder contentBuilder = new StringBuilder();
                if (sortedViews != null && !sortedViews.isEmpty()) {
                    for (ViewBean viewBean : sortedViews) {
                        viewBean.clearClassInfo();
                        contentBuilder.append(gson.toJson(viewBean)).append("\n");
                    }
                }
                buffer.append("@").append(entry.getKey()).append("\n");
                buffer.append(contentBuilder).append("\n");
            }
        }
        if (fabMap != null && !fabMap.isEmpty()) {
            for (Map.Entry<String, ViewBean> entry : fabMap.entrySet()) {
                ViewBean viewBean = entry.getValue();
                if (viewBean == null) continue;
                buffer.append("@").append(entry.getKey()).append("_fab").append("\n");
                buffer.append(gson.toJson(viewBean)).append("\n");
                buffer.append("\n");
            }
        }
    }

    public ViewBean getViewBean(String fileName, String viewId) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return null;
        for (int b = 0; b < views.size(); b++) {
            ViewBean viewBean = views.get(b);
            if (viewId.equals(viewBean.id)) return viewBean;
        }
        return null;
    }

    public ArrayList<String> getListNames(String fileName) {
        ArrayList<String> listNames = new ArrayList<>();
        if (!listMap.containsKey(fileName)) return listNames;
        ArrayList<Pair<Integer, String>> listVars = listMap.get(fileName);
        if (listVars == null) return listNames;
        for (Pair<Integer, String> listVar : listVars) listNames.add(listVar.second);
        return listNames;
    }

    public ArrayList<ComponentBean> getComponentsByType(String fileName, int componentType) {
        ArrayList<ComponentBean> filteredComponents = new ArrayList<>();
        if (!componentMap.containsKey(fileName)) return filteredComponents;
        ArrayList<ComponentBean> components = componentMap.get(fileName);
        if (components == null) return filteredComponents;
        for (ComponentBean componentBean : components) {
            if (componentBean.type == componentType) filteredComponents.add(componentBean);
        }
        return filteredComponents;
    }

    public void addVariable(String fileName, int variableType, String variableName) {
        if (!variableMap.containsKey(fileName)) variableMap.put(fileName, new ArrayList<>());
        variableMap.get(fileName).add(new Pair<>(variableType, variableName));
    }

    public boolean hasLogicBackup() {
        return ProjectMetadataFile.changedBackup(fileUtil, projectId, "logic") != null;
    }

    public ArrayList<VariableReference> findVariableReferences(
            String fileName, String variableName, boolean isList, String customType) {
        return findVariableReferences(
                fileName,
                new BlockVariable(variableName, isList, customType),
                buildConfig.packageName,
                null,
                List.of());
    }

    public ArrayList<VariableReference> findVariableReferences(
            String fileName,
            BlockVariable variable,
            String packageName,
            String currentEvent,
            List<BlockBean> canvasBlocks) {
        var references = new ArrayList<VariableReference>();
        var events = new HashMap<String, List<BlockBean>>();
        var savedEvents = blockMap.get(fileName);
        if (savedEvents != null) events.putAll(savedEvents);
        if (currentEvent != null) events.put(currentEvent, canvasBlocks);
        String className =
                fileName.endsWith(".java")
                        ? fileName.substring(0, fileName.length() - 5)
                        : fileName;
        SourceBlockReferences sourceBlocks =
                new SourceBlockReferences(className, packageName, variable.name());
        for (var entry : events.entrySet()) {
            String blockEntryKey = entry.getKey();
            List<BlockBean> blocks = entry.getValue();
            Map<String, String> sourceMatches = sourceBlocks.find(blocks);
            for (BlockBean blockBean : blocks) {
                String sourceLine = sourceMatches.get(blockBean.id);
                if ("addSourceDirectly".equals(blockBean.opCode)) {
                    if (sourceLine == null) continue;
                } else if (!variable.isUsedBy(blockBean)) {
                    continue;
                }
                references.add(
                        new VariableReference(
                                blockEntryKey,
                                blockBean.opCode,
                                blockBean.spec,
                                blockBean.type,
                                blockBean.id,
                                new ArrayList<>(blockBean.parameters),
                                sourceLine));
            }
        }
        return references;
    }

    public static class VariableReference {
        public final String blockEntryKey;
        public final String opCode;
        public final String blockSpec;
        public final String blockType;
        public final String blockId;
        public final ArrayList<String> parameters;
        public final String sourceLine;

        public VariableReference(
                String blockEntryKey,
                String opCode,
                String blockSpec,
                String blockType,
                String blockId,
                ArrayList<String> parameters,
                String sourceLine) {
            this.blockEntryKey = blockEntryKey;
            this.opCode = opCode;
            this.blockSpec = blockSpec;
            this.blockType = blockType;
            this.blockId = blockId;
            this.parameters = parameters;
            this.sourceLine = sourceLine;
        }
    }

    public ArrayList<ViewBean> getViews(String fileName) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        return views != null ? views : new ArrayList<>();
    }

    public ArrayList<String> getListNamesByType(String fileName, int listType) {
        ArrayList<String> filteredNames = new ArrayList<>();
        if (!listMap.containsKey(fileName)) return filteredNames;
        ArrayList<Pair<Integer, String>> listVars = listMap.get(fileName);
        if (listVars == null) return filteredNames;
        for (Pair<Integer, String> listEntry : listVars) {
            if (listEntry.first == listType) filteredNames.add(listEntry.second);
        }
        return filteredNames;
    }

    public ArrayList<Pair<Integer, String>> getViewsByType(String fileName, String viewTypeName) {
        ArrayList<Pair<Integer, String>> filteredViews = new ArrayList<>();
        ArrayList<ViewBean> viewBeans = viewMap.get(fileName);
        if (viewBeans == null) return filteredViews;
        for (ViewBean viewBean : viewBeans) {
            Pair<Integer, String> pair;
            if (viewTypeName.equals("CheckBox")) {
                if (viewBean.getClassInfo().matchesType("CompoundButton")) {
                    pair = new Pair<>(viewBean.type, viewBean.id);
                } else {
                    continue;
                }
            } else if (viewBean.getClassInfo().matchesType(viewTypeName)) {
                pair = new Pair<>(viewBean.type, viewBean.id);
            } else {
                continue;
            }
            filteredViews.add(pair);
        }
        return filteredViews;
    }

    public void removeEvent(String fileName, EventBean event) {
        removeEvents(
                fileName,
                existing ->
                        existing.eventType == event.eventType
                                && existing.targetId.equals(event.targetId)
                                && existing.eventName.equals(event.eventName));
    }

    public boolean hasViewBackup() {
        return ProjectMetadataFile.changedBackup(fileUtil, projectId, "view") != null;
    }

    public boolean hasComponent(String fileName, int componentType, String componentId) {
        ArrayList<ComponentBean> components = componentMap.get(fileName);
        if (components == null) return false;
        for (ComponentBean componentBean : components) {
            if (componentBean.type == componentType
                    && componentBean.componentId.equals(componentId)) return true;
        }
        return false;
    }

    public ArrayList<ComponentBean> getComponents(String fileName) {
        return !componentMap.containsKey(fileName) ? new ArrayList<>() : componentMap.get(fileName);
    }

    public ArrayList<String> getVariableNamesByType(String fileName, int variableType) {
        ArrayList<String> varNames = new ArrayList<>();
        if (!variableMap.containsKey(fileName)) return varNames;
        ArrayList<Pair<Integer, String>> varEntries = variableMap.get(fileName);
        if (varEntries == null) return varNames;
        for (Pair<Integer, String> varEntry : varEntries) {
            if (varEntry.first == variableType) varNames.add(varEntry.second);
        }
        return varNames;
    }

    public void loadLogicFromData() {
        loadLogicIfPresent(ProjectMetadataFile.data(fileUtil, projectId, "logic"));
    }

    public boolean hasListVariable(String fileName, int listType, String listName) {
        ArrayList<Pair<Integer, String>> listVars = listMap.get(fileName);
        if (listVars == null) return false;
        for (Pair<Integer, String> listEntry : listVars) {
            if (listEntry.first == listType && listEntry.second.equals(listName)) return true;
        }
        return false;
    }

    public boolean hasCompoundButtonView(String fileName, String viewId) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.getClassInfo().matchesType("CompoundButton") && viewBean.id.equals(viewId))
                return true;
        }
        return false;
    }

    public ArrayList<ViewBean> getCustomViewBeans(String xmlName) {
        ArrayList<ViewBean> customViews = new ArrayList<>();
        ArrayList<ViewBean> viewBeans = viewMap.get(xmlName);
        if (viewBeans == null) return customViews;
        for (ViewBean viewBean : viewBeans) {
            if (ViewReferences.hasCustomView(viewBean)) customViews.add(viewBean);
        }
        return customViews;
    }

    public void loadLogicFromBackup() {
        loadLogicIfPresent(ProjectMetadataFile.backup(fileUtil, projectId, "logic"));
    }

    public boolean loadChangedLogicBackup() {
        return loadLogicIfPresent(ProjectMetadataFile.changedBackup(fileUtil, projectId, "logic"));
    }

    public boolean hasComponentOfType(String fileName, int componentType) {
        ArrayList<ComponentBean> components = componentMap.get(fileName);
        if (components == null) return false;
        for (ComponentBean component : components) {
            if (component.type == componentType) return true;
        }
        return false;
    }

    public boolean hasVariable(String fileName, int variableType, String variableName) {
        ArrayList<Pair<Integer, String>> varEntries = variableMap.get(fileName);
        if (varEntries == null) return false;
        for (Pair<Integer, String> varEntry : varEntries) {
            if (varEntry.first == variableType && varEntry.second.equals(variableName)) return true;
        }
        return false;
    }

    public boolean isMoreBlockUsed(String fileName, String moreBlockName) {
        HashMap<String, ArrayList<BlockBean>> blockEntryMap = blockMap.get(fileName);
        if (blockEntryMap == null) return false;
        String moreBlockKey = moreBlockName + "_moreBlock";
        for (Map.Entry<String, ArrayList<BlockBean>> entry : blockEntryMap.entrySet()) {
            if (entry.getKey().equals(moreBlockKey)) continue;
            for (BlockBean blockBean : entry.getValue()) {
                if (blockBean.opCode.equals("definedFunc")) {
                    int spaceIdx = blockBean.spec.indexOf(" ");
                    String specStr = blockBean.spec;
                    String funcName = specStr;
                    if (spaceIdx > 0) funcName = specStr.substring(0, spaceIdx);
                    if (funcName.equals(moreBlockName)) return true;
                }
            }
        }
        return false;
    }

    public ArrayList<EventBean> getEvents(String fileName) {
        return !eventMap.containsKey(fileName) ? new ArrayList<>() : eventMap.get(fileName);
    }

    public void loadViewFromData() {
        loadViewIfPresent(ProjectMetadataFile.data(fileUtil, projectId, "view"));
    }

    public void removeComponentsByType(String fileName, int componentType) {
        if (!componentMap.containsKey(fileName)) return;
        ArrayList<ComponentBean> components = getComponentsByType(fileName, componentType);
        if (components != null && !components.isEmpty()) {
            for (ComponentBean component : components) removeComponent(fileName, component);
        }
    }

    public boolean hasViewOfType(String fileName, int viewType, String viewId) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.type == viewType && viewBean.id.equals(viewId)) return true;
        }
        return false;
    }

    public boolean hasTextView(String fileName, String viewId) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.getClassInfo().matchesType("TextView") && viewBean.id.equals(viewId))
                return true;
        }
        return false;
    }

    public ViewBean getFabView(String fileName) {
        if (!fabMap.containsKey(fileName)) initFab(fileName);
        return fabMap.get(fileName);
    }

    public void loadViewFromBackup() {
        loadViewIfPresent(ProjectMetadataFile.backup(fileUtil, projectId, "view"));
    }

    public boolean loadChangedViewBackup() {
        return loadViewIfPresent(ProjectMetadataFile.changedBackup(fileUtil, projectId, "view"));
    }

    public boolean hasView(String fileName, String viewId) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.id.equals(viewId)) return true;
        }
        return false;
    }

    public ArrayList<Pair<String, String>> getMoreBlocks(String fileName) {
        return moreBlockMap.containsKey(fileName) ? moreBlockMap.get(fileName) : new ArrayList<>();
    }

    public void resetProject() {
        projectId = "";
        clearAllData();
    }

    @SuppressWarnings("unchecked")
    private void parseLogicSection(
            String sectionKey,
            String sectionContent,
            HashMap<String, ArrayList<Pair<Integer, String>>> targetVariableMap,
            HashMap<String, ArrayList<Pair<Integer, String>>> targetListMap,
            HashMap<String, ArrayList<Pair<String, String>>> targetMoreBlockMap,
            HashMap<String, ArrayList<ComponentBean>> targetComponentMap,
            HashMap<String, ArrayList<EventBean>> targetEventMap,
            HashMap<String, HashMap<String, ArrayList<BlockBean>>> targetBlockMap)
            throws IOException {
        if (sectionContent.isEmpty()
                && !sectionKey.contains(".java_" + EventBean.DRAWER_KEY_PREFIX)) return;
        try {
            ProjectDataParser parser = new ProjectDataParser(sectionKey);
            String parsedFileName = parser.getFileName();
            ProjectDataParser.DataType dataType = parser.getDataType();
            switch (dataType) {
                case VARIABLE:
                    targetVariableMap.put(
                            parsedFileName,
                            (ArrayList<Pair<Integer, String>>)
                                    parser.parseDataStrict(sectionContent));
                    break;
                case LIST:
                    targetListMap.put(
                            parsedFileName,
                            (ArrayList<Pair<Integer, String>>)
                                    parser.parseDataStrict(sectionContent));
                    break;
                case COMPONENT:
                    targetComponentMap.put(
                            parsedFileName,
                            (ArrayList<ComponentBean>) parser.parseDataStrict(sectionContent));
                    break;
                case EVENT:
                    targetEventMap.put(
                            parsedFileName,
                            (ArrayList<EventBean>) parser.parseDataStrict(sectionContent));
                    break;
                case MORE_BLOCK:
                    targetMoreBlockMap.put(
                            parsedFileName,
                            (ArrayList<Pair<String, String>>)
                                    parser.parseDataStrict(sectionContent));
                    break;
                case EVENT_BLOCK:
                    ArrayList<BlockBean> blocks =
                            sectionContent.isEmpty()
                                    ? new ArrayList<>()
                                    : parser.parseDataStrict(sectionContent);
                    targetBlockMap
                            .computeIfAbsent(parsedFileName, ignored -> new HashMap<>())
                            .put(parser.getBlockKey(), blocks);
                    break;
                default:
                    throw new IOException("Unexpected logic section type");
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("Invalid logic section '" + sectionKey + "'", e);
        }
    }

    public void parseLogicSection(String sectionKey, String sectionContent) {
        try {
            parseLogicSection(
                    sectionKey,
                    sectionContent,
                    variableMap,
                    listMap,
                    moreBlockMap,
                    componentMap,
                    eventMap,
                    blockMap);
        } catch (IOException e) {
            logicLoadState.failed(e);
            Log.e("ProjectDataStore", "Invalid logic section: " + sectionKey, e);
        }
    }

    public ArrayList<Pair<Integer, String>> getListVariables(String fileName) {
        return listMap.containsKey(fileName) ? listMap.get(fileName) : new ArrayList<>();
    }

    public boolean saveAllData() {
        if (!saveViewAndLogic(SketchwarePaths.getDataPath(projectId))) return false;
        deleteBackupFiles();
        return true;
    }

    @SuppressWarnings("unchecked")
    private void parseViewSection(
            String sectionKey,
            String sectionContent,
            HashMap<String, ArrayList<ViewBean>> targetViewMap,
            HashMap<String, ViewBean> targetFabMap)
            throws IOException {
        try {
            ProjectDataParser parser = new ProjectDataParser(sectionKey);
            String parsedFileName = parser.getFileName();
            ProjectDataParser.DataType dataType = parser.getDataType();
            if (dataType == ProjectDataParser.DataType.VIEW) {
                targetViewMap.put(parsedFileName, parser.parseDataStrict(sectionContent));
            } else if (dataType == ProjectDataParser.DataType.FAB) {
                targetFabMap.put(parsedFileName, parser.parseDataStrict(sectionContent));
            } else {
                throw new IOException("Unexpected view section type");
            }
        } catch (IOException | RuntimeException e) {
            throw new IOException("Invalid view section '" + sectionKey + "'", e);
        }
    }

    public void parseViewSection(String sectionKey, String sectionContent) {
        try {
            parseViewSection(sectionKey, sectionContent, viewMap, fabMap);
        } catch (IOException e) {
            viewLoadState.failed(e);
            Log.e("ProjectDataStore", "Invalid view section: " + sectionKey, e);
        }
    }

    public ArrayList<Pair<Integer, String>> getVariables(String fileName) {
        return variableMap.containsKey(fileName) ? variableMap.get(fileName) : new ArrayList<>();
    }

    public boolean saveAllBackup() {
        return saveViewAndLogic(SketchwarePaths.getBackupPath(projectId));
    }

    private boolean saveViewAndLogic(String directory) {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            var view =
                    CompletableFuture.supplyAsync(
                            () -> saveViewFile(directory + File.separator + "view"), pool);
            var logic =
                    CompletableFuture.supplyAsync(
                            () -> saveLogicFile(directory + File.separator + "logic"), pool);
            // Both writers must finish before a failed save can be rolled back.
            CompletableFuture.allOf(view, logic).join();
            return view.join() && logic.join();
        } finally {
            pool.shutdown();
        }
    }

    public final boolean saveLogicFile(String filePath) {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        return ProjectMetadataFile.write(fileUtil, filePath, this::serializeLogicData);
    }

    private void removePageTargetEvents(
            String fileName, String targetId, String row, RemovedViewLogic removedLogic) {
        // Page widgets and components share IDs. Drawer widgets have their own layout.
        removeEvents(
                fileName,
                event ->
                        targetId.equals(event.targetId)
                                && (event.eventType == EventBean.EVENT_TYPE_VIEW
                                        || event.eventType == EventBean.EVENT_TYPE_COMPONENT),
                row,
                removedLogic);
    }

    private void removeEvents(String fileName, Predicate<EventBean> matches) {
        removeEvents(fileName, matches, null, null);
    }

    private void removeEvents(
            String fileName,
            Predicate<EventBean> matches,
            String row,
            RemovedViewLogic removedLogic) {
        ArrayList<EventBean> events = eventMap.get(fileName);
        if (events == null) return;
        var fileBlocks = blockMap.get(fileName);
        for (int i = events.size() - 1; i >= 0; i--) {
            EventBean eventBean = events.get(i);
            if (!matches.test(eventBean)) continue;
            if (removedLogic != null) removedLogic.rememberEvent(fileName, i, eventBean);
            events.remove(i);
            if (fileBlocks != null) {
                String key = eventBean.getEventKey();
                var blocks = fileBlocks.remove(key);
                if (blocks != null && removedLogic != null) {
                    removedLogic.rememberEventBlocks(
                            fileName,
                            key,
                            blocks,
                            "onBindCustomView".equals(eventBean.eventName) ? row : null);
                }
            }
        }
    }

    public final boolean saveViewFile(String filePath) {
        if (!canSave() || !ProjectDataManager.canSaveLoadedProject(projectId)) return false;
        return ProjectMetadataFile.write(fileUtil, filePath, this::serializeViewData);
    }

    public void removeMoreBlock(String fileName, String moreBlockName) {
        if (!moreBlockMap.containsKey(fileName)) return;
        ArrayList<Pair<String, String>> moreBlocks = moreBlockMap.get(fileName);
        if (moreBlocks == null) return;
        for (Pair<String, String> moreBlockEntry : moreBlocks) {
            if (moreBlockEntry.first.equals(moreBlockName)) {
                moreBlocks.remove(moreBlockEntry);
                break;
            }
        }
        String blockKey = moreBlockName + "_moreBlock";
        HashMap<String, ArrayList<BlockBean>> blockEntryMap = blockMap.get(fileName);
        if (blockEntryMap != null) {
            blockEntryMap.remove(blockKey);
        }
    }

    public void removeListVariable(String fileName, String listName) {
        if (!listMap.containsKey(fileName)) return;
        ArrayList<Pair<Integer, String>> listVars = listMap.get(fileName);
        if (listVars == null) return;
        for (Pair<Integer, String> listEntry : listVars) {
            if (listEntry.second.equals(listName)) {
                listVars.remove(listEntry);
                break;
            }
        }
    }

    public void removeVariable(String fileName, String variableName) {
        if (!variableMap.containsKey(fileName)) return;
        ArrayList<Pair<Integer, String>> varEntries = variableMap.get(fileName);
        if (varEntries == null) return;
        for (Pair<Integer, String> varEntry : varEntries) {
            if (varEntry.second.equals(variableName)) {
                varEntries.remove(varEntry);
                break;
            }
        }
    }

    public void renameVariable(String fileName, BlockVariable variable, String newName) {
        var declarations = (variable.isList() ? listMap : variableMap).get(fileName);
        if (declarations != null) {
            for (int i = 0; i < declarations.size(); i++) {
                var entry = declarations.get(i);
                if (entry.second.equals(variable.declaration())) {
                    declarations.set(
                            i, new Pair<>(entry.first, variable.declarationWithName(newName)));
                    break;
                }
            }
        }

        var events = blockMap.get(fileName);
        if (events == null) return;
        for (var blocks : events.values()) {
            for (BlockBean block : blocks) {
                variable.renameIn(block, newName);
            }
        }
    }

    public boolean hasViewType(String fileName, int viewType) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.type == viewType) return true;
        }
        return false;
    }

    public boolean hasViewMatchingType(String fileName, String viewTypeName) {
        ArrayList<ViewBean> views = viewMap.get(fileName);
        if (views == null) return false;
        for (ViewBean viewBean : views) {
            if (viewBean.getClassInfo().matchesType(viewTypeName)) return true;
        }
        return false;
    }

    public final String getSimpleClassName(String className) {
        String simpleName = className;
        if (simpleName.contains(".")) {
            String[] parts = simpleName.split("\\.");
            simpleName = parts[parts.length - 1];
        }
        return simpleName;
    }
}
