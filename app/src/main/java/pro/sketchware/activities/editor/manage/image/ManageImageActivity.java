package pro.sketchware.activities.editor.manage.image;

import android.content.Context;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentPagerAdapter;
import androidx.viewpager.widget.ViewPager;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.MediaSave;
import pro.sketchware.activities.editor.manage.image.fragments.ImageCollectionFragment;
import pro.sketchware.activities.editor.manage.image.fragments.ImageListFragment;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageImageBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;

public class ManageImageActivity extends BaseAppCompatActivity
        implements ViewPager.OnPageChangeListener {
    private String sc_id;
    private ImageListFragment projectImagesFragment;
    private ImageCollectionFragment collectionImagesFragment;
    private ManageImageBinding binding;

    public static int getImageGridColumnCount(Context context) {
        var displayMetrics = context.getResources().getDisplayMetrics();
        return (int) (displayMetrics.widthPixels / displayMetrics.density) / 100;
    }

    @Override
    public void onPageScrollStateChanged(int state) {}

    @Override
    public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {}

    public void setCurrentPage(int i) {
        binding.viewPager.setCurrentItem(i);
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
        binding.viewPager.setAdapter(new PagerAdapter(getSupportFragmentManager()));
        binding.viewPager.setOffscreenPageLimit(2);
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

        if (position == 0) {
            binding.fab.animate().translationY(0F).setDuration(200L).start();
            binding.fab.show();
            collectionImagesFragment.unselectAll();
        } else {
            binding.fab.animate().translationY(400F).setDuration(200L).start();
            binding.fab.hide();
            projectImagesFragment.setSelectionMode(false);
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

    private class PagerAdapter extends FragmentPagerAdapter {
        private final String[] labels;

        public PagerAdapter(FragmentManager manager) {
            super(manager);
            labels = new String[2];
            labels[0] = Helper.getResString(R.string.design_manager_tab_title_this_project);
            labels[1] = Helper.getResString(R.string.design_manager_tab_title_my_collection);
        }

        @Override
        public int getCount() {
            return 2;
        }

        @Override
        @NonNull
        public Object instantiateItem(@NonNull ViewGroup container, int position) {
            Fragment fragment = (Fragment) super.instantiateItem(container, position);
            if (position == 0) {
                projectImagesFragment = (ImageListFragment) fragment;
            } else {
                collectionImagesFragment = (ImageCollectionFragment) fragment;
            }
            return fragment;
        }

        @Override
        @NonNull
        public Fragment getItem(int position) {
            if (position != 0) {
                return new ImageCollectionFragment();
            }
            return new ImageListFragment();
        }

        @Override
        public CharSequence getPageTitle(int position) {
            return labels[position];
        }
    }
}
