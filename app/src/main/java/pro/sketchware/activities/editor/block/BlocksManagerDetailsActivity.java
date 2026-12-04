package pro.sketchware.activities.editor.block;

import static pro.sketchware.util.GsonUtils.getGson;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.JsonParseException;
import dev.pranav.filepicker.FilePickerCallback;
import dev.pranav.filepicker.FilePickerDialogFragment;
import dev.pranav.filepicker.FilePickerOptions;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.concurrent.atomic.AtomicInteger;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.core.block.BlockTypeUtils;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.widgets.LoadingDialog;

public class BlocksManagerDetailsActivity extends BaseAppCompatActivity {

    private static final String BLOCK_EXPORT_PATH = SketchwarePaths.getBlockExportPath();

    private final ArrayList<HashMap<String, Object>> filtered_list = new ArrayList<>();
    private final ArrayList<Integer> reference_list = new ArrayList<>();
    private ArrayList<HashMap<String, Object>> all_blocks_list = new ArrayList<>();
    private String blocks_path = "";
    private ArrayList<HashMap<String, Object>> pallet_list = new ArrayList<>();
    private String pallet_path = "";
    private int palette = 0;
    private LoadingDialog saveDialog;
    private AlertDialog saveErrorDialog;

    private Toolbar toolbar;
    private RecyclerView block_list;
    private final BlockAdapter blockAdapter = new BlockAdapter();
    private ItemTouchHelper itemTouchHelper;
    private boolean draggingBlock;
    private LinearLayout background;
    private com.google.android.material.floatingactionbutton.FloatingActionButton fab_button;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (!waitForSave()) finish();
                            }
                        });
        setContentView(R.layout.activity_blocks_manager_details);

        background = findViewById(R.id.background);
        block_list = findViewById(R.id.block_list);
        fab_button = findViewById(R.id.fab_button);
        palette = Integer.parseInt(getIntent().getStringExtra("position"));
        pallet_path = getIntent().getStringExtra("dirP");
        blocks_path = getIntent().getStringExtra("dirB");

        initialize();
    }

    private void initialize() {

        toolbar =
                (Toolbar) getLayoutInflater().inflate(R.layout.toolbar_improved, background, false);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        toolbar.setNavigationOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
        background.addView(toolbar, 0);

        block_list.setLayoutManager(new LinearLayoutManager(this));
        blockAdapter.setStateRestorationPolicy(
                RecyclerView.Adapter.StateRestorationPolicy.PREVENT_WHEN_EMPTY);
        block_list.setAdapter(blockAdapter);
        if (palette != -1) {
            itemTouchHelper = new ItemTouchHelper(new BlockDragCallback());
            itemTouchHelper.attachToRecyclerView(block_list);
        }

        fab_button.setOnClickListener(
                v -> {
                    if (draggingBlock || waitForSave()) return;
                    Object paletteColor = pallet_list.get(palette - 9).get("color");
                    if (paletteColor instanceof String) {
                        Intent intent =
                                new Intent(
                                        getApplicationContext(),
                                        BlocksManagerCreatorActivity.class);
                        intent.putExtra("mode", "add");
                        intent.putExtra("color", (String) paletteColor);
                        intent.putExtra("path", blocks_path);
                        intent.putExtra("pallet", String.valueOf(palette));
                        if (!editorAnchors(intent, -1)) return;
                        startActivity(intent);
                    } else {
                        SketchwareUtil.toastError(
                                String.format(
                                        Helper.getResString(R.string.blocks_error_invalid_color),
                                        palette - 9));
                    }
                });
    }

    private boolean editorAnchors(Intent intent, int blockPosition) {
        try {
            if (blockPosition >= 0) {
                var block = all_blocks_list.get(blockPosition);
                intent.putExtra("block_editor_anchor", BlockEditorMutation.recordDigest(block));
                if (block.get("name") instanceof String name)
                    intent.putExtra("block_editor_anchor_name", name);
            }
            intent.putExtra("block_editor_palette_path", pallet_path);
            intent.putExtra(
                    "block_editor_palette_anchor",
                    BlockEditorMutation.recordDigest(pallet_list.get(palette - 9)));
            return true;
        } catch (RuntimeException invalidRecord) {
            SketchwareUtil.toastError(Helper.getResString(R.string.blocks_error_invalid_json));
            return false;
        }
    }

    public void openFileExplorerImport() {
        if (waitForSave()) return;
        FilePickerOptions options = new FilePickerOptions();
        options.setExtensions(new String[] {"json"});
        options.setTitle(Helper.getResString(R.string.file_picker_select_json));

        FilePickerCallback callback =
                new FilePickerCallback() {
                    @Override
                    public void onFileSelected(File file) {
                        if (waitForSave()) return;
                        if (FileUtil.readFile(file.getAbsolutePath()).isEmpty()) {
                            SketchwareUtil.toastError(
                                    Helper.getResString(R.string.error_file_empty));
                        } else if (FileUtil.readFile(file.getAbsolutePath()).equals("[]")) {
                            SketchwareUtil.toastError(
                                    Helper.getResString(R.string.error_file_empty));
                        } else {
                            try {
                                ArrayList<HashMap<String, Object>> readMap =
                                        getGson()
                                                .fromJson(
                                                        FileUtil.readFile(file.getAbsolutePath()),
                                                        Helper.TYPE_MAP_LIST);
                                _importBlocks(readMap);
                            } catch (JsonParseException e) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(R.string.blocks_error_invalid_json));
                            }
                        }
                    }
                };

        FilePickerDialogFragment dialog = new FilePickerDialogFragment(options, callback);

        dialog.show(getSupportFragmentManager(), "filePickerDialog");
    }

    @Override
    public void onStop() {
        cancelBlockDrag();
        super.onStop();
    }

    @Override
    public void onStart() {
        super.onStart();
        _refreshLists();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (BlocksManager.pendingOrderSave != null) observeSave();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.clear();
        if (palette != -1) {
            menu.add(Menu.NONE, MENU_IMPORT, Menu.NONE, R.string.common_word_import);
            menu.add(Menu.NONE, MENU_EXPORT, Menu.NONE, R.string.common_word_export);
        }
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        if (draggingBlock || waitForSave()) return true;
        switch (menuItem.getItemId()) {
            case MENU_IMPORT:
                openFileExplorerImport();
                return true;

            case MENU_EXPORT:
                Object paletteName = pallet_list.get(palette - 9).get("name");
                if (paletteName instanceof String) {
                    String exportTo =
                            new File(BLOCK_EXPORT_PATH, paletteName + ".json").getAbsolutePath();
                    FileUtil.writeFile(exportTo, getGson().toJson(filtered_list));
                    SketchwareUtil.toast(
                            String.format(
                                    Helper.getResString(R.string.blocks_toast_exported), exportTo),
                            Toast.LENGTH_LONG);
                } else {
                    SketchwareUtil.toastError(
                            String.format(
                                    Helper.getResString(R.string.blocks_error_invalid_name),
                                    palette - 9));
                }
                return true;

            default:
                return false;
        }
    }

    private void updatePaletteTitle() {
        if (palette == -1) {
            getSupportActionBar().setTitle(R.string.blocks_recycle_bin);
            fab_button.setVisibility(View.GONE);
        } else {
            if (palette < 9 || palette - 9 >= pallet_list.size()) return;
            Object paletteName = pallet_list.get(palette - 9).get("name");

            if (paletteName instanceof String) {
                getSupportActionBar().setTitle(R.string.blocks_manage_title);
                getSupportActionBar().setSubtitle((String) paletteName);
            }
        }
    }

    private void _refreshLists() {
        refreshLists(null);
    }

    private void refreshLists(ArrayList<HashMap<String, Object>> savedBlocks) {
        if (waitForSave()) return;
        String paletteFileContent = FileUtil.readFile(pallet_path);
        String blocksFileContent = savedBlocks == null ? FileUtil.readFile(blocks_path) : null;
        if (paletteFileContent.isEmpty()) {
            FileUtil.writeFile(pallet_path, "[]");
            paletteFileContent = "[]";
        }
        if (savedBlocks == null && blocksFileContent.isEmpty()) {
            FileUtil.writeFile(blocks_path, "[]");
            blocksFileContent = "[]";
        }

        parseLists:
        {
            try {
                pallet_list = getGson().fromJson(paletteFileContent, Helper.TYPE_MAP_LIST);

                if (pallet_list != null) {
                    break parseLists;
                }
                // fall-through to shared error handling
            } catch (JsonParseException e) {
                // fall-through to shared error handling
            }

            SketchwareUtil.showFailedToParseJsonDialog(
                    this,
                    new File(pallet_path),
                    Helper.getResString(R.string.blocks_custom_block_palettes),
                    v -> _refreshLists());
            pallet_list = new ArrayList<>();
        }

        if (savedBlocks != null) all_blocks_list = savedBlocks;
        else
            parseBlocks:
            {
                try {
                    all_blocks_list = getGson().fromJson(blocksFileContent, Helper.TYPE_MAP_LIST);

                    if (all_blocks_list != null) {
                        break parseBlocks;
                    }
                    // fall-through to shared error handling
                } catch (JsonParseException e) {
                    // fall-through to shared error handling
                }

                SketchwareUtil.showFailedToParseJsonDialog(
                        this,
                        new File(blocks_path),
                        Helper.getResString(R.string.blocks_custom_blocks),
                        v -> _refreshLists());
                all_blocks_list = new ArrayList<>();
            }

        refreshFilteredBlocks();
        updatePaletteTitle();
    }

    private void refreshFilteredBlocks() {
        filtered_list.clear();
        reference_list.clear();
        for (int i = 0; i < all_blocks_list.size(); i++) {
            HashMap<String, Object> block = all_blocks_list.get(i);
            if (block == null) continue;

            Object blockPalette = block.get("palette");
            if (blockPalette instanceof String) {
                try {
                    if (Integer.parseInt((String) blockPalette) == palette) {
                        reference_list.add(i);
                        filtered_list.add(block);
                    }
                } catch (NumberFormatException e) {
                    SketchwareUtil.toastError(
                            String.format(
                                    Helper.getResString(
                                            R.string.blocks_error_invalid_palette_entry),
                                    i + 1));
                }
            }
        }
        blockAdapter.notifyDataSetChanged();
    }

    private void cancelBlockDrag() {
        if (!draggingBlock) return;
        draggingBlock = false;
        refreshFilteredBlocks();
    }

    private void saveBlockOrder() {
        if (!draggingBlock) return;
        draggingBlock = false;
        if (waitForSave()) {
            refreshFilteredBlocks();
            return;
        }

        // Put the reordered blocks back into this palette's slots in the shared file.
        var updated = new ArrayList<>(all_blocks_list);
        for (int i = 0; i < reference_list.size(); i++) {
            updated.set(reference_list.get(i), filtered_list.get(i));
        }
        if (!updated.equals(all_blocks_list)) saveBlocks(updated);
    }

    private class BlockDragCallback extends ItemTouchHelper.SimpleCallback {
        BlockDragCallback() {
            super(ItemTouchHelper.UP | ItemTouchHelper.DOWN, 0);
        }

        @Override
        public boolean isLongPressDragEnabled() {
            return false;
        }

        @Override
        public boolean onMove(
                @NonNull RecyclerView list,
                @NonNull RecyclerView.ViewHolder source,
                @NonNull RecyclerView.ViewHolder target) {
            if (!draggingBlock || BlocksManager.pendingOrderSave != null) return false;
            int from = source.getBindingAdapterPosition();
            int to = target.getBindingAdapterPosition();
            if (from == RecyclerView.NO_POSITION || to == RecyclerView.NO_POSITION || from == to) {
                return false;
            }

            filtered_list.add(to, filtered_list.remove(from));
            blockAdapter.notifyItemMoved(from, to);
            return true;
        }

        @Override
        public void onSelectedChanged(RecyclerView.ViewHolder holder, int action) {
            super.onSelectedChanged(holder, action);
            if (action == ItemTouchHelper.ACTION_STATE_DRAG && holder != null) {
                draggingBlock = true;
                holder.itemView.setAlpha(0.7f);
            } else if (action == ItemTouchHelper.ACTION_STATE_IDLE) {
                saveBlockOrder();
            }
        }

        @Override
        public void clearView(@NonNull RecyclerView list, @NonNull RecyclerView.ViewHolder holder) {
            super.clearView(list, holder);
            holder.itemView.setAlpha(1f);
        }

        @Override
        public void onSwiped(@NonNull RecyclerView.ViewHolder holder, int direction) {}
    }

    private boolean saveBlocks(ArrayList<HashMap<String, Object>> updated) {
        return saveBlocks(updated, 0);
    }

    private boolean saveBlocks(ArrayList<HashMap<String, Object>> updated, int message) {
        if (waitForSave()) return false;
        BlocksManager.saveBlockDetails(blocks_path, updated, message);
        observeSave();
        return true;
    }

    private boolean waitForSave() {
        if (BlocksManager.pendingOrderSave == null) return false;
        observeSave();
        return true;
    }

    void observeSave() {
        BlocksManager.OrderSave save = BlocksManager.pendingOrderSave;
        if (save == null || isDestroyed() || isFinishing()) return;
        boolean observed = false;
        for (var observer : save.observers) if (observer.get() == this) observed = true;
        if (!observed) save.observers.add(new WeakReference<>(this));
        if (!save.running) {
            onBlockSaveCompleted(save);
            return;
        }
        if (saveErrorDialog != null) {
            saveErrorDialog.dismiss();
            saveErrorDialog = null;
        }
        if (BlocksManager.delayDetailsIndicator(save, this)) return;
        if (saveDialog == null) {
            saveDialog = new LoadingDialog(this);
            ((TextView) saveDialog.findViewById(R.id.tv_progress))
                    .setText(R.string.common_word_please_wait);
        }
        saveDialog.show();
        saveDialog.resumeAnimation();
    }

    void onBlockSaveCompleted(BlocksManager.OrderSave save) {
        if (saveDialog != null) {
            saveDialog.pauseAnimation();
            saveDialog.hide();
        }
        if (save.abandoned) {
            if (saveErrorDialog != null) {
                saveErrorDialog.dismiss();
                saveErrorDialog = null;
            }
            if (getLifecycle()
                    .getCurrentState()
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) _refreshLists();
            return;
        }
        if (save.failure != null) {
            if (!getLifecycle()
                    .getCurrentState()
                    .isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) return;
            if (saveErrorDialog == null) {
                refreshFilteredBlocks();
                saveErrorDialog =
                        new MaterialAlertDialogBuilder(this)
                                .setMessage(R.string.common_message_save_failed)
                                .setPositiveButton(
                                        R.string.store_retry,
                                        (dialog, which) -> {
                                            saveErrorDialog = null;
                                            if (BlocksManager.pendingOrderSave == save
                                                    && !save.running)
                                                BlocksManager.startOrderSave(save);
                                            observeSave();
                                        })
                                .setCancelable(false)
                                .show();
            }
            return;
        }
        if (saveErrorDialog != null) {
            saveErrorDialog.dismiss();
            saveErrorDialog = null;
        }
        try {
            if (new File(blocks_path)
                    .getCanonicalFile()
                    .equals(new File(save.blocksPath).getCanonicalFile())) {
                refreshLists(new ArrayList<>(save.blocks));
                if (save.successMessage != 0)
                    SketchwareUtil.toast(Helper.getResString(save.successMessage));
                return;
            }
        } catch (IOException ignored) {
            /* Fall back to the normal file load. */
        }
        _refreshLists();
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) cancelBlockDrag();
        if (BlocksManager.pendingOrderSave != null) {
            observeSave();
            return true;
        }
        return super.dispatchTouchEvent(event);
    }

    @Override
    public void onDestroy() {
        if (saveDialog != null) {
            saveDialog.cancelAnimation();
            saveDialog.dismiss();
        }
        if (saveErrorDialog != null) saveErrorDialog.dismiss();
        super.onDestroy();
    }

    private static final int MENU_DELETE_PERMANENTLY = 1;
    private static final int MENU_RESTORE = 2;
    private static final int MENU_INSERT_ABOVE = 3;
    private static final int MENU_DELETE = 4;
    private static final int MENU_DUPLICATE = 5;
    private static final int MENU_MOVE_TO_PALETTE = 6;
    private static final int MENU_IMPORT = 7;
    private static final int MENU_EXPORT = 8;

    private void _showItemPopup(View view, int position) {
        if (waitForSave()) return;
        if (palette == -1) {
            PopupMenu popupMenu = new PopupMenu(this, view);
            Menu menu = popupMenu.getMenu();
            menu.add(
                    Menu.NONE,
                    MENU_DELETE_PERMANENTLY,
                    Menu.NONE,
                    R.string.blocks_menu_delete_permanently);
            menu.add(Menu.NONE, MENU_RESTORE, Menu.NONE, R.string.blocks_menu_restore);
            popupMenu.setOnMenuItemClickListener(
                    item -> {
                        switch (item.getItemId()) {
                            case MENU_DELETE_PERMANENTLY:
                                _deleteBlock(position);
                                break;

                            case MENU_RESTORE:
                                _changePallette(position);
                                break;

                            default:
                                return false;
                        }
                        return true;
                    });
            popupMenu.show();
            return;
        }
        PopupMenu popupMenu = new PopupMenu(this, view);
        Menu menu = popupMenu.getMenu();
        menu.add(Menu.NONE, MENU_INSERT_ABOVE, Menu.NONE, R.string.blocks_menu_insert_above);
        menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.blocks_menu_delete);
        menu.add(Menu.NONE, MENU_DUPLICATE, Menu.NONE, R.string.blocks_menu_duplicate);
        menu.add(Menu.NONE, MENU_MOVE_TO_PALETTE, Menu.NONE, R.string.blocks_menu_move_to_palette);
        popupMenu.setOnMenuItemClickListener(
                item -> {
                    switch (item.getItemId()) {
                        case MENU_DUPLICATE:
                            _duplicateBlock(position);
                            break;

                        case MENU_INSERT_ABOVE:
                            Object paletteColor = pallet_list.get(palette - 9).get("color");
                            if (paletteColor instanceof String) {
                                Intent intent =
                                        new Intent(
                                                getApplicationContext(),
                                                BlocksManagerCreatorActivity.class);
                                intent.putExtra("mode", "insert");
                                intent.putExtra("path", blocks_path);
                                intent.putExtra("color", (String) paletteColor);
                                intent.putExtra("pos", String.valueOf(position));
                                if (!editorAnchors(intent, position)) break;
                                startActivity(intent);
                            } else {
                                SketchwareUtil.toastError(
                                        String.format(
                                                Helper.getResString(
                                                        R.string.blocks_error_invalid_color),
                                                palette - 9));
                            }
                            break;

                        case MENU_MOVE_TO_PALETTE:
                            _changePallette(position);
                            break;

                        case MENU_DELETE:
                            new MaterialAlertDialogBuilder(this)
                                    .setTitle(R.string.blocks_delete_title)
                                    .setMessage(R.string.blocks_delete_msg)
                                    .setPositiveButton(
                                            R.string.button_recycle_bin,
                                            (dialog, which) -> _moveToRecycleBin(position))
                                    .setNegativeButton(R.string.common_word_cancel, null)
                                    .setNeutralButton(
                                            R.string.button_delete_permanently,
                                            (dialog, which) -> _deleteBlock(position))
                                    .show();
                            break;

                        default:
                            return false;
                    }
                    return true;
                });
        popupMenu.show();
    }

    private void _duplicateBlock(int position) {
        HashMap<String, Object> block = new HashMap<>(all_blocks_list.get(position));
        Object blockName = block.get("name");

        if (blockName instanceof String) {
            if (((String) blockName).matches("(?s).*_copy[0-9][0-9]")) {
                block.put(
                        "name",
                        ((String) blockName)
                                .replaceAll(
                                        "_copy[0-9][0-9]",
                                        "_copy" + SketchwareUtil.getRandom(11, 99)));
            } else {
                block.put("name", blockName + "_copy" + SketchwareUtil.getRandom(11, 99));
            }
        }
        ArrayList<HashMap<String, Object>> updated = new ArrayList<>(all_blocks_list);
        updated.add(position + 1, block);
        saveBlocks(updated);
    }

    private void _deleteBlock(int position) {
        if (position < 0 || position >= all_blocks_list.size()) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        ArrayList<HashMap<String, Object>> updated = new ArrayList<>(all_blocks_list);
        updated.remove(position);
        saveBlocks(updated);
    }

    private void _moveToRecycleBin(int position) {
        if (position < 0 || position >= all_blocks_list.size()) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        moveBlockToPalette(position, -1);
    }

    private void moveBlockToPalette(int position, int targetPalette) {
        ArrayList<HashMap<String, Object>> updated = new ArrayList<>(all_blocks_list);
        HashMap<String, Object> changed = new HashMap<>(updated.get(position));
        changed.put("palette", String.valueOf(targetPalette));
        updated.set(position, changed);
        if (targetPalette != -1) Collections.swap(updated, position, updated.size() - 1);
        saveBlocks(updated);
    }

    private void _changePallette(int position) {
        ArrayList<String> paletteNames = new ArrayList<>();
        for (int j = 0, pallet_listSize = pallet_list.size(); j < pallet_listSize; j++) {
            HashMap<String, Object> palette = pallet_list.get(j);
            Object name = palette.get("name");

            if (name instanceof String) {
                paletteNames.add((String) name);
            } else {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.blocks_error_invalid_name_palette),
                                j + 1));
            }
        }

        MaterialAlertDialogBuilder builder =
                new MaterialAlertDialogBuilder(this)
                        .setNegativeButton(R.string.common_word_cancel, null);
        if (palette == -1) {
            AtomicInteger restoreToChoice = new AtomicInteger(-1);
            builder.setTitle(R.string.blocks_restore_title)
                    .setSingleChoiceItems(
                            paletteNames.toArray(new String[0]),
                            -1,
                            (dialog, which) -> restoreToChoice.set(which))
                    .setPositiveButton(
                            R.string.button_restore,
                            (dialog, which) -> {
                                if (restoreToChoice.get() != -1) {
                                    moveBlockToPalette(position, restoreToChoice.get() + 9);
                                }
                            });
        } else {
            AtomicInteger moveToChoice = new AtomicInteger(palette - 9);
            builder.setTitle(R.string.blocks_move_title)
                    .setSingleChoiceItems(
                            paletteNames.toArray(new String[0]),
                            palette - 9,
                            (dialog, which) -> moveToChoice.set(which))
                    .setPositiveButton(
                            R.string.button_move,
                            (dialog, which) -> {
                                moveBlockToPalette(position, moveToChoice.get() + 9);
                            });
        }
        builder.show();
    }

    private void _importBlocks(ArrayList<HashMap<String, Object>> blocks) {
        if (waitForSave()) return;
        try {
            ArrayList<String> names = new ArrayList<>();
            ArrayList<Integer> toAdd = new ArrayList<>();
            for (int i = 0; i < blocks.size(); i++) {
                Object blockName = blocks.get(i).get("name");

                if (blockName instanceof String) {
                    names.add((String) blockName);
                } else {
                    SketchwareUtil.toastError(
                            String.format(
                                    Helper.getResString(R.string.blocks_error_invalid_name_entry),
                                    i + 1));
                }
            }
            MaterialAlertDialogBuilder import_dialog = new MaterialAlertDialogBuilder(this);
            import_dialog
                    .setTitle(R.string.blocks_import_title)
                    .setMultiChoiceItems(
                            names.toArray(new CharSequence[0]),
                            null,
                            (dialog, which, isChecked) -> {
                                if (isChecked) {
                                    toAdd.add(which);
                                } else {
                                    toAdd.remove((Integer) which);
                                }
                            })
                    .setPositiveButton(
                            R.string.common_word_import,
                            (dialog, which) -> {
                                ArrayList<HashMap<String, Object>> updated =
                                        new ArrayList<>(all_blocks_list);
                                for (int i = 0; i < blocks.size(); i++) {
                                    if (toAdd.contains(i)) {
                                        HashMap<String, Object> map = new HashMap<>(blocks.get(i));
                                        map.put("palette", String.valueOf(palette));
                                        updated.add(map);
                                    }
                                }
                                saveBlocks(updated, R.string.blocks_toast_imported);
                            })
                    .setNegativeButton(
                            R.string.blocks_import_reverse,
                            (dialog, which) -> {
                                ArrayList<HashMap<String, Object>> updated =
                                        new ArrayList<>(all_blocks_list);
                                for (int i = 0; i < blocks.size(); i++) {
                                    if (!toAdd.contains(i)) {
                                        HashMap<String, Object> map = new HashMap<>(blocks.get(i));
                                        map.put("palette", String.valueOf(palette));
                                        updated.add(map);
                                    }
                                }
                                saveBlocks(updated, R.string.blocks_toast_imported);
                            })
                    .setNeutralButton(
                            R.string.common_word_all,
                            (dialog, which) -> {
                                ArrayList<HashMap<String, Object>> updated =
                                        new ArrayList<>(all_blocks_list);
                                for (int i = 0; i < blocks.size(); i++) {
                                    HashMap<String, Object> map = new HashMap<>(blocks.get(i));
                                    map.put("palette", String.valueOf(palette));
                                    updated.add(map);
                                }
                                saveBlocks(updated, R.string.blocks_toast_imported);
                            })
                    .show();
        } catch (Exception e) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.blocks_error_import), e.getMessage()));
        }
    }

    private class BlockAdapter extends RecyclerView.Adapter<BlockHolder> {
        @Override
        public int getItemCount() {
            return filtered_list.size();
        }

        @NonNull
        @Override
        public BlockHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new BlockHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.block_customview, parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull BlockHolder holder, int position) {
            var block = filtered_list.get(position);
            holder.dragHandle.setVisibility(
                    palette != -1 && getItemCount() > 1 ? View.VISIBLE : View.GONE);

            if (block.get("name") instanceof String name) {
                holder.name.setText(name);
                holder.name.setHint("");
            } else {
                holder.name.setText("");
                holder.name.setHint(R.string.blocks_invalid_block_name);
            }
            if (block.get("spec") instanceof String spec) {
                holder.spec.setText(spec);
                holder.spec.setHint("");
            } else {
                holder.spec.setText("");
                holder.spec.setHint(R.string.blocks_invalid_block_spec);
            }
            bindPreview(holder.spec, block, position);
        }

        private void bindPreview(TextView spec, HashMap<String, Object> block, int position) {
            String type =
                    block.get("type") instanceof String storedType
                            ? BlockTypeUtils.normalizeStoredBlockType(
                                    BlocksManagerDetailsActivity.this, storedType)
                            : "";
            spec.setBackgroundResource(
                    switch (type) {
                        case " " -> R.drawable.block_ori;
                        case "b" -> R.drawable.block_boolean;
                        case "c", "e" -> R.drawable.if_else;
                        case "d" -> R.drawable.block_num;
                        case "f" -> R.drawable.block_stop;
                        default -> R.drawable.block_string;
                    });

            var preview = spec.getBackground().mutate();
            preview.clearColorFilter();
            if (palette == -1) {
                preview.setColorFilter(
                        new PorterDuffColorFilter(0xff9e9e9e, PorterDuff.Mode.MULTIPLY));
                return;
            }
            boolean customColor = block.containsKey("color");
            Object color =
                    customColor ? block.get("color") : pallet_list.get(palette - 9).get("color");
            if (color instanceof String hex) {
                try {
                    int parsed = Color.parseColor(hex);
                    if (parsed != -1)
                        preview.setColorFilter(
                                new PorterDuffColorFilter(parsed, PorterDuff.Mode.MULTIPLY));
                    return;
                } catch (IllegalArgumentException ignored) {
                }
            }
            int message =
                    customColor
                            ? R.string.blocks_error_invalid_color_entry
                            : R.string.blocks_error_invalid_color_palette;
            SketchwareUtil.toastError(getString(message, customColor ? position + 1 : palette - 8));
        }
    }

    private class BlockHolder extends RecyclerView.ViewHolder {
        final TextView name;
        final TextView spec;
        final View dragHandle;

        BlockHolder(View itemView) {
            super(itemView);
            name = itemView.findViewById(R.id.name);
            spec = itemView.findViewById(R.id.spec);
            dragHandle = itemView.findViewById(R.id.drag_handler);
            dragHandle.setOnTouchListener(
                    (view, event) -> {
                        if (event.getActionMasked() == MotionEvent.ACTION_DOWN
                                && itemTouchHelper != null
                                && getBindingAdapterPosition() != RecyclerView.NO_POSITION
                                && !waitForSave()) {
                            itemTouchHelper.startDrag(this);
                        }
                        return false;
                    });

            View row = itemView.findViewById(R.id.background);
            row.setOnClickListener(
                    view -> {
                        int position = getBindingAdapterPosition();
                        if (position == RecyclerView.NO_POSITION || draggingBlock || waitForSave())
                            return;
                        int blockPosition = reference_list.get(position);
                        if (palette == -1) _showItemPopup(row, blockPosition);
                        else editBlock(blockPosition);
                    });
            row.setOnLongClickListener(
                    view -> {
                        int position = getBindingAdapterPosition();
                        if (position != RecyclerView.NO_POSITION && !draggingBlock) {
                            _showItemPopup(row, reference_list.get(position));
                        }
                        return true;
                    });
        }
    }

    private void editBlock(int position) {
        if (!(pallet_list.get(palette - 9).get("color") instanceof String color)) return;
        Intent intent = new Intent(getApplicationContext(), BlocksManagerCreatorActivity.class);
        intent.putExtra("mode", "edit");
        intent.putExtra("color", color);
        intent.putExtra("path", blocks_path);
        intent.putExtra("pos", String.valueOf(position));
        if (editorAnchors(intent, position)) startActivity(intent);
    }
}
