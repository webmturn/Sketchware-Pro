package pro.sketchware.activities.editor.manage.sound;

import android.os.Bundle;
import androidx.viewpager.widget.ViewPager;
import java.util.List;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.activities.editor.manage.MediaPagerAdapter;
import pro.sketchware.activities.editor.manage.MediaSave;
import pro.sketchware.activities.editor.manage.sound.fragments.SoundImportFragment;
import pro.sketchware.activities.editor.manage.sound.fragments.SoundListFragment;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageSoundBinding;
import pro.sketchware.util.Helper;

public class ManageSoundActivity extends BaseAppCompatActivity
        implements ViewPager.OnPageChangeListener {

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
        setSupportActionBar(binding.toolbar);
        binding.toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        MediaSave.bind(this, this::cancelSelection, save -> saveChanges(save, projectId));

        binding.viewPager.setAdapter(
                new MediaPagerAdapter(
                        getSupportFragmentManager(),
                        SoundListFragment::new,
                        SoundImportFragment::new,
                        page -> {
                            if (page instanceof SoundListFragment project) projectSounds = project;
                            else if (page instanceof SoundImportFragment collection)
                                collectionSounds = collection;
                        }));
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
        if (position == MediaPagerAdapter.PROJECT) {
            binding.fab.show();
            if (collectionSounds != null) {
                collectionSounds.resetSelection();
                collectionSounds.stopPlayback();
            }
        } else {
            if (projectSounds != null) {
                if (projectSounds.isSelecting) projectSounds.setSelecting(false);
                projectSounds.stopPlayback();
            }
            binding.fab.hide();
        }
    }
}
