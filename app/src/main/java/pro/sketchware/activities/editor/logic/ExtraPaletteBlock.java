package pro.sketchware.activities.editor.logic;

import android.os.Handler;
import android.os.Looper;
import android.util.Pair;
import android.view.View;
import androidx.annotation.AttrRes;
import androidx.annotation.StringRes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Locale;
import java.util.function.IntConsumer;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.makeblock.ReturnMoreblockManager;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.block.BlockSpecParser;
import pro.sketchware.core.block.BlockTypeUtils;
import pro.sketchware.core.block.view.BlockAppearance;
import pro.sketchware.core.block.view.BlockColorMapper;
import pro.sketchware.core.codegen.BuiltinBlockLocalization;
import pro.sketchware.core.codegen.ExtraBlockFile;
import pro.sketchware.core.codegen.LayoutGenerator;
import pro.sketchware.core.project.FileResConfig;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.ViewReferences;
import pro.sketchware.core.resources.StringResourceResolver;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.locale.LocalizedDisplayNames;

/**
 * Populates the logic editor's palette with blocks for each category.
 *
 * <p>When the user selects a palette category (e.g. "Variables", "Control", a component category,
 * or "More Blocks"), this class fills the palette panel with the appropriate draggable block
 * templates. It handles:
 *
 * <ul>
 *   <li>Built-in variable/list/map blocks
 *   <li>Component-specific blocks (per component type)
 *   <li>View-specific blocks (per view type in the current layout)
 *   <li>Custom view blocks (for RecyclerView/ListView/etc. custom views)
 *   <li>MoreBlock definitions (user-created functions)
 *   <li>Extra blocks loaded from {@code .sketchware/resources/block/} JSON files
 * </ul>
 *
 * @see LogicEditorActivity
 * @see ExtraBlocks
 */
public class ExtraPaletteBlock {
    private static final int MAX_BLOCK_SEARCH_RESULTS = 120;
    private static final int ASYNC_EXTRA_PALETTE_THRESHOLD = 120;
    private static final int RENDER_BATCH_SIZE = 24;
    private static final int SEARCH_INDEX_EXTRA_PALETTE_BATCH_SIZE = 48;
    private static final int ASYNC_SEARCH_RESULTS_THRESHOLD = 80;

    private final String eventName;
    private final String javaName;
    private final String sc_id;

    private final LogicClickListener clickListener;
    private final ExtraBlocks extraBlocks;
    private final FileResConfig frc;
    private final HashMap<String, Boolean> widgetUsage = new HashMap<>();
    private final ProjectFileBean projectFile;
    private final Boolean isViewBindingEnabled;
    public LogicEditorActivity logicEditor;
    private ArrayList<HashMap<String, Object>> cachedStringsListMap;
    private final Handler searchIndexHandler = new Handler(Looper.getMainLooper());
    private final Runnable searchIndexStepRunnable = this::buildNextSearchIndexChunk;
    private Runnable pendingRender;
    private final ArrayList<SearchPaletteEntry> searchPaletteEntries = new ArrayList<>();
    private final ArrayList<HashMap<String, Object>> pendingSearchExtraPaletteBlocks =
            new ArrayList<>();
    private boolean isSearchIndexBuilt = false;
    private boolean isSearchIndexBuilding = false;
    private int nextSearchPaletteIndex = 0;
    private int nextSearchExtraPaletteBlockIndex = 0;
    private String pendingSearchQuery = "";

    private interface SearchPaletteEntry {
        void render(LogicEditorActivity logicEditor);
    }

    private record SearchCategoryEntry(String title, @AttrRes int textColor)
            implements SearchPaletteEntry {
        @Override
        public void render(LogicEditorActivity logicEditor) {
            logicEditor.addPaletteCategory(title, textColor);
        }
    }

    private enum SearchBlockKind {
        SPEC,
        COMPONENT,
        DEPRECATED
    }

    private record SearchBlockEntry(
            SearchBlockKind kind,
            String spec,
            String blockType,
            String componentType,
            String opCode,
            String searchText)
            implements SearchPaletteEntry {
        @Override
        public void render(LogicEditorActivity logicEditor) {
            switch (kind) {
                case SPEC -> logicEditor.createPaletteBlockWithSpec(spec, blockType, opCode);
                case COMPONENT ->
                        logicEditor.createPaletteBlockWithComponent(
                                spec, blockType, componentType, opCode);
                case DEPRECATED -> logicEditor.addDeprecatedBlock("", blockType, opCode);
            }
        }
    }

    private final class SearchIndexCollector
            implements LogicEditorActivity.PaletteBuildInterceptor {
        private final View placeholderView = new View(logicEditor);

        @Override
        public void addDeprecatedBlock(String message, String type, String opCode) {
            if (message != null && !message.isEmpty()) {
                searchPaletteEntries.add(
                        new SearchCategoryEntry(message, R.attr.colorOnSurfaceVariant));
            }
            addBlock(SearchBlockKind.DEPRECATED, "", type, null, opCode);
        }

        @Override
        public void addPaletteCategory(String categoryName, @AttrRes int textColor) {
            searchPaletteEntries.add(new SearchCategoryEntry(categoryName, textColor));
        }

        @Override
        public View createPaletteBlockWithSpec(String spec, String blockType, String opCode) {
            addBlock(SearchBlockKind.SPEC, spec, blockType, null, opCode);
            return placeholderView;
        }

        @Override
        public View createPaletteBlockWithComponent(
                String spec, String blockType, String componentType, String opCode) {
            addBlock(SearchBlockKind.COMPONENT, spec, blockType, componentType, opCode);
            return placeholderView;
        }

        private void addBlock(
                SearchBlockKind kind,
                String spec,
                String blockType,
                String componentType,
                String opCode) {
            searchPaletteEntries.add(
                    new SearchBlockEntry(
                            kind,
                            spec,
                            blockType,
                            componentType,
                            opCode,
                            buildPaletteSearchText(spec, blockType, componentType, opCode)));
        }
    }

    /**
     * Creates an ExtraPaletteBlock bound to the given logic editor.
     *
     * @param logicEditorActivity the logic editor activity instance
     * @param isViewBindingEnabled whether ViewBinding is enabled for this project
     */
    public ExtraPaletteBlock(
            LogicEditorActivity logicEditorActivity, Boolean isViewBindingEnabled) {
        logicEditor = logicEditorActivity;
        eventName = logicEditorActivity.eventName;

        projectFile = logicEditor.projectFile;
        javaName = projectFile.getJavaName();
        sc_id = logicEditor.scId;
        this.isViewBindingEnabled = isViewBindingEnabled;

        frc = new FileResConfig(sc_id);
        extraBlocks = new ExtraBlocks(logicEditor);
        clickListener = new LogicClickListener(logicEditor);
    }

    private boolean isWidgetUsed(String widgetType) {
        if (ApplicationSettings.isSettingEnabled(
                ApplicationSettings.SETTING_SHOW_EVERY_SINGLE_BLOCK)) {
            return true;
        }

        return widgetUsage.computeIfAbsent(
                widgetType,
                type ->
                        ProjectDataManager.getProjectDataManager(sc_id)
                                        .hasViewMatchingType(logicEditor.viewSelectorLayout(), type)
                                || hasDrawerWidget(type));
    }

    private boolean hasDrawerWidget(String type) {
        return projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                && ProjectDataManager.getProjectDataManager(sc_id)
                        .hasViewMatchingType(projectFile.getDrawerXmlName(), type);
    }

    /**
     * @see ReturnMoreblockManager#listMoreblocks(Iterator, LogicEditorActivity)
     */
    private void moreBlocks() {
        ReturnMoreblockManager.listMoreblocks(
                ProjectDataManager.getProjectDataManager(sc_id).getMoreBlocks(javaName).iterator(),
                logicEditor);
    }

    private boolean addVariableGroup(int variableType, String blockType, @StringRes int title) {
        var names =
                ProjectDataManager.getProjectDataManager(sc_id)
                        .getVariableNamesByType(javaName, variableType);
        if (names.isEmpty()) return false;

        logicEditor.addPaletteCategory(title);
        for (String name : names) {
            logicEditor.createPaletteBlockWithSpec(name, blockType, "getVar").setTag(name);
        }
        return true;
    }

