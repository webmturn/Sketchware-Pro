package pro.sketchware.activities.editor.manage;

import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Typeface;
import android.os.Bundle;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.BitmapImageViewTarget;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigationrail.NavigationRailView;
import java.io.File;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.stream.Collectors;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.font.AddFontActivity;
import pro.sketchware.activities.editor.manage.font.AddFontCollectionActivity;
import pro.sketchware.activities.editor.manage.image.AddImageCollectionActivity;
import pro.sketchware.activities.editor.manage.sound.AddSoundCollectionActivity;
import pro.sketchware.activities.editor.manage.sound.SoundPlayingAdapter;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.BlockCollectionBean;
import pro.sketchware.beans.MoreBlockCollectionBean;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.beans.SelectableBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.WidgetCollectionBean;
import pro.sketchware.core.block.view.BlockUtil;
import pro.sketchware.core.project.BlockCollectionManager;
import pro.sketchware.core.project.FontCollectionManager;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.MoreBlockCollectionManager;
import pro.sketchware.core.project.ResourceCollectionManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.core.project.WidgetCollectionManager;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;

public class ManageCollectionActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private ActivityResultLauncher<Intent> imageLauncher;
    private ActivityResultLauncher<Intent> soundLauncher;
    private ActivityResultLauncher<Intent> fontLauncher;
    private ActivityResultLauncher<Intent> widgetLauncher;
    private ActivityResultLauncher<Intent> blockLauncher;
    private ActivityResultLauncher<Intent> moreBlockLauncher;

    private LinearLayout actionButtonGroup;
    private boolean widgetsChanged;
    private boolean deleteMode;
    private CollectionAdapter collectionAdapter;
    private RecyclerView collection;
    private NavigationRailView categories;
    private ArrayList<ProjectResourceBean> images;
    private ArrayList<ProjectResourceBean> sounds;
    private ArrayList<ProjectResourceBean> fonts;
    private ArrayList<WidgetCollectionBean> widgets;
    private ArrayList<BlockCollectionBean> blocks;
    private ArrayList<MoreBlockCollectionBean> moreBlocks;
    private int currentItemId = -1;
    private TextView noItemsNote;
    private FloatingActionButton fab;
    private String sc_id;

    private void showAddImageDialog() {
        Intent intent = new Intent(getApplicationContext(), AddImageCollectionActivity.class);
        intent.putParcelableArrayListExtra("images", images);
        intent.putExtra("sc_id", sc_id);
        imageLauncher.launch(intent);
    }

    private void showAddSoundDialog() {
        collectionAdapter.stopPlayback();
        Intent intent = new Intent(getApplicationContext(), AddSoundCollectionActivity.class);
        intent.putParcelableArrayListExtra("sounds", sounds);
        intent.putExtra("sc_id", sc_id);
        soundLauncher.launch(intent);
    }

    private void showAddFontDialog() {
        Intent intent = new Intent(getApplicationContext(), AddFontActivity.class);
        ArrayList<String> fontNames = new ArrayList<>();
        for (ProjectResourceBean font : fonts) {
            fontNames.add(font.resName);
        }
        intent.putStringArrayListExtra("font_names", fontNames);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("add_to_collection", true);
        fontLauncher.launch(intent);
    }

    private int getBlockIcon(BlockBean block) {
        return switch (block.type) {
            case "c" -> R.drawable.fav_block_c_96dp;
            case "b" -> R.drawable.fav_block_boolean_96dp;
            case "f" -> R.drawable.fav_block_final_96dp;
            case "e" -> R.drawable.fav_block_e_96dp;
            case "d" -> R.drawable.fav_block_number_96dp;
            case "s" -> R.drawable.fav_block_string_96dp;
            default -> R.drawable.fav_block_command_96dp;
        };
    }

    private void setDeleteMode(boolean enabled) {
        if (deleteMode == enabled) return;
        deleteMode = enabled;
        if (enabled) {
            collectionAdapter.stopPlayback();
        } else {
            for (var items : List.of(images, sounds, fonts, widgets, blocks, moreBlocks)) {
                for (var item : items) item.isSelected = false;
            }
        }
        actionButtonGroup.setVisibility(enabled ? View.VISIBLE : View.GONE);
        invalidateOptionsMenu();
        collectionAdapter.notifyDataSetChanged();
    }

    private void handleFabOnClick(int categoryId) {
        if (categoryId == 0) {
            showAddImageDialog();
        } else if (categoryId == 1) {
            showAddSoundDialog();
        } else {
            showAddFontDialog();
        }
    }

    private void openImageDetails(int position) {
        ProjectResourceBean editTarget = images.get(position);
        Intent intent = new Intent(getApplicationContext(), AddImageCollectionActivity.class);
        intent.putParcelableArrayListExtra("images", images);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("edit_target", editTarget);
        imageLauncher.launch(intent);
    }

    private void openSoundDetails(int position) {
        ProjectResourceBean editTarget = sounds.get(position);
        collectionAdapter.stopPlayback();
        Intent intent = new Intent(getApplicationContext(), AddSoundCollectionActivity.class);
        intent.putParcelableArrayListExtra("sounds", sounds);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("edit_target", editTarget);
        soundLauncher.launch(intent);
    }

    private void openFontDetails(int position) {
        ProjectResourceBean editTarget = fonts.get(position);
        Intent intent = new Intent(getApplicationContext(), AddFontCollectionActivity.class);
        intent.putParcelableArrayListExtra("fonts", fonts);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("edit_target", editTarget);
        fontLauncher.launch(intent);
    }

    private void openWidgetDetails(int position) {
        String widgetName = WidgetCollectionManager.getInstance().getWidgetNames().get(position);
        Intent intent = new Intent(getApplicationContext(), ShowWidgetCollectionActivity.class);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("widget_name", widgetName);
        widgetLauncher.launch(intent);
    }

    private void openBlockDetails(int position) {
        String blockName = BlockCollectionManager.getInstance().getBlockNames().get(position);
        Intent intent = new Intent(getApplicationContext(), ShowBlockCollectionActivity.class);
        intent.putExtra("block_name", blockName);
        blockLauncher.launch(intent);
    }

    private void openMoreBlockDetails(int position) {
        String blockName =
                MoreBlockCollectionManager.getInstance().getMoreBlockNames().get(position);
        Intent intent = new Intent(getApplicationContext(), ShowMoreBlockCollectionActivity.class);
        intent.putExtra("block_name", blockName);
        moreBlockLauncher.launch(intent);
    }

    private int getSelectedIndex(int id) {
        if (id == R.id.image) {
            return 0;
        } else if (id == R.id.audio) {
            return 1;
        } else if (id == R.id.font) {
            return 2;
        } else if (id == R.id.widget) {
            return 3;
        } else if (id == R.id.block) {
            return 4;
        } else if (id == R.id.moreblock) {
            return 5;
        }
        return -1;
    }

    private void showCategory(int id) {
        int item = getSelectedIndex(id);
        if (item == -1 || item == currentItemId) return;
        if (currentItemId == 1) collectionAdapter.stopPlayback();
        currentItemId = item;
        collection.setLayoutManager(
                item == 0
                        ? new GridLayoutManager(this, getGridLayoutColumnCount())
                        : new LinearLayoutManager(this));
        if (item < 3) fab.show();
        else fab.hide();
        collectionAdapter.setData(currentItems());
    }

    private void deleteSelectedItems() {
        boolean saved = removeSelectedResources(images, ImageCollectionManager.getInstance());
        saved &= removeSelectedResources(sounds, SoundCollectionManager.getInstance());
        saved &= removeSelectedResources(fonts, FontCollectionManager.getInstance());

        var selectedWidgets = selectedNames(widgets, widget -> widget.name);
        if (!selectedWidgets.isEmpty()) {
            boolean deleted =
                    WidgetCollectionManager.getInstance().removeEntries(selectedWidgets, true);
            widgetsChanged |= deleted;
            saved &= deleted;
        }
        saved &=
                BlockCollectionManager.getInstance()
                        .removeEntries(selectedNames(blocks, block -> block.name), true);
        saved &=
                MoreBlockCollectionManager.getInstance()
                        .removeEntries(selectedNames(moreBlocks, block -> block.name), true);

        loadAllCollectionItems();
        collectionAdapter.setData(currentItems());
        setDeleteMode(false);
        if (currentItemId < 3) fab.show();
        if (saved) {
            SketchToast.toast(this, getString(R.string.common_message_complete_delete), 1).show();
        } else {
            SketchToast.warning(this, R.string.common_message_save_failed, 1).show();
        }
    }

    private static <T extends SelectableBean> Set<String> selectedNames(
            ArrayList<T> items, Function<T, String> name) {
        return items.stream().filter(item -> item.isSelected).map(name).collect(Collectors.toSet());
    }

    private static boolean removeSelectedResources(
            ArrayList<ProjectResourceBean> resources, ResourceCollectionManager manager) {
        boolean changed = false;
        for (var resource : resources) {
            if (resource.isSelected) {
                manager.removeResource(resource.resName, false);
                changed = true;
            }
        }
        return !changed || manager.saveCollections();
    }

    private ArrayList<? extends SelectableBean> currentItems() {
        return switch (currentItemId) {
            case 0 -> images;
            case 1 -> sounds;
            case 2 -> fonts;
            case 3 -> widgets;
            case 4 -> blocks;
            default -> moreBlocks;
        };
    }

    private int getGridLayoutColumnCount() {
        int columnCount =
                (int)
                                ((float) getResources().getDisplayMetrics().widthPixels
                                        / getResources().getDisplayMetrics().density)
                        / 100;
        int result = columnCount;
        if (columnCount > 2) {
            result = columnCount - 1;
        }

        return result;
    }

    private void initialize() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        findViewById(R.id.layout_main_logo).setVisibility(View.GONE);
        Objects.requireNonNull(getSupportActionBar())
                .setTitle(Helper.getResString(R.string.design_actionbar_title_manager_collection));
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        toolbar.setNavigationOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        getOnBackPressedDispatcher().onBackPressed();
                    }
                });

        noItemsNote = findViewById(R.id.tv_no_collections);
        noItemsNote.setText(Helper.getResString(R.string.event_message_no_events));
        categories = findViewById(R.id.category_list);
        collection = findViewById(R.id.collection_list);
        collectionAdapter = new CollectionAdapter(collection);
        collection.setAdapter(collectionAdapter);
        fab = findViewById(R.id.fab);
        fab.setOnClickListener(this);
        actionButtonGroup = findViewById(R.id.layout_btn_group);

        MaterialButton delete = findViewById(R.id.btn_delete);
        MaterialButton cancel = findViewById(R.id.btn_cancel);
        delete.setText(Helper.getResString(R.string.common_word_delete));
        cancel.setText(Helper.getResString(R.string.common_word_cancel));
        delete.setOnClickListener(this);
        cancel.setOnClickListener(this);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();

        if (id == R.id.btn_cancel && deleteMode) {
            setDeleteMode(false);
        } else if (id == R.id.btn_delete && deleteMode) {
            deleteSelectedItems();
        } else if (id == R.id.fab) {
            setDeleteMode(false);
            handleFabOnClick(currentItemId);
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (currentItemId == 0) {
            ((GridLayoutManager) Objects.requireNonNull(collection.getLayoutManager()))
                    .setSpanCount(getGridLayoutColumnCount());
            collection.requestLayout();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                if (deleteMode) {
                                    setDeleteMode(false);
                                } else {
                                    if (widgetsChanged) {
                                        setResult(RESULT_OK);
                                    }
                                    finish();
                                }
                            }
                        });
        imageLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> loadImages());
        soundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> loadSounds());
        fontLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> loadFonts());
        widgetLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            widgetsChanged |= result.getResultCode() == RESULT_OK;
                            loadWidgets();
                        });
        blockLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> loadBlocks());
        moreBlockLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> loadMoreBlocks());
        if (!isStoragePermissionGranted()) {
            finish();
        }

        setContentView(R.layout.manage_collection);
        initialize();
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.manage_collection_menu, menu);
        menu.findItem(R.id.menu_collection_delete).setVisible(!deleteMode);

        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == R.id.menu_collection_delete) {
            setDeleteMode(!deleteMode);
        }

        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        if (savedInstanceState == null) {
            sc_id = getIntent().getStringExtra("sc_id");
        } else {
            sc_id = savedInstanceState.getString("sc_id");
        }

        loadAllCollectionItems();
        showCategory(categories.getSelectedItemId());
        categories.setOnItemSelectedListener(
                item -> {
                    showCategory(item.getItemId());
                    return true;
                });
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isStoragePermissionGranted()) {
            finish();
        }

        if (collectionAdapter != null) {
            collectionAdapter.notifyDataSetChanged();
        }
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putString("sc_id", sc_id);
        super.onSaveInstanceState(outState);
    }

    private void loadAllCollectionItems() {
        images = ImageCollectionManager.getInstance().getResources();
        sounds = SoundCollectionManager.getInstance().getResources();
        fonts = FontCollectionManager.getInstance().getResources();
        widgets = WidgetCollectionManager.getInstance().getWidgets();
        blocks = BlockCollectionManager.getInstance().getBlocks();
        moreBlocks = MoreBlockCollectionManager.getInstance().getMoreBlocks();
    }

    private void loadImages() {
        images = ImageCollectionManager.getInstance().getResources();
        if (currentItemId == 0) collectionAdapter.setData(images);
    }

    private void loadSounds() {
        sounds = SoundCollectionManager.getInstance().getResources();
        if (currentItemId == 1) collectionAdapter.setData(sounds);
    }

    private void loadFonts() {
        fonts = FontCollectionManager.getInstance().getResources();
        if (currentItemId == 2) collectionAdapter.setData(fonts);
    }

    private void loadWidgets() {
        widgets = WidgetCollectionManager.getInstance().getWidgets();
        if (currentItemId == 3) collectionAdapter.setData(widgets);
    }

    private void loadBlocks() {
        blocks = BlockCollectionManager.getInstance().getBlocks();
        if (currentItemId == 4) collectionAdapter.setData(blocks);
    }

    private void loadMoreBlocks() {
        moreBlocks = MoreBlockCollectionManager.getInstance().getMoreBlocks();
        if (currentItemId == 5) collectionAdapter.setData(moreBlocks);
    }

    private class CollectionAdapter
            extends SoundPlayingAdapter<CollectionAdapter.CollectionViewHolder> {
        private List<? extends SelectableBean> items = List.of();

        public CollectionAdapter(RecyclerView target) {
            super(ManageCollectionActivity.this);
            target.addOnScrollListener(
                    new RecyclerView.OnScrollListener() {
                        @Override
                        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                            super.onScrolled(recyclerView, dx, dy);
                            if (currentItemId >= 3) return;
                            if (dy > 2) {
                                if (!fab.isEnabled()) {
                                    return;
                                }
                                fab.hide();
                            } else if (dy < -2 && fab.isEnabled()) {
                                fab.show();
                            }
                        }
                    });
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        private void onBindViewHolder(ImageCollectionViewHolder holder, int position) {
            ProjectResourceBean bean = (ProjectResourceBean) items.get(position);
            if (bean.isNinePatch()) {
                holder.ninePatchIcon.setVisibility(View.VISIBLE);
            } else {
                holder.ninePatchIcon.setVisibility(View.GONE);
            }

            Glide.with(getApplicationContext())
                    .asBitmap()
                    .load(
                            SketchwarePaths.getCollectionPath()
                                    + File.separator
                                    + "image"
                                    + File.separator
                                    + "data"
                                    + File.separator
                                    + bean.resFullName)
                    .centerCrop()
                    .error(R.drawable.ic_remove_grey600_24dp)
                    .into(new BitmapImageViewTarget(holder.image).getView());

            holder.name.setText(bean.resName);
        }

        private void onBindViewHolder(SoundCollectionViewHolder holder, int position) {
            ProjectResourceBean bean = (ProjectResourceBean) items.get(position);
            if (deleteMode) {
                holder.album.setVisibility(View.GONE);
            } else {
                var audioMetadata = holder.audioMetadata;
                var audio = getAudio(position);
                if (audioMetadata == null || !audioMetadata.getSource().equals(audio)) {
                    holder.audioMetadata = null;
                    holder.album.setImageResource(R.drawable.default_album_art_200dp);
                    AudioMetadata.fromPathAsync(
                            audio,
                            metadata -> {
                                if (holder.getBindingAdapterPosition() == position) {
                                    holder.audioMetadata = metadata;
                                    bean.totalSoundDuration = metadata.getDurationInMs();
                                    metadata.setEmbeddedPictureAsAlbumCover(
                                            ManageCollectionActivity.this, holder.album);
                                    int durationInS = bean.totalSoundDuration / 1000;
                                    holder.totalDuration.setText(
                                            String.format(
                                                    "%d:%02d", durationInS / 60, durationInS % 60));
                                    holder.playbackProgress.setMax(bean.totalSoundDuration / 100);
                                }
                            });
                }
                holder.album.setVisibility(View.VISIBLE);
            }

            int soundPositionInS = bean.curSoundPosition / 1000;

            int totalSoundDurationInS = bean.totalSoundDuration / 1000;
            holder.currentPosition.setText(
                    String.format("%d:%02d", soundPositionInS / 60, soundPositionInS % 60));
            holder.totalDuration.setText(
                    String.format(
                            "%d:%02d", totalSoundDurationInS / 60, totalSoundDurationInS % 60));
            holder.name.setText(bean.resName);
            boolean playing =
                    position == soundPlayer.getNowPlayingPosition() && soundPlayer.isPlaying();
            holder.play.setImageResource(
                    playing
                            ? R.drawable.ic_pause_blue_circle_48dp
                            : R.drawable.circled_play_96_blue);
            holder.playbackProgress.setMax(bean.totalSoundDuration / 100);
            holder.playbackProgress.setProgress(bean.curSoundPosition / 100);
        }

        private void onBindViewHolder(FontCollectionViewHolder holder, int position) {
            ProjectResourceBean bean = (ProjectResourceBean) items.get(position);
            holder.name.setText(bean.resName + ".ttf");

            try {
                holder.preview.setTypeface(
                        Typeface.createFromFile(
                                SketchwarePaths.getCollectionPath()
                                        + File.separator
                                        + "font"
                                        + File.separator
                                        + "data"
                                        + File.separator
                                        + bean.resFullName));
                holder.preview.setText(
                        Helper.getResString(
                                R.string.design_manager_font_description_example_sentence));
            } catch (Exception e) {
                Log.e("ManageCollectionActivity", "Failed to load font typeface", e);
            }
        }

        private void onBindViewHolder(WidgetCollectionViewHolder holder, int position) {
            WidgetCollectionBean bean = (WidgetCollectionBean) items.get(position);
            holder.widgetIcon.setVisibility(deleteMode ? View.GONE : View.VISIBLE);

            holder.widgetIcon.setImageResource(ViewBean.getViewTypeResId(bean.widgets.get(0).type));
            holder.name.setText(bean.name);
        }

        private void onBindViewHolder(BlockCollectionViewHolder holder, int position) {
            BlockCollectionBean bean = (BlockCollectionBean) items.get(position);
            holder.blockIcon.setVisibility(deleteMode ? View.GONE : View.VISIBLE);

            holder.blockIcon.setImageResource(getBlockIcon(bean.blocks.get(0)));
            holder.name.setText(bean.name);
        }

        private void onBindViewHolder(MoreBlockCollectionViewHolder holder, int position) {
            MoreBlockCollectionBean bean = (MoreBlockCollectionBean) items.get(position);
            holder.name.setText(bean.name);
            holder.blockArea.removeAllViews();
            BlockUtil.loadMoreblockPreview(holder.blockArea, bean.spec);
        }

        private void setData(List<? extends SelectableBean> beans) {
            items = beans;
            noItemsNote.setVisibility(beans.isEmpty() ? View.VISIBLE : View.GONE);
            notifyDataSetChanged();
        }

        @Override
        public int getItemViewType(int position) {
            return currentItemId;
        }

        @Override
        @NonNull
        public CollectionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return switch (viewType) {
                case 0 ->
                        new ImageCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(R.layout.manage_image_list_item, parent, false));
                case 1 ->
                        new SoundCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(R.layout.manage_sound_list_item, parent, false));
                case 2 ->
                        new FontCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(R.layout.manage_font_list_item, parent, false));
                case 3 ->
                        new WidgetCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(
                                                R.layout.manage_collection_widget_list_item,
                                                parent,
                                                false));
                case 4 ->
                        new BlockCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(
                                                R.layout.manage_collection_block_list_item,
                                                parent,
                                                false));
                default ->
                        new MoreBlockCollectionViewHolder(
                                LayoutInflater.from(parent.getContext())
                                        .inflate(
                                                R.layout.manage_collection_more_block_list_item,
                                                parent,
                                                false));
            };
        }

        @Override
        public void onBindViewHolder(@NonNull CollectionViewHolder holder, int position) {
            holder.deleteContainer.setVisibility(deleteMode ? View.VISIBLE : View.GONE);
            holder.delete.setImageResource(
                    items.get(position).isSelected
                            ? R.drawable.ic_checkmark_green_48dp
                            : R.drawable.ic_trashcan_white_48dp);
            switch (holder.getItemViewType()) {
                case 0 -> onBindViewHolder((ImageCollectionViewHolder) holder, position);
                case 1 -> onBindViewHolder((SoundCollectionViewHolder) holder, position);
                case 2 -> onBindViewHolder((FontCollectionViewHolder) holder, position);
                case 3 -> onBindViewHolder((WidgetCollectionViewHolder) holder, position);
                case 4 -> onBindViewHolder((BlockCollectionViewHolder) holder, position);
                case 5 -> onBindViewHolder((MoreBlockCollectionViewHolder) holder, position);
            }
        }

        @Override
        public ProjectResourceBean getData(int position) {
            return (ProjectResourceBean) items.get(position);
        }

        @Override
        public Path getAudio(int position) {
            return Paths.get(
                    SketchwarePaths.getCollectionPath(),
                    "sound",
                    "data",
                    getData(position).resFullName);
        }

        abstract class CollectionViewHolder extends SoundlessViewHolder {
            final ImageView delete;
            final View deleteContainer;

            CollectionViewHolder(View itemView, int targetId, IntConsumer openDetails) {
                super(itemView);
                itemView.findViewById(R.id.chk_select).setVisibility(View.GONE);
                delete = itemView.findViewById(R.id.img_delete);
                deleteContainer = itemView.findViewById(R.id.delete_img_container);
                View target = itemView.findViewById(targetId);
                target.setOnClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION) return;
                            if (deleteMode) toggleSelection(position);
                            else openDetails.accept(position);
                        });
                target.setOnLongClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION) return true;
                            setDeleteMode(true);
                            toggleSelection(position);
                            return true;
                        });
            }
        }

        private void toggleSelection(int position) {
            var item = items.get(position);
            item.isSelected = !item.isSelected;
            notifyItemChanged(position);
        }

        private class BlockCollectionViewHolder extends CollectionViewHolder {
            public final ImageView blockIcon;
            public final TextView name;

            public BlockCollectionViewHolder(View itemView) {
                super(itemView, R.id.layout_item, ManageCollectionActivity.this::openBlockDetails);
                blockIcon = itemView.findViewById(R.id.img_block);
                name = itemView.findViewById(R.id.tv_block_name);
            }
        }

        private class FontCollectionViewHolder extends CollectionViewHolder {
            public final ImageView fontIcon;
            public final TextView name;
            public final TextView preview;

            public FontCollectionViewHolder(View itemView) {
                super(itemView, R.id.layout_item, ManageCollectionActivity.this::openFontDetails);
                fontIcon = itemView.findViewById(R.id.img_font);
                fontIcon.setVisibility(View.GONE);
                name = itemView.findViewById(R.id.tv_font_name);
                preview = itemView.findViewById(R.id.tv_font_preview);
                preview.setText(Helper.getResString(R.string.common_word_preview));
            }
        }

        private class ImageCollectionViewHolder extends CollectionViewHolder {
            public final TextView name;
            public final ImageView image;
            public final ImageView ninePatchIcon;

            public ImageCollectionViewHolder(View itemView) {
                super(itemView, R.id.img, ManageCollectionActivity.this::openImageDetails);
                name = itemView.findViewById(R.id.tv_image_name);
                image = itemView.findViewById(R.id.img);
                ninePatchIcon = itemView.findViewById(R.id.img_nine_patch);
            }
        }

        private class MoreBlockCollectionViewHolder extends CollectionViewHolder {
            public final TextView name;
            public final RelativeLayout blockArea;

            public MoreBlockCollectionViewHolder(View itemView) {
                super(
                        itemView,
                        R.id.layout_item,
                        ManageCollectionActivity.this::openMoreBlockDetails);
                name = itemView.findViewById(R.id.tv_block_name);
                blockArea = itemView.findViewById(R.id.block_area);
            }
        }

        private class SoundCollectionViewHolder extends CollectionViewHolder {
            public final ProgressBar playbackProgress;
            public final TextView totalDuration;
            public final ImageView album;
            public final TextView name;
            public final ImageView play;
            public final TextView currentPosition;

            private AudioMetadata audioMetadata;

            public SoundCollectionViewHolder(View itemView) {
                super(itemView, R.id.layout_item, ManageCollectionActivity.this::openSoundDetails);
                album = itemView.findViewById(R.id.img_album);
                name = itemView.findViewById(R.id.tv_sound_name);
                play = itemView.findViewById(R.id.img_play);
                currentPosition = itemView.findViewById(R.id.tv_currenttime);
                playbackProgress = itemView.findViewById(R.id.prog_playtime);
                totalDuration = itemView.findViewById(R.id.tv_endtime);
                play.setOnClickListener(
                        v -> {
                            if (deleteMode) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                soundPlayer.onPlayPressed(pos);
                            }
                        });
            }

            @Override
            protected TextView getCurrentPosition() {
                return currentPosition;
            }

            @Override
            protected ProgressBar getPlaybackProgress() {
                return playbackProgress;
            }
        }

        private class WidgetCollectionViewHolder extends CollectionViewHolder {
            public final ImageView widgetIcon;
            public final TextView name;

            public WidgetCollectionViewHolder(View itemView) {
                super(itemView, R.id.layout_item, ManageCollectionActivity.this::openWidgetDetails);
                widgetIcon = itemView.findViewById(R.id.img_widget);
                name = itemView.findViewById(R.id.tv_widget_name);
            }
        }
    }
}
