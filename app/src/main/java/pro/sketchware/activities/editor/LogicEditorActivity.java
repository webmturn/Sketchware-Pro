package pro.sketchware.activities.editor;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ObjectAnimator;
import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.media.AudioAttributes;
import android.media.SoundPool;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.Parcelable;
import android.os.Vibrator;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Pair;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.inputmethod.EditorInfo;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.ContextCompat;
import androidx.core.content.FileProvider;
import androidx.core.view.OneShotPreDrawListener;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.crashlytics.FirebaseCrashlytics;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.IntFunction;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.component.AddComponentBottomSheet;
import pro.sketchware.activities.editor.logic.AsdDialog;
import pro.sketchware.activities.editor.logic.BlockPane;
import pro.sketchware.activities.editor.logic.ExtraMenuBean;
import pro.sketchware.activities.editor.logic.ExtraPaletteBlock;
import pro.sketchware.activities.editor.logic.FieldValueSetter;
import pro.sketchware.activities.editor.logic.LogicTopMenu;
import pro.sketchware.activities.editor.logic.PaletteBlock;
import pro.sketchware.activities.editor.logic.PaletteSelector;
import pro.sketchware.activities.editor.makeblock.MakeBlockActivity;
import pro.sketchware.activities.editor.makeblock.MoreblockImporter;
import pro.sketchware.activities.editor.makeblock.MoreblockImporterDialog;
import pro.sketchware.activities.editor.makeblock.ReturnMoreblockManager;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.activities.editor.manage.ShowBlockCollectionActivity;
import pro.sketchware.activities.editor.view.CodeViewerActivity;
import pro.sketchware.activities.editor.view.ViewDummy;
import pro.sketchware.activities.editor.view.ViewLogicEditor;
import pro.sketchware.activities.resourceseditor.ResourcesEditorActivity;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.BlockCollectionBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.HistoryBlockBean;
import pro.sketchware.beans.MoreBlockCollectionBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.block.MoreblockSpecUtils;
import pro.sketchware.core.block.view.BaseBlockView;
import pro.sketchware.core.block.view.BlockUtil;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.block.view.DefinitionBlockView;
import pro.sketchware.core.block.view.FieldBlockView;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.callback.BlockSizeListener;
import pro.sketchware.core.codegen.BlockInterpreter;
import pro.sketchware.core.codegen.EventRegistry;
import pro.sketchware.core.codegen.LayoutGenerator;
import pro.sketchware.core.codegen.StringResource;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.BlockCollectionManager;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.BlockHistoryManager;
import pro.sketchware.core.project.BlockVariable;
import pro.sketchware.core.project.MoreBlockCollectionManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ProjectSettings;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwareConstants;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.ViewReferences;
import pro.sketchware.core.validation.IdentifierValidator;
import pro.sketchware.databinding.ImagePickerItemBinding;
import pro.sketchware.databinding.SearchWithRecyclerViewBinding;
import pro.sketchware.graphics.SvgUtils;
import pro.sketchware.graphics.VectorDrawableLoader;
import pro.sketchware.util.DeviceUtil;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.MapValueHelper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;
import pro.sketchware.util.format.FormatUtil;
import pro.sketchware.util.io.SharedPrefsHelper;
import pro.sketchware.widgets.ColorPickerDialog;