    private void variables() {
        boolean hasBooleans =
                addVariableGroup(
                        ExtraMenuBean.VARIABLE_TYPE_BOOLEAN,
                        "b",
                        R.string.logic_editor_category_boolean);
        boolean hasNumbers =
                addVariableGroup(
                        ExtraMenuBean.VARIABLE_TYPE_NUMBER,
                        "d",
                        R.string.logic_editor_category_number);
        boolean hasStrings =
                addVariableGroup(
                        ExtraMenuBean.VARIABLE_TYPE_STRING,
                        "s",
                        R.string.logic_editor_category_string);
        boolean hasMaps =
                addVariableGroup(
                        ExtraMenuBean.VARIABLE_TYPE_MAP, "a", R.string.logic_editor_category_map);

        ArrayList<String> customVariables =
                ProjectDataManager.getProjectDataManager(sc_id)
                        .getVariableNamesByType(
                                javaName, ExtraMenuBean.VARIABLE_TYPE_CUSTOM_LEGACY);
        for (int i = 0; i < customVariables.size(); i++) {
            if (i == 0)
                logicEditor.addPaletteCategory(R.string.logic_editor_category_custom_variable);

            String[] split = customVariables.get(i).split(" ");
            if (split.length > 1) {
                logicEditor
                        .createPaletteBlockWithComponent(split[1], "v", split[0], "getVar")
                        .setTag(customVariables.get(i));
            } else {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.extra_block_error_invalid_var),
                                i + 1,
                                customVariables.get(i)));
            }
        }

        ArrayList<String> customVariables2 =
                ProjectDataManager.getProjectDataManager(sc_id)
                        .getVariableNamesByType(
                                javaName, ExtraMenuBean.VARIABLE_TYPE_CUSTOM_DECLARATION);
        for (int i = 0; i < customVariables2.size(); i++) {
            if (i == 0)
                logicEditor.addPaletteCategory(R.string.logic_editor_category_custom_variable);

            String variable = customVariables2.get(i);
            String variableType = CustomVariableUtil.getVariableType(variable);
            String variableName = CustomVariableUtil.getVariableName(variable);
            if (variableType != null && variableName != null) {
                String type =
                        switch (variableType) {
                            case "boolean", "Boolean" -> "b";
                            case "String" -> "s";
                            case "double",
                                    "Double",
                                    "int",
                                    "Integer",
                                    "float",
                                    "Float",
                                    "long",
                                    "Long",
                                    "short",
                                    "Short" ->
                                    "d";
                            default -> "v";
                        };
                logicEditor
                        .createPaletteBlockWithComponent(variableName, type, variableType, "getVar")
                        .setTag(variable);
            } else {
                logicEditor.addPaletteCategory(
                        String.format(
                                Helper.getResString(R.string.logic_editor_invalid_label), variable),
                        R.attr.colorError);
            }
        }
        PrimaryPaletteBlocks.primaryBlocksA(
                logicEditor, hasBooleans, hasNumbers, hasStrings, hasMaps);
        blockViews();
        blockEvents();
        extraBlocks.eventBlocks();
        blockComponents();
    }

    private void blockComponents() {
        ArrayList<ComponentBean> components =
                ProjectDataManager.getProjectDataManager(sc_id).getComponents(javaName);
        boolean first = true;
        for (ComponentBean component : components) {
            if (component.type == ComponentBean.COMPONENT_TYPE_FRAGMENT_ADAPTER) continue;
            if (first) {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_components);
                first = false;
            }
            logicEditor
                    .createPaletteBlockWithComponent(
                            component.componentId,
                            "p",
                            ComponentBean.getComponentTypeName(component.type),
                            "getVar")
                    .setTag(component.componentId);
        }
    }

    private void blockViews() {
        boolean row = "onBindCustomView".equals(eventName);
        addViewBlocks(
                logicEditor.viewSelectorLayout(),
                row
                        ? R.string.logic_editor_category_custom_views
                        : R.string.logic_editor_category_views,
                false);
        if (row) {
            logicEditor.createPaletteBlock(" ", "notifyDataSetChanged");
            logicEditor.createPaletteBlock("c", "viewOnClick");
            logicEditor.createPaletteBlock("c", "viewOnLongClick");
            logicEditor.createPaletteBlock("c", "checkboxOnChecked");
            logicEditor.createPaletteBlock("b", "checkboxIsChecked");
        }
        if (projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            addViewBlocks(
                    projectFile.getDrawerXmlName(),
                    R.string.logic_editor_category_drawer_views,
                    true);
        }
    }

    private void addViewBlocks(String layout, int title, boolean drawer) {
        var views = ProjectDataManager.getProjectDataManager(sc_id).getViews(layout);
        boolean first = true;
        for (var view : views) {
            if (!LayoutGenerator.hasViewId(view)) continue;
            if (first) {
                logicEditor.addPaletteCategory(title);
                first = false;
            }
            String id = ViewReferences.name(view.id, drawer, isViewBindingEnabled);
            logicEditor
                    .createPaletteBlockWithComponent(id, "v", view.getViewTypeName(), "getVar")
                    .setTag(drawer ? ProjectFileBean.getDrawerName(view.id) : id);
        }
    }

    private void blockEvents() {
        switch (eventName) {
            case "onTabAdded", "onTabLayoutNewTabAdded" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_fragment_tablayout);
                logicEditor.createPaletteBlock("f", "returnTitle");
            }
            case "onFragmentAdded" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_fragment_tablayout);
                logicEditor.createPaletteBlock("f", "returnFragment");
            }
            case "onScrollChanged" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_listview);
                logicEditor.createPaletteBlock("d", "listscrollparam");
                logicEditor.createPaletteBlock("d", "getLastVisiblePosition");
            }
            case "onScrollChanged2" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_recyclerview);
                logicEditor.createPaletteBlock("d", "recyclerscrollparam");
            }
            case "onPageChanged" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_viewpager);
                logicEditor.createPaletteBlock("d", "pagerscrollparam");
            }
            case "onCreateOptionsMenu" -> {
                logicEditor.addPaletteCategory(R.string.logic_editor_category_menu);
                logicEditor.createPaletteBlock(" ", "menuInflater");
                logicEditor.createPaletteBlock(" ", "menuAddItem");
                logicEditor.createPaletteBlock(" ", "menuAddMenuItem");
                logicEditor.createPaletteBlock("c", "menuAddSubmenu");
                logicEditor.createPaletteBlock(" ", "submenuAddItem");
            }
            default -> {}
        }
    }

    private void list() {
        for (Pair<Integer, String> list :
                ProjectDataManager.getProjectDataManager(sc_id).getListVariables(javaName)) {
            int type = list.first;
            String name = list.second;

            switch (type) {
                case ExtraMenuBean.LIST_TYPE_NUMBER,
                        ExtraMenuBean.LIST_TYPE_STRING,
                        ExtraMenuBean.LIST_TYPE_MAP ->
                        logicEditor
                                .createPaletteBlockWithComponent(
                                        name, "l", BlockColorMapper.getListTypeName(type), "getVar")
                                .setTag(name);
                default -> {
                    String variableName = CustomVariableUtil.getVariableName(name);
                    if (variableName != null) {
                        logicEditor
                                .createPaletteBlockWithComponent(
                                        variableName, "l", "List", "getVar")
                                .setTag(name);
                    } else {
                        logicEditor.addPaletteCategory(
                                String.format(
                                        Helper.getResString(R.string.logic_editor_invalid_label),
                                        name),
                                R.attr.colorError);
                    }
                }
            }
        }

        PrimaryPaletteBlocks.primaryBlocksB(
                logicEditor,
                extraBlocks.isListUsed(ExtraMenuBean.LIST_TYPE_NUMBER),
                extraBlocks.isListUsed(ExtraMenuBean.LIST_TYPE_STRING),
                extraBlocks.isListUsed(ExtraMenuBean.LIST_TYPE_MAP));
    }

    public void invalidateStringsCache() {
        cachedStringsListMap = null;
        cancelPendingWork();
    }

    public void searchAllBlocks(String query) {
        cancelPendingRender();
        pendingSearchQuery = query;
        if (!isSearchIndexBuilt) {
            if (!isSearchIndexBuilding) {
                showSearchLoadingState();
                startSearchIndexBuild();
            }
            return;
        }
        showSearchResults(query);
    }

    private void showSearchResults(String query) {
        ArrayList<SearchPaletteEntry> matchedEntries = new ArrayList<>();
        int count = collectSearchResults(query, matchedEntries);
        if (count == 0) {
            logicEditor.clearPalette();
            logicEditor.paletteBlock.showMessageIfEmpty(R.string.search_blocks_no_results);
            return;
        }
        renderRows(
                matchedEntries.size(),
                count > ASYNC_SEARCH_RESULTS_THRESHOLD,
                i -> matchedEntries.get(i).render(logicEditor));
    }

    public void setBlock(int paletteId) {
        cancelPendingWork();
        extraBlocks.invalidateCustomVarCache();
        if (paletteId > PaletteSelector.MORE_BLOCKS && !eventName.equals("Import")) {
            var blocks = ExtraBlockFile.getExtraBlockData(String.valueOf(paletteId));
            renderRows(
                    blocks.size(),
                    blocks.size() > ASYNC_EXTRA_PALETTE_THRESHOLD,
                    i -> renderExtraPaletteBlock(blocks.get(i), i + 1));
            return;
        }
        logicEditor.paletteBlock.runBulkUpdate(
                () -> {
                    logicEditor.clearPalette();
                    populatePalette(paletteId);
                });
        logicEditor.paletteBlock.showMessageIfEmpty(
                switch (paletteId) {
                    case PaletteSelector.VARIABLES -> R.string.logic_editor_message_no_variables;
                    case PaletteSelector.LISTS -> R.string.logic_editor_message_no_lists;
                    default -> R.string.logic_palette_empty;
                });
    }

    public void cancelPendingWork() {
        stopSearchIndexBuild();
        cancelPendingRender();
        searchPaletteEntries.clear();
        isSearchIndexBuilt = false;
        pendingSearchQuery = "";
    }

    private void startSearchIndexBuild() {
        searchPaletteEntries.clear();
        extraBlocks.invalidateCustomVarCache();
        nextSearchPaletteIndex = 0;
        nextSearchExtraPaletteBlockIndex = 0;
        pendingSearchExtraPaletteBlocks.clear();
        isSearchIndexBuilding = true;
        logicEditor.setPaletteBuildInterceptor(new SearchIndexCollector());
        if (eventName.equals("Import")) {
            // Only Operators differs from the shared Import palette.
            populatePalette(PaletteSelector.VARIABLES);
            logicEditor.addPaletteCategory(R.string.block_category_operator);
            populatePalette(3);
            finishSearchIndexBuild();
            return;
        }
        searchIndexHandler.post(searchIndexStepRunnable);
    }

    private void buildNextSearchIndexChunk() {
        if (!isSearchIndexBuilding) {
            return;
        }

        if (!pendingSearchExtraPaletteBlocks.isEmpty()) {
            buildNextExtraPaletteSearchChunk();
            return;
        }

        var categories = logicEditor.paletteSelector.getAllPalettes();
        if (nextSearchPaletteIndex >= categories.size()) {
            finishSearchIndexBuild();
            return;
        }

        var palette = categories.get(nextSearchPaletteIndex++);
        logicEditor.addPaletteCategory(palette.text(), R.attr.colorOnSurfaceVariant);

        if (palette.index() > PaletteSelector.MORE_BLOCKS) {
            pendingSearchExtraPaletteBlocks.clear();
            pendingSearchExtraPaletteBlocks.addAll(
                    ExtraBlockFile.getExtraBlockData(String.valueOf(palette.index())));
            nextSearchExtraPaletteBlockIndex = 0;
            if (!pendingSearchExtraPaletteBlocks.isEmpty()) {
                buildNextExtraPaletteSearchChunk();
                return;
            }
        } else {
            populatePalette(palette.index());
        }

        searchIndexHandler.post(searchIndexStepRunnable);
    }

    private void buildNextExtraPaletteSearchChunk() {
        int endIndex =
                Math.min(
                        nextSearchExtraPaletteBlockIndex + SEARCH_INDEX_EXTRA_PALETTE_BATCH_SIZE,
                        pendingSearchExtraPaletteBlocks.size());
        for (int i = nextSearchExtraPaletteBlockIndex; i < endIndex; i++) {
            renderExtraPaletteBlock(pendingSearchExtraPaletteBlocks.get(i), i + 1);
        }

        nextSearchExtraPaletteBlockIndex = endIndex;
        if (nextSearchExtraPaletteBlockIndex == pendingSearchExtraPaletteBlocks.size()) {
            pendingSearchExtraPaletteBlocks.clear();
        }
        searchIndexHandler.post(searchIndexStepRunnable);
    }

    private void finishSearchIndexBuild() {
        if (!isSearchIndexBuilding) {
            return;
        }

        stopSearchIndexBuild();
        isSearchIndexBuilt = true;

        if (!pendingSearchQuery.isEmpty()) {
            showSearchResults(pendingSearchQuery);
        }
    }

    private void stopSearchIndexBuild() {
        searchIndexHandler.removeCallbacks(searchIndexStepRunnable);
        isSearchIndexBuilding = false;
        nextSearchPaletteIndex = 0;
        nextSearchExtraPaletteBlockIndex = 0;
        pendingSearchExtraPaletteBlocks.clear();
        logicEditor.setPaletteBuildInterceptor(null);
    }

    private void showSearchLoadingState() {
        logicEditor.paletteBlock.runBulkUpdate(
                () -> {
                    logicEditor.clearPalette();
                    logicEditor.paletteBlock.addCategoryHeader(
                            Helper.getResString(R.string.searching), R.attr.colorOnSurfaceVariant);
                });
    }

    private void renderRows(int count, boolean inBatches, IntConsumer addRow) {
        int batchSize = inBatches ? RENDER_BATCH_SIZE : count;
        class PaletteRender implements Runnable {
            int next;

            @Override
            public void run() {
                int end = Math.min(next + batchSize, count);
                logicEditor.paletteBlock.runBulkUpdate(
                        () -> {
                            if (next == 0) logicEditor.clearPalette();
                            while (next < end) addRow.accept(next++);
                        });
                if (next < count) {
                    searchIndexHandler.post(this);
                } else {
                    pendingRender = null;
                    logicEditor.paletteBlock.showMessageIfEmpty(R.string.logic_palette_empty);
                }
            }
        }
        pendingRender = new PaletteRender();
        pendingRender.run();
    }

    private void cancelPendingRender() {
        if (pendingRender == null) return;
        searchIndexHandler.removeCallbacks(pendingRender);
        pendingRender = null;
    }

    private int collectSearchResults(String query, ArrayList<SearchPaletteEntry> matchedEntries) {
        if (query.isEmpty()) return 0;
        String lowerQuery = query.toLowerCase(Locale.ROOT);
        int count = 0;
        SearchCategoryEntry pendingCategory = null;

        for (SearchPaletteEntry entry : searchPaletteEntries) {
            if (entry instanceof SearchCategoryEntry categoryEntry) {
                pendingCategory = categoryEntry;
                continue;
            }

            SearchBlockEntry blockEntry = (SearchBlockEntry) entry;
            if (!blockEntry.searchText().contains(lowerQuery)) continue;
            if (count == MAX_BLOCK_SEARCH_RESULTS) {
                matchedEntries.add(
                        0,
                        new SearchCategoryEntry(
                                logicEditor.getString(R.string.search_blocks_result_limit, count),
                                R.attr.colorOnSurfaceVariant));
                break;
            }

            if (pendingCategory != null) {
                matchedEntries.add(pendingCategory);
                pendingCategory = null;
            }

            matchedEntries.add(blockEntry);
            count++;
        }

        return count;
    }

    private String buildPaletteSearchText(
            String spec, String blockType, String componentType, String opCode) {
        var appearance = BlockAppearance.resolve(logicEditor, sc_id, spec, blockType, opCode);
        String source = appearance.spec();
        String display = BuiltinBlockLocalization.getSpec(logicEditor, opCode, source, false);
        String caption = paletteLabel(display);
        String visibleType = BlockSpecParser.componentType(componentType);
        String text = BlockAppearance.label(logicEditor, caption, blockType, visibleType, opCode);
        if (componentType != null && !componentType.equals(visibleType)) {
            text +=
                    '\n'
                            + BlockAppearance.label(
                                    logicEditor, caption, blockType, componentType, opCode);
        }
        if (!display.equals(source)) text += '\n' + paletteLabel(source);

        String secondary = appearance.spec2();
        if (!secondary.isEmpty()) {
            String label = BuiltinBlockLocalization.getSpec(logicEditor, opCode, secondary, true);
            text += '\n' + label;
            if (!label.equals(secondary)) text += '\n' + secondary;
        }
        return text.toLowerCase(Locale.ROOT);
    }

    private String paletteLabel(String spec) {
        return BlockSpecParser.labelText(
                spec, id -> LocalizedDisplayNames.getMenuDisplayName(logicEditor, id));
    }

    private void populatePalette(int paletteId) {
        if (eventName.equals("Import")) {
            if (paletteId == 3) {
                logicEditor.createPaletteBlock(" ", "addSourceDirectly");
            } else {
                logicEditor.addPaletteCategory(R.string.extra_menu_import_hint);
                logicEditor.createPaletteBlock(" ", "customImport");
                logicEditor.createPaletteBlock(" ", "customImport2");
            }
            return;
        }

        switch (paletteId) {
            case -1:
                StringResourceResolver stringResourceResolver = new StringResourceResolver();
                if (cachedStringsListMap == null) {
                    cachedStringsListMap = new ArrayList<>();
                    String filePath =
                            SketchwarePaths.getProjectResourceValuesFilePath(sc_id, "strings.xml");
                    stringResourceResolver.convertXmlStringsToListMap(
                            FileUtil.readFileIfExist(filePath), cachedStringsListMap);
                }

                logicEditor.addPaletteLabel(
                        R.string.logic_editor_panel_button_open_resources_editor,
                        "openResourcesEditor");

                logicEditor.createPaletteBlock("s", "getResString");
                logicEditor.addPaletteCategory(R.string.logic_editor_category_saved_res_strings);
                if (!stringResourceResolver.isXmlStringsExist(cachedStringsListMap, "app_name")) {
                    logicEditor
                            .createPaletteBlockWithSpec("app_name", "s", "getResStr")
                            .setTag("S98ZCSapp_name");
                }

                for (int i = 0; i < cachedStringsListMap.size(); i++) {
                    String key = String.valueOf(cachedStringsListMap.get(i).get("key"));
                    logicEditor
                            .createPaletteBlockWithSpec(key, "s", "getResStr")
                            .setTag("S98ZCS" + key);
                }
                return;
            case PaletteSelector.VARIABLES:
                logicEditor.addVariableActions(false, clickListener);
                variables();
                return;

            case PaletteSelector.LISTS:
                logicEditor.addVariableActions(true, clickListener);
                list();
                return;

            case 2:
                PrimaryPaletteBlocks.primaryBlocksC(logicEditor);
                return;

            case 3:
                PrimaryPaletteBlocks.primaryBlocksD(logicEditor);
                return;

            case 4:
                logicEditor.createPaletteBlock("d", "mathGetDip");
                logicEditor.createPaletteBlock("d", "mathGetDisplayWidth");
                logicEditor.createPaletteBlock("d", "mathGetDisplayHeight");
                logicEditor.createPaletteBlock("d", "mathPi");
                logicEditor.createPaletteBlock("d", "mathE");
                logicEditor.createPaletteBlock("d", "mathPow");
                logicEditor.createPaletteBlock("d", "mathMin");
                logicEditor.createPaletteBlock("d", "mathMax");
                logicEditor.createPaletteBlock("d", "mathSqrt");
                logicEditor.createPaletteBlock("d", "mathAbs");
                logicEditor.createPaletteBlock("d", "mathRound");
                logicEditor.createPaletteBlock("d", "mathCeil");
                logicEditor.createPaletteBlock("d", "mathFloor");
                logicEditor.createPaletteBlock("d", "mathSin");
                logicEditor.createPaletteBlock("d", "mathCos");
                logicEditor.createPaletteBlock("d", "mathTan");
                logicEditor.createPaletteBlock("d", "mathAsin");
                logicEditor.createPaletteBlock("d", "mathAcos");
                logicEditor.createPaletteBlock("d", "mathAtan");
                logicEditor.createPaletteBlock("d", "mathExp");
                logicEditor.createPaletteBlock("d", "mathLog");
                logicEditor.createPaletteBlock("d", "mathLog10");
                logicEditor.createPaletteBlock("d", "mathToRadian");
                logicEditor.createPaletteBlock("d", "mathToDegree");
                return;

            case 5:
                extraBlocks.fileBlocks();
                logicEditor.addPaletteCategory(R.string.logic_editor_category_fileutil_blocks);
                if (!frc.getAssetsFile().isEmpty()) {
                    logicEditor.createPaletteBlock(" ", "getAssetFile");
                    logicEditor.createPaletteBlock("s", "copyAssetFile");
                }
                logicEditor.createPaletteBlock("s", "fileutilread");
                logicEditor.createPaletteBlock(" ", "fileutilwrite");
                logicEditor.createPaletteBlock(" ", "fileutilcopy");
                logicEditor.createPaletteBlock(" ", "fileutilcopydir");
                logicEditor.createPaletteBlock(" ", "fileutilmove");
                logicEditor.createPaletteBlock(" ", "fileutildelete");
                logicEditor.createPaletteBlock(" ", "renameFile");
                logicEditor.createPaletteBlock("b", "fileutilisexist");
                logicEditor.createPaletteBlock(" ", "fileutilmakedir");
                logicEditor.createPaletteBlock(" ", "fileutillistdir");
                logicEditor.createPaletteBlock("b", "fileutilisdir");
                logicEditor.createPaletteBlock("b", "fileutilisfile");
                logicEditor.createPaletteBlock("d", "fileutillength");
                logicEditor.createPaletteBlock("b", "fileutilStartsWith");
                logicEditor.createPaletteBlock("b", "fileutilEndsWith");
                logicEditor.createPaletteBlock("s", "fileutilGetLastSegmentPath");
                logicEditor.createPaletteBlock("s", "getExternalStorageDir");
                logicEditor.createPaletteBlock("s", "getPackageDataDir");
                logicEditor.createPaletteBlock("s", "getPublicDir");
                logicEditor.createPaletteBlock(" ", "resizeBitmapFileRetainRatio");
                logicEditor.createPaletteBlock(" ", "resizeBitmapFileToSquare");
                logicEditor.createPaletteBlock(" ", "resizeBitmapFileToCircle");
                logicEditor.createPaletteBlock(" ", "resizeBitmapFileWithRoundedBorder");
                logicEditor.createPaletteBlock(" ", "cropBitmapFileFromCenter");
                logicEditor.createPaletteBlock(" ", "rotateBitmapFile");
                logicEditor.createPaletteBlock(" ", "scaleBitmapFile");
                logicEditor.createPaletteBlock(" ", "skewBitmapFile");
                logicEditor.createPaletteBlock(" ", "setBitmapFileColorFilter");
                logicEditor.createPaletteBlock(" ", "setBitmapFileBrightness");
                logicEditor.createPaletteBlock(" ", "setBitmapFileContrast");
                logicEditor.createPaletteBlock("d", "getJpegRotate");
                return;

            case 6:
                logicEditor.createPaletteBlock(" ", "setEnable");
                logicEditor.createPaletteBlock("b", "getEnable");
                logicEditor.createPaletteBlock(" ", "setVisible");
                logicEditor.createPaletteBlock("b", "checkViewVisibility");
                logicEditor.createPaletteBlock(" ", "setElevation");
                logicEditor.createPaletteBlock(" ", "setRotate");
                logicEditor.createPaletteBlock("d", "getRotate");
                logicEditor.createPaletteBlock(" ", "setAlpha");
                logicEditor.createPaletteBlock("d", "getAlpha");
                logicEditor.createPaletteBlock(" ", "setTranslationX");
                logicEditor.createPaletteBlock("d", "getTranslationX");
                logicEditor.createPaletteBlock(" ", "setTranslationY");
                logicEditor.createPaletteBlock("d", "getTranslationY");
                logicEditor.createPaletteBlock(" ", "setScaleX");
                logicEditor.createPaletteBlock("d", "getScaleX");
                logicEditor.createPaletteBlock(" ", "setScaleY");
                logicEditor.createPaletteBlock("d", "getScaleY");
                logicEditor.createPaletteBlock("d", "getLocationX");
                logicEditor.createPaletteBlock("d", "getLocationY");
                logicEditor.createPaletteBlock("d", "getHeight");
                logicEditor.createPaletteBlock("d", "getWidth");
                logicEditor.createPaletteBlock(" ", "requestFocus");
                logicEditor.createPaletteBlock(" ", "removeView");
                logicEditor.createPaletteBlock(" ", "removeViews");
                logicEditor.createPaletteBlock(" ", "addView");
                logicEditor.createPaletteBlockWithComponent("", "v", "View", "viewGetChildAt");
                logicEditor.createPaletteBlock(" ", "addViews");
                logicEditor.createPaletteBlock(" ", "setGravity");
                logicEditor.createPaletteBlock(" ", "setColorFilterView");
                logicEditor.createPaletteBlock(" ", "setBgColor");
                logicEditor.createPaletteBlock(" ", "setBgResource");
                logicEditor.createPaletteBlock(" ", "setBgDrawable");
                logicEditor.createPaletteBlock(" ", "setStrokeView");
                logicEditor.createPaletteBlock(" ", "setCornerRadiusView");
                logicEditor.createPaletteBlock(" ", "setGradientBackground");
                logicEditor.createPaletteBlock(" ", "setRadiusAndStrokeView");
                {
                    boolean editTextUsed =
                            isWidgetUsed("EditText") || extraBlocks.isCustomVarUsed("EditText");
                    boolean textViewUsed =
                            isWidgetUsed("TextView")
                                    || extraBlocks.isCustomVarUsed("TextView")
                                    || editTextUsed;
                    boolean compoundButtonUsed =
                            isWidgetUsed("CompoundButton")
                                    || extraBlocks.isCustomVarUsed("CompoundButton")
                                    || extraBlocks.isCustomVarUsed("CheckBox")
                                    || extraBlocks.isCustomVarUsed("RadioButton")
                                    || extraBlocks.isCustomVarUsed("Switch")
                                    || extraBlocks.isCustomVarUsed("ToggleButton");
                    boolean autoCompleteTextViewUsed =
                            isWidgetUsed("AutoCompleteTextView")
                                    || extraBlocks.isCustomVarUsed("AutoCompleteTextView");
                    boolean multiAutoCompleteTextViewUsed =
                            isWidgetUsed("MultiAutoCompleteTextView")
                                    || extraBlocks.isCustomVarUsed("MultiAutoCompleteTextView");
                    boolean imageViewUsed =
                            isWidgetUsed("ImageView")
                                    || isWidgetUsed("CircleImageView")
                                    || extraBlocks.isCustomVarUsed("ImageView");
                    boolean ratingBarUsed =
                            isWidgetUsed("RatingBar") || extraBlocks.isCustomVarUsed("RatingBar");
                    boolean seekBarUsed =
                            isWidgetUsed("SeekBar") || extraBlocks.isCustomVarUsed("SeekBar");
                    boolean progressBarUsed =
                            isWidgetUsed("ProgressBar")
                                    || extraBlocks.isCustomVarUsed("ProgressBar");
                    boolean videoViewUsed =
                            isWidgetUsed("VideoView") || extraBlocks.isCustomVarUsed("VideoView");
                    boolean webViewUsed =
                            isWidgetUsed("WebView") || extraBlocks.isCustomVarUsed("WebView");

                    if (textViewUsed
                            || compoundButtonUsed
                            || autoCompleteTextViewUsed
                            || multiAutoCompleteTextViewUsed
                            || imageViewUsed
                            || ratingBarUsed
                            || seekBarUsed
                            || progressBarUsed
                            || videoViewUsed
                            || webViewUsed) {
                        logicEditor.addPaletteCategory(R.string.logic_editor_category_widgets);

                        if (textViewUsed) {
                            logicEditor.createPaletteBlock(" ", "setText");
                            logicEditor.createPaletteBlock("s", "getText");
                            logicEditor.createPaletteBlock(" ", "setTypeface");
                            logicEditor.createPaletteBlock(" ", "setTextColor");
                            logicEditor.createPaletteBlock(" ", "setTextSize");
                        }

                        if (editTextUsed) {
                            logicEditor.createPaletteBlock(" ", "setHint");
                            logicEditor.createPaletteBlock(" ", "setHintTextColor");
                            logicEditor.createPaletteBlock(" ", "EditTextdiableSuggestion");
                            logicEditor.createPaletteBlock(" ", "EditTextLines");
                            logicEditor.createPaletteBlock(" ", "EditTextSingleLine");
                            logicEditor.createPaletteBlock(" ", "EditTextShowError");
                            logicEditor.createPaletteBlock(" ", "EditTextSelectAll");
                            logicEditor.createPaletteBlock(" ", "EditTextSetSelection");
                            logicEditor.createPaletteBlock(" ", "EditTextSetMaxLines");
                            logicEditor.createPaletteBlock("d", "EdittextGetselectionStart");
                            logicEditor.createPaletteBlock("d", "EdittextGetselectionEnd");
                        }

                        if (compoundButtonUsed) {
                            logicEditor.createPaletteBlock(" ", "setChecked");
                            logicEditor.createPaletteBlock("b", "getChecked");
                        }

                        if (autoCompleteTextViewUsed) {
                            logicEditor.createPaletteBlock(" ", "autoComSetData");
                        }

                        if (multiAutoCompleteTextViewUsed) {
                            logicEditor.createPaletteBlock(" ", "multiAutoComSetData");
                            logicEditor.createPaletteBlock(" ", "setThreshold");
                            logicEditor.createPaletteBlock(" ", "setTokenizer");
                        }

                        if (imageViewUsed) {
                            logicEditor.createPaletteBlock(" ", "setImage");
                            logicEditor.createPaletteBlock(" ", "setImageCustomRes");
                            logicEditor.createPaletteBlock(" ", "setImageIdentifier");
                            logicEditor.createPaletteBlock(" ", "setImageFilePath");
                            logicEditor.createPaletteBlock(" ", "setImageUrl");
                            logicEditor.createPaletteBlock(" ", "setColorFilter");
                        }

                        if (ratingBarUsed) {
                            logicEditor.createPaletteBlock("d", "getRating");
                            logicEditor.createPaletteBlock(" ", "setRating");
                            logicEditor.createPaletteBlock(" ", "setNumStars");
                            logicEditor.createPaletteBlock(" ", "setStepSize");
                        }

                        if (seekBarUsed) {
                            logicEditor.createPaletteBlock(" ", "seekBarSetProgress");
                            logicEditor.createPaletteBlock("d", "seekBarGetProgress");
                            logicEditor.createPaletteBlock(" ", "seekBarSetMax");
                            logicEditor.createPaletteBlock("d", "seekBarGetMax");
                        }

                        if (progressBarUsed) {
                            logicEditor.createPaletteBlock(" ", "progressBarSetIndeterminate");
                        }

                        if (videoViewUsed) {
                            logicEditor.createPaletteBlock(" ", "videoviewSetVideoUri");
                            logicEditor.createPaletteBlock(" ", "videoviewStart");
                            logicEditor.createPaletteBlock(" ", "videoviewPause");
                            logicEditor.createPaletteBlock(" ", "videoviewStop");
                            logicEditor.createPaletteBlock("b", "videoviewIsPlaying");
                            logicEditor.createPaletteBlock("b", "videoviewCanPause");
                            logicEditor.createPaletteBlock("b", "videoviewCanSeekForward");
                            logicEditor.createPaletteBlock("b", "videoviewCanSeekBackward");
                            logicEditor.createPaletteBlock("d", "videoviewGetCurrentPosition");
                            logicEditor.createPaletteBlock("d", "videoviewGetDuration");
                        }

                        if (webViewUsed) {
                            logicEditor.createPaletteBlock(" ", "webViewLoadUrl");
                            logicEditor.createPaletteBlock("s", "webViewGetUrl");
                            logicEditor.createPaletteBlock("d", "webviewGetProgress");
                            logicEditor.createPaletteBlock(" ", "webViewSetCacheMode");
                            logicEditor.createPaletteBlock("b", "webViewCanGoBack");
                            logicEditor.createPaletteBlock("b", "webViewCanGoForward");
                            logicEditor.createPaletteBlock(" ", "webViewGoBack");
                            logicEditor.createPaletteBlock(" ", "webViewGoForward");
                            logicEditor.createPaletteBlock(" ", "webViewClearCache");
                            logicEditor.createPaletteBlock(" ", "webViewClearHistory");
                            logicEditor.createPaletteBlock(" ", "webViewStopLoading");
                            logicEditor.createPaletteBlock(" ", "webViewZoomIn");
                            logicEditor.createPaletteBlock(" ", "webViewZoomOut");
                        }
                    }
                }
                {
                    boolean inOnBindCustomView = eventName.equals("onBindCustomView");
                    boolean spinnerUsed = isWidgetUsed("Spinner");
                    boolean listViewUsed = isWidgetUsed("ListView");
                    boolean recyclerViewUsed = isWidgetUsed("RecyclerView");
                    boolean gridViewUsed =
                            isWidgetUsed("GridView") || extraBlocks.isCustomVarUsed("GridView");
                    boolean viewPagerUsed = isWidgetUsed("ViewPager");

                    if (spinnerUsed
                            || listViewUsed
                            || recyclerViewUsed
                            || gridViewUsed
                            || viewPagerUsed) {
                        logicEditor.addPaletteCategory(R.string.logic_editor_category_list);

                        if (spinnerUsed) {
                            logicEditor.createPaletteBlock(" ", "spnSetData");
                            if (!inOnBindCustomView || hasDrawerWidget("Spinner")) {
                                logicEditor.createPaletteBlock(" ", "spnSetCustomViewData");
                            }
                            logicEditor.createPaletteBlock(" ", "spnRefresh");
                            logicEditor.createPaletteBlock(" ", "spnSetSelection");
                            logicEditor.createPaletteBlock("d", "spnGetSelection");
                        }

                        if (!inOnBindCustomView) {
                            if (listViewUsed) {
                                logicEditor.createPaletteBlock(" ", "listSetData");
                                logicEditor.createPaletteBlock(" ", "listSetCustomViewData");
                                logicEditor.createPaletteBlock(" ", "listRefresh");
                                logicEditor.createPaletteBlock(" ", "refreshingList");
                                logicEditor.createPaletteBlock(" ", "listSmoothScrollTo");
                                logicEditor.createPaletteBlock(" ", "listViewSetSelection");
                                logicEditor.createPaletteBlock(" ", "listSetTranscriptMode");
                                logicEditor.createPaletteBlock(" ", "listSetStackFromBottom");
                                logicEditor.createPaletteBlock(" ", "ListViewAddHeader");
                                logicEditor.createPaletteBlock(" ", "listViewRemoveHeader");
                                logicEditor.createPaletteBlock(" ", "ListViewAddFooter");
                                logicEditor.createPaletteBlock(" ", "listViewRemoveFooter");
                            }

                            if (recyclerViewUsed) {
                                logicEditor.createPaletteBlock(" ", "recyclerSetCustomViewData");
                                logicEditor.createPaletteBlock(" ", "recyclerSetLayoutManager");
                                logicEditor.createPaletteBlock(
                                        " ", "recyclerSetLayoutManagerHorizontal");
                                logicEditor.createPaletteBlock(" ", "recyclerSetHasFixedSize");
                                logicEditor.createPaletteBlock(
                                        " ", "recyclerSmoothScrollToPosition");
                                logicEditor.createPaletteBlock(
                                        " ", "recyclerScrollToPositionWithOffset");
                            }

                            if (gridViewUsed) {
                                logicEditor.createPaletteBlock(" ", "gridSetCustomViewData");
                                logicEditor.createPaletteBlock(" ", "gridSetNumColumns");
                                logicEditor.createPaletteBlock(" ", "gridSetColumnWidth");
                                logicEditor.createPaletteBlock(" ", "gridSetVerticalSpacing");
                                logicEditor.createPaletteBlock(" ", "gridSetHorizontalSpacing");
                                logicEditor.createPaletteBlock(" ", "gridSetStretchMode");
                            }

                            if (viewPagerUsed) {
                                logicEditor.createPaletteBlock(" ", "pagerSetCustomViewData");
                                logicEditor.createPaletteBlock(" ", "pagerSetFragmentAdapter");
                                logicEditor.createPaletteBlock("d", "pagerGetOffscreenPageLimit");
                                logicEditor.createPaletteBlock(" ", "pagerSetOffscreenPageLimit");
                                logicEditor.createPaletteBlock("d", "pagerGetCurrentItem");
                                logicEditor.createPaletteBlock(" ", "pagerSetCurrentItem");
                                logicEditor.createPaletteBlock(" ", "ViewPagerNotifyOnDtatChange");
                            }
                        } else {
                            logicEditor.createPaletteBlock(" ", "setRecyclerViewLayoutParams");
                        }
                    }
                }
                {
                    boolean drawerUsed =
                            projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER);
                    boolean fabUsed =
                            projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB);
                    boolean bottomNavigationViewUsed = isWidgetUsed("BottomNavigationView");
                    boolean swipeRefreshLayoutUsed = isWidgetUsed("SwipeRefreshLayout");
                    boolean cardViewUsed = isWidgetUsed("CardView");
                    boolean tabLayoutUsed = isWidgetUsed("TabLayout");
                    boolean textInputLayoutUsed =
                            isWidgetUsed("TextInputLayout")
                                    || extraBlocks.isCustomVarUsed("TextInputLayout");

                    if (drawerUsed
                            || fabUsed
                            || bottomNavigationViewUsed
                            || swipeRefreshLayoutUsed
                            || cardViewUsed
                            || tabLayoutUsed
                            || textInputLayoutUsed) {
                        logicEditor.addPaletteCategory(
                                R.string.logic_editor_category_androidx_components);

                        if (drawerUsed) {
                            logicEditor.createPaletteBlock("b", "isDrawerOpen");
                            logicEditor.createPaletteBlock(" ", "openDrawer");
                            logicEditor.createPaletteBlock(" ", "closeDrawer");
                        }

                        if (fabUsed) {
                            logicEditor.createPaletteBlock(" ", "fabIcon");
                            logicEditor.createPaletteBlock(" ", "fabSize");
                            logicEditor.createPaletteBlock(" ", "fabVisibility");
                        }

                        if (bottomNavigationViewUsed) {
                            logicEditor.createPaletteBlock(" ", "bottomMenuAddItem");
                        }

                        if (swipeRefreshLayoutUsed) {
                            logicEditor.createPaletteBlock("c", "onSwipeRefreshLayout");
                            logicEditor.createPaletteBlock(" ", "setRefreshing");
                        }

                        if (cardViewUsed) {
                            logicEditor.createPaletteBlock(" ", "setCardBackgroundColor");
                            logicEditor.createPaletteBlock(" ", "setCardRadius");
                            logicEditor.createPaletteBlock(" ", "setCardElevation");
                            logicEditor.createPaletteBlock(" ", "setPreventCornerOverlap");
                            logicEditor.createPaletteBlock(" ", "setUseCompatPadding");
                        }

                        if (tabLayoutUsed) {
                            logicEditor.createPaletteBlock(" ", "addTab");
                            logicEditor.createPaletteBlock(" ", "setupWithViewPager");
                            logicEditor.createPaletteBlock(" ", "setInlineLabel");
                            logicEditor.createPaletteBlock(" ", "setTabTextColors");
                            logicEditor.createPaletteBlock(" ", "setTabRippleColor");
                            logicEditor.createPaletteBlock(" ", "setSelectedTabIndicatorColor");
                            logicEditor.createPaletteBlock(" ", "setSelectedTabIndicatorHeight");
                        }

                        if (textInputLayoutUsed) {
                            logicEditor.createPaletteBlock(" ", "tilSetBoxBgColor");
                            logicEditor.createPaletteBlock(" ", "tilSetBoxStrokeColor");
                            logicEditor.createPaletteBlock(" ", "tilSetBoxBgMode");
                            logicEditor.createPaletteBlock(" ", "tilSetBoxCornerRadii");
                            logicEditor.createPaletteBlock(" ", "tilSetError");
                            logicEditor.createPaletteBlock(" ", "tilSetErrorEnabled");
                            logicEditor.createPaletteBlock(" ", "tilSetCounterEnabled");
                            logicEditor.createPaletteBlock(" ", "tilSetCounterMaxLength");
                            logicEditor.createPaletteBlock("d", "tilGetCounterMaxLength");
                        }
                    }
                }
                {
                    boolean waveSideBarUsed = isWidgetUsed("WaveSideBar");
                    boolean badgeViewUsed = isWidgetUsed("BadgeView");
                    boolean bubbleLayoutUsed = isWidgetUsed("BubbleLayout");
                    boolean patternLockViewUsed = isWidgetUsed("PatternLockView");
                    boolean codeViewUsed = isWidgetUsed("CodeView");
                    boolean lottieAnimationViewUsed = isWidgetUsed("LottieAnimationView");
                    boolean otpViewUsed = isWidgetUsed("OTPView");

                    if (waveSideBarUsed
                            || badgeViewUsed
                            || bubbleLayoutUsed
                            || patternLockViewUsed
                            || codeViewUsed
                            || lottieAnimationViewUsed) {
                        logicEditor.addPaletteCategory(R.string.logic_editor_category_library);

                        if (otpViewUsed) {
                            logicEditor.createPaletteBlock(" ", "otpViewSetFieldCount");
                            logicEditor.createPaletteBlock(" ", "otpViewSetOTPText");
                            logicEditor.createPaletteBlock("s", "otpViewGetOTPText");
                            logicEditor.createPaletteBlock("c", "otpViewSetOTPListener");
                        }

                        if (waveSideBarUsed) {
                            logicEditor.createPaletteBlock(" ", "setCustomLetter");
                        }

                        if (badgeViewUsed) {
                            logicEditor.createPaletteBlock("d", "getBadgeCount");
                            logicEditor.createPaletteBlock(" ", "setBadgeNumber");
                            logicEditor.createPaletteBlock(" ", "setBadgeString");
                            logicEditor.createPaletteBlock(" ", "setBadgeBackground");
                            logicEditor.createPaletteBlock(" ", "setBadgeTextColor");
                            logicEditor.createPaletteBlock(" ", "setBadgeTextSize");
                        }

                        if (bubbleLayoutUsed) {
                            logicEditor.createPaletteBlock(" ", "setBubbleColor");
                            logicEditor.createPaletteBlock(" ", "setBubbleStrokeColor");
                            logicEditor.createPaletteBlock(" ", "setBubbleStrokeWidth");
                            logicEditor.createPaletteBlock(" ", "setBubbleCornerRadius");
                            logicEditor.createPaletteBlock(" ", "setBubbleArrowHeight");
                            logicEditor.createPaletteBlock(" ", "setBubbleArrowWidth");
                            logicEditor.createPaletteBlock(" ", "setBubbleArrowPosition");
                        }

                        if (patternLockViewUsed) {
                            logicEditor.createPaletteBlock("s", "patternToString");
                            logicEditor.createPaletteBlock("s", "patternToMD5");
                            logicEditor.createPaletteBlock("s", "patternToSha1");
                            logicEditor.createPaletteBlock(" ", "patternSetDotCount");
                            logicEditor.createPaletteBlock(" ", "patternSetNormalStateColor");
                            logicEditor.createPaletteBlock(" ", "patternSetCorrectStateColor");
                            logicEditor.createPaletteBlock(" ", "patternSetWrongStateColor");
                            logicEditor.createPaletteBlock(" ", "patternSetViewMode");
                            logicEditor.createPaletteBlock(" ", "patternLockClear");
                        }

                        if (codeViewUsed) {
                            logicEditor.createPaletteBlock(" ", "codeviewSetCode");
                            logicEditor.createPaletteBlock(" ", "codeviewSetLanguage");
                            logicEditor.createPaletteBlock(" ", "codeviewSetTheme");
                            logicEditor.createPaletteBlock(" ", "codeviewApply");
                        }

                        if (lottieAnimationViewUsed) {
                            logicEditor.createPaletteBlock(" ", "lottieSetAnimationFromAsset");
                            logicEditor.createPaletteBlock(" ", "lottieSetAnimationFromJson");
                            logicEditor.createPaletteBlock(" ", "lottieSetAnimationFromUrl");
                            logicEditor.createPaletteBlock(" ", "lottieSetRepeatCount");
                            logicEditor.createPaletteBlock(" ", "lottieSetSpeed");
                        }
                    }
                }
                {
                    boolean signInButtonUsed = isWidgetUsed("SignInButton");
                    boolean youtubePlayerViewUsed = isWidgetUsed("YoutubePlayerView");
                    boolean adMobUsed =
                            "Y"
                                    .equals(
                                            ProjectDataManager.getLibraryManager(sc_id)
                                                    .getAdmob()
                                                    .useYn);
                    boolean mapViewUsed = isWidgetUsed("MapView");

                    if (signInButtonUsed || youtubePlayerViewUsed || adMobUsed || mapViewUsed) {
                        logicEditor.addPaletteCategory(R.string.logic_editor_category_google);

                        if (signInButtonUsed) {
                            logicEditor.createPaletteBlock(" ", "signInButtonSetColorScheme");
                            logicEditor.createPaletteBlock(" ", "signInButtonSetSize");
                        }

                        if (youtubePlayerViewUsed) {
                            logicEditor.createPaletteBlock(" ", "YTPVLifecycle");
                            logicEditor.createPaletteBlock("c", "YTPVSetListener");
                        }

                        if (adMobUsed) {
                            logicEditor.createPaletteBlock(" ", "bannerAdViewLoadAd");
                        }

                        if (mapViewUsed) {
                            logicEditor.createPaletteBlock(" ", "mapViewSetMapType");
                            logicEditor.createPaletteBlock(" ", "mapViewMoveCamera");
                            logicEditor.createPaletteBlock(" ", "mapViewZoomTo");
                            logicEditor.createPaletteBlock(" ", "mapViewZoomIn");
                            logicEditor.createPaletteBlock(" ", "mapViewZoomOut");
                            logicEditor.createPaletteBlock(" ", "mapViewAddMarker");
                            logicEditor.createPaletteBlock(" ", "mapViewSetMarkerInfo");
                            logicEditor.createPaletteBlock(" ", "mapViewSetMarkerPosition");
                            logicEditor.createPaletteBlock(" ", "mapViewSetMarkerColor");
                            logicEditor.createPaletteBlock(" ", "mapViewSetMarkerIcon");
                            logicEditor.createPaletteBlock(" ", "mapViewSetMarkerVisible");
                        }
                    }
                }
                {
                    boolean timePickerUsed = isWidgetUsed("TimePicker");
                    boolean calendarViewUsed = isWidgetUsed("CalendarView");

                    if (timePickerUsed || calendarViewUsed) {
                        logicEditor.addPaletteCategory(R.string.logic_editor_category_date_time);

                        if (timePickerUsed) {
                            logicEditor.createPaletteBlock(" ", "timepickerSetHour");
                            logicEditor.createPaletteBlock(" ", "timepickerSetMinute");
                            logicEditor.createPaletteBlock(" ", "timepickerSetCurrentHour");
                            logicEditor.createPaletteBlock(" ", "timepickerSetCurrentMinute");
                            logicEditor.createPaletteBlock(" ", "timepickerSetIs24Hour");
                        }

                        if (calendarViewUsed) {
                            logicEditor.createPaletteBlock(" ", "calendarViewSetDate");
                            logicEditor.createPaletteBlock(" ", "calendarViewSetMinDate");
                            logicEditor.createPaletteBlock(" ", "calendarViewSetMaxDate");
                        }
                    }
                }
                logicEditor.addPaletteCategory(R.string.logic_editor_category_function);
                logicEditor.createPaletteBlock(" ", "performClick");
                logicEditor.createPaletteBlock("c", "viewOnClick");
                logicEditor.createPaletteBlock("c", "viewOnLongClick");
                logicEditor.createPaletteBlock("c", "viewOnTouch");
                logicEditor.createPaletteBlock("c", "showSnackbar");
                return;

            case 7:
                logicEditor.addPaletteLabel(
                        R.string.logic_editor_panel_button_add_component, "componentAdd");
                logicEditor.createPaletteBlock(" ", "changeStatebarColour");
                logicEditor.createPaletteBlock(" ", "LightStatusBar");
                logicEditor.createPaletteBlock(" ", "showKeyboard");
                logicEditor.createPaletteBlock(" ", "hideKeyboard");
                logicEditor.createPaletteBlock(" ", "doToast");
                logicEditor.createPaletteBlock(" ", "copyToClipboard");
                logicEditor.createPaletteBlock("s", "getClipboard");
                logicEditor.createPaletteBlock(" ", "setTitle");
                logicEditor.createPaletteBlock("b", "intentHasExtra");
                logicEditor.createPaletteBlock("s", "intentGetString");
                logicEditor.createPaletteBlock("f", "finishActivity");
                logicEditor.createPaletteBlock("f", "finishAffinity");
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_INTENT)
                        || extraBlocks.isCustomVarUsed("Intent")) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_intent);
                    logicEditor.createPaletteBlock(" ", "intentSetAction");
                    logicEditor.createPaletteBlock(" ", "intentSetData");
                    logicEditor.createPaletteBlock(" ", "intentSetType");
                    logicEditor.createPaletteBlock(" ", "intentSetScreen");
                    logicEditor.createPaletteBlock(" ", "launchApp");
                    logicEditor.createPaletteBlock(" ", "intentPutExtra");
                    logicEditor.createPaletteBlock(" ", "intentRemoveExtra");
                    logicEditor.createPaletteBlock(" ", "intentSetFlags");
                    logicEditor.createPaletteBlock(" ", "startActivity");
                    logicEditor.createPaletteBlock(" ", "startActivityWithChooser");
                }
                if (!frc.getBroadcastFile().isEmpty()) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_broadcast);
                    logicEditor.createPaletteBlock(" ", "sendBroadcast");
                }
                if (!frc.getServiceFile().isEmpty()) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_service);
                    logicEditor.createPaletteBlock(" ", "startService");
                    logicEditor.createPaletteBlock(" ", "stopService");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_SHAREDPREF)) {
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_shared_preferences);
                    logicEditor.createPaletteBlock("b", "fileContainsData");
                    logicEditor.createPaletteBlock("s", "fileGetData");
                    logicEditor.createPaletteBlock(" ", "fileSetData");
                    logicEditor.createPaletteBlock(" ", "fileRemoveData");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_DATE_PICKER_DIALOG)) {
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_date_picker_dialog);
                    logicEditor.createPaletteBlock(" ", "datePickerDialogShow");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_TIME_PICKER_DIALOG)) {
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_time_picker_dialog);
                    logicEditor.createPaletteBlock(" ", "timePickerDialogShow");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_CALENDAR)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_calendar);
                    logicEditor.createPaletteBlock(" ", "calendarGetNow");
                    logicEditor.createPaletteBlock(" ", "calendarAdd");
                    logicEditor.createPaletteBlock(" ", "calendarSet");
                    logicEditor.createPaletteBlock("s", "calendarFormat");
                    logicEditor.createPaletteBlock("d", "calendarDiff");
                    logicEditor.createPaletteBlock("d", "calendarGetTime");
                    logicEditor.createPaletteBlock(" ", "calendarSetTime");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_VIBRATOR)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_vibrator);
                    logicEditor.createPaletteBlock(" ", "vibratorAction");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_TIMERTASK)
                        || extraBlocks.isCustomVarUsed("Timer")) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_timer);
                    logicEditor.createPaletteBlock("c", "timerAfter");
                    logicEditor.createPaletteBlock("c", "timerEvery");
                    logicEditor.createPaletteBlock(" ", "timerCancel");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_ASYNC_TASK)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_async_task);
                    logicEditor.createPaletteBlock(" ", "AsyncTaskExecute");
                    logicEditor.createPaletteBlock(" ", "AsyncTaskPublishProgress");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_DIALOG)
                        || extraBlocks.isCustomVarUsed("Dialog")) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_dialog);
                    logicEditor.createPaletteBlock(" ", "dialogSetTitle");
                    logicEditor.createPaletteBlock(" ", "Dialog SetIcon");
                    logicEditor.createPaletteBlock(" ", "dialogSetMessage");
                    logicEditor.createPaletteBlock("c", "dialogOkButton");
                    logicEditor.createPaletteBlock("c", "dialogCancelButton");
                    logicEditor.createPaletteBlock("c", "dialogNeutralButton");
                    logicEditor.createPaletteBlock(" ", "dialogShow");
                    logicEditor.createPaletteBlock(" ", "dialogDismiss");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_MEDIAPLAYER)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_media_player);
                    logicEditor.createPaletteBlock(" ", "mediaplayerCreate");
                    logicEditor.createPaletteBlock(" ", "mediaplayerStart");
                    logicEditor.createPaletteBlock(" ", "mediaplayerPause");
                    logicEditor.createPaletteBlock(" ", "mediaplayerSeek");
                    logicEditor.createPaletteBlock("d", "mediaplayerGetCurrent");
                    logicEditor.createPaletteBlock("d", "mediaplayerGetDuration");
                    logicEditor.createPaletteBlock("b", "mediaplayerIsPlaying");
                    logicEditor.createPaletteBlock(" ", "mediaplayerSetLooping");
                    logicEditor.createPaletteBlock("b", "mediaplayerIsLooping");
                    logicEditor.createPaletteBlock(" ", "mediaplayerReset");
                    logicEditor.createPaletteBlock(" ", "mediaplayerRelease");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_SOUNDPOOL)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_sound_pool);
                    logicEditor.createPaletteBlock(" ", "soundpoolCreate");
                    logicEditor.createPaletteBlock("d", "soundpoolLoad");
                    logicEditor.createPaletteBlock("d", "soundpoolStreamPlay");
                    logicEditor.createPaletteBlock(" ", "soundpoolStreamStop");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_OBJECTANIMATOR)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_object_animator);
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetTarget");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetProperty");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetValue");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetFromTo");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetDuration");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetRepeatMode");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetRepeatCount");
                    logicEditor.createPaletteBlock(" ", "objectanimatorSetInterpolator");
                    logicEditor.createPaletteBlock(" ", "objectanimatorStart");
                    logicEditor.createPaletteBlock(" ", "objectanimatorCancel");
                    logicEditor.createPaletteBlock("b", "objectanimatorIsRunning");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_FIREBASE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_firebase);
                    logicEditor.createPaletteBlock(" ", "firebaseAdd");
                    logicEditor.createPaletteBlock(" ", "firebasePush");
                    logicEditor.createPaletteBlock("s", "firebaseGetPushKey");
                    logicEditor.createPaletteBlock(" ", "firebaseDelete");
                    logicEditor.createPaletteBlock("c", "firebaseGetChildren");
                    logicEditor.createPaletteBlock(" ", "firebaseStartListen");
                    logicEditor.createPaletteBlock(" ", "firebaseStopListen");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_firebase_auth);
                    logicEditor.createPaletteBlock("b", "firebaseauthIsLoggedIn");
                    logicEditor.createPaletteBlock("s", "firebaseauthGetCurrentUser");
                    logicEditor.createPaletteBlock("s", "firebaseauthGetUid");
                    logicEditor.createPaletteBlock(" ", "firebaseauthCreateUser");
                    logicEditor.createPaletteBlock(" ", "firebaseauthSignInUser");
                    logicEditor.createPaletteBlock(" ", "firebaseauthSignInAnonymously");
                    logicEditor.createPaletteBlock(" ", "firebaseauthResetPassword");
                    logicEditor.createPaletteBlock(" ", "firebaseauthSignOutUser");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_GYROSCOPE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_gyroscope);
                    logicEditor.createPaletteBlock(" ", "gyroscopeStartListen");
                    logicEditor.createPaletteBlock(" ", "gyroscopeStopListen");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_INTERSTITIAL_AD)) {
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_admob_interstitial);
                    logicEditor.createPaletteBlock(" ", "interstitialAdLoad");
                    logicEditor.createPaletteBlock(" ", "interstitialAdShow");
                    logicEditor.createPaletteBlock("b", "interstitialAdIsLoaded");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_REWARDED_VIDEO_AD)) {
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_rewarded_video_ad);
                    logicEditor.createPaletteBlock(" ", "rewardedVideoAdLoad");
                    logicEditor.createPaletteBlock(" ", "rewardedVideoAdShow");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_FIREBASE_STORAGE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_firebase_storage);
                    logicEditor.createPaletteBlock(" ", "firebasestorageUploadFile");
                    logicEditor.createPaletteBlock(" ", "firebasestorageDownloadFile");
                    logicEditor.createPaletteBlock(" ", "firebasestorageDelete");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_CAMERA)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_camera);
                    logicEditor.createPaletteBlock(" ", "camerastarttakepicture");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_FILE_PICKER)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_file_picker);
                    logicEditor.createPaletteBlock(" ", "filepickerstartpickfiles");
                    logicEditor.createPaletteBlock(" ", "imageCrop");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_REQUEST_NETWORK)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_request_network);
                    logicEditor.createPaletteBlock("b", "isConnected");
                    logicEditor.createPaletteBlock(" ", "requestnetworkSetParams");
                    logicEditor.createPaletteBlock(" ", "requestnetworkSetHeaders");
                    logicEditor.createPaletteBlock(" ", "requestnetworkStartRequestNetwork");
                    logicEditor.createPaletteBlock(" ", "requestnetworkUploadFile");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_TEXT_TO_SPEECH)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_text_to_speech);
                    logicEditor.createPaletteBlock("b", "textToSpeechIsSpeaking");
                    logicEditor.createPaletteBlock(" ", "textToSpeechSetPitch");
                    logicEditor.createPaletteBlock(" ", "textToSpeechSetSpeechRate");
                    logicEditor.createPaletteBlock(" ", "textToSpeechSpeak");
                    logicEditor.createPaletteBlock(" ", "textToSpeechStop");
                    logicEditor.createPaletteBlock(" ", "textToSpeechShutdown");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_SPEECH_TO_TEXT)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_speech_to_text);
                    logicEditor.createPaletteBlock(" ", "speechToTextStartListening");
                    logicEditor.createPaletteBlock(" ", "speechToTextStopListening");
                    logicEditor.createPaletteBlock(" ", "speechToTextShutdown");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_BLUETOOTH_CONNECT)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_bluetooth);
                    logicEditor.createPaletteBlock("b", "bluetoothConnectIsBluetoothEnabled");
                    logicEditor.createPaletteBlock("b", "bluetoothConnectIsBluetoothActivated");
                    logicEditor.createPaletteBlock("s", "bluetoothConnectGetRandomUuid");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectReadyConnection");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectReadyConnectionToUuid");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectStartConnection");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectStartConnectionToUuid");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectStopConnection");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectSendData");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectActivateBluetooth");
                    logicEditor.createPaletteBlock(" ", "bluetoothConnectGetPairedDevices");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_LOCATION_MANAGER)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_location_manager);
                    logicEditor.createPaletteBlock(" ", "locationManagerRequestLocationUpdates");
                    logicEditor.createPaletteBlock(" ", "locationManagerRemoveUpdates");
                }
                if (extraBlocks.isComponentUsed(
                        ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH_GOOGLE_LOGIN)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_google_sign_in);
                    logicEditor.createPaletteBlock(" ", "googleSignInInit");
                    logicEditor.createPaletteBlock(" ", "googleSignInLaunch");
                    logicEditor.createPaletteBlock(" ", "googleSignOut");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_FIREBASE_AUTH_PHONE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_phone_auth);
                    logicEditor.createPaletteBlock(" ", "phoneAuthSendCode");
                    logicEditor.createPaletteBlock(" ", "phoneAuthResendCode");
                    logicEditor.createPaletteBlock(" ", "phoneAuthSignIn");
                }
                if (extraBlocks.isComponentUsed(
                        ComponentBean.COMPONENT_TYPE_FIREBASE_CLOUD_MESSAGE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_cloud_message);
                    logicEditor.createPaletteBlock(" ", "fcmGetToken");
                    logicEditor.createPaletteBlock(" ", "fcmSubscribeTopic");
                    logicEditor.createPaletteBlock(" ", "fcmUnsubscribeTopic");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_NOTIFICATION)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_notification);
                    logicEditor.createPaletteBlock(" ", "notifCreateChannel");
                    logicEditor.createPaletteBlock(" ", "notifSetChannel");
                    logicEditor.createPaletteBlock(" ", "notifSetTitle");
                    logicEditor.createPaletteBlock(" ", "notifSetContent");
                    logicEditor.createPaletteBlock(" ", "notifSetSmallIcon");
                    logicEditor.createPaletteBlock(" ", "notifSetAutoCancel");
                    logicEditor.createPaletteBlock(" ", "notifSetPriority");
                    logicEditor.createPaletteBlock(" ", "notifSetClickIntent");
                    logicEditor.createPaletteBlock(" ", "notifShow");
                    logicEditor.createPaletteBlock(" ", "notifCancel");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_SQLITE)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_sqlite);
                    logicEditor.createPaletteBlock(" ", "sqliteOpen");
                    logicEditor.createPaletteBlock(" ", "sqliteClose");
                    logicEditor.createPaletteBlock(" ", "sqliteExecSQL");
                    logicEditor.createPaletteBlock(" ", "sqliteRawQuery");
                    logicEditor.createPaletteBlock("b", "sqliteMoveToFirst");
                    logicEditor.createPaletteBlock("b", "sqliteMoveToNext");
                    logicEditor.createPaletteBlock("b", "sqliteIsAfterLast");
                    logicEditor.createPaletteBlock("s", "sqliteGetString");
                    logicEditor.createPaletteBlock("d", "sqliteGetNumber");
                    logicEditor.createPaletteBlock("d", "sqliteGetCount");
                    logicEditor.createPaletteBlock(" ", "sqliteCloseCursor");
                    logicEditor.createPaletteBlock("b", "sqliteIsOpen");
                    logicEditor.createPaletteBlock("b", "sqliteCursorIsNull");
                    logicEditor.createPaletteBlock("c", "sqliteForEachRow");
                    logicEditor.createPaletteBlock(" ", "sqliteBeginTransaction");
                    logicEditor.createPaletteBlock(" ", "sqliteSetTransactionSuccessful");
                    logicEditor.createPaletteBlock(" ", "sqliteEndTransaction");
                    logicEditor.createPaletteBlock(" ", "sqliteEnableWAL");
                }
                if (extraBlocks.isComponentUsed(ComponentBean.COMPONENT_TYPE_PROGRESS_DIALOG)
                        || extraBlocks.isCustomVarUsed("ProgressDialog")
                        || eventName.equals("onPreExecute")
                        || eventName.equals("onProgressUpdate")
                        || eventName.equals("onPostExecute")) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_progress_dialog);
                    logicEditor.createPaletteBlock(" ", "progressdialogCreate");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetTitle");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetMessage");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetMax");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetProgress");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetCancelable");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetCanceledOutside");
                    logicEditor.createPaletteBlock(" ", "progressdialogSetStyle");
                    logicEditor.createPaletteBlock(" ", "progressdialogShow");
                    logicEditor.createPaletteBlock(" ", "progressdialogDismiss");
                    return;
                }
                return;

            case PaletteSelector.MORE_BLOCKS:
                logicEditor.addPaletteLabel(
                        R.string.logic_editor_panel_button_create_block, "blockAdd");
                logicEditor.addPaletteLabel(
                        R.string.logic_editor_panel_button_import_collection, "blockImport");
                if (ApplicationSettings.isSettingEnabled(
                        ApplicationSettings.SETTING_SHOW_BUILT_IN_BLOCKS)) {
                    logicEditor.createPaletteBlock(" ", "customToast");
                    logicEditor.createPaletteBlock(" ", "customToastWithIcon");
                }
                moreBlocks();
                if (ApplicationSettings.isSettingEnabled(
                        ApplicationSettings.SETTING_SHOW_BUILT_IN_BLOCKS)) {
                    logicEditor.addPaletteCategory(R.string.logic_editor_category_command_blocks);
                    logicEditor.createPaletteBlock("c", "CommandBlockJava");
                    logicEditor.addDeprecatedBlock(
                            Helper.getResString(R.string.logic_editor_deprecated_xml_command),
                            "c",
                            "CommandBlockXML");
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_permission_command_blocks);
                    logicEditor.createPaletteBlock(" ", "addPermission");
                    logicEditor.createPaletteBlock(" ", "removePermission");
                    logicEditor.addPaletteCategory(
                            R.string.logic_editor_category_other_command_blocks);
                    logicEditor.createPaletteBlock(" ", "addCustomVariable");
                    logicEditor.createPaletteBlock(" ", "addInitializer");
                    return;
                }
                return;
        }
    }

    private void renderExtraPaletteBlock(HashMap<String, Object> map, int paletteBlocks) {
        Object palette = map.get("palette");
        if (!(palette instanceof String)) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.extra_block_error_invalid_block_palette),
                            paletteBlocks));
            return;
        }

        Object type = map.get("type");
        if (!(type instanceof String typeString)) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.extra_block_error_invalid_block_type),
                            paletteBlocks));
            return;
        }
        typeString = BlockTypeUtils.normalizeStoredBlockType(logicEditor, typeString);

        if (typeString.equals("h")) {
            Object spec = map.get("spec");
            if (spec instanceof String specString) {
                logicEditor.addPaletteCategory(specString, R.attr.colorOnSurfaceVariant);
            } else {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.extra_block_error_invalid_spec),
                                paletteBlocks));
            }
            return;
        }

        Object name = map.get("name");
        if (!(name instanceof String nameString)) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.extra_block_error_invalid_block_name),
                            paletteBlocks));
            return;
        }

        Object typeName = map.get("typeName");
        if (typeName instanceof String typeNameString) {
            logicEditor.createPaletteBlockWithComponent("", typeString, typeNameString, nameString);
            return;
        }

        logicEditor.createPaletteBlockWithComponent("", typeString, "", nameString);
    }
}
