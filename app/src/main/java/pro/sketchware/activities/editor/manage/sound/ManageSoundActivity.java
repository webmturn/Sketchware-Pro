package pro.sketchware.activities.editor.manage.sound;

import android.os.Bundle;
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
import pro.sketchware.activities.editor.manage.sound.fragments.SoundImportFragment;
import pro.sketchware.activities.editor.manage.sound.fragments.SoundListFragment;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageSoundBinding;
import pro.sketchware.util.Helper;

public class ManageSoundActivity extends BaseAppCompatActivity
        implements ViewPager.OnPageChangeListener {

    private final int TAB_COUNT = 2;
    public ManageSoundBinding binding;
    public SoundListFragment projectSounds;
    public SoundImportFragment collectionSounds;

    @Override
    public void onPageScrollStateChanged(int state) {}

    @Override
    public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {}

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        String projectId = getIntent().getStringExtra("sc_id");
        if (projectId == null || projectId.isEmpty() || !isStoragePermissionGranted()) {
            finish();
            return;
        }

        binding = ManageSoundBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        MediaSave.bind(this, this::cancelSelection, save -> saveChanges(save, projectId));

        binding.viewPager.setAdapter(new PagerAdapter(getSupportFragmentManager()));
        binding.viewPager.setOffscreenPageLimit(TAB_COUNT);
        binding.viewPager.addOnPageChangeListener(this);
        binding.tabLayout.setupWithViewPager(binding.viewPager);
    }

    private boolean cancelSelection() {
        if (projectSounds.isSelecting) {
            projectSounds.setSelecting(false);
        } else if (collectionSounds.isSelecting()) {
            collectionSounds.resetSelection();
        } else {
            return false;
        }
        return true;
    }

    private void saveChanges(MediaSave save, String projectId) {
        projectSounds.stopPlayback();
        collectionSounds.stopPlayback();
        var draft = List.copyOf(projectSounds.sounds);
        var current = ProjectDataManager.getResourceManager(projectId).sounds;
        save.start(this, draft, current, () -> MediaImport.SOUND.save(projectId, draft));
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    @Override
    public void onPageSelected(int position) {
        projectSounds.setSelecting(false);
        collectionSounds.resetSelection();
        if (position == 0) {
            binding.fab.show();
            collectionSounds.stopPlayback();
        } else {
            binding.fab.hide();
            projectSounds.stopPlayback();
        }
    }

    private class PagerAdapter extends FragmentPagerAdapter {
        private final String[] titles;

        public PagerAdapter(FragmentManager fragmentManager) {
            super(fragmentManager);
            titles = new String[TAB_COUNT];
            titles[0] = Helper.getResString(R.string.design_manager_tab_title_this_project);
            titles[1] = Helper.getResString(R.string.design_manager_tab_title_my_collection);
        }

        @Override
        public int getCount() {
            return TAB_COUNT;
        }

        @Override
        @NonNull
        public Object instantiateItem(@NonNull ViewGroup viewGroup, int position) {
            Fragment fragment = (Fragment) super.instantiateItem(viewGroup, position);
            if (position != 0) {
                collectionSounds = (SoundImportFragment) fragment;
            } else {
                projectSounds = (SoundListFragment) fragment;
            }
            return fragment;
        }

        @Override
        @NonNull
        public Fragment getItem(int position) {
            return position == 0 ? new SoundListFragment() : new SoundImportFragment();
        }

        @Override
        public CharSequence getPageTitle(int position) {
            return titles[position];
        }
    }
}
