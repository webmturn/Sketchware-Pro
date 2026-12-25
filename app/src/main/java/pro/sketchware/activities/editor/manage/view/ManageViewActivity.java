package pro.sketchware.activities.editor.manage.view;

import static pro.sketchware.util.SketchwareUtil.dpToPx;

import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.widget.Button;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentPagerAdapter;
import androidx.viewpager.widget.ViewPager;
import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.tabs.TabLayout;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.view.fragments.CustomViewFilesFragment;
import pro.sketchware.activities.editor.manage.view.fragments.ViewFilesFragment;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;

public class ManageViewActivity extends BaseAppCompatActivity
        implements OnClickListener, ViewPager.OnPageChangeListener {
    private static final int TAB_COUNT = 2;
    private static final int REQUEST_CODE_ADD_ACTIVITY = 264;

    private ActivityResultLauncher<Intent> addViewLauncher;

    private final PresetLayoutFactory presets = new PresetLayoutFactory();
    public FloatingActionButton fab;
    private MaterialCardView actionButtonsContainer;
    private boolean selecting = false;
    private String isAppCompatEnabled = "N";
    private ViewFilesFragment activitiesFragment;
    private CustomViewFilesFragment customViewsFragment;
    private ViewPager viewPager;
    private String sc_id;

    @Override
    public void onPageScrollStateChanged(int state) {}

    @Override
    public void onPageScrolled(int position, float positionOffset, int positionOffsetPixels) {
        setSelectionMode(false);
    }

    public void setSelectionMode(boolean selectionMode) {
        selecting = selectionMode;
        invalidateOptionsMenu();

        if (selecting) {
            actionButtonsContainer.setVisibility(View.VISIBLE);
            actionButtonsContainer.post(
                    () -> {
                        float offset = dpToPx(actionButtonsContainer.getHeight());
                        fab.animate().translationY(offset).setDuration(200L).start();
                    });
        } else {
            actionButtonsContainer.setVisibility(View.GONE);
            fab.animate().translationY(0.0F).setDuration(200L).start();
        }

        activitiesFragment.setSelectionMode(selecting);
        customViewsFragment.setSelectionMode(selecting);
    }

    @Override
    public void onPageSelected(int position) {
        fab.show();
    }

    public void addCustomView(String viewName) {
        customViewsFragment.addCustomView(viewName);
        customViewsFragment.updateEmptyState();
    }

    public void removeCustomView(String viewName) {
        customViewsFragment.removeCustomView(viewName);
        customViewsFragment.updateEmptyState();
    }

    public ArrayList<String> getProjectLayoutFiles() {
        ArrayList<String> projectLayoutFiles = new ArrayList<>();
        projectLayoutFiles.add("debug");
        ArrayList<ProjectFileBean> activitiesFiles = activitiesFragment.getActivitiesFiles();
        ArrayList<ProjectFileBean> customViewsFiles = customViewsFragment.getProjectFiles();

        for (ProjectFileBean projectFileBean : activitiesFiles) {
            projectLayoutFiles.add(projectFileBean.fileName);
        }

        for (ProjectFileBean projectFileBean : customViewsFiles) {
            projectLayoutFiles.add(projectFileBean.fileName);
        }

        return projectLayoutFiles;
    }

    public final void saveAndSyncFiles() {
        ProjectDataManager.getFileManager(sc_id)
                .setActivities(activitiesFragment.getActivitiesFiles());
        ProjectDataManager.getFileManager(sc_id)
                .setCustomViews(customViewsFragment.getProjectFiles());
        ProjectDataManager.getFileManager(sc_id).saveToBackup();
        ProjectDataManager.getFileManager(sc_id).refreshNameLists();
        ProjectDataManager.getProjectDataManager(sc_id)
                .syncWithFileManager(ProjectDataManager.getFileManager(sc_id));
    }

    @Override
    public void onClick(View v) {
        if (!UIHelper.isClickThrottled()) {
            int viewId = v.getId();
            if (viewId == R.id.btn_cancel) {
                if (selecting) {
                    setSelectionMode(false);
                }
            } else if (viewId == R.id.btn_delete) {
                if (selecting) {
                    activitiesFragment.removeSelectedFiles();
                    customViewsFragment.removeSelectedFiles();
                    setSelectionMode(false);
                    activitiesFragment.updateGuideVisibility();
                    customViewsFragment.updateEmptyState();
                    SketchToast.toast(
                                    getApplicationContext(),
                                    Helper.getResString(R.string.common_message_complete_delete),
                                    SketchToast.TOAST_WARNING)
                            .show();
                    fab.show();
                }
            } else if (viewId == R.id.fab) {
                setSelectionMode(false);

                boolean isActivitiesTab = viewPager.getCurrentItem() == 0;
                Intent intent =
                        new Intent(
                                this,
                                isActivitiesTab
                                        ? AddViewActivity.class
                                        : AddCustomViewActivity.class);
                intent.putStringArrayListExtra("screen_names", getProjectLayoutFiles());
                if (isActivitiesTab) {
                    intent.putExtra("request_code", REQUEST_CODE_ADD_ACTIVITY);
                }
                addViewLauncher.launch(intent);
            }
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
                                if (selecting) {
                                    setSelectionMode(false);
                                } else {
                                    showLoadingDialog();
                                    try {
                                        new Handler(Looper.getMainLooper())
                                                .postDelayed(
                                                        () ->
                                                                new SaveViewAsyncTask(
                                                                                ManageViewActivity
                                                                                        .this)
                                                                        .execute(),
                                                        500L);
                                    } catch (Exception e) {
                                        Log.e("ManageViewActivity", e.getMessage(), e);
                                        dismissLoadingDialog();
                                    }
                                }
                            }
                        });
        addViewLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            Intent data = result.getData();
                            if (result.getResultCode() != RESULT_OK || data == null) return;
                            ProjectFileBean file = data.getParcelableExtra("project_file");
                            if (file == null) return;
                            if (file.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                                activitiesFragment.addProjectFile(file);
                                boolean hasDrawer =
                                        file.hasActivityOption(
                                                ProjectFileBean.OPTION_ACTIVITY_DRAWER);
                                if (hasDrawer) addCustomView(file.getDrawerName());
                                if (hasDrawer
                                        || file.hasActivityOption(
                                                ProjectFileBean.OPTION_ACTIVITY_FAB)) {
                                    ProjectDataManager.getLibraryManager(sc_id).getCompat().useYn =
                                            "Y";
                                }
                            } else {
                                customViewsFragment.addProjectFile(file);
                                customViewsFragment.updateEmptyState();
                            }
                            presets.addViews(
                                    sc_id, file, data.getParcelableArrayListExtra("preset_views"));
                        });
        if (!super.isStoragePermissionGranted()) {
            finish();
        }

        setContentView(R.layout.manage_view);
        MaterialToolbar topAppBar = findViewById(R.id.topAppBar);
        topAppBar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        actionButtonsContainer = findViewById(R.id.layout_btn_group);
        Button delete = findViewById(R.id.btn_delete);
        Button cancel = findViewById(R.id.btn_cancel);
        delete.setText(R.string.common_word_delete);
        cancel.setText(R.string.common_word_cancel);
        delete.setOnClickListener(this);
        cancel.setOnClickListener(this);

        if (savedInstanceState == null) {
            sc_id = getIntent().getStringExtra("sc_id");
            isAppCompatEnabled = getIntent().getStringExtra("compatUseYn");
        } else {
            sc_id = savedInstanceState.getString("sc_id");
            isAppCompatEnabled = savedInstanceState.getString("compatUseYn");
        }

        TabLayout tabLayout = findViewById(R.id.tab_layout);
        viewPager = findViewById(R.id.view_pager);
        viewPager.setAdapter(new ManageViewActivity.ViewPagerAdapter(getSupportFragmentManager()));
        viewPager.setOffscreenPageLimit(TAB_COUNT);
        viewPager.addOnPageChangeListener(this);
        tabLayout.setupWithViewPager(viewPager);
        fab = findViewById(R.id.fab);
        fab.setOnClickListener(this);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.manage_screen_menu, menu);
        menu.findItem(R.id.menu_screen_delete).setVisible(!selecting);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == R.id.menu_screen_delete) {
            setSelectionMode(!selecting);
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    @Override
    public void onSaveInstanceState(Bundle newState) {
        newState.putString("sc_id", sc_id);
        newState.putString("compatUseYn", isAppCompatEnabled);
        super.onSaveInstanceState(newState);
    }

    private static class SaveViewAsyncTask {
        private final WeakReference<ManageViewActivity> activity;

        public SaveViewAsyncTask(ManageViewActivity activity) {
            this.activity = new WeakReference<>(activity);
        }

        public void execute() {
            var activity = this.activity.get();
            if (activity == null) return;
            BackgroundTasks.runSerial(
                    TaskHost.of(activity),
                    "ManageViewActivity$SaveViewAsyncTask",
                    this::doWork,
                    this::onSuccess,
                    this::onError);
        }

        private void onSuccess() {
            var activity = this.activity.get();
            if (activity == null) return;
            activity.dismissLoadingDialog();
            activity.setResult(RESULT_OK);
            activity.finish();
        }

        private void onError(Throwable error) {
            var activity = this.activity.get();
            if (activity == null) return;
            activity.dismissLoadingDialog();
            SketchToast.warning(activity, buildErrorMessage(error), 1).show();
        }

        private void doWork() {
            var activity = this.activity.get();
            if (activity == null) return;
            try {
                TaskHost.of(activity)
                        .postToUi(
                                () ->
                                        activity.setProgressMessage(
                                                Helper.getResString(
                                                        R.string.common_message_progress)));
                activity.saveAndSyncFiles();
            } catch (RuntimeException e) {
                Log.e("ManageViewActivity", e.getMessage(), e);
                throw new RuntimeException(Helper.getResString(R.string.common_error_unknown), e);
            }
        }

        private String buildErrorMessage(Throwable error) {
            String errorMessage = error != null ? error.getMessage() : null;
            if (errorMessage == null || errorMessage.isEmpty()) {
                return Helper.getResString(R.string.common_error_an_error_occurred);
            }
            return errorMessage;
        }
    }

    public class ViewPagerAdapter extends FragmentPagerAdapter {
        public String[] tabTitles;

        public ViewPagerAdapter(FragmentManager fragmentManager) {
            super(fragmentManager);
            tabTitles =
                    new String[] {
                        Helper.getResString(R.string.common_word_view),
                        Helper.getResString(R.string.common_word_custom_view)
                    };
        }

        @Override
        public int getCount() {
            return TAB_COUNT;
        }

        @Override
        public CharSequence getPageTitle(int position) {
            return tabTitles[position];
        }

        @Override
        @NonNull
        public Object instantiateItem(@NonNull ViewGroup container, int position) {
            Fragment fragment = (Fragment) super.instantiateItem(container, position);
            if (position != 0) {
                customViewsFragment = (CustomViewFilesFragment) fragment;
            } else {
                activitiesFragment = (ViewFilesFragment) fragment;
            }

            return fragment;
        }

        @Override
        @NonNull
        public Fragment getItem(int position) {
            return position != 0 ? new CustomViewFilesFragment() : new ViewFilesFragment();
        }
    }
}
