package pro.sketchware.activities.main.activities;

import android.Manifest;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.os.Environment;
import android.provider.Settings;
import android.util.Log;
import android.view.MenuItem;
import android.view.View;
import android.widget.Toast;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.IdRes;
import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBarDrawerToggle;
import androidx.core.app.ActivityCompat;
import androidx.core.splashscreen.SplashScreen;
import androidx.drawerlayout.widget.DrawerLayout;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.google.firebase.FirebaseApp;
import com.google.firebase.analytics.FirebaseAnalytics;
import com.google.firebase.messaging.FirebaseMessaging;
import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.Objects;
import pro.sketchware.R;
import pro.sketchware.activities.about.AboutActivity;
import pro.sketchware.activities.base.BasePermissionAppCompatActivity;
import pro.sketchware.activities.main.fragments.projects.BackupRestoreManager;
import pro.sketchware.activities.main.fragments.projects.ProjectsFragment;
import pro.sketchware.activities.main.fragments.projects.SingleCopyTask;
import pro.sketchware.activities.main.fragments.projects_store.ProjectsStoreFragment;
import pro.sketchware.activities.tools.CollectErrorActivity;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.databinding.MainBinding;
import pro.sketchware.util.CrashLogManager;
import pro.sketchware.util.DataResetter;
import pro.sketchware.util.DeviceUtil;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UI;
import pro.sketchware.util.io.SharedPrefsHelper;
import pro.sketchware.widgets.MessageBottomSheetDialog;

public class MainActivity extends BasePermissionAppCompatActivity {
    private static final int REQUEST_STORAGE_PERMISSIONS = 9501;
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final long CRASH_REPORT_MAX_AGE_MS = 5 * 60 * MILLIS_PER_SECOND;
    private static final long EXPERIENCE_INCREMENT_INTERVAL_MS = 24 * 60 * 60 * MILLIS_PER_SECOND;
    private static final long CHANGELOG_BUTTON_DELAY_MS = 10 * MILLIS_PER_SECOND;

    private ActivityResultLauncher<Intent> programInfoLauncher;
    private static final String PROJECTS_FRAGMENT_TAG = "projects_fragment";
    private static final String PROJECTS_STORE_FRAGMENT_TAG = "projects_store_fragment";
    private ActionBarDrawerToggle drawerToggle;
    private SharedPrefsHelper sharedPrefs;
    private Snackbar storagePermissionNotice;
    private MainBinding binding;
    private Dialog startupDialog;
    private CountDownTimer changelogTimer;
    private boolean startupDialogsReady;
    private boolean startupCrashChecked;
    private boolean startupStorageChecked;
    private boolean startupAllFilesChecked;
    private boolean startupSpaceChecked;
    private boolean startupChangelogChecked;
    private boolean waitingForStoragePermission;
    private boolean waitingForPermissionSettings;
    private boolean waitingForStartupActivity;
    private final OnBackPressedCallback closeDrawer =
            new OnBackPressedCallback(true) {
                @Override
                public void handleOnBackPressed() {
                    setEnabled(false);
                    binding.drawerLayout.closeDrawers();
                }
            };
    private ProjectsFragment projectsFragment;
    private ProjectsStoreFragment projectsStoreFragment;
    private Fragment activeFragment;
    @IdRes private int currentNavItemId = R.id.item_projects;

    private static boolean isFirebaseInitialized(Context context) {
        try {
            return FirebaseApp.getApps(context) != null && !FirebaseApp.getApps(context).isEmpty();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    @Override
    // onRequestPermissionsResult but for Storage access only, and only when granted
    public void onStoragePermissionGranted(int requestCode) {
        if (requestCode == REQUEST_STORAGE_PERMISSIONS) {
            waitingForStoragePermission = false;
            dismissStoragePermissionNotice();
            showNextStartupDialog();

            if (activeFragment instanceof ProjectsFragment) {
                projectsFragment.refreshProjectsList();
            }
        }
    }

    @Override
    public void onOpenSettings(int requestCode) {
        waitingForPermissionSettings = true;
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + getApplicationContext().getPackageName()));
        startActivity(intent);
    }

    @Override
    public void onPermissionCancelled() {
        waitingForStoragePermission = false;
        binding.getRoot().post(this::showNextStartupDialog);
    }

    @Override
    public void onPermissionDeniedCancelled() {
        waitingForStoragePermission = false;
        // The permission dialog dismisses after this callback returns.
        binding.getRoot().post(this::showNextStartupDialog);
    }

