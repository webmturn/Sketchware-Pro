package pro.sketchware.activities.editor.manage.font;

import android.os.Bundle;
import androidx.viewpager.widget.ViewPager;
import java.util.List;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.MediaImport;
import pro.sketchware.activities.editor.manage.MediaPagerAdapter;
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
        setSupportActionBar(binding.toolbar);
        binding.toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        MediaSave.bind(this, this::cancelSelection, save -> saveChanges(save, projectId));

        binding.viewPager.setAdapter(
                new MediaPagerAdapter(
                        getSupportFragmentManager(),
                        ImportFontFragment::new,
                        FontManagerFragment::new,
                        page -> {
                            if (page instanceof ImportFontFragment project)
                                projectFontsFragment = project;
                            else if (page instanceof FontManagerFragment collection)
                                collectionFontsFragment = collection;
                        }));
        binding.viewPager.addOnPageChangeListener(
                new ViewPager.SimpleOnPageChangeListener() {
                    @Override
                    public void onPageSelected(int position) {
                        if (position == MediaPagerAdapter.PROJECT) {
                            binding.fab.show();
                            if (collectionFontsFragment != null)
                                collectionFontsFragment.resetSelection();
                        } else {
                            binding.fab.hide();
                            if (projectFontsFragment != null && projectFontsFragment.isSelecting) {
                                projectFontsFragment.setSelectingMode(false);
                            }
                        }
                    }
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

    void updateFabVisibility() {
        if (binding.viewPager.getCurrentItem() == MediaPagerAdapter.PROJECT
                && !projectFontsFragment.isSelecting) binding.fab.show();
        else binding.fab.hide();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isStoragePermissionGranted()) {
            finish();
        }
    }
}
