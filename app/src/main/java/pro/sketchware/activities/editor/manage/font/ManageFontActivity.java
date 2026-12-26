package pro.sketchware.activities.editor.manage.font;

import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentPagerAdapter;
import androidx.viewpager.widget.ViewPager;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.activities.editor.manage.MediaSave;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageFontBinding;
import pro.sketchware.util.Helper;

public class ManageFontActivity extends BaseAppCompatActivity {

    public ImportFontFragment projectFontsFragment;
    public FontManagerFragment collectionFontsFragment;
    public ManageFontBinding binding;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String projectId = getIntent().getStringExtra("sc_id");
        if (projectId == null || projectId.isEmpty() || !isStoragePermissionGranted()) {
            finish();
            return;
        }

        binding = ManageFontBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        MediaSave.bind(this, this::cancelSelection, save -> saveChanges(save, projectId));

        binding.viewPager.setAdapter(new TabLayoutAdapter(getSupportFragmentManager()));
        binding.viewPager.setOffscreenPageLimit(2);
        binding.viewPager.addOnPageChangeListener(
                new ViewPager.OnPageChangeListener() {
                    @Override
                    public void onPageScrolled(
                            int position, float positionOffset, int positionOffsetPixels) {}

                    @Override
                    public void onPageSelected(int position) {
                        binding.layoutBtnGroup.setVisibility(View.GONE);
                        binding.layoutBtnImport.setVisibility(View.GONE);
                        collectionFontsFragment.resetSelection();
                        projectFontsFragment.setSelectingMode(false);
                        changeFabState(position == 0);
                    }

                    @Override
                    public void onPageScrollStateChanged(int state) {}
                });

        binding.tabLayout.setupWithViewPager(binding.viewPager);
    }

    private boolean cancelSelection() {
        if (projectFontsFragment.isSelecting) {
            projectFontsFragment.setSelectingMode(false);
        } else if (collectionFontsFragment.isSelecting()) {
            collectionFontsFragment.resetSelection();
        } else {
            return false;
        }
        return true;
    }

    private void saveChanges(MediaSave save, String projectId) {
        var draft = List.copyOf(projectFontsFragment.getProjectResourceBeans());
        var current = ProjectDataManager.getResourceManager(projectId).fonts;
        save.start(this, draft, current, () -> MediaImport.FONT.save(projectId, draft));
    }

    public void changeFabState(boolean state) {
        if (state) {
            binding.fab.animate().translationY(0F).setDuration(200L).start();
            binding.fab.show();
        } else {
            binding.fab.animate().translationY(400F).setDuration(200L).start();
            binding.fab.hide();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isStoragePermissionGranted()) {
            finish();
        }
    }

    private class TabLayoutAdapter extends FragmentPagerAdapter {
        private final String[] labels = new String[2];

        public TabLayoutAdapter(FragmentManager fragmentManager) {
            super(fragmentManager);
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
                projectFontsFragment = (ImportFontFragment) fragment;
            } else {
                collectionFontsFragment = (FontManagerFragment) fragment;
            }
            return fragment;
        }

        @Override
        @NonNull
        public Fragment getItem(int position) {
            return position == 0 ? new ImportFontFragment() : new FontManagerFragment();
        }

        @Override
        public CharSequence getPageTitle(int position) {
            return labels[position];
        }
    }
}
