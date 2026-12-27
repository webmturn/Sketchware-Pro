package pro.sketchware.activities.editor.manage.image;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import androidx.viewpager.widget.ViewPager;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.MediaPagerAdapter;
import pro.sketchware.activities.editor.manage.MediaSave;
import pro.sketchware.activities.editor.manage.image.fragments.ImageCollectionFragment;
import pro.sketchware.activities.editor.manage.image.fragments.ImageListFragment;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageImageBinding;
import pro.sketchware.util.UIHelper;

public class ManageImageActivity extends BaseAppCompatActivity
        implements ViewPager.OnPageChangeListener {
    private static final int IMAGE_COLUMN_WIDTH_DP = 100;
    private String sc_id;
    private ImageListFragment projectImagesFragment;
    private ImageCollectionFragment collectionImagesFragment;
    private ManageImageBinding binding;

    public static int getImageGridColumnCount(Context context) {
        var displayMetrics = context.getResources().getDisplayMetrics();
        int widthDp = (int) (displayMetrics.widthPixels / displayMetrics.density);
        return Math.max(1, widthDp / IMAGE_COLUMN_WIDTH_DP);
    }

    @Override
    public void onPageScrollStateChanged(int state) {}

    @Override
    public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {}

    public void showProjectImages() {
        binding.viewPager.setCurrentItem(MediaPagerAdapter.PROJECT);
    }

    public ImageCollectionFragment getCollectionFragment() {
        return collectionImagesFragment;
    }

    public ImageListFragment getProjectImagesFragment() {
        return projectImagesFragment;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ManageImageBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (!super.isStoragePermissionGranted()) {
            finish();
            return;
        }

        setSupportActionBar(binding.topAppBar);
        binding.topAppBar.setTitle(R.string.design_actionbar_title_manager_image);
        binding.topAppBar.setNavigationOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        getOnBackPressedDispatcher().onBackPressed();
                    }
                });
        if (savedInstanceState == null) {
            sc_id = getIntent().getStringExtra("sc_id");
        } else {
            sc_id = savedInstanceState.getString("sc_id");
        }

        if (sc_id == null || sc_id.isEmpty()) {
            finish();
            return;
        }

        MediaSave.bind(this, this::cancelSelection, this::saveChanges);
        binding.viewPager.setAdapter(
                new MediaPagerAdapter(
                        getSupportFragmentManager(),
                        ImageListFragment::new,
                        ImageCollectionFragment::new,
                        page -> {
                            if (page instanceof ImageListFragment project)
                                projectImagesFragment = project;
                            else if (page instanceof ImageCollectionFragment collection)
                                collectionImagesFragment = collection;
                        }));
        binding.viewPager.addOnPageChangeListener(this);
        binding.tabLayout.setupWithViewPager(binding.viewPager);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putString("sc_id", sc_id);
        super.onSaveInstanceState(outState);
    }

    @Override
    public void onPageSelected(int position) {
        binding.layoutBtnGroup.setVisibility(View.GONE);
        binding.layoutBtnImport.setVisibility(View.GONE);

        if (position == MediaPagerAdapter.PROJECT) {
            binding.fab.show();
            if (collectionImagesFragment != null) collectionImagesFragment.unselectAll();
        } else {
            binding.fab.hide();
            if (projectImagesFragment != null) projectImagesFragment.setSelectionMode(false);
        }
    }

    private boolean cancelSelection() {
        if (projectImagesFragment.isSelecting) {
            projectImagesFragment.setSelectionMode(false);
        } else if (collectionImagesFragment.isSelecting()) {
            collectionImagesFragment.unselectAll();
            binding.layoutBtnImport.setVisibility(View.GONE);
        } else {
            return false;
        }
        return true;
    }

    private void saveChanges(MediaSave save) {
        var current = ProjectDataManager.getResourceManager(sc_id).images;
        save.start(
                this,
                projectImagesFragment.getImages(),
                current,
                projectImagesFragment::saveImages);
    }

    @Override
    public void onDestroy() {
        if (isFinishing()) ImageCollectionManager.getInstance().clearCollections();
        super.onDestroy();
    }
}
