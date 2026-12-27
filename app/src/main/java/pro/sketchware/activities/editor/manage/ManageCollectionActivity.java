package pro.sketchware.activities.editor.manage;

import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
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
import com.google.android.material.button.MaterialButton;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigationrail.NavigationRailView;
import java.nio.file.Path;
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
import pro.sketchware.activities.editor.manage.image.ImageThumbnails;
import pro.sketchware.activities.editor.manage.image.ManageImageActivity;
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
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.core.project.WidgetCollectionManager;
import pro.sketchware.databinding.ManageSoundListItemBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;

public class ManageCollectionActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private enum Category {
        IMAGE(R.id.image, R.layout.manage_image_list_item),
        SOUND(R.id.audio, R.layout.manage_sound_list_item),
        FONT(R.id.font, R.layout.manage_font_list_item),
        WIDGET(R.id.widget, R.layout.manage_collection_widget_list_item),
        BLOCK(R.id.block, R.layout.manage_collection_block_list_item),
        MORE_BLOCK(R.id.moreblock, R.layout.manage_collection_more_block_list_item);

        final int menuId;
        final int layout;

        Category(int menuId, int layout) {
            this.menuId = menuId;
            this.layout = layout;
        }

        boolean canAdd() {
            return this == IMAGE || this == SOUND || this == FONT;
        }
    }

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
    private Category category;
    private TextView noItemsNote;
    private FloatingActionButton fab;
    private String sc_id;

    private void showImageDialog(ProjectResourceBean editTarget) {
        Intent intent = new Intent(this, AddImageCollectionActivity.class);
        intent.putParcelableArrayListExtra("images", images);
        intent.putExtra("sc_id", sc_id);
        if (editTarget != null) intent.putExtra("edit_target", editTarget);
        imageLauncher.launch(intent);
    }

    private void showSoundDialog(ProjectResourceBean editTarget) {
        collectionAdapter.stopPlayback();
        Intent intent = new Intent(this, AddSoundCollectionActivity.class);
        intent.putParcelableArrayListExtra("sounds", sounds);
        intent.putExtra("sc_id", sc_id);
        if (editTarget != null) intent.putExtra("edit_target", editTarget);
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

    private boolean showCategory(int id) {
        for (Category next : Category.values()) {
            if (next.menuId != id) continue;
            if (next == category) return true;
            if (category == Category.SOUND) collectionAdapter.stopPlayback();
            category = next;
            collection.setLayoutManager(
                    next == Category.IMAGE
                            ? new GridLayoutManager(this, getGridLayoutColumnCount())
                            : new LinearLayoutManager(this));
            if (next.canAdd()) fab.show();
            else fab.hide();
            collectionAdapter.setData(currentItems());
            return true;
        }
        return false;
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
        setDeleteMode(false);
        if (category.canAdd()) fab.show();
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
        return switch (category) {
            case IMAGE -> images;
            case SOUND -> sounds;
            case FONT -> fonts;
            case WIDGET -> widgets;
            case BLOCK -> blocks;
            case MORE_BLOCK -> moreBlocks;
        };
    }

    private int getGridLayoutColumnCount() {
        int columns = ManageImageActivity.getImageGridColumnCount(this);
        // Reserve a column for the navigation rail on wider screens.
        return columns > 2 ? columns - 1 : columns;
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
        noItemsNote.setText(R.string.shared_collection_message_no_data);
        categories = findViewById(R.id.category_list);
        collection = findViewById(R.id.collection_list);
        collectionAdapter = new CollectionAdapter();
        collection.setAdapter(collectionAdapter);
        fab = findViewById(R.id.fab);
        fab.setOnClickListener(this);
        collection.addOnScrollListener(
                new FabScrollListener(
                        () -> category != null && category.canAdd() && fab.isEnabled(),
                        fab::show,
                        fab::hide));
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
            switch (category) {
                case IMAGE -> showImageDialog(null);
                case SOUND -> showSoundDialog(null);
                case FONT -> showAddFontDialog();
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        if (category == Category.IMAGE) {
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
                        result -> reload(Category.IMAGE));
        soundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> reload(Category.SOUND));
        fontLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> reload(Category.FONT));
        widgetLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            widgetsChanged |= result.getResultCode() == RESULT_OK;
                            reload(Category.WIDGET);
                        });
        blockLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> reload(Category.BLOCK));
        moreBlockLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> reload(Category.MORE_BLOCK));
        if (!isStoragePermissionGranted()) {
            finish();
            return;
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
            return true;
        }

        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        if (isFinishing()) return;
        if (savedInstanceState == null) {
            sc_id = getIntent().getStringExtra("sc_id");
        } else {
            sc_id = savedInstanceState.getString("sc_id");
        }

        loadAllCollectionItems();
        showCategory(categories.getSelectedItemId());
        categories.setOnItemSelectedListener(item -> showCategory(item.getItemId()));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isStoragePermissionGranted()) {
            finish();
            return;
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
        for (Category type : Category.values()) reload(type);
    }

    private void reload(Category type) {
        switch (type) {
            case IMAGE -> images = ImageCollectionManager.getInstance().getResources();
            case SOUND -> sounds = SoundCollectionManager.getInstance().getResources();
            case FONT -> fonts = FontCollectionManager.getInstance().getResources();
            case WIDGET -> widgets = WidgetCollectionManager.getInstance().getWidgets();
            case BLOCK -> blocks = BlockCollectionManager.getInstance().getBlocks();
            case MORE_BLOCK ->
                    moreBlocks = MoreBlockCollectionManager.getInstance().getMoreBlocks();
        }
        if (type == category) collectionAdapter.setData(currentItems());
    }

    private class CollectionAdapter
            extends SoundPlayingAdapter<CollectionAdapter.CollectionViewHolder> {
        private final ImageThumbnails thumbnails =
                new ImageThumbnails(ManageCollectionActivity.this);
        private List<? extends SelectableBean> items = List.of();

        CollectionAdapter() {
            super(ManageCollectionActivity.this);
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        private void onBindViewHolder(ImageCollectionViewHolder holder, int position) {
            ProjectResourceBean bean = (ProjectResourceBean) items.get(position);
            holder.ninePatchIcon.setVisibility(bean.isNinePatch() ? View.VISIBLE : View.GONE);
            thumbnails.load(
                    holder.image,
                    ImageCollectionManager.getInstance().getResourceFile(bean).getPath());
            holder.name.setText(bean.resName);
        }

        private void onBindViewHolder(SoundCollectionViewHolder holder, int position) {
            bindSound(holder, holder.binding, position, deleteMode);
            holder.binding.imgPlay.setImageResource(
                    isPlaying(position)
                            ? R.drawable.ic_pause_blue_circle_48dp
                            : R.drawable.circled_play_96_blue);
        }

        private void onBindViewHolder(FontCollectionViewHolder holder, int position) {
            ProjectResourceBean bean = (ProjectResourceBean) items.get(position);
            holder.name.setText(bean.displayFileName());
            FontPreview.bind(
                    holder.preview,
                    FontCollectionManager.getInstance().getResourceFile(bean).getPath(),
                    R.string.design_manager_font_description_example_sentence);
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
            return category.layout;
        }

        @Override
        @NonNull
        public CollectionViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View row = LayoutInflater.from(parent.getContext()).inflate(viewType, parent, false);
            return switch (category) {
                case IMAGE -> new ImageCollectionViewHolder(row);
                case SOUND -> new SoundCollectionViewHolder(row);
                case FONT -> new FontCollectionViewHolder(row);
                case WIDGET -> new WidgetCollectionViewHolder(row);
                case BLOCK -> new BlockCollectionViewHolder(row);
                case MORE_BLOCK -> new MoreBlockCollectionViewHolder(row);
            };
        }

        @Override
        public void onBindViewHolder(@NonNull CollectionViewHolder holder, int position) {
            holder.deleteContainer.setVisibility(deleteMode ? View.VISIBLE : View.GONE);
            holder.delete.setImageResource(
                    items.get(position).isSelected
                            ? R.drawable.ic_checkmark_green_48dp
                            : R.drawable.ic_trashcan_white_48dp);
            switch (category) {
                case IMAGE -> onBindViewHolder((ImageCollectionViewHolder) holder, position);
                case SOUND -> onBindViewHolder((SoundCollectionViewHolder) holder, position);
                case FONT -> onBindViewHolder((FontCollectionViewHolder) holder, position);
                case WIDGET -> onBindViewHolder((WidgetCollectionViewHolder) holder, position);
                case BLOCK -> onBindViewHolder((BlockCollectionViewHolder) holder, position);
                case MORE_BLOCK ->
                        onBindViewHolder((MoreBlockCollectionViewHolder) holder, position);
            }
        }

        @Override
        public ProjectResourceBean getData(int position) {
            return (ProjectResourceBean) items.get(position);
        }

        @Override
        public Path getAudio(int position) {
            return SoundCollectionManager.getInstance().getResourceFile(getData(position)).toPath();
        }

        abstract class CollectionViewHolder extends SoundPlayingAdapter.ViewHolder {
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
                super(itemView, R.id.img, position -> showImageDialog(images.get(position)));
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
            private final ManageSoundListItemBinding binding;

            SoundCollectionViewHolder(View itemView) {
                super(
                        itemView,
                        R.id.layout_item,
                        position -> showSoundDialog(sounds.get(position)));
                binding = ManageSoundListItemBinding.bind(itemView);
                binding.imgPlay.setOnClickListener(
                        v -> {
                            if (!deleteMode) soundPlayer.onPlayPressed(getBindingAdapterPosition());
                        });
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