@SuppressLint({"ClickableViewAccessibility", "RtlHardcoded", "SetTextI18n", "DefaultLocale"})
public class LogicEditorActivity extends BaseAppCompatActivity
        implements View.OnClickListener,
                BlockSizeListener,
                View.OnTouchListener,
                MoreblockImporterDialog.CallBack,
                FieldValueSetter {

    /** Blocks per chunk when loading; larger = fewer frames but more jank per frame. */
    private static final int BLOCK_LOAD_CHUNK_SIZE = 80;

    // Copied and collected blocks receive fresh project IDs when inserted.
    private static final int COPIED_BLOCK_ID_BASE = 99_000_000;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int[] locationBuffer = new int[2];
    private final FirebaseCrashlytics crashlytics = getFirebaseCrashlytics();
    public ProjectFileBean projectFile;
    public PaletteBlock paletteBlock;
    public BlockPane blockPane;
    public String scId = "";
    public String id = "";
    public String eventName = "";
    private int eventType;
    private String pendingScrollBlockId = null;
    private Vibrator vibrator;
    private LinearLayout paletteLayout, paletteArea;
    private FloatingActionButton openBlocksMenuButton;
    private LogicTopMenu logicTopMenu;
    private LogicEditorDrawer editorDrawer;
    private ObjectAnimator paletteShowAnimator,
            paletteHideAnimator,
            topMenuShowAnimator,
            topMenuHideAnimator,
            drawerShowAnimator,
            drawerHideAnimator;
    private ExtraPaletteBlock extraPaletteBlock;
    private long collectionLoadRequest;
    private PaletteBuildInterceptor paletteBuildInterceptor;
    private ViewLogicEditor viewLogicEditor;
    private ViewDummy dummy;
    public PaletteSelector paletteSelector;
    private ActivityResultLauncher<Intent> openResourcesEditor;
    private ActivityResultLauncher<Intent> makeBlockLauncher;
    private ActivityResultLauncher<Intent> blockDetailsLauncher;
    private BlockView touchedBlock, dragSourceParent;
    private BlockBean parentBeforeDrag;
    private float posInitY, posInitX, touchOriginX, touchOriginY;
    private int minDist, dragParameterIndex;
    private int dummyOffsetY = -30;
    private boolean isVibrationEnabled,
            isDragged,
            paletteAnimatorsInitialized,
            isPaletteVisible,
            topMenuAnimatorsInitialized,
            isTopMenuVisible,
            drawerAnimatorsInitialized,
            isDrawerVisible;
    private boolean paletteBlocksInitialized = false;
    private static final Set<LogicEditorActivity> OPEN_EDITORS =
            Collections.newSetFromMap(new WeakHashMap<>());
    private final ArrayList<VariableRename> renamesWhileLoading = new ArrayList<>();
    private boolean blocksLoaded;
    private boolean reloadEventOnReturn;

    private record VariableRename(BlockVariable variable, String newName) {}

    private final Runnable longPressed = this::startDragMode;
    private Boolean isViewBindingEnabled;

    private SvgUtils svgUtils;
    private EditText blockSearchField;
    private int lastSelectedPaletteId = 0;
    private int lastSelectedPaletteColor;
    private boolean isBlockSearchActive = false;
    private boolean suppressSearchTextChange = false;
    private Runnable pendingSearchRunnable;
    private View canvasSearchBar;
    private EditText canvasSearchInput;
    private TextView canvasSearchCount;
    private ArrayList<BlockView> canvasSearchMatches = new ArrayList<>();
    private int canvasSearchIndex = -1;
    private boolean isCanvasSearchActive = false;
    private final Runnable runCanvasSearch = () -> updateCanvasSearch(true);

    public interface PaletteBuildInterceptor {
        void addDeprecatedBlock(String message, String type, String opCode);

        void addPaletteCategory(String categoryName, int color);

        void addPaletteLabel(String label, String tag, View.OnClickListener onClickListener);

        View createPaletteBlock(String blockType, String opCode);

        View createPaletteBlockWithSpec(String blockType, String spec, String opCode);

        View createPaletteBlockWithComponent(
                String blockType, String spec, String opCode, String componentType);
    }

    public static ArrayList<String> getAllJavaFileNames(String projectScId) {
        ArrayList<String> javaFileNames = new ArrayList<>();
        for (ProjectFileBean projectFile :
                ProjectDataManager.getFileManager(projectScId).getActivities()) {
            javaFileNames.add(projectFile.getJavaName());
        }
        return javaFileNames;
    }

    public static ArrayList<String> getAllXmlFileNames(String projectScId) {
        ArrayList<String> xmlFileNames = new ArrayList<>();
        for (ProjectFileBean projectFile :
                ProjectDataManager.getFileManager(projectScId).getActivities()) {
            String xmlName = projectFile.getXmlName();
            if (xmlName != null && !xmlName.isEmpty()) {
                xmlFileNames.add(xmlName);
            }
        }
        return xmlFileNames;
    }

    private List<BlockView> createEventBlocks(List<BlockBean> blocks) {
        var views = new ArrayList<BlockView>(blocks.size());
        for (var block : blocks) {
            if (eventName.equals("onTextChanged")
                    && block.opCode.equals("getArg")
                    && block.spec.equals("text")) {
                block.spec = "charSeq";
            }
            views.add(createBlockView(block));
        }
        return views;
    }

    private void addEventBlocks(List<BlockBean> blocks, List<BlockView> views, int start) {
        if (isFinishing() || isDestroyed()) return;
        int end = Math.min(start + BLOCK_LOAD_CHUNK_SIZE, views.size());
        for (int i = start; i < end; i++) {
            BlockView view = views.get(i);
            blockPane.addBlockNoLayout(view);
            view.setOnTouchListener(this);
        }
        blockPane.requestLayout();
        if (end < views.size()) {
            blockPane.postOnAnimation(() -> addEventBlocks(blocks, views, end));
            return;
        }
        blockPane.getRoot().setNextBlock(views.get(0));
        // Only saved blocks belong to this event. The canvas can also hold loose stacks.
        var byId = new HashMap<Integer, BlockView>(views.size());
        for (BlockView view : views) byId.put((Integer) view.getTag(), view);
        connectBlocks(blocks, byId::get);
        blockPane.postOnAnimation(this::onEventLoaded);
    }

    private static void connectBlocks(List<BlockBean> blocks, IntFunction<BlockView> findBlock) {
        for (BlockBean bean : blocks) {
            BlockView block = findBlock.apply(Integer.parseInt(bean.id));
            BlockView first = findBlock.apply(bean.subStack1);
            BlockView second = findBlock.apply(bean.subStack2);
            BlockView next = findBlock.apply(bean.nextBlock);
            if (first != null) block.setSubstack1Block(first);
            if (second != null) block.setSubstack2Block(second);
            if (next != null) block.setNextBlock(next);
            int args = Math.min(bean.parameters.size(), block.childViews.size());
            for (int i = 0; i < args; i++) {
                String value = bean.parameters.get(i);
                if (value == null) continue;
                View child = block.childViews.get(i);
                if (value.startsWith("@")) {
                    int id = Integer.parseInt(value.substring(1));
                    BlockView argument = id > 0 ? findBlock.apply(id) : null;
                    if (argument != null && child instanceof BaseBlockView slot) {
                        block.replaceParameter(slot, argument);
                    }
                } else if (child instanceof FieldBlockView field && !value.equals(field.argValue)) {
                    field.setArgValue(value);
                }
            }
            block.disabled = bean.disabled;
            block.recalculateToRoot();
        }

        // A fold must hide all its descendants, including those linked later in the list.
        for (BlockBean bean : blocks) {
            BlockView block = findBlock.apply(Integer.parseInt(bean.id));
            if (block.collapsed != bean.collapsed) block.setCollapsed(bean.collapsed);
            if (block.collapsed2 != bean.collapsed2) block.setCollapsed2(bean.collapsed2);
        }
    }

    private void applyHistory(int menuItem) {
        if (isDragged || !blocksLoaded) return;
        cancelBlockTouch();
        boolean undo = menuItem == R.id.menu_logic_undo;
        var manager = BlockHistoryManager.getInstance(scId);
        var history = undo ? manager.undo(buildHistoryKey()) : manager.redo(buildHistoryKey());
        if (history == null) return;

        int x = history.getCurrentX();
        int y = history.getCurrentY();
        switch (history.getActionType()) {
            case HistoryBlockBean.ACTION_TYPE_ADD -> {
                if (undo) blockPane.removeBlocks(history.getAddedData());
                else restoreBlocks(history.getAddedData(), x, y);
            }
            case HistoryBlockBean.ACTION_TYPE_REMOVE -> {
                if (undo) restoreBlocks(history.getRemovedData(), x, y);
                else blockPane.removeBlocks(history.getRemovedData());
            }
            case HistoryBlockBean.ACTION_TYPE_UPDATE ->
                    restoreBlock(
                            undo ? history.getPrevUpdateData() : history.getCurrentUpdateData());
            case HistoryBlockBean.ACTION_TYPE_MOVE -> {
                blockPane.removeBlocks(
                        undo ? history.getAfterMoveData() : history.getBeforeMoveData());
                if (undo)
                    restoreBlocks(
                            history.getBeforeMoveData(), history.getPrevX(), history.getPrevY());
                else restoreBlocks(history.getAfterMoveData(), x, y);
            }
        }
        restoreBlock(undo ? history.getPrevParentData() : history.getCurrentParentData());
        restoreBlock(undo ? history.getPrevOriginalParent() : history.getCurrentOriginalParent());
        onCanvasChanged();
    }

    private void restoreBlock(BlockBean state) {
        if (state == null) return;
        BlockView block = blockPane.findBlockByString(state.id);
        if (block == null) return;
        block.subStack1 = block.subStack2 = block.nextBlock = -1;
        connectBlocks(List.of(state), blockPane::findBlockById);
        block.getRootBlock().layoutChain();
        blockPane.updatePaneSize();
        for (var child : block.getAllChildren()) child.invalidate();
    }

    private void restoreBlocks(ArrayList<BlockBean> blocks, int x, int y) {
        blockPane.getLocationOnScreen(locationBuffer);
        addBlockBeans(blocks, x + locationBuffer[0], y + locationBuffer[1], true);
    }

    private void onCanvasChanged() {
        invalidateOptionsMenu();
        if (isCanvasSearchActive) updateCanvasSearch(false);
    }

    public String getEventKey() {
        return EventBean.getEventKey(eventType, id, eventName);
    }

    public void saveBlocks() {
        cancelBlockTouch();
        if (!blocksLoaded || reloadEventOnReturn) return;
        ProjectDataStore projectDataStore = ProjectDataManager.getProjectDataManager(scId);
        String javaName = projectFile.getJavaName();
        projectDataStore.putBlocks(javaName, getEventKey(), blockPane.getBlocks());
    }

    public void showAddListDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_add_new_list);
        View dialogView = ViewUtil.inflateLayout(this, R.layout.logic_popup_add_list);
        RadioGroup radioGroup = dialogView.findViewById(R.id.rg_type);
        TextInputEditText editText = dialogView.findViewById(R.id.ed_input);
        IdentifierValidator listNameValidator =
                new IdentifierValidator(
                        getContext(),
                        dialogView.findViewById(R.id.ti_input),
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        ProjectDataManager.getProjectDataManager(scId)
                                .getAllIdentifiers(projectFile));
        dialog.setView(dialogView);
        dialog.setPositiveButton(
                R.string.common_word_add,
                (v, which) -> {
                    if (listNameValidator.isValid()) {
                        int listType = ExtraMenuBean.LIST_TYPE_NUMBER;
                        int checkedRadioButtonId = radioGroup.getCheckedRadioButtonId();
                        if (checkedRadioButtonId != R.id.rb_int) {
                            if (checkedRadioButtonId == R.id.rb_string) {
                                listType = ExtraMenuBean.LIST_TYPE_STRING;
                            } else if (checkedRadioButtonId == R.id.rb_map) {
                                listType = ExtraMenuBean.LIST_TYPE_MAP;
                            }
                        }

                        addListVariable(listType, Helper.getText(editText));
                        v.dismiss();
                    }
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    private void showAddNewVariableDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_add_new_variable);

        View customView = ViewUtil.inflateLayout(this, R.layout.logic_popup_add_variable);
        RadioGroup radioGroup = customView.findViewById(R.id.rg_type);
        TextInputEditText editText = customView.findViewById(R.id.ed_input);
        IdentifierValidator nameValidator =
                new IdentifierValidator(
                        getContext(),
                        customView.findViewById(R.id.ti_input),
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        ProjectDataManager.getProjectDataManager(scId)
                                .getAllIdentifiers(projectFile));
        dialog.setView(customView);
        dialog.setPositiveButton(
                R.string.common_word_add,
                (v, which) -> {
                    int variableType = ExtraMenuBean.VARIABLE_TYPE_NUMBER;
                    if (radioGroup.getCheckedRadioButtonId() == R.id.rb_boolean) {
                        variableType = ExtraMenuBean.VARIABLE_TYPE_BOOLEAN;
                    } else if (radioGroup.getCheckedRadioButtonId() != R.id.rb_int) {
                        if (radioGroup.getCheckedRadioButtonId() == R.id.rb_string) {
                            variableType = ExtraMenuBean.VARIABLE_TYPE_STRING;
                        } else if (radioGroup.getCheckedRadioButtonId() == R.id.rb_map) {
                            variableType = ExtraMenuBean.VARIABLE_TYPE_MAP;
                        }
                    }

                    if (nameValidator.isValid()) {
                        addVariable(variableType, Helper.getText(editText));
                        v.dismiss();
                    }
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void openResourcesEditor() {
        Intent intent = new Intent();
        intent.setClass(getApplicationContext(), ResourcesEditorActivity.class);
        intent.putExtra("sc_id", scId);
        openResourcesEditor.launch(intent);
    }

    public void showMoreBlockImporter() {
        ArrayList<MoreBlockCollectionBean> moreBlocks =
                MoreBlockCollectionManager.getInstance().getMoreBlocks();
        new MoreblockImporterDialog(this, moreBlocks, this).show();
    }

    private void saveProject() {
        try {
            saveBlocks();
            dismissLoadingDialog();
            finish();
        } catch (RuntimeException e) {
            if (crashlytics != null) crashlytics.recordException(e);
            dismissLoadingDialog();
            Toast.makeText(this, R.string.common_error_failed_to_save, Toast.LENGTH_SHORT).show();
        }
    }

    public BlockView dropBlockOnPane(BlockView rs, int x, int y, boolean isParameter) {
        BlockView droppedBlock = blockPane.dropBlock(rs, x, y, isParameter);
        if (!isParameter) {
            droppedBlock.setOnTouchListener(this);
        }
        return droppedBlock;
    }

    public void addDeprecatedBlock(String message, String type, String opCode) {
        if (paletteBuildInterceptor != null) {
            paletteBuildInterceptor.addDeprecatedBlock(message, type, opCode);
            return;
        }
        paletteBlock.addDeprecatedBlock(message, type, opCode);
    }

    public View createPaletteBlock(String spec, String opCode) {
        if (paletteBuildInterceptor != null) {
            return paletteBuildInterceptor.createPaletteBlock(spec, opCode);
        }
        BaseBlockView paletteBlockView = paletteBlock.addBlock("", spec, opCode);
        paletteBlockView.setTag(opCode);
        paletteBlockView.setClickable(true);
        paletteBlockView.setOnTouchListener(this);
        return paletteBlockView;
    }

    public final View createPaletteBlockWithSpec(String type, String spec, String opCode) {
        if (paletteBuildInterceptor != null) {
            return paletteBuildInterceptor.createPaletteBlockWithSpec(type, spec, opCode);
        }
        BaseBlockView paletteBlockView = paletteBlock.addBlock(type, spec, opCode);
        paletteBlockView.setTag(opCode);
        paletteBlockView.setClickable(true);
        paletteBlockView.setOnTouchListener(this);
        return paletteBlockView;
    }

    public final View createPaletteBlockWithComponent(
            String type, String spec, String opCode, String componentType) {
        if (paletteBuildInterceptor != null) {
            return paletteBuildInterceptor.createPaletteBlockWithComponent(
                    type, spec, opCode, componentType);
        }
        BaseBlockView paletteBlockView = paletteBlock.addBlock(type, spec, opCode, componentType);
        paletteBlockView.setTag(componentType);
        paletteBlockView.setClickable(true);
        paletteBlockView.setOnTouchListener(this);
        return paletteBlockView;
    }

    private ImageView setImageViewContent(String name) {
        float dp = ViewUtil.dpToPx(this, 1.0f);
        int size = (int) (dp * 48);
        ImageView imageView = new ImageView(this);
        imageView.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imageView.setBackgroundResource(R.drawable.bg_outline);

        if ("NONE".equals(name)) {
            return imageView;
        }

        if ("default_image".equals(name)) {
            int resId = getResources().getIdentifier(name, "drawable", getPackageName());
            if (resId != 0) imageView.setImageResource(resId);
            return imageView;
        }

        File imageFile = new File(ProjectDataManager.getResourceManager(scId).getImagePath(name));
        if (imageFile.exists()) {
            String path = imageFile.getAbsolutePath();
            Uri uri = FileProvider.getUriForFile(this, getPackageName() + ".provider", imageFile);

            if (path.endsWith(".xml")) {
                svgUtils.loadImage(
                        imageView, SketchwarePaths.getProjectConvertedVectorFilePath(scId, name));
            } else {
                Glide.with(this)
                        .load(uri)
                        .signature(ResourceManager.getCacheSignature())
                        .error(R.drawable.ic_remove_grey600_24dp)
                        .into(imageView);
            }
        } else {
            try {
                new VectorDrawableLoader()
                        .setImageVectorFromFile(
                                imageView,
                                new VectorDrawableLoader().getVectorFullPath(scId, name),
                                scId);
            } catch (Exception e) {
                imageView.setImageResource(R.drawable.ic_remove_grey600_24dp);
            }
        }

        return imageView;
    }

    public final ArrayList<BlockBean> addBlockBeans(
            ArrayList<BlockBean> blockBeans, int x, int y, boolean layoutChain) {
        var idMapping = new HashMap<Integer, Integer>();
        var clonedBlocks = new ArrayList<BlockBean>();
        for (BlockBean bean : blockBeans) {
            if (bean.id == null || bean.id.isEmpty() || !isBlockValid(bean)) continue;
            int id = Integer.parseInt(bean.id);
            idMapping.put(id, id >= COPIED_BLOCK_ID_BASE ? blockPane.nextBlockId++ : id);
            clonedBlocks.add(bean.clone());
        }
        for (BlockBean block : clonedBlocks) {
            block.id = idMapping.get(Integer.valueOf(block.id)).toString();
            for (int j = 0; j < block.parameters.size(); j++) {
                String parameter = block.parameters.get(j);
                if (parameter != null && parameter.startsWith("@")) {
                    int parameterId = Integer.parseInt(parameter.substring(1));
                    int mapped = idMapping.getOrDefault(parameterId, 0);
                    block.parameters.set(j, mapped >= 0 ? "@" + mapped : "");
                }
            }
            if (block.subStack1 >= 0) {
                block.subStack1 = idMapping.getOrDefault(block.subStack1, block.subStack1);
            }
            if (block.subStack2 >= 0) {
                block.subStack2 = idMapping.getOrDefault(block.subStack2, block.subStack2);
            }
            if (block.nextBlock >= 0) {
                block.nextBlock = idMapping.getOrDefault(block.nextBlock, block.nextBlock);
            }
        }
        for (BlockBean bean : clonedBlocks) {
            BlockView block = createBlockView(bean);
            blockPane.addBlock(block, x, y);
            block.setOnTouchListener(this);
        }
        connectBlocks(clonedBlocks, blockPane::findBlockById);
        if (layoutChain && !clonedBlocks.isEmpty()) {
            blockPane.findBlockByString(clonedBlocks.get(0).id).getRootBlock().layoutChain();
            blockPane.updatePaneSize();
        }
        return clonedBlocks;
    }

    @Override
    public void onBlockSizeChanged(int width, int height) {
        lastSelectedPaletteId = width;
        lastSelectedPaletteColor = height;
        if (isBlockSearchActive && blockSearchField != null) {
            isBlockSearchActive = false;
            suppressSearchTextChange = true;
            blockSearchField.setText("");
            suppressSearchTextChange = false;
        }
        extraPaletteBlock.setBlock(width, height);
    }

    private void scheduleSearch(CharSequence text, Runnable search) {
        handler.removeCallbacks(search);
        if (text.toString().trim().isEmpty()) search.run();
        else handler.postDelayed(search, 300);
    }

    public void addListVariable(int i, String variableName) {
        ProjectDataManager.getProjectDataManager(scId)
                .addListVariable(projectFile.getJavaName(), i, variableName);
        onBlockSizeChanged(1, ContextCompat.getColor(this, R.color.palette_list));
    }

    private void restoreDraggedBlock(BlockView block) {
        if (block.getBlockType() != 0) return;
        blockPane.setBlockTreeVisibility(block, View.VISIBLE);
        if (dragSourceParent == null) return;

        int id = (Integer) block.getTag();
        if (parentBeforeDrag.nextBlock == id) {
            dragSourceParent.setNextBlock(block);
        } else if (parentBeforeDrag.subStack1 == id) {
            dragSourceParent.setSubstack1Block(block);
        } else if (parentBeforeDrag.subStack2 == id) {
            dragSourceParent.setSubstack2Block(block);
        } else if (dragParameterIndex >= 0) {
            dragSourceParent.replaceParameter(
                    (BaseBlockView) dragSourceParent.childViews.get(dragParameterIndex), block);
        }
        dragSourceParent.getRootBlock().layoutChain();
    }

    public void handleBlockFieldClick(BlockView rs, float touchX, float touchY) {
        for (View next : rs.childViews) {
            if ((next instanceof FieldBlockView)
                    && next.getX() < touchX
                    && next.getX() + next.getWidth() > touchX
                    && next.getY() < touchY
                    && next.getY() + next.getHeight() > touchY) {
                new ExtraMenuBean(this).defineMenuSelector((FieldBlockView) next);
                return;
            }
        }
        if (!rs.isDefinitionBlock && isStatementBlock(rs)) {
            showBlockContextMenu(rs);
        }
    }

    private void showBlockContextMenu(BlockView blockView) {
        PopupMenu popup = new PopupMenu(this, blockView);
        popup.getMenu()
                .add(0, 1, 0, blockView.disabled ? R.string.block_enable : R.string.block_disable);
        if (blockView.hasSubstack()) {
            if (blockView.hasDoubleSubstack()) {
                popup.getMenu()
                        .add(
                                0,
                                2,
                                1,
                                blockView.collapsed
                                        ? R.string.block_expand_if
                                        : R.string.block_collapse_if);
                popup.getMenu()
                        .add(
                                0,
                                3,
                                2,
                                blockView.collapsed2
                                        ? R.string.block_expand_else
                                        : R.string.block_collapse_else);
            } else {
                popup.getMenu()
                        .add(
                                0,
                                2,
                                1,
                                blockView.collapsed
                                        ? R.string.block_expand
                                        : R.string.block_collapse);
            }
        }
        popup.setOnMenuItemClickListener(
                item -> {
                    BlockBean before = blockView.getBean();
                    switch (item.getItemId()) {
                        case 1 -> {
                            blockView.disabled = !blockView.disabled;
                            for (var child : blockView.getAllChildren()) child.invalidate();
                        }
                        case 2 -> blockView.setCollapsed(!blockView.collapsed);
                        case 3 -> blockView.setCollapsed2(!blockView.collapsed2);
                        default -> {
                            return false;
                        }
                    }
                    blockView.invalidate();
                    recordBlockUpdate(before, blockView);
                    return true;
                });
        popup.show();
    }

    private boolean isStatementBlock(BlockView blockView) {
        String type = blockView.blockType;
        return " ".equals(type) || "c".equals(type) || "e".equals(type) || "f".equals(type);
    }

    public void setFieldValue(FieldBlockView fieldBlock, Object value) {
        BlockView block = fieldBlock.parentBlock;
        BlockBean before = block.getBean();
        fieldBlock.setArgValue(value);
        block.recalculateToRoot();
        block.getRootBlock().layoutChain();
        recordBlockUpdate(before, block);
    }

    private void recordBlockUpdate(BlockBean before, BlockView block) {
        block.blockPane.updatePaneSize();
        BlockHistoryManager.getInstance(scId)
                .recordUpdate(buildHistoryKey(), before, block.getBean());
        onCanvasChanged();
    }

    public void pickImage(FieldBlockView fieldBlock, String propertyKey) {
        boolean selectingBackgroundImage = "property_background_resource".equals(propertyKey);
        boolean selectingImage = !selectingBackgroundImage && "property_image".equals(propertyKey);
        AtomicReference<String> selectedImage = new AtomicReference<>("");

        SearchWithRecyclerViewBinding binding =
                SearchWithRecyclerViewBinding.inflate(getLayoutInflater());

        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        if (selectingImage) {
            dialog.setTitle(R.string.logic_editor_title_select_image);
        } else if (selectingBackgroundImage) {
            dialog.setTitle(R.string.logic_editor_title_select_image_background);
        }

        binding.recyclerView.setLayoutManager(new LinearLayoutManager(this));

        ArrayList<String> images = ProjectDataManager.getResourceManager(scId).getImageNames();
        images.addAll(new VectorDrawableLoader().getVectorDrawables(scId));
        if (selectingImage) {
            images.add(0, "default_image");
        } else if (selectingBackgroundImage) {
            images.add(0, "NONE");
        }

        ImagePickerAdapter adapter =
                new ImagePickerAdapter(
                        images, (String) fieldBlock.getArgValue(), selectedImage::set);
        binding.recyclerView.setAdapter(adapter);

        binding.searchInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        String query = s.toString().toLowerCase();
                        adapter.filter(query);
                    }
                });

        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    String selectedImg = selectedImage.get();
                    if (!selectedImg.isEmpty()) {
                        setFieldValue(fieldBlock, selectedImage.get());
                    }
                });

        dialog.setView(binding.getRoot());
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void showNumberOrStringInput(FieldBlockView fieldBlock, boolean isNumber) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(
                isNumber
                        ? R.string.logic_editor_title_enter_number_value
                        : R.string.logic_editor_title_enter_string_value);
        View dialogView = ViewUtil.inflateLayout(this, R.layout.property_popup_input_text);
        EditText editText = dialogView.findViewById(R.id.ed_input);
        if (isNumber) {
            editText.setInputType(
                    InputType.TYPE_CLASS_NUMBER
                            | InputType.TYPE_NUMBER_FLAG_DECIMAL
                            | InputType.TYPE_NUMBER_FLAG_SIGNED);
            editText.setImeOptions(EditorInfo.IME_ACTION_DONE);
            editText.setMaxLines(1);
        } else {
            editText.setInputType(
                    InputType.TYPE_CLASS_TEXT
                            | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                            | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            editText.setImeOptions(EditorInfo.IME_ACTION_NONE);
        }
        editText.setText(fieldBlock.getArgValue().toString());
        dialog.setView(dialogView);
        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    String text = Helper.getText(editText);
                    emptyStringSetter:
                    {
                        if (isNumber) {
                            try {
                                double d = Double.parseDouble(text);
                                if (!Double.isNaN(d) && !Double.isInfinite(d)) {
                                    break emptyStringSetter;
                                }
                            } catch (NumberFormatException e) {
                                LogUtil.e("LogicEditor", "", e);
                            }
                        } else if (!text.isEmpty()) {
                            if (text.charAt(0) == '@') {
                                text = " " + text;
                                break emptyStringSetter;
                            }
                        }

                        text = "";
                    }

                    setFieldValue(fieldBlock, text);
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void addPaletteCategory(String categoryName, int i) {
        if (paletteBuildInterceptor != null) {
            paletteBuildInterceptor.addPaletteCategory(categoryName, i);
            return;
        }
        paletteBlock.addCategoryHeader(categoryName, i);
    }

    private static ArrayList<BlockBean> copyBranch(BlockView block) {
        var copies = new ArrayList<BlockBean>();
        for (BlockView child : block.getAllChildren()) {
            BlockBean copy = child.getBean();
            copy.id = String.valueOf(COPIED_BLOCK_ID_BASE + (int) child.getTag());
            if (copy.nextBlock > 0) copy.nextBlock += COPIED_BLOCK_ID_BASE;
            if (copy.subStack1 > 0) copy.subStack1 += COPIED_BLOCK_ID_BASE;
            if (copy.subStack2 > 0) copy.subStack2 += COPIED_BLOCK_ID_BASE;
            for (int i = 0; i < child.childViews.size(); i++) {
                if (child.childViews.get(i) instanceof BlockView parameter) {
                    int id = (int) parameter.getTag();
                    copy.parameters.set(i, "@" + (COPIED_BLOCK_ID_BASE + id));
                }
            }
            copies.add(copy);
        }
        return copies;
    }

    private void saveBlockToCollection(String collectionName, BlockView block)
            throws CompileException {
        ArrayList<BlockBean> collectionBlocks = copyBranch(block);
        BlockCollectionManager.getInstance().addBlock(collectionName, collectionBlocks, true);
        var item = editorDrawer.addBlockCollection(collectionName, collectionBlocks);
        if (item != null) item.setOnTouchListener(this);
    }

    private boolean isBlockValid(BlockBean block) {
        if (!block.opCode.equals("definedFunc")) return true;
        var data = ProjectDataManager.getProjectDataManager(scId);
        for (var definition : data.getMoreBlocks(projectFile.getJavaName())) {
            if (block.spec.equals(MoreblockSpecUtils.getMbName(definition.second))) return true;
        }
        return false;
    }

    public BlockView createBlockView(BlockBean blockBean) {
        BlockView blockView =
                new BlockView(
                        this,
                        Integer.parseInt(blockBean.id),
                        blockBean.spec,
                        blockBean.type,
                        blockBean.typeName,
                        blockBean.opCode);
        blockView.disabled = blockBean.disabled;
        return blockView;
    }

    private RadioButton getFontRadioButton(String fontName) {
        RadioButton radioButton = new RadioButton(this);
        radioButton.setText("");
        radioButton.setTag(fontName);
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        (int) (ViewUtil.dpToPx(this, 1.0f) * 60.0f));
        radioButton.setGravity(Gravity.CENTER | Gravity.LEFT);
        radioButton.setLayoutParams(layoutParams);
        return radioButton;
    }

    public void addVariable(int i, String variableName) {
        ProjectDataManager.getProjectDataManager(scId)
                .addVariable(projectFile.getJavaName(), i, variableName);
        onBlockSizeChanged(0, ContextCompat.getColor(this, R.color.palette_variable));
    }

    public void deleteBlock(BlockView rs) {
        blockPane.removeBlockTree(rs);
    }

    public void showColorPicker(FieldBlockView fieldBlock) {
        ColorPickerDialog colorPickerDialog =
                new ColorPickerDialog(
                        this,
                        (fieldBlock.getArgValue() == null
                                        || fieldBlock.getArgValue().toString().isEmpty())
                                ? "Color.TRANSPARENT"
                                : fieldBlock.getArgValue().toString().replace("0xFF", "#"),
                        true,
                        false,
                        scId);
        colorPickerDialog.setColorPickerCallback(
                new ColorPickerDialog.OnColorPickedListener() {
                    @Override
                    public void onColorPicked(int color) {
                        if (color == 0) {
                            LogicEditorActivity.this.setFieldValue(fieldBlock, "Color.TRANSPARENT");
                        } else {
                            LogicEditorActivity.this.setFieldValue(
                                    fieldBlock, String.format("0x%08X", color & (Color.WHITE)));
                        }
                    }

                    @Override
                    public void onResourceColorPicked(String resourceName, int color) {
                        LogicEditorActivity.this.setFieldValue(
                                fieldBlock, "R.color." + resourceName);
                    }
                });
        colorPickerDialog.materialColorAttr(
                (attr, attrColor) -> setFieldValue(fieldBlock, "R.attr." + attr));
        colorPickerDialog.showAtLocation(fieldBlock, Gravity.CENTER, 0, 0);
    }

    public void addPaletteLabel(String label, String tag) {
        if (paletteBuildInterceptor != null) {
            paletteBuildInterceptor.addPaletteLabel(label, tag, this);
            return;
        }
        TextView textView = paletteBlock.addActionLabel(label);
        textView.setTag(tag);
        textView.setSoundEffectsEnabled(true);
        textView.setOnClickListener(this);
    }

    public void addPaletteLabelWithListener(
            String label, String tag, View.OnClickListener onClickListener) {
        if (paletteBuildInterceptor != null) {
            paletteBuildInterceptor.addPaletteLabel(label, tag, onClickListener);
            return;
        }
        TextView textView = paletteBlock.addActionLabel(label);
        textView.setTag(tag);
        textView.setSoundEffectsEnabled(true);
        textView.setOnClickListener(onClickListener);
    }

    public void setPaletteBuildInterceptor(PaletteBuildInterceptor paletteBuildInterceptor) {
        this.paletteBuildInterceptor = paletteBuildInterceptor;
    }

    public void showSaveToFavorites(BlockView rs) {
        CollectionDialogs.showSave(
                this,
                R.string.logic_block_favorites_save_title,
                R.string.logic_block_favorites_save_guide,
                BlockCollectionManager.getInstance().getBlockNames(),
                name -> saveBlockToCollection(name, rs));
    }

    public void showStringInput(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_enter_string_value);
        View dialogView = ViewUtil.inflateLayout(this, R.layout.property_popup_input_text);
        ((TextInputLayout) dialogView.findViewById(R.id.ti_input))
                .setHint(Helper.getResString(R.string.property_hint_enter_value));
        EditText editText = dialogView.findViewById(R.id.ed_input);
        editText.setSingleLine(true);
        editText.setInputType(
                InputType.TYPE_CLASS_TEXT
                        | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                        | InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS);
        editText.setImeOptions(EditorInfo.IME_ACTION_DONE);
        editText.setText(fieldBlock.getArgValue().toString());
        dialog.setView(dialogView);
        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    setFieldValue(fieldBlock, Helper.getText(editText));
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void addMoreBlock(String name, String spec) {
        ProjectDataManager.getProjectDataManager(scId)
                .addMoreBlock(projectFile.getJavaName(), name, spec);
        onBlockSizeChanged(8, ContextCompat.getColor(this, R.color.palette_more_block));
    }

    private LinearLayout getFontPreview(String fontName) {
        LinearLayout linearLayout = new LinearLayout(this);
        linearLayout.setLayoutParams(
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (int) (ViewUtil.dpToPx(this, 1.0f) * 60.0f)));
        linearLayout.setGravity(Gravity.CENTER | Gravity.LEFT);
        linearLayout.setOrientation(LinearLayout.HORIZONTAL);
        TextView name = new TextView(this);
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.weight = 1.0f;
        name.setLayoutParams(layoutParams);
        name.setText(
                fontName.equalsIgnoreCase("default_font")
                        ? getString(R.string.font_default_label)
                        : fontName);
        linearLayout.addView(name);
        TextView preview = new TextView(this);
        preview.setLayoutParams(layoutParams);
        if (fontName.equalsIgnoreCase("default_font")) {
            preview.setTypeface(Typeface.DEFAULT);
            preview.setText(R.string.font_preview);
        } else {
            FontPreview.bind(
                    preview,
                    ProjectDataManager.getResourceManager(scId).getFontPath(fontName),
                    R.string.font_preview);
        }
        linearLayout.addView(preview);
        return linearLayout;
    }

    private RadioButton createViewRadioButton(String type, String id) {
        RadioButton radioButton = new RadioButton(this);
        radioButton.setText(type + " : " + id);
        radioButton.setTag(id);
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        (int) (ViewUtil.dpToPx(this, 1.0f) * 40.0f));
        radioButton.setGravity(Gravity.CENTER | Gravity.LEFT);
        radioButton.setLayoutParams(layoutParams);
        return radioButton;
    }

    public void showFontPicker(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_select_font);

        View customView = ViewUtil.inflateLayout(this, R.layout.property_popup_selector_color);
        RadioGroup radioGroup = customView.findViewById(R.id.rg);
        LinearLayout linearLayout = customView.findViewById(R.id.content);
        ArrayList<String> fontNames = ProjectDataManager.getResourceManager(scId).getFontNames();
        fontNames.add(0, "default_font");
        for (String fontName : fontNames) {
            RadioButton font = getFontRadioButton(fontName);
            radioGroup.addView(font);
            if (fontName.equals(fieldBlock.getArgValue())) {
                font.setChecked(true);
            }
            LinearLayout fontPreview = getFontPreview(fontName);
            fontPreview.setOnClickListener(v -> font.setChecked(true));
            linearLayout.addView(fontPreview);
        }

        dialog.setView(customView);
        dialog.setPositiveButton(
                R.string.common_word_select,
                (v, which) -> {
                    for (int i = 0; i < radioGroup.getChildCount(); i++) {
                        RadioButton radioButton = (RadioButton) radioGroup.getChildAt(i);
                        if (radioButton.isChecked()) {
                            setFieldValue(fieldBlock, radioButton.getTag());
                            break;
                        }
                    }
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public final RadioButton createRadioButton(String text) {
        RadioButton radioButton = new RadioButton(this);
        radioButton.setText(text);
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.topMargin = (int) ViewUtil.dpToPx(getContext(), 4.0f);
        layoutParams.bottomMargin = (int) ViewUtil.dpToPx(getContext(), 4.0f);
        radioButton.setGravity(Gravity.CENTER | Gravity.LEFT);
        radioButton.setLayoutParams(layoutParams);
        return radioButton;
    }

    public final CheckBox createCheckBox(String text) {
        CheckBox checkBox = new CheckBox(this);
        checkBox.setText(text);
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        layoutParams.topMargin = (int) ViewUtil.dpToPx(getContext(), 4.0f);
        layoutParams.bottomMargin = (int) ViewUtil.dpToPx(getContext(), 4.0f);
        checkBox.setGravity(Gravity.CENTER | Gravity.LEFT);
        checkBox.setLayoutParams(layoutParams);
        return checkBox;
    }

    public void showIntentDataInput(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_enter_data_value);
        View dialogView = ViewUtil.inflateLayout(this, R.layout.property_popup_input_intent_data);
        ((TextView) dialogView.findViewById(R.id.tv_desc_intent_usage))
                .setText(Helper.getResString(R.string.property_description_component_intent_usage));
        EditText editText = dialogView.findViewById(R.id.ed_input);
        ((TextInputLayout) dialogView.findViewById(R.id.ti_input))
                .setHint(Helper.getResString(R.string.property_hint_enter_value));
        editText.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        editText.setText(fieldBlock.getArgValue().toString());
        dialog.setView(dialogView);
        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    setFieldValue(fieldBlock, Helper.getText(editText));
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void togglePaletteVisibility(boolean visible) {
        ObjectAnimator objectAnimator;
        if (!paletteAnimatorsInitialized) {
            setupPaletteAnimators(getResources().getConfiguration().orientation);
        }
        if (isPaletteVisible == visible) {
            return;
        }
        isPaletteVisible = visible;
        if (visible && isCanvasSearchActive) {
            closeCanvasSearch();
        }
        cancelPaletteAnimations();
        if (visible) {
            toggleDrawerVisibility(false);
            objectAnimator = paletteShowAnimator;
            if (!paletteBlocksInitialized) {
                paletteBlocksInitialized = true;
                paletteBlock.post(
                        () ->
                                onBlockSizeChanged(
                                        0, ContextCompat.getColor(this, R.color.palette_variable)));
            }
        } else {
            objectAnimator = paletteHideAnimator;
        }
        // Keep the canvas behind the moving palette; reserve its space only once it is open.
        // On close (or a reversed animation), restore the canvas before exposing it.
        layoutEditorForOrientation(getResources().getConfiguration().orientation, false);
        boolean landscape =
                getResources().getConfiguration().orientation
                        == Configuration.ORIENTATION_LANDSCAPE;
        float currentPosition =
                landscape ? paletteLayout.getTranslationX() : paletteLayout.getTranslationY();
        float targetPosition = visible ? 0.0f : ViewUtil.dpToPx(this, landscape ? 320.0f : 240.0f);
        // A reused ObjectAnimator otherwise retains the starting value of its first run.
        objectAnimator.setFloatValues(currentPosition, targetPosition);
        objectAnimator.start();
    }

    public void layoutEditorForOrientation(int i) {
        layoutEditorForOrientation(i, isPaletteVisible);
    }

    private void layoutEditorForOrientation(int orientation, boolean reservePaletteSpace) {
        // Weight uses the parent's available size, including toolbar/search changes and insets.
        // Subtracting from the current editor height repeatedly could shrink the canvas again.
        LinearLayout.LayoutParams layoutParams =
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.0f);
        if (reservePaletteSpace) {
            if (orientation == Configuration.ORIENTATION_LANDSCAPE) {
                layoutParams.rightMargin = paletteArea.getWidth();
            } else {
                layoutParams.bottomMargin = paletteArea.getHeight();
            }
        }
        viewLogicEditor.setLayoutParams(layoutParams);
    }

    public String viewSelectorLayout() {
        if (!"onBindCustomView".equals(eventName)) return projectFile.getXmlName();
        String layout =
                eventType == EventBean.EVENT_TYPE_DRAWER_VIEW
                        ? projectFile.getDrawerXmlName()
                        : projectFile.getXmlName();
        var adapter = ProjectDataManager.getProjectDataManager(scId).getViewBean(layout, id);
        return adapter != null && ViewReferences.hasCustomView(adapter)
                ? ProjectFileBean.getXmlName(adapter.customView)
                : null;
    }

    private void addViewChoices(
            RadioGroup choices, FieldBlockView field, List<ViewBean> views, boolean drawer) {
        String expected = field.getClassInfo().getClassName();
        var selected = ViewReferences.find(views, field.getArgValue().toString(), drawer);
        for (var view : views) {
            if (!LayoutGenerator.hasViewId(view)) continue;
            if (!drawer
                    && "onBindCustomView".equals(eventName)
                    && field.parentBlock.opCode.equals(ViewReferences.customViewOpcode(view.type)))
                continue;
            var type = view.getClassInfo();
            if (!type.matchesType(expected)
                    && !(expected.equals("CheckBox") && type.matchesType("CompoundButton")))
                continue;
            String value = ViewReferences.selectorValue(view.id, drawer, isViewBindingEnabled);
            var choice = createViewRadioButton(view.getViewTypeName(), value);
            choices.addView(choice);
            if (selected == view) choices.check(choice.getId());
        }
    }

    public void showViewSelector(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        View customView = ViewUtil.inflateLayout(this, R.layout.property_popup_selector_single);
        RadioGroup viewGroup = customView.findViewById(R.id.rg_content);
        dialog.setTitle(R.string.logic_editor_title_select_view);
        var data = ProjectDataManager.getProjectDataManager(scId);
        addViewChoices(viewGroup, fieldBlock, data.getViews(viewSelectorLayout()), false);
        if (projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            addViewChoices(
                    viewGroup, fieldBlock, data.getViews(projectFile.getDrawerXmlName()), true);
        }
        ExtraMenuBean.setupSearchView(customView, viewGroup);

        dialog.setView(customView);
        dialog.setNeutralButton(
                R.string.common_word_code_editor,
                (v, which) -> {
                    AsdDialog editor = new AsdDialog(this);
                    editor.setContent(fieldBlock.getArgValue().toString());
                    editor.show();
                    editor.setOnSaveClickListener(this, false, fieldBlock, editor);
                    editor.setOnCancelClickListener(editor);
                    v.dismiss();
                });
        dialog.setPositiveButton(
                R.string.common_word_select,
                (v, which) -> {
                    RadioButton selected =
                            viewGroup.findViewById(viewGroup.getCheckedRadioButtonId());
                    if (selected != null) setFieldValue(fieldBlock, selected.getTag());
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    @Override
    public void finish() {
        if (projectFile != null)
            BlockHistoryManager.getInstance(scId).removeHistory(buildHistoryKey());
        super.finish();
    }

    private Context getContext() {
        return this;
    }

    public void handleOrientationChange(int i) {
        RelativeLayout.LayoutParams layoutParams;
        int orientation;
        if (2 == i) {
            paletteArea.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            (int) ViewUtil.dpToPx(this, 320.0f),
                            ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.CENTER | Gravity.BOTTOM;
            int dimension = (int) getResources().getDimension(R.dimen.action_button_margin);
            params.setMargins(dimension, dimension, dimension, dimension);
            openBlocksMenuButton.setLayoutParams(params);
            layoutParams =
                    new RelativeLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.MATCH_PARENT);
            layoutParams.addRule(RelativeLayout.ALIGN_PARENT_TOP);
            layoutParams.addRule(RelativeLayout.ALIGN_PARENT_RIGHT);
            layoutParams.topMargin = DeviceUtil.getToolbarHeight(getContext());
            orientation = LinearLayout.HORIZONTAL;
        } else {
            paletteArea.setLayoutParams(
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            (int) ViewUtil.dpToPx(this, 240.0f)));
            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            params.gravity = Gravity.CENTER | Gravity.RIGHT;
            int buttonMargin = (int) getResources().getDimension(R.dimen.action_button_margin);
            params.setMargins(buttonMargin, buttonMargin, buttonMargin, buttonMargin);
            openBlocksMenuButton.setLayoutParams(params);
            layoutParams =
                    new RelativeLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            layoutParams.addRule(RelativeLayout.ALIGN_PARENT_LEFT);
            layoutParams.addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);
            orientation = LinearLayout.VERTICAL;
        }
        paletteLayout.setOrientation(orientation);
        paletteLayout.setLayoutParams(layoutParams);
        setupPaletteAnimators(i);
        layoutEditorForOrientation(i);
    }

    public void toggleDrawerVisibility(boolean visible) {
        if (!drawerAnimatorsInitialized) {
            initDrawerAnimators();
        }
        if (isDrawerVisible != visible) {
            isDrawerVisible = visible;
            cancelDrawerAnimations();
            ObjectAnimator animator = visible ? drawerShowAnimator : drawerHideAnimator;
            animator.setFloatValues(
                    editorDrawer.getTranslationX(), visible ? 0.0f : editorDrawer.getWidth());
            animator.start();
        }
    }

    public void setupPaletteAnimators(int i) {
        if (paletteAnimatorsInitialized) {
            cancelPaletteAnimations();
        }
        boolean wasPaletteVisible = isPaletteVisible;
        if (i == 2) {
            if (!wasPaletteVisible) {
                paletteLayout.setTranslationX(ViewUtil.dpToPx(this, 320.0F));
            } else {
                paletteLayout.setTranslationX(0.0F);
            }
            paletteLayout.setTranslationY(0.0F);
        } else {
            if (!wasPaletteVisible) {
                paletteLayout.setTranslationX(0.0F);
                paletteLayout.setTranslationY(ViewUtil.dpToPx(this, 240.0F));
            } else {
                paletteLayout.setTranslationX(0.0F);
                paletteLayout.setTranslationY(0.0F);
            }
        }

        if (i == 2) {
            paletteShowAnimator = ObjectAnimator.ofFloat(paletteLayout, View.TRANSLATION_X, 0.0F);
            paletteHideAnimator =
                    ObjectAnimator.ofFloat(
                            paletteLayout, View.TRANSLATION_X, ViewUtil.dpToPx(this, 320.0F));
        } else {
            paletteShowAnimator = ObjectAnimator.ofFloat(paletteLayout, View.TRANSLATION_Y, 0.0F);
            paletteHideAnimator =
                    ObjectAnimator.ofFloat(
                            paletteLayout, View.TRANSLATION_Y, ViewUtil.dpToPx(this, 240.0F));
        }

        paletteShowAnimator.setDuration(500L);
        paletteShowAnimator.setInterpolator(new DecelerateInterpolator());
        paletteShowAnimator.addListener(
                new AnimatorListenerAdapter() {
                    private boolean cancelled;

                    @Override
                    public void onAnimationStart(Animator animation) {
                        cancelled = false;
                    }

                    @Override
                    public void onAnimationCancel(Animator animation) {
                        cancelled = true;
                    }

                    @Override
                    public void onAnimationEnd(Animator animation) {
                        if (!cancelled && isPaletteVisible) {
                            layoutEditorForOrientation(
                                    getResources().getConfiguration().orientation);
                        }
                    }
                });
        paletteHideAnimator.setDuration(300L);
        paletteHideAnimator.setInterpolator(new DecelerateInterpolator());
        paletteAnimatorsInitialized = true;
    }

    public void showSoundPicker(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_select_sound);

        View customView = ViewUtil.inflateLayout(this, R.layout.property_popup_selector_single);
        RadioGroup radioGroup = customView.findViewById(R.id.rg_content);
        SoundPool soundPool =
                new SoundPool.Builder()
                        .setMaxStreams(1)
                        .setAudioAttributes(
                                new AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                                        .build())
                        .build();
        soundPool.setOnLoadCompleteListener(
                (pool, sampleId, status) -> {
                    if (pool != null) {
                        pool.play(sampleId, 1, 1, 1, 0, 1);
                    }
                });

        for (String soundName : ProjectDataManager.getResourceManager(scId).getSoundNames()) {
            RadioButton sound = createRadioButton(soundName);
            radioGroup.addView(sound);
            if (soundName.equals(fieldBlock.getArgValue())) {
                sound.setChecked(true);
            }
            sound.setOnClickListener(
                    v ->
                            soundPool.load(
                                    ProjectDataManager.getResourceManager(scId)
                                            .getSoundPath(Helper.getText(sound)),
                                    1));
        }
        dialog.setView(customView);
        dialog.setPositiveButton(
                R.string.common_word_select,
                (v, which) -> {
                    RadioButton checkedRadioButton =
                            radioGroup.findViewById(radioGroup.getCheckedRadioButtonId());
                    setFieldValue(fieldBlock, Helper.getText(checkedRadioButton));
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void toggleTopMenuVisibility(boolean visible) {
        logicTopMenu.setDeleteActive(false);
        logicTopMenu.setCopyActive(false);
        logicTopMenu.setFavoriteActive(false);
        logicTopMenu.setDetailActive(false);
        if (!topMenuAnimatorsInitialized) {
            initTopMenuAnimators();
        }
        if (isTopMenuVisible == visible) {
            return;
        }
        isTopMenuVisible = visible;
        cancelTopMenuAnimations();
        ObjectAnimator animator = visible ? topMenuShowAnimator : topMenuHideAnimator;
        animator.setFloatValues(
                logicTopMenu.getTranslationY(), visible ? 0.0f : -logicTopMenu.getHeight());
        animator.start();
    }

    public void showTypefaceSelector(FieldBlockView fieldBlock) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_editor_title_select_typeface);
        View dialogView = ViewUtil.inflateLayout(this, R.layout.property_popup_selector_single);
        RadioGroup radioGroup = dialogView.findViewById(R.id.rg_content);
        for (Pair<Integer, String> pair :
                SketchwareConstants.getPropertyPairs("property_text_style")) {
            RadioButton radioButton = createRadioButton(pair.second);
            radioGroup.addView(radioButton);
            if (pair.second.equals(fieldBlock.getArgValue())) {
                radioButton.setChecked(true);
            }
        }
        dialog.setView(dialogView);
        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    int childCount = radioGroup.getChildCount();
                    for (int i = 0; i < childCount; i++) {
                        RadioButton radioButton = (RadioButton) radioGroup.getChildAt(i);
                        if (radioButton.isChecked()) {
                            setFieldValue(fieldBlock, Helper.getText(radioButton));
                            break;
                        }
                    }

                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void cancelDrawerAnimations() {
        if (drawerShowAnimator.isRunning()) {
            drawerShowAnimator.cancel();
        }
        if (drawerHideAnimator.isRunning()) {
            drawerHideAnimator.cancel();
        }
    }

    public void removeListVariable(String variableName) {
        ProjectDataManager.getProjectDataManager(scId)
                .removeListVariable(projectFile.getJavaName(), variableName);
        onBlockSizeChanged(1, ContextCompat.getColor(this, R.color.palette_list));
    }

    public void cancelTopMenuAnimations() {
        if (topMenuShowAnimator.isRunning()) {
            topMenuShowAnimator.cancel();
        }
        if (topMenuHideAnimator.isRunning()) {
            topMenuHideAnimator.cancel();
        }
    }

    public void removeVariable(String variableName) {
        ProjectDataManager.getProjectDataManager(scId)
                .removeVariable(projectFile.getJavaName(), variableName);
        onBlockSizeChanged(0, ContextCompat.getColor(this, R.color.palette_variable));
    }

    public ArrayList<ProjectDataStore.VariableReference> findVariableReferences(
            BlockVariable variable) {
        var project = ProjectDataManager.getProjectDataManager(scId);
        String packageName =
                MapValueHelper.getString(ProjectListManager.getProjectById(scId), "my_sc_pkg_name");
        return project.findVariableReferences(
                projectFile.getJavaName(),
                variable,
                packageName,
                blocksLoaded ? getEventKey() : null,
                blocksLoaded ? blockPane.getCanvasBlocks() : List.of());
    }

    public void renameVariable(BlockVariable variable, String newName) {
        String fileName = projectFile.getJavaName();
        ProjectDataManager.getProjectDataManager(scId).renameVariable(fileName, variable, newName);
        BlockHistoryManager.getInstance(scId).renameVariable(fileName, variable, newName);
        blockPane.renameVariable(variable, newName);
        var rename = new VariableRename(variable, newName);
        for (LogicEditorActivity editor : OPEN_EDITORS) {
            if (isOtherEditorForFile(editor)) editor.applyVariableRename(rename);
        }
        saveBlocks();
        if (variable.isList()) {
            onBlockSizeChanged(1, ContextCompat.getColor(this, R.color.palette_list));
        } else {
            onBlockSizeChanged(0, ContextCompat.getColor(this, R.color.palette_variable));
        }
    }

    private void applyVariableRename(VariableRename rename) {
        if (blocksLoaded) {
            blockPane.renameVariable(rename.variable(), rename.newName());
            onCanvasChanged();
            if (lastSelectedPaletteId == (rename.variable().isList() ? 1 : 0)) {
                extraPaletteBlock.setBlock(lastSelectedPaletteId, lastSelectedPaletteColor);
            }
        } else {
            renamesWhileLoading.add(rename);
        }
    }

    private boolean isOtherEditorForFile(LogicEditorActivity editor) {
        return editor != this
                && scId.equals(editor.scId)
                && projectFile.getJavaName().equals(editor.projectFile.getJavaName());
    }

    public void cancelPaletteAnimations() {
        if (paletteShowAnimator.isRunning()) {
            paletteShowAnimator.cancel();
        }
        if (paletteHideAnimator.isRunning()) {
            paletteHideAnimator.cancel();
        }
    }

    public void showDeleteFavoriteDialog(String blockName) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(R.string.logic_block_favorites_delete_title);
        dialog.setMessage(R.string.logic_block_favorites_delete_message);
        dialog.setPositiveButton(
                R.string.common_word_delete,
                (v, which) -> {
                    if (!BlockCollectionManager.getInstance().removeBlock(blockName, true)) {
                        SketchToast.warning(
                                        this,
                                        R.string.common_message_save_failed,
                                        Toast.LENGTH_LONG)
                                .show();
                        return;
                    }
                    editorDrawer.removeBlockCollection(blockName);
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    public void showBlockCollection(String blockName) {
        Intent intent = new Intent(getContext(), ShowBlockCollectionActivity.class);
        intent.putExtra("block_name", blockName);
        blockDetailsLauncher.launch(intent);
    }

    public boolean isDrawerEnabled() {
        return true;
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);

        if (resultCode == Activity.RESULT_OK) {
            if (requestCode == 224) {
                onBlockSizeChanged(7, ContextCompat.getColor(this, R.color.palette_component));
            }
        }
    }

    @Override
    public void onClick(View v) {
        if (!UIHelper.isClickThrottled()) {
            Object tag = v.getTag();
            if (tag != null) {
                if (tag.equals("variableAdd")) {
                    showAddNewVariableDialog();
                } else if (tag.equals("openResourcesEditor")) {
                    openResourcesEditor();
                } else if (tag.equals("listAdd")) {
                    showAddListDialog();
                } else if (tag.equals("blockAdd")) {
                    Intent intent = new Intent(this, MakeBlockActivity.class);
                    intent.putExtra("sc_id", scId);
                    intent.putExtra("project_file", projectFile);
                    intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
                    makeBlockLauncher.launch(intent);
                } else if (tag.equals("componentAdd")) {
                    AddComponentBottomSheet addComponentBottomSheet =
                            AddComponentBottomSheet.newInstance(scId, projectFile);
                    addComponentBottomSheet.show(getSupportFragmentManager(), null);
                } else if (tag.equals("blockImport")) {
                    showMoreBlockImporter();
                }
            }
            int id = v.getId();
            if (id == R.id.btn_delete) {
                setResult(Activity.RESULT_OK, new Intent());
                finish();
            } else if (id == R.id.btn_cancel) {
                setResult(Activity.RESULT_CANCELED);
                finish();
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration configuration) {
        super.onConfigurationChanged(configuration);
        handleOrientationChange(configuration.orientation);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        getSupportFragmentManager().setFragmentFactory(new EditorFragmentFactory());
        super.onCreate(savedInstanceState);
        lastSelectedPaletteColor = ContextCompat.getColor(this, R.color.palette_variable);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (touchedBlock != null) {
                                    cancelBlockTouch();
                                } else if (isCanvasSearchActive) {
                                    closeCanvasSearch();
                                } else if (isDrawerVisible) {
                                    toggleDrawerVisibility(false);
                                } else if (isPaletteVisible) {
                                    togglePaletteVisibility(false);
                                } else {
                                    showLoadingDialog();
                                    saveProject();
                                }
                            }
                        });
        openResourcesEditor =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK) {
                                extraPaletteBlock.invalidateStringsCache();
                                paletteSelector.performClickPalette(-1);
                            }
                        });
        makeBlockLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null) {
                                addMoreBlock(
                                        result.getData().getStringExtra("block_name"),
                                        result.getData().getStringExtra("block_spec"));
                            }
                        });
        blockDetailsLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK) loadBlockCollections();
                        });
        setContentView(R.layout.logic_editor);
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
        Parcelable parcelable;
        if (savedInstanceState == null) {
            scId = getIntent().getStringExtra("sc_id");
            id = getIntent().getStringExtra("id");
            eventName = getIntent().getStringExtra("event");
            eventType = getIntent().getIntExtra("event_type", EventBean.EVENT_TYPE_VIEW);
            pendingScrollBlockId = getIntent().getStringExtra("scroll_to_block_id");
            parcelable = getIntent().getParcelableExtra("project_file");
        } else {
            scId = savedInstanceState.getString("sc_id");
            id = savedInstanceState.getString("id");
            eventName = savedInstanceState.getString("event");
            eventType = savedInstanceState.getInt("event_type", EventBean.EVENT_TYPE_VIEW);
            pendingScrollBlockId = savedInstanceState.getString("scroll_to_block_id");
            parcelable = savedInstanceState.getParcelable("project_file");
        }
        if (parcelable == null || scId == null || scId.isEmpty()) {
            finish();
            return;
        }
        ProjectFileBean layout = (ProjectFileBean) parcelable;
        projectFile = ProjectDataManager.getFileManager(scId).getActivityForLayout(layout);
        if (projectFile == null) {
            finish();
            return;
        }
        if (layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER
                && eventType == EventBean.EVENT_TYPE_VIEW) {
            eventType = EventBean.EVENT_TYPE_DRAWER_VIEW;
        }
        isViewBindingEnabled =
                new ProjectSettings(scId)
                        .getValue(ProjectSettings.SETTING_ENABLE_VIEWBINDING, "false")
                        .equals("true");
        dummyOffsetY = (int) ViewUtil.dpToPx(getContext(), (float) dummyOffsetY);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        toolbar.setNavigationOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        getOnBackPressedDispatcher().onBackPressed();
                    }
                });
        isVibrationEnabled = new SharedPrefsHelper(getContext(), "P12").getBoolean("P12I0", true);
        minDist = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        vibrator = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        String target = id.equals("_fab") ? "fab" : MoreblockSpecUtils.getMbName(id);
        if (eventType == EventBean.EVENT_TYPE_DRAWER_VIEW) {
            target = getString(R.string.common_word_drawer) + " · " + target;
        }
        toolbar.setTitle(target);
        toolbar.setSubtitle(
                eventName.equals("moreBlock")
                        ? MoreblockSpecUtils.getMbTypeList(id)
                        : EventRegistry.getEventName(eventName));
        paletteSelector = findViewById(R.id.palette_selector);
        paletteSelector.setOnBlockCategorySelectListener(this);
        paletteSelector.post(() -> paletteBlocksInitialized = true);
        paletteBlock = findViewById(R.id.palette_block);
        dummy = findViewById(R.id.dummy);
        viewLogicEditor = findViewById(R.id.editor);
        blockPane = viewLogicEditor.getBlockPane();
        paletteLayout = findViewById(R.id.layout_palette);
        paletteArea = findViewById(R.id.area_palette);
        paletteArea.addOnLayoutChangeListener(
                (v, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
                    if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                        layoutEditorForOrientation(
                                getResources().getConfiguration().orientation,
                                isPaletteVisible && !paletteShowAnimator.isRunning());
                    }
                });
        openBlocksMenuButton = findViewById(R.id.fab_toggle_palette);
        openBlocksMenuButton.setOnClickListener(v -> togglePaletteVisibility(!isPaletteVisible));
        logicTopMenu = findViewById(R.id.top_menu);
        editorDrawer = findViewById(R.id.right_drawer);
        blockSearchField = findViewById(R.id.search_header);
        blockSearchField.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (suppressSearchTextChange) return;
                        if (pendingSearchRunnable != null) {
                            handler.removeCallbacks(pendingSearchRunnable);
                        }
                        String query = s.toString().trim();
                        if (query.isEmpty()) {
                            if (isBlockSearchActive) {
                                isBlockSearchActive = false;
                                extraPaletteBlock.setBlock(
                                        lastSelectedPaletteId, lastSelectedPaletteColor);
                            }
                        } else {
                            pendingSearchRunnable =
                                    () -> {
                                        isBlockSearchActive = true;
                                        extraPaletteBlock.searchAllBlocks(query);
                                    };
                            handler.postDelayed(pendingSearchRunnable, 300);
                        }
                    }
                });
        canvasSearchBar = findViewById(R.id.canvas_search_bar);
        canvasSearchInput = findViewById(R.id.canvas_search_input);
        canvasSearchCount = findViewById(R.id.canvas_search_count);
        findViewById(R.id.canvas_search_close).setOnClickListener(v -> closeCanvasSearch());
        findViewById(R.id.canvas_search_prev).setOnClickListener(v -> navigateCanvasSearch(-1));
        findViewById(R.id.canvas_search_next).setOnClickListener(v -> navigateCanvasSearch(1));
        canvasSearchInput.addTextChangedListener(
                new PaletteSelector.SimpleTextWatcher(
                        text -> {
                            if (isCanvasSearchActive) scheduleSearch(text, runCanvasSearch);
                        }));

        extraPaletteBlock = new ExtraPaletteBlock(this, isViewBindingEnabled);
        getSupportFragmentManager()
                .setFragmentResultListener(
                        AddComponentBottomSheet.resultKey(scId),
                        this,
                        (key, result) -> {
                            if (projectFile
                                    .getJavaName()
                                    .equals(
                                            result.getString(
                                                    AddComponentBottomSheet.RESULT_JAVA_FILE))) {
                                onBlockSizeChanged(
                                        7, ContextCompat.getColor(this, R.color.palette_component));
                            }
                        });

        svgUtils = new SvgUtils(this);
    }

    @Override
    public void onPostCreate(Bundle bundle) {
        super.onPostCreate(bundle);

        String title;
        if (eventName.equals("moreBlock")) {
            title =
                    Helper.getResString(R.string.root_spec_common_define)
                            + " "
                            + ReturnMoreblockManager.getLogicEditorTitle(
                                    ProjectDataManager.getProjectDataManager(scId)
                                            .getMoreBlockSpec(projectFile.getJavaName(), id));
        } else if (id.equals("_fab")) {
            title =
                    StringResource.getInstance()
                            .getRootSpecTranslation(getContext(), "fab", eventName);
        } else {
            title =
                    StringResource.getInstance()
                            .getRootSpecTranslation(getContext(), id, eventName);
        }
        blockPane.createHeaderBlock(title, eventName);
        ArrayList<String> spec = FormatUtil.parseBlockSpec(title);
        int blockId = 0;
        for (int i = 0; i < spec.size(); i++) {
            String specBit = spec.get(i);
            if (specBit.charAt(0) == '%') {
                BlockView block =
                        BlockUtil.getVariableBlock(getContext(), blockId + 1, specBit, "getArg");
                if (block != null) {
                    block.setBlockType(1);
                    blockPane.addView(block);
                    blockPane
                            .getRoot()
                            .replaceParameter(
                                    (BaseBlockView) blockPane.getRoot().childViews.get(blockId),
                                    block);
                    block.setOnTouchListener(this);
                    blockId++;
                }
            }
        }
        blockPane.getRoot().layoutChain();

        handleOrientationChange(getResources().getConfiguration().orientation);

        // A reference can open the same event again. Keep the older editor's loose
        // blocks, but let only the new canvas write the event until we return.
        for (var editor : OPEN_EDITORS) {
            if (isOtherEditorForFile(editor) && getEventKey().equals(editor.getEventKey())) {
                editor.reloadEventOnReturn = true;
                blockPane.nextBlockId =
                        Math.max(blockPane.nextBlockId, editor.blockPane.nextBlockId);
            }
        }
        OPEN_EDITORS.add(this);
        loadCurrentEvent();
    }

    private void loadCurrentEvent() {
        blocksLoaded = false;
        var data = ProjectDataManager.getProjectDataManager(scId);
        var current = data.getBlocks(projectFile.getJavaName(), getEventKey());
        if (current == null || current.isEmpty()) {
            onEventLoaded();
            return;
        }
        blockPane.setVisibility(View.INVISIBLE);
        showLoadingDialog();
        var blocks = new ArrayList<BlockBean>(current.size());
        for (var block : current) blocks.add(block.clone());
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(this),
                "Load event blocks",
                () -> createEventBlocks(blocks),
                views -> addEventBlocks(blocks, views, 0),
                error -> {
                    dismissLoadingDialog();
                    SketchToast.warning(this, R.string.project_load_failed_title, Toast.LENGTH_LONG)
                            .show();
                    finish();
                });
    }

    private void onEventLoaded() {
        if (isFinishing() || isDestroyed()) return;
        blockPane.getRoot().layoutChain();
        blockPane.updatePaneSize();
        blocksLoaded = true;
        for (var rename : renamesWhileLoading)
            blockPane.renameVariable(rename.variable(), rename.newName());
        renamesWhileLoading.clear();
        blockPane.setVisibility(View.VISIBLE);
        dismissLoadingDialog();
        onCanvasChanged();
        blockPane.postOnAnimation(
                () -> {
                    if (isFinishing() || isDestroyed()) return;
                    loadBlockCollections();
                    scrollToPendingBlock();
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
            return;
        }
        if (reloadEventOnReturn) {
            reloadEventOnReturn = false;
            BlockView first = blockPane.findBlockById(blockPane.getRoot().nextBlock);
            if (first != null) blockPane.removeBlockTree(first);
            loadCurrentEvent();
        }
    }

    @Override
    public void onPause() {
        cancelBlockTouch();
        super.onPause();
    }

    @Override
    public void onDestroy() {
        handler.removeCallbacks(runCanvasSearch);
        OPEN_EDITORS.remove(this);
        super.onDestroy();
    }

    @Override
    public void onSaveInstanceState(Bundle bundle) {
        bundle.putString("sc_id", scId);
        bundle.putString("id", id);
        bundle.putString("event", eventName);
        bundle.putInt("event_type", eventType);
        bundle.putString("scroll_to_block_id", pendingScrollBlockId);
        bundle.putParcelable("project_file", projectFile);
        super.onSaveInstanceState(bundle);
        if (!blocksLoaded || reloadEventOnReturn) return;
        saveBlocks();
        ProjectDataStore projectDataStore = ProjectDataManager.getProjectDataManager(scId);
        CompletableFuture.runAsync(
                () -> {
                    synchronized (projectDataStore) {
                        projectDataStore.saveAllBackup();
                    }
                });
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.logic_menu, menu);
        menu.findItem(R.id.menu_logic_redo)
                .setEnabled(
                        projectFile != null
                                && BlockHistoryManager.getInstance(scId)
                                        .canRedo(buildHistoryKey()));
        menu.findItem(R.id.menu_logic_undo)
                .setEnabled(
                        projectFile != null
                                && BlockHistoryManager.getInstance(scId)
                                        .canUndo(buildHistoryKey()));
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        int itemId = menuItem.getItemId();

        if (itemId == R.id.menu_block_helper) {
            togglePaletteVisibility(false);
            toggleDrawerVisibility(!isDrawerVisible);
        } else if (itemId == R.id.menu_logic_redo || itemId == R.id.menu_logic_undo) {
            applyHistory(itemId);
        } else if (itemId == R.id.menu_logic_showsource) {
            showSourceCode();
        } else if (itemId == R.id.menu_logic_search) {
            toggleCanvasSearch();
        }

        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onSelected(MoreBlockCollectionBean moreBlockCollectionBean) {
        new MoreblockImporter(this, scId, projectFile)
                .importMoreblock(
                        moreBlockCollectionBean,
                        () ->
                                onBlockSizeChanged(
                                        8,
                                        ContextCompat.getColor(this, R.color.palette_more_block)));
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        // Split touch dispatch can turn a second finger into a new DOWN on another block.
        if (event.getActionMasked() == MotionEvent.ACTION_POINTER_DOWN) {
            cancelBlockTouch();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public boolean onTouch(View v, MotionEvent event) {
        if (!(v instanceof BlockView block)) return false;
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            if (touchedBlock != null) {
                cancelBlockTouch();
                return true;
            }
            touchedBlock = block;
            handler.postDelayed(longPressed, ViewConfiguration.getLongPressTimeout() / 2);
            block.getLocationOnScreen(locationBuffer);
            touchOriginX = locationBuffer[0];
            touchOriginY = locationBuffer[1];
            posInitX = event.getRawX();
            posInitY = event.getRawY();
            return true;
        }
        if (block != touchedBlock) return false;
        if (event.getPointerCount() > 1
                || action == MotionEvent.ACTION_CANCEL
                || action == MotionEvent.ACTION_SCROLL) {
            cancelBlockTouch();
            return true;
        }
        if (!isDragged) {
            if (action == MotionEvent.ACTION_UP) {
                cancelBlockTouch();
                if (block.getBlockType() == 0) {
                    handleBlockFieldClick(block, event.getX(), event.getY());
                }
            } else if (action == MotionEvent.ACTION_MOVE
                    && (Math.abs(posInitX - event.getRawX()) >= minDist
                            || Math.abs(posInitY - event.getRawY()) >= minDist)) {
                cancelBlockTouch();
            }
            return false;
        }

        if (action == MotionEvent.ACTION_MOVE || action == MotionEvent.ACTION_UP) {
            updateDragPreview(block, event.getRawX(), event.getRawY());
        }
        if (action == MotionEvent.ACTION_UP) {
            if (dummy.getAllow()) {
                touchedBlock = null;
                dropBlock(block);
                finishDrag();
            } else {
                cancelBlockTouch();
            }
        }
        return true;
    }

    private void updateDragPreview(BlockView block, float x, float y) {
        dummy.updateDummyPosition(block, x, y, posInitX, posInitY, 0, dummyOffsetY);
        if (isTopMenuVisible) {
            logicTopMenu.setDeleteActive(logicTopMenu.isInsideDeleteArea(x, y));
            logicTopMenu.setCopyActive(logicTopMenu.isInsideCopyArea(x, y));
            logicTopMenu.setFavoriteActive(logicTopMenu.isInsideFavoriteArea(x, y));
            logicTopMenu.setDetailActive(logicTopMenu.isInsideDetailArea(x, y));
            if (logicTopMenu.isDeleteActive
                    || logicTopMenu.isCopyActive
                    || logicTopMenu.isFavoriteActive
                    || logicTopMenu.isDetailActive) {
                dummy.setAllow(true);
                blockPane.hideActiveBlock();
                return;
            }
        }
        dummy.getDummyLocation(locationBuffer);
        boolean onCanvas = viewLogicEditor.hitTest(locationBuffer[0], locationBuffer[1]);
        dummy.setAllow(onCanvas);
        if (onCanvas) blockPane.updateDragPreview(block, locationBuffer[0], locationBuffer[1]);
        else blockPane.hideActiveBlock();
    }

    private void cancelBlockTouch() {
        if (touchedBlock == null) return;
        handler.removeCallbacks(longPressed);
        BlockView block = touchedBlock;
        touchedBlock = null;
        if (isDragged) {
            restoreDraggedBlock(block);
            finishDrag();
        }
    }

    private void finishDrag() {
        paletteBlock.setDragEnabled(true);
        viewLogicEditor.setScrollEnabled(true);
        editorDrawer.setDragEnabled(true);
        dummy.setDummyVisibility(View.GONE);
        dummy.setAllow(false);
        blockPane.clearSnapState();
        toggleTopMenuVisibility(false);
        dragSourceParent = null;
        parentBeforeDrag = null;
        isDragged = false;
        onCanvasChanged();
    }

    private void dropBlock(BlockView block) {
        if (logicTopMenu.isDeleteActive) {
            if (block instanceof DefinitionBlockView definition) {
                toggleDrawerVisibility(true);
                showDeleteFavoriteDialog(definition.getCollectionName());
            } else {
                var removed = BlockPane.snapshot(block.getAllChildren());
                deleteBlock(block);
                blockPane.getLocationOnScreen(locationBuffer);
                BlockHistoryManager.getInstance(scId)
                        .recordRemove(
                                buildHistoryKey(),
                                removed,
                                (int) touchOriginX - locationBuffer[0],
                                (int) touchOriginY - locationBuffer[1],
                                parentBeforeDrag,
                                dragSourceParent == null ? null : dragSourceParent.getBean());
            }
        } else if (logicTopMenu.isFavoriteActive) {
            restoreDraggedBlock(block);
            showSaveToFavorites(block);
        } else if (logicTopMenu.isDetailActive && block instanceof DefinitionBlockView definition) {
            showBlockCollection(definition.getCollectionName());
        } else if (logicTopMenu.isCopyActive) {
            restoreDraggedBlock(block);
            viewLogicEditor.getLocationOnScreen(locationBuffer);
            int x = locationBuffer[0] + viewLogicEditor.getWidth() / 2;
            int y = locationBuffer[1] + (int) ViewUtil.dpToPx(this, 4);
            var added = addBlockBeans(copyBranch(block), x, y, true);
            blockPane.getLocationOnScreen(locationBuffer);
            BlockHistoryManager.getInstance(scId)
                    .recordAddMultiple(
                            buildHistoryKey(),
                            added,
                            x - locationBuffer[0],
                            y - locationBuffer[1],
                            null,
                            null);
        } else {
            dummy.getDummyLocation(locationBuffer);
            dropOnCanvas(block, locationBuffer[0], locationBuffer[1]);
        }
    }

    private void dropOnCanvas(BlockView block, int x, int y) {
        var history = BlockHistoryManager.getInstance(scId);
        BlockView target = blockPane.findBlockById(blockPane.getAddTargetId());
        BlockBean targetBefore = target == null ? null : target.getBean();
        blockPane.getLocationOnScreen(locationBuffer);
        int left = locationBuffer[0];
        int top = locationBuffer[1];
        if (block instanceof DefinitionBlockView definition) {
            var added = addBlockBeans(definition.getData(), x, y, true);
            if (added.isEmpty()) return;
            dropBlockOnPane(blockPane.findBlockByString(added.get(0).id), x, y, true);
            // Redo needs the links to existing blocks, but undo must remove only the new ones.
            added.replaceAll(bean -> blockPane.findBlockByString(bean.id).getBean());
            history.recordAddMultiple(
                    buildHistoryKey(),
                    added,
                    x - left,
                    y - top,
                    targetBefore,
                    target == null ? null : target.getBean());
        } else if (block.getBlockType() == 1) {
            BlockView added = dropBlockOnPane(block, x, y, false);
            history.recordAdd(
                    buildHistoryKey(),
                    added.getBean(),
                    x - left,
                    y - top,
                    targetBefore,
                    target == null ? null : target.getBean());
        } else {
            blockPane.setBlockTreeVisibility(block, View.VISIBLE);
            var branch = block.getAllChildren();
            var before = BlockPane.snapshot(branch);
            dropBlockOnPane(block, x, y, true);
            BlockBean parentAfter = dragSourceParent == null ? null : dragSourceParent.getBean();
            if (parentBeforeDrag != null && parentBeforeDrag.isEqual(parentAfter)) return;
            history.recordMove(
                    buildHistoryKey(),
                    before,
                    BlockPane.snapshot(branch),
                    (int) touchOriginX - left,
                    (int) touchOriginY - top,
                    x - left,
                    y - top,
                    parentBeforeDrag,
                    parentAfter,
                    targetBefore,
                    target == null ? null : target.getBean());
        }
    }

    private void startDragMode() {
        BlockView block = touchedBlock;
        if (block == null) return;
        paletteBlock.setDragEnabled(false);
        viewLogicEditor.setScrollEnabled(false);
        editorDrawer.setDragEnabled(false);
        if (isDrawerVisible) toggleDrawerVisibility(false);
        if (isVibrationEnabled) vibrator.vibrate(100L);

        isDragged = true;
        if (block.getBlockType() == 0) {
            dragSourceParent = block.parentBlock;
            if (dragSourceParent != null) {
                // Keep the original connection for both cancellation and undo.
                parentBeforeDrag = dragSourceParent.getBean();
                dragParameterIndex = dragSourceParent.childViews.indexOf(block);
            }
            logicTopMenu.toggleLayoutVisibility(true);
            toggleTopMenuVisibility(true);
        } else if (block.getBlockType() == 2) {
            logicTopMenu.toggleLayoutVisibility(false);
            toggleTopMenuVisibility(true);
        }
        dummy.setBlockTypeImage(block);
        if (block.getBlockType() == 0) {
            blockPane.setBlockTreeVisibility(block, View.GONE);
            blockPane.detachFromParent(block);
        }
        if (block instanceof DefinitionBlockView definition) {
            blockPane.computeSnapPointsForBlocks(block, definition.getData());
        } else {
            blockPane.computeSnapPoints(block);
        }

        updateDragPreview(block, posInitX, posInitY);
    }

    public final String buildHistoryKey() {
        return BlockHistoryManager.buildKey(projectFile.getJavaName(), getEventKey());
    }

    public void showSourceCode() {
        ProjectFilePaths projectFilePaths = new ProjectFilePaths(this, scId);
        projectFilePaths.initializeMetadata(
                ProjectDataManager.getLibraryManager(scId),
                ProjectDataManager.getFileManager(scId),
                ProjectDataManager.getProjectDataManager(scId));
        String code =
                new BlockInterpreter(
                                projectFile.getActivityName(),
                                projectFilePaths.buildConfig,
                                blockPane.getBlocks(),
                                isViewBindingEnabled,
                                projectFile.getXmlName())
                        .interpretBlocks(
                                "onBindCustomView".equals(eventName) ? viewSelectorLayout() : null);
        var intent = new Intent(this, CodeViewerActivity.class);
        intent.putExtra("code", code);
        intent.putExtra("sc_id", scId);
        intent.putExtra("scheme", CodeViewerActivity.SCHEME_JAVA);
        startActivity(intent);
    }

    public void initDrawerAnimators() {
        drawerShowAnimator = ObjectAnimator.ofFloat(editorDrawer, View.TRANSLATION_X, 0.0f);
        drawerShowAnimator.setDuration(500L);
        drawerShowAnimator.setInterpolator(new DecelerateInterpolator());
        drawerHideAnimator =
                ObjectAnimator.ofFloat(editorDrawer, View.TRANSLATION_X, editorDrawer.getWidth());
        drawerHideAnimator.setDuration(300L);
        drawerHideAnimator.setInterpolator(new DecelerateInterpolator());
        drawerAnimatorsInitialized = true;
    }

    public void initTopMenuAnimators() {
        topMenuShowAnimator = ObjectAnimator.ofFloat(logicTopMenu, View.TRANSLATION_Y, 0.0f);
        topMenuShowAnimator.setDuration(500L);
        topMenuShowAnimator.setInterpolator(new DecelerateInterpolator());
        topMenuHideAnimator =
                ObjectAnimator.ofFloat(
                        logicTopMenu, View.TRANSLATION_Y, logicTopMenu.getHeight() * (-1));
        topMenuHideAnimator.setDuration(300L);
        topMenuHideAnimator.setInterpolator(new DecelerateInterpolator());
        topMenuAnimatorsInitialized = true;
    }

    public void loadBlockCollections() {
        long request = ++collectionLoadRequest;
        WeakReference<LogicEditorActivity> owner = new WeakReference<>(this);
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(this),
                "LogicEditorBlockCollections",
                () -> {
                    BlockCollectionManager manager = BlockCollectionManager.getInstance();
                    return new CollectionLoad(manager, manager.getBlocksSnapshot());
                },
                loaded -> {
                    LogicEditorActivity activity = owner.get();
                    if (activity == null || request != activity.collectionLoadRequest) return;
                    // An add, rename or deletion during parsing invalidates the entire old result.
                    if (!loaded.manager().isCurrent(loaded.snapshot())) {
                        activity.loadBlockCollections();
                        return;
                    }
                    activity.editorDrawer.clearAllBlocks();
                    for (BlockCollectionBean collection : loaded.snapshot().blocks()) {
                        View block =
                                activity.editorDrawer.addBlockCollection(
                                        collection.name, collection.blocks);
                        if (block != null) block.setOnTouchListener(activity);
                    }
                },
                error -> {
                    LogicEditorActivity activity = owner.get();
                    if (activity != null && request == activity.collectionLoadRequest) {
                        SketchToast.warning(
                                        activity,
                                        R.string.common_error_an_error_occurred,
                                        Toast.LENGTH_LONG)
                                .show();
                    }
                });
    }

    private record CollectionLoad(
            BlockCollectionManager manager, BlockCollectionManager.BlocksSnapshot snapshot) {}

    public class ImagePickerAdapter extends RecyclerView.Adapter<ImagePickerAdapter.ViewHolder> {

        private final ArrayList<String> images;
        private final OnImageSelectedListener listener;
        private final ArrayList<String> filteredImages;
        private final Map<String, View> imageCache = new HashMap<>();
        private String selectedImage;

        public ImagePickerAdapter(
                ArrayList<String> images, String selectedImage, OnImageSelectedListener listener) {
            this.images = images;
            this.selectedImage = selectedImage;
            this.listener = listener;
            filteredImages = new ArrayList<>(images);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ImagePickerItemBinding binding =
                    ImagePickerItemBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            String image = filteredImages.get(position);

            holder.binding.textView.setText(image);

            View imageView = imageCache.get(image);
            if (imageView == null) {
                imageView = setImageViewContent(image);
                imageCache.put(image, imageView);
            }

            if (imageView.getParent() != null) {
                ((ViewGroup) imageView.getParent()).removeView(imageView);
            }

            holder.binding.layoutImg.removeAllViews();
            holder.binding.layoutImg.addView(imageView);

            holder.binding.radioButton.setChecked(image.equals(selectedImage));

            holder.binding.transparentOverlay.setOnClickListener(
                    v -> {
                        if (!image.equals(selectedImage)) {
                            selectedImage = image;
                            listener.onImageSelected(image);
                            notifyDataSetChanged();
                        }
                    });
        }

        @Override
        public int getItemCount() {
            return filteredImages.size();
        }

        public void filter(String query) {
            filteredImages.clear();
            if (query.isEmpty()) {
                filteredImages.addAll(images);
            } else {
                for (String image : images) {
                    if (image.toLowerCase().contains(query)) {
                        filteredImages.add(image);
                    }
                }
            }
            notifyDataSetChanged();
        }

        public interface OnImageSelectedListener {
            void onImageSelected(String image);
        }

        public static class ViewHolder extends RecyclerView.ViewHolder {
            public final ImagePickerItemBinding binding;

            public ViewHolder(@NonNull ImagePickerItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }

    private void toggleCanvasSearch() {
        if (isCanvasSearchActive) {
            closeCanvasSearch();
        } else {
            isCanvasSearchActive = true;
            canvasSearchBar.setVisibility(View.VISIBLE);
            canvasSearchInput.requestFocus();
            android.view.inputmethod.InputMethodManager imm =
                    (android.view.inputmethod.InputMethodManager)
                            getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showSoftInput(canvasSearchInput, 0);
            if (isPaletteVisible) togglePaletteVisibility(false);
        }
    }

    private void closeCanvasSearch() {
        handler.removeCallbacks(runCanvasSearch);
        isCanvasSearchActive = false;
        canvasSearchBar.setVisibility(View.GONE);
        canvasSearchMatches.clear();
        canvasSearchIndex = -1;
        canvasSearchCount.setText("");
        blockPane.clearSearchHighlight();
        canvasSearchInput.setText("");
        android.view.inputmethod.InputMethodManager imm =
                (android.view.inputmethod.InputMethodManager)
                        getSystemService(INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(canvasSearchInput.getWindowToken(), 0);
    }

    private void updateCanvasSearch(boolean reveal) {
        if (!blocksLoaded || isDragged) return;
        String query = canvasSearchInput.getText().toString().trim();
        BlockView previous =
                canvasSearchIndex < 0 ? null : canvasSearchMatches.get(canvasSearchIndex);
        canvasSearchMatches = blockPane.searchBlocks(query);
        if (canvasSearchMatches.isEmpty()) {
            canvasSearchIndex = -1;
            blockPane.clearSearchHighlight();
            canvasSearchCount.setText(
                    query.isEmpty() ? "" : getString(R.string.search_canvas_no_results));
            return;
        }

        // Editing must not jump the canvas or reopen a branch the user just collapsed.
        canvasSearchIndex = reveal ? 0 : Math.max(0, canvasSearchMatches.indexOf(previous));
        blockPane.highlightSearchResults(canvasSearchMatches);
        if (reveal) scrollToBlock(canvasSearchMatches.get(canvasSearchIndex));
        updateCanvasSearchCount();
    }

    private void navigateCanvasSearch(int direction) {
        if (canvasSearchMatches.isEmpty() || isDragged) return;
        canvasSearchIndex =
                Math.floorMod(canvasSearchIndex + direction, canvasSearchMatches.size());
        scrollToBlock(canvasSearchMatches.get(canvasSearchIndex));
        updateCanvasSearchCount();
    }

    private void updateCanvasSearchCount() {
        canvasSearchCount.setText(
                getString(
                        R.string.search_canvas_count,
                        canvasSearchIndex + 1,
                        canvasSearchMatches.size()));
    }

    private void scrollToBlock(BlockView target) {
        if (blockPane.expandParentsOf(target) || blockPane.isLayoutRequested()) {
            OneShotPreDrawListener.add(blockPane, () -> centerBlock(target));
        } else {
            centerBlock(target);
        }
    }

    private void centerBlock(BlockView target) {
        if (target.getParent() != blockPane) return;
        int x = (int) target.getX() + (target.getWidth() - viewLogicEditor.getWidth()) / 2;
        int y = (int) target.getY() + (target.getHeight() - viewLogicEditor.getHeight()) / 2;
        viewLogicEditor.scrollTo(x, y);
    }

    private void scrollToPendingBlock() {
        if (pendingScrollBlockId == null) return;
        String blockIdStr = pendingScrollBlockId;
        pendingScrollBlockId = null;
        BlockView block = blockPane.findBlockByString(blockIdStr);
        if (block != null) focusBlockReference(block);
    }

    public void focusBlockReference(BlockView block) {
        blockPane.highlightSearchResults(List.of(block));
        scrollToBlock(block);
    }

    public static Intent eventIntent(
            Context context, String scId, ProjectFileBean file, EventBean event) {
        return new Intent(context, LogicEditorActivity.class)
                .putExtra("sc_id", scId)
                .putExtra("project_file", file)
                .putExtra("id", event.targetId)
                .putExtra("event", event.eventName)
                .putExtra("event_type", event.eventType);
    }

    public void navigateToEvent(EventBean event, String blockId) {
        saveBlocks();
        Intent intent = eventIntent(this, scId, projectFile, event);
        if (blockId != null) {
            intent.putExtra("scroll_to_block_id", blockId);
        }
        startActivity(intent);
    }

    private static FirebaseCrashlytics getFirebaseCrashlytics() {
        try {
            return FirebaseCrashlytics.getInstance();
        } catch (IllegalStateException e) {
            return null;
        }
    }
}