    @Override
    public void onRequestPermissionsResult(
            int requestCode, @NonNull String[] permissions, @NonNull int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQUEST_STORAGE_PERMISSIONS && permissions.length == 0) {
            waitingForStoragePermission = false;
            showNextStartupDialog();
        }
    }

    public void refreshProjects() {
        if (activeFragment instanceof ProjectsFragment) {
            projectsFragment.refreshProjectsList();
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode == RESULT_OK) {
            switch (requestCode) {
                case 111:
                    invalidateOptionsMenu();
                    break;

                case 113:
                    if (data != null && data.getBooleanExtra("not_show_popup_anymore", false)) {
                        sharedPrefs.put("U1I2", (Object) false);
                    }
                    break;

                case 212:
                    if (!(data.getStringExtra("save_as_new_id") == null
                                            ? ""
                                            : data.getStringExtra("save_as_new_id"))
                                    .isEmpty()
                            && isStoragePermissionGranted()) {
                        if (activeFragment instanceof ProjectsFragment) {
                            projectsFragment.refreshProjectsList();
                        }
                    }
                    break;
            }
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        drawerToggle.onConfigurationChanged(newConfig);
    }

    /**
     * Checks if the app crashed in a previous session and offers to show the crash log. This
     * catches cases where CollectErrorActivity failed to launch during the crash.
     */
    private boolean checkPreviousCrash() {
        try {
            File latestCrash = CrashLogManager.getLatestCrashLog();
            if (latestCrash == null) return false;

            // Only show if the crash happened within the last 5 minutes
            // (older crashes were likely already shown by CollectErrorActivity)
            long ageMs = System.currentTimeMillis() - latestCrash.lastModified();
            if (ageMs > CRASH_REPORT_MAX_AGE_MS) return false;

            showStartupDialog(
                    new MaterialAlertDialogBuilder(this)
                            .setTitle(R.string.common_error_an_error_occurred)
                            .setMessage(R.string.error_crash_previous_session)
                            .setPositiveButton(
                                    R.string.error_crash_show_error,
                                    (d, w) -> {
                                        waitingForStartupActivity = true;
                                        Intent intent =
                                                new Intent(this, CollectErrorActivity.class);
                                        intent.putExtra(
                                                "crash_file", latestCrash.getAbsolutePath());
                                        startActivity(intent);
                                    })
                            .setNegativeButton(R.string.common_word_cancel, null)
                            .create());
            return true;
        } catch (Exception e) {
            Log.e("MainActivity", "Failed to check previous crash", e);
            return false;
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        SplashScreen.installSplashScreen(this);
        super.onCreate(savedInstanceState);
        programInfoLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                DataResetter.resetData(
                                        this, result.getData().getBooleanExtra("onlyConfig", true));
                                Intent intent = new Intent(this, MainActivity.class);
                                intent.setFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK
                                                | Intent.FLAG_ACTIVITY_CLEAR_TOP);
                                startActivity(intent);
                                finishAffinity();
                            }
                        });
        enableEdgeToEdgeNoContrast();

        binding = MainBinding.inflate(getLayoutInflater());

        setContentView(binding.getRoot());
        setSupportActionBar(binding.toolbar);

        binding.statusBarOverlapper.setMinimumHeight(UI.getStatusBarHeight(this));
        UI.addSystemWindowInsetToPadding(binding.appbar, true, false, true, false);

        sharedPrefs = new SharedPrefsHelper(getApplicationContext(), "U1");
        int experienceCounter = sharedPrefs.getInt("U1I0", -1);
        long experienceInitializedAt = sharedPrefs.getLong("U1I1");
        if (experienceInitializedAt <= 0) {
            sharedPrefs.put("U1I1", System.currentTimeMillis());
        }
        if (System.currentTimeMillis() - experienceInitializedAt
                > EXPERIENCE_INCREMENT_INTERVAL_MS) {
            sharedPrefs.put("U1I0", Integer.valueOf(experienceCounter + 1));
        }

        Objects.requireNonNull(getSupportActionBar()).setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setTitle(null);

        drawerToggle =
                new ActionBarDrawerToggle(
                        this, binding.drawerLayout, R.string.app_name, R.string.app_name);
        binding.drawerLayout.addDrawerListener(drawerToggle);
        binding.drawerLayout.addDrawerListener(
                new DrawerLayout.DrawerListener() {
                    @Override
                    public void onDrawerSlide(@NonNull View drawerView, float slideOffset) {}

                    @Override
                    public void onDrawerOpened(@NonNull View drawerView) {
                        closeDrawer.setEnabled(true);
                        getOnBackPressedDispatcher().addCallback(closeDrawer);
                    }

                    @Override
                    public void onDrawerClosed(@NonNull View drawerView) {}

                    @Override
                    public void onDrawerStateChanged(int newState) {}
                });

        if (Intent.ACTION_VIEW.equals(getIntent().getAction())) {
            Uri data = getIntent().getData();
            if (data != null) {
                new SingleCopyTask(
                                this,
                                new SingleCopyTask.CallBackTask() {
                                    @Override
                                    public void onCopyPreExecute() {}

                                    @Override
                                    public void onCopyProgressUpdate(int progress) {}

                                    @Override
                                    public void onCopyPostExecute(
                                            @NonNull String path,
                                            boolean wasSuccessful,
                                            @NonNull String reason) {
                                        if (wasSuccessful) {
                                            BackupRestoreManager manager =
                                                    new BackupRestoreManager(
                                                            MainActivity.this, projectsFragment);

                                            manager.inspectAndRestore(
                                                    List.of(new File(path)), true);

                                            // Clear intent so it doesn't duplicate
                                            getIntent().setData(null);
                                        } else {
                                            SketchwareUtil.toastError(
                                                    String.format(
                                                            Helper.getResString(
                                                                    R.string.error_copy_backup),
                                                            reason),
                                                    Toast.LENGTH_LONG);
                                        }
                                    }
                                })
                        .copyFile(data);
            }
        }

        binding.bottomNav.setOnItemSelectedListener(
                item -> {
                    int id = item.getItemId();
                    if (id == R.id.item_projects) {
                        navigateToProjectsFragment();
                        return true;
                    } else if (id == R.id.item_sketchub) {
                        navigateToSketchubFragment();
                        return true;
                    }
                    return false;
                });

        startupDialogsReady = true;
        if (savedInstanceState != null) {
            projectsFragment =
                    (ProjectsFragment)
                            getSupportFragmentManager().findFragmentByTag(PROJECTS_FRAGMENT_TAG);
            projectsStoreFragment =
                    (ProjectsStoreFragment)
                            getSupportFragmentManager()
                                    .findFragmentByTag(PROJECTS_STORE_FRAGMENT_TAG);
            currentNavItemId = savedInstanceState.getInt("selected_tab_id");
            Fragment current = getFragmentForNavId(currentNavItemId);
            if (current instanceof ProjectsFragment) {
                navigateToProjectsFragment();
            } else if (current instanceof ProjectsStoreFragment) {
                navigateToSketchubFragment();
            }

            return;
        }

        navigateToProjectsFragment();
    }

    private Fragment getFragmentForNavId(int navItemId) {
        if (navItemId == R.id.item_projects) {
            return projectsFragment;
        } else if (navItemId == R.id.item_sketchub) {
            return projectsStoreFragment;
        }
        throw new IllegalArgumentException();
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("selected_tab_id", currentNavItemId);
    }

    private void navigateToProjectsFragment() {
        if (projectsFragment == null) {
            projectsFragment = new ProjectsFragment();
        }

        boolean shouldShow = true;
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction transaction = fm.beginTransaction();

        binding.createNewProject.show();
        if (activeFragment != null) transaction.hide(activeFragment);
        if (fm.findFragmentByTag(PROJECTS_FRAGMENT_TAG) == null) {
            shouldShow = false;
            transaction.add(binding.container.getId(), projectsFragment, PROJECTS_FRAGMENT_TAG);
        }
        if (shouldShow) transaction.show(projectsFragment);
        transaction.commit();

        activeFragment = projectsFragment;
        currentNavItemId = R.id.item_projects;
    }

    private void navigateToSketchubFragment() {
        if (projectsStoreFragment == null) {
            projectsStoreFragment = new ProjectsStoreFragment();
        }

        boolean shouldShow = true;
        FragmentManager fm = getSupportFragmentManager();
        FragmentTransaction transaction = fm.beginTransaction();

        binding.createNewProject.hide();
        if (activeFragment != null) transaction.hide(activeFragment);
        if (fm.findFragmentByTag(PROJECTS_STORE_FRAGMENT_TAG) == null) {
            shouldShow = false;
            transaction.add(
                    binding.container.getId(), projectsStoreFragment, PROJECTS_STORE_FRAGMENT_TAG);
        }
        if (shouldShow) transaction.show(projectsStoreFragment);
        transaction.commit();

        activeFragment = projectsStoreFragment;
        currentNavItemId = R.id.item_sketchub;
    }

    @NonNull
    private MessageBottomSheetDialog getMessageBottomSheetDialog() {
        MessageBottomSheetDialog bottomSheetDialog = new MessageBottomSheetDialog(this);
        bottomSheetDialog.setTitle(Helper.getResString(R.string.main_major_changes_title));
        bottomSheetDialog.setDescription(Helper.getResString(R.string.main_major_changes_desc));

        bottomSheetDialog.setPositiveButton(
                Helper.getResString(R.string.common_word_view_changes),
                (dialog, which) -> {
                    ApplicationSettings.setSetting(
                            ApplicationSettings.SETTING_CRITICAL_UPDATE_REMINDER, true);
                    waitingForStartupActivity = true;
                    Intent launcher = new Intent(this, AboutActivity.class);
                    launcher.putExtra("select", "changelog");
                    startActivity(launcher);
                });
        bottomSheetDialog.setCancelable(false);
        return bottomSheetDialog;
    }

    /** Display one startup prompt at a time, including asynchronous permission/settings flows. */
    private void showNextStartupDialog() {
        if (!startupDialogsReady
                || isFinishing()
                || isDestroyed()
                || startupDialog != null
                || waitingForStoragePermission
                || waitingForStartupActivity
                || waitingForPermissionSettings
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) return;

        if (!startupCrashChecked) {
            startupCrashChecked = true;
            if (checkPreviousCrash()) return;
        }
        if (!startupChangelogChecked) {
            startupChangelogChecked = true;
            if (!Intent.ACTION_VIEW.equals(getIntent().getAction())
                    && !ApplicationSettings.isSettingEnabled(
                            ApplicationSettings.SETTING_CRITICAL_UPDATE_REMINDER)) {
                showChangelogNotice();
                return;
            }
        }
        if (!startupStorageChecked) {
            startupStorageChecked = true;
            if (!isStoragePermissionGranted()) {
                showNoticeNeedStorageAccess();
                return;
            }
        }
        if (!startupAllFilesChecked && isStoragePermissionGranted()) {
            startupAllFilesChecked = true;
            if (allFilesAccessCheck()) return;
        }
        if (!startupSpaceChecked) {
            startupSpaceChecked = true;
            long freeMegabytes = DeviceUtil.getFreeStorageMB();
            if (freeMegabytes < 100 && freeMegabytes > 0) {
                showNoticeNotEnoughFreeStorageSpace();
                return;
            }
        }
        showStoragePermissionRequiredSnackbar();
    }

    private void showChangelogNotice() {
        MessageBottomSheetDialog dialog = getMessageBottomSheetDialog();
        dialog.getPositiveButton().setEnabled(false);
        showStartupDialog(dialog);
        changelogTimer =
                new CountDownTimer(CHANGELOG_BUTTON_DELAY_MS, MILLIS_PER_SECOND) {
                    @Override
                    public void onTick(long remaining) {
                        dialog.setPositiveButtonText(
                                Helper.getResString(R.string.update_view_changes)
                                        + " ("
                                        + (remaining + MILLIS_PER_SECOND - 1) / MILLIS_PER_SECOND
                                        + ")");
                    }

                    @Override
                    public void onFinish() {
                        dialog.setPositiveButtonText(
                                Helper.getResString(R.string.update_view_changes));
                        dialog.getPositiveButton().setEnabled(true);
                    }
                }.start();
    }

    private void showStartupDialog(Dialog dialog) {
        dismissStoragePermissionNotice();
        startupDialog = dialog;
        dialog.setOnDismissListener(
                dismissed -> {
                    if (startupDialog != dialog) return;
                    startupDialog = null;
                    if (dialog instanceof MessageBottomSheetDialog && changelogTimer != null) {
                        changelogTimer.cancel();
                        changelogTimer = null;
                    }
                    binding.getRoot().post(this::showNextStartupDialog);
                });
        dialog.show();
    }

    @Override
    protected void onPostResume() {
        super.onPostResume();
        waitingForStartupActivity = false;
        if (waitingForPermissionSettings) {
            waitingForPermissionSettings = false;
            waitingForStoragePermission = false;
        }
        // Lifecycle's RESUMED event is dispatched after this callback on newer Android versions.
        binding.getRoot().post(this::showNextStartupDialog);
    }

    @Override
    public void onDestroy() {
        startupDialogsReady = false;
        if (changelogTimer != null) changelogTimer.cancel();
        if (startupDialog != null) {
            startupDialog.setOnDismissListener(null);
            startupDialog.dismiss();
            startupDialog = null;
        }
        super.onDestroy();
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem item) {
        if (drawerToggle.onOptionsItemSelected(item)) {
            return true;
        } else {
            return super.onOptionsItemSelected(item);
        }
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        drawerToggle.syncState();
        if (isFirebaseInitialized(this)) {
            FirebaseMessaging.getInstance().subscribeToTopic("all");
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (isStoragePermissionGranted()) {
            dismissStoragePermissionNotice();
        }
        if (isFirebaseInitialized(this)) {
            if (mAnalytics == null) {
                mAnalytics = FirebaseAnalytics.getInstance(this);
            }
            Bundle bundle = new Bundle();
            bundle.putString(FirebaseAnalytics.Param.SCREEN_NAME, "MainActivity");
            bundle.putString(FirebaseAnalytics.Param.SCREEN_CLASS, "MainActivity");
            mAnalytics.logEvent(FirebaseAnalytics.Event.SCREEN_VIEW, bundle);
        }
    }

    private boolean allFilesAccessCheck() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) {
            File optOutFile = new File(getFilesDir(), ".skip_all_files_access_notice");
            boolean granted = Environment.isExternalStorageManager();

            if (!optOutFile.exists() && !granted) {
                MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
                dialog.setIcon(R.drawable.ic_expire_48dp);
                dialog.setTitle(R.string.main_storage_access_title);
                dialog.setMessage(Helper.getResString(R.string.main_storage_access_message));
                dialog.setPositiveButton(
                        Helper.getResString(R.string.common_word_settings),
                        (v, which) -> {
                            waitingForPermissionSettings = true;
                            FileUtil.requestAllFilesAccessPermission(this);
                            v.dismiss();
                        });
                dialog.setNegativeButton(R.string.common_word_skip, null);
                dialog.setNeutralButton(
                        R.string.common_word_dont_show_anymore,
                        (v, which) -> {
                            try {
                                if (!optOutFile.createNewFile())
                                    throw new IOException("Failed to create file " + optOutFile);
                            } catch (IOException e) {
                                Log.e(
                                        "MainActivity",
                                        "Error while trying to create "
                                                + "\"Don't show Android 11 hint\" dialog file: "
                                                + e.getMessage(),
                                        e);
                            }
                            v.dismiss();
                        });
                showStartupDialog(dialog.create());
                return true;
            }
        }
        return false;
    }

    private void showNoticeNeedStorageAccess() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(Helper.getResString(R.string.common_message_permission_title_storage));
        dialog.setIcon(R.drawable.color_about_96);
        dialog.setMessage(
                Helper.getResString(R.string.common_message_permission_need_load_project));
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_ok),
                (v, which) -> {
                    waitingForStoragePermission = true;
                    v.dismiss();
                    ActivityCompat.requestPermissions(
                            this,
                            new String[] {
                                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                Manifest.permission.READ_EXTERNAL_STORAGE
                            },
                            REQUEST_STORAGE_PERMISSIONS);
                });
        showStartupDialog(dialog.create());
    }

    private void showNoticeNotEnoughFreeStorageSpace() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(
                Helper.getResString(R.string.common_message_insufficient_storage_space_title));
        dialog.setIcon(R.drawable.high_priority_96_red);
        dialog.setMessage(Helper.getResString(R.string.common_message_insufficient_storage_space));
        dialog.setPositiveButton(Helper.getResString(R.string.common_word_ok), null);
        showStartupDialog(dialog.create());
    }

    public void showStoragePermissionRequiredSnackbar() {
        // Missing access is not a denial result. Project refreshes also run before the first
        // request.
        if (isStoragePermissionGranted()
                || !startupDialogsReady
                || !startupStorageChecked
                || !startupChangelogChecked
                || startupDialog != null
                || waitingForStoragePermission
                || waitingForPermissionSettings
                || waitingForStartupActivity
                || !getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.RESUMED)) {
            dismissStoragePermissionNotice();
            return;
        }
        if (storagePermissionNotice == null || !storagePermissionNotice.isShownOrQueued()) {
            storagePermissionNotice =
                    Snackbar.make(
                            binding.layoutCoordinator,
                            Helper.getResString(
                                    R.string.common_message_permission_need_load_project),
                            Snackbar.LENGTH_INDEFINITE);
            storagePermissionNotice.setAction(
                    R.string.main_storage_permission_grant,
                    v -> {
                        dismissStoragePermissionNotice();
                        waitingForStoragePermission = true;
                        ActivityCompat.requestPermissions(
                                this,
                                new String[] {
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                                    Manifest.permission.READ_EXTERNAL_STORAGE
                                },
                                REQUEST_STORAGE_PERMISSIONS);
                    });
            storagePermissionNotice.show();
        }
    }

    private void dismissStoragePermissionNotice() {
        if (storagePermissionNotice != null) storagePermissionNotice.dismiss();
    }

    public void launchProgramInfo(Intent intent) {
        programInfoLauncher.launch(intent);
    }
}
