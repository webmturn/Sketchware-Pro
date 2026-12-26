package pro.sketchware.activities.design;

import android.Manifest;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.os.Build;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.progressindicator.LinearProgressIndicator;
import java.io.File;
import java.lang.ref.WeakReference;
import java.util.concurrent.ExecutorService;
import pro.sketchware.R;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.build.BuildProgressReceiver;
import pro.sketchware.core.build.BuildStage;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.compiler.KotlinCompilerBridge;
import pro.sketchware.core.debug.RemoteDeviceTarget;
import pro.sketchware.core.exception.MissingFileException;
import pro.sketchware.core.exception.SimpleException;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.StringfogHandler;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.ThemeUtils;

/**
 * Runs the device-side project build and owns its progress UI, notification, and cancellation.
 *
 * <p>The build stages and their order are intentionally unchanged from the former nested
 * DesignActivity BuildTask. The controller keeps only a weak reference to the Activity.
 */
final class DesignBuildController implements BuildProgressReceiver {
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final long SECONDS_PER_MINUTE = 60L;

    public static final String ACTION_CANCEL_BUILD =
            "pro.sketchware.activities.design.ACTION_CANCEL_BUILD";
    private final WeakReference<DesignActivity> activityRef;
    private final String projectId;
    private final RemoteDeviceTarget runTarget;
    private static final String CHANNEL_ID = "build_notification_channel";
    private final ExecutorService executorService =
            BackgroundTasks.createSingleThreadExecutor("DesignBuild");
    private final NotificationManager notificationManager;
    private final int notificationId = 1;
    public volatile boolean canceled;
    private volatile boolean isBuildFinished;
    private boolean isShowingNotification = false;
    private long buildStartTime;

    DesignBuildController(DesignActivity activity, String projectId) {
        this(activity, projectId, null);
    }

    DesignBuildController(DesignActivity activity, String projectId, RemoteDeviceTarget runTarget) {
        activityRef = new WeakReference<>(activity);
        this.projectId = projectId;
        this.runTarget = runTarget;
        notificationManager =
                (NotificationManager) activity.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    private DesignActivity getActivity() {
        return activityRef.get();
    }

    public void execute() {
        onPreExecute();
        executorService.execute(this::doInBackground);
    }

    private void onPreExecute() {
        DesignActivity activity = getActivity();
        if (activity == null) return;

        postToUi(
                activity,
                () -> {
                    buildStartTime = System.currentTimeMillis();
                    updateRunButton(activity, true);
                    activity.onBuildControllerStarted();

                    maybeShowNotification();
                });
    }

    private void doInBackground() {
        DesignActivity activity = getActivity();

        try {
            if (activity == null) return;
            var q = activity.getProjectFilePaths();
            var sc_id = projectId;
            onProgress(
                    Helper.getResString(R.string.build_progress_deleting_temporary_files),
                    BuildStage.DELETE_TEMPORARY_FILES);
            FileUtil.deleteFile(q.generatedFilesPath);

            q.createBuildDirectories(activity.getApplicationContext());
            q.deleteValuesV21Directory();
            q.extractAssetsToRes(
                    activity.getApplicationContext(), SketchwarePaths.getResourceZipPath("600"));
            q.copyProjectIcon(ProjectListManager.getProjectById(sc_id));

            onProgress(
                    Helper.getResString(R.string.build_progress_generating_source_code),
                    BuildStage.GENERATE_SOURCES);
            long generateSourceStepStarted = System.currentTimeMillis();
            long copyImagesStarted = System.currentTimeMillis();
            ResourceManager resourceManager = ProjectDataManager.getResourceManager(sc_id);
            resourceManager.copyImagesToDir(q.resDirectoryPath + File.separator + "drawable-xhdpi");
            long copyImagesDuration = System.currentTimeMillis() - copyImagesStarted;
            long copySoundsStarted = System.currentTimeMillis();
            resourceManager.copySoundsToDir(q.importedSoundsPath);
            long copySoundsDuration = System.currentTimeMillis() - copySoundsStarted;
            long copyFontsStarted = System.currentTimeMillis();
            resourceManager.copyFontsToDir(q.fontsPath);
            long copyFontsDuration = System.currentTimeMillis() - copyFontsStarted;
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: copied resources (images="
                            + copyImagesDuration
                            + " ms, sounds="
                            + copySoundsDuration
                            + " ms, fonts="
                            + copyFontsDuration
                            + " ms)");
            long builderInitializationStarted = System.currentTimeMillis();
            ProjectBuilder builder = new ProjectBuilder(this, activity.getApplicationContext(), q);
            long builderInitializationDuration =
                    System.currentTimeMillis() - builderInitializationStarted;
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: ProjectBuilder initialization took "
                            + builderInitializationDuration
                            + " ms");

            var fileManager = ProjectDataManager.getFileManager(sc_id);
            var dataManager = ProjectDataManager.getProjectDataManager(sc_id);
            var libraryManager = ProjectDataManager.getLibraryManager(sc_id);
            long metadataInitializationStarted = System.currentTimeMillis();
            q.initializeMetadata(libraryManager, fileManager, dataManager);
            long metadataInitializationDuration =
                    System.currentTimeMillis() - metadataInitializationStarted;
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: initializeMetadata took "
                            + metadataInitializationDuration
                            + " ms");
            long builtInLibraryInformationStarted = System.currentTimeMillis();
            builder.buildBuiltInLibraryInformation();
            long builtInLibraryInformationDuration =
                    System.currentTimeMillis() - builtInLibraryInformationStarted;
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: buildBuiltInLibraryInformation took "
                            + builtInLibraryInformationDuration
                            + " ms, builtInLibraryCount="
                            + builder.getBuiltInLibraryManager().getLibraries().size());
            long generateProjectFilesStarted = System.currentTimeMillis();
            q.generateProjectFiles(
                    fileManager, dataManager, libraryManager, builder.getBuiltInLibraryManager());
            long generateProjectFilesDuration =
                    System.currentTimeMillis() - generateProjectFilesStarted;
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: generateProjectFiles took "
                            + generateProjectFilesDuration
                            + " ms");
            long incrementalPrecheckStarted = System.currentTimeMillis();
            pro.sketchware.core.build.IncrementalBuildCache buildCache =
                    new pro.sketchware.core.build.IncrementalBuildCache(q.binDirectoryPath);
            buildCache.load();
            String buildClasspath = builder.getClasspath();
            boolean compiledClassesAvailable =
                    new File(q.compiledClassesPath).exists()
                            && !FileUtil.listFilesRecursively(
                                            new File(q.compiledClassesPath), ".class")
                                    .isEmpty();
            boolean cacheFileExists = buildCache.hasCacheFile();
            boolean proguardShrinkingEnabled = builder.proguard.isShrinkingEnabled();
            boolean classpathChanged = buildCache.isClasspathChanged(buildClasspath);
            boolean cacheMigrationRequired = buildCache.requiresFullRebuildMigration();
            boolean incrementalMode =
                    compiledClassesAvailable
                            && cacheFileExists
                            && !proguardShrinkingEnabled
                            && !classpathChanged
                            && !cacheMigrationRequired;
            Log.d(
                    "DesignBuildController",
                    "Incremental build precheck: mode="
                            + incrementalMode
                            + ", compiledClassesAvailable="
                            + compiledClassesAvailable
                            + ", cacheFileExists="
                            + cacheFileExists
                            + ", proguardShrinkingEnabled="
                            + proguardShrinkingEnabled
                            + ", classpathChanged="
                            + classpathChanged
                            + ", cacheMigrationRequired="
                            + cacheMigrationRequired
                            + ", classpathHash="
                            + Integer.toHexString(buildClasspath.hashCode())
                            + ", classpathLength="
                            + buildClasspath.length());
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: build cache load + classpath + incremental precheck took "
                            + (System.currentTimeMillis() - incrementalPrecheckStarted)
                            + " ms");
            builder.preloadedBuildCache = buildCache;
            long prepareBuildDirectoriesStarted = System.currentTimeMillis();
            if (incrementalMode) {
                Log.d(
                        "DesignBuildController",
                        "Build cache strategy: incremental mode, cleaning only R.java directory");
                q.cleanRJavaOnly();
            } else {
                Log.d(
                        "DesignBuildController",
                        "Build cache strategy: full rebuild, cleaning bin and R.java directories");
                q.cleanBuildCache();
            }
            q.prepareBuildDirectories();
            Log.d(
                    "DesignBuildController",
                    "Step 2 timing: cache cleanup + prepareBuildDirectories took "
                            + (System.currentTimeMillis() - prepareBuildDirectoriesStarted)
                            + " ms");
            Log.d(
                    "DesignBuildController",
                    "Step 2 total timing: "
                            + (System.currentTimeMillis() - generateSourceStepStarted)
                            + " ms");
            builder.maybeExtractAapt2();
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_extracting_built_in_libraries),
                    BuildStage.EXTRACT_LIBRARIES);
            BuiltInLibraries.extractCompileAssets(this);
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_aapt2_is_running),
                    BuildStage.PREPARE_RESOURCE_COMPILATION);
            builder.compileResources();
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_generating_view_binding),
                    BuildStage.GENERATE_VIEW_BINDING);
            builder.generateViewBinding();
            if (canceled) {
                return;
            }

            KotlinCompilerBridge.compileKotlinCodeIfPossible(this, builder);
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_java_is_compiling),
                    BuildStage.COMPILE_JAVA);
            builder.compileJavaCode();
            if (canceled) {
                return;
            }

            StringfogHandler stringfogHandler = new StringfogHandler(sc_id);
            stringfogHandler.start(this, builder);
            if (canceled) {
                return;
            }

            builder.proguard.start(this, builder);
            if (canceled) {
                return;
            }

            onProgress(builder.getDxRunningText(), BuildStage.COMPILE_DEX);
            builder.createDexFilesFromClasses();
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_merging_dex_files),
                    BuildStage.MERGE_DEX);
            builder.getDexFilesReady();
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_building_apk),
                    BuildStage.PACKAGE_APK);
            builder.buildApk();
            if (canceled) {
                return;
            }

            onProgress(
                    Helper.getResString(R.string.build_progress_signing_apk), BuildStage.SIGN_APK);
            builder.signDebugApk();
            if (canceled) {
                return;
            }

            postToUi(activity, () -> activity.installBuiltApk(runTarget));
        } catch (MissingFileException e) {
            postToUi(
                    activity,
                    () -> {
                        boolean isMissingDirectory = e.isMissingDirectory();

                        MaterialAlertDialogBuilder dialog =
                                new MaterialAlertDialogBuilder(activity);
                        if (isMissingDirectory) {
                            dialog.setTitle(R.string.build_error_missing_directory_title);
                            dialog.setMessage(
                                    String.format(
                                            Helper.getResString(
                                                    R.string.build_error_missing_directory_msg),
                                            e.getMissingFile().getAbsolutePath()));
                            dialog.setNeutralButton(
                                    R.string.common_word_create,
                                    (v, which) -> {
                                        v.dismiss();
                                        if (!e.getMissingFile().mkdirs()) {
                                            SketchwareUtil.toastError(
                                                    Helper.getResString(
                                                            R.string
                                                                    .build_error_failed_create_directory));
                                        }
                                    });
                        } else {
                            dialog.setTitle(R.string.build_error_missing_file_title);
                            dialog.setMessage(
                                    String.format(
                                            Helper.getResString(
                                                    R.string.build_error_missing_file_msg),
                                            e.getMissingFile().getAbsolutePath()));
                        }
                        dialog.setPositiveButton(R.string.common_word_dismiss, null);
                        dialog.show();
                    });
        } catch (SimpleException simpleException) {
            postToUi(
                    activity,
                    () -> activity.indicateCompileErrorOccurred(simpleException.getMessage()));
        } catch (Throwable tr) {
            LogUtil.e("DesignBuildController", "Failed to build project", tr);
            postToUi(
                    activity,
                    () -> activity.indicateCompileErrorOccurred(Log.getStackTraceString(tr)));
        } finally {
            onPostExecute(activity);
        }
    }

    @Override
    public void onProgress(String progress, int step) {
        int totalSteps = BuildStage.TOTAL_STEPS;

        DesignActivity activity = getActivity();
        if (activity == null) return;

        postToUi(
                activity,
                () -> {
                    TextView progressText = activity.findViewById(R.id.progress_text);
                    TextView stepInfoText = activity.findViewById(R.id.progress_step_info);
                    LinearProgressIndicator progressBar = activity.findViewById(R.id.progress);
                    progressBar.setIndeterminate(step == BuildStage.INDETERMINATE);
                    if (!canceled) {
                        updateNotification(progress + " (" + step + " / " + totalSteps + ")");
                    }
                    progressText.setText(progress);
                    var progressInt = (step * 100) / totalSteps;
                    progressBar.setProgress(progressInt, true);

                    long elapsed =
                            (System.currentTimeMillis() - buildStartTime) / MILLIS_PER_SECOND;
                    String elapsedStr =
                            String.format(
                                    "%d:%02d",
                                    elapsed / SECONDS_PER_MINUTE, elapsed % SECONDS_PER_MINUTE);
                    if (step >= 1) {
                        stepInfoText.setText(step + "/" + totalSteps + " · " + elapsedStr);
                    } else {
                        stepInfoText.setText(elapsedStr);
                    }

                    Log.d("DesignBuildController", step + " / " + totalSteps);
                });
    }

    private void onPostExecute(DesignActivity activity) {
        isBuildFinished = true;
        executorService.shutdown();
        if (isShowingNotification) {
            notificationManager.cancel(notificationId);
            isShowingNotification = false;
        }
        if (activity == null) return;

        postToUi(
                activity,
                () -> {
                    activity.onBuildControllerFinished(this);
                    updateRunButton(activity, false);
                    activity.updateBottomMenu();
                    activity.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                });
    }

    boolean isFinished() {
        return isBuildFinished;
    }

    boolean isCanceled() {
        return canceled;
    }

    public void cancelBuild() {
        canceled = true;
        onProgress(
                Helper.getResString(R.string.build_progress_canceling_build),
                BuildStage.INDETERMINATE);
        if (isShowingNotification) {
            notificationManager.cancel(notificationId);
            isShowingNotification = false;
        }
        DesignActivity activity = getActivity();
        if (activity != null) {
            postToUi(
                    activity,
                    () ->
                            activity.getWindow()
                                    .clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON));
        }
    }

    private boolean hasNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            DesignActivity activity = getActivity();
            return activity != null
                    && ContextCompat.checkSelfPermission(
                                    activity, Manifest.permission.POST_NOTIFICATIONS)
                            == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    private void maybeShowNotification() {
        DesignActivity activity = getActivity();
        if (activity == null) return;
        if (!hasNotificationPermission()) return;

        if (!isShowingNotification) {
            createNotificationChannelIfNeeded();

            NotificationCompat.Builder builder =
                    new NotificationCompat.Builder(activity, CHANNEL_ID)
                            .setSmallIcon(R.drawable.ic_mtrl_code)
                            .setContentTitle(
                                    Helper.getResString(R.string.notification_building_project))
                            .setContentText(
                                    Helper.getResString(R.string.notification_starting_build))
                            .setOngoing(true)
                            .setProgress(0, 0, true)
                            .addAction(
                                    R.drawable.ic_cancel_white_96dp,
                                    Helper.getResString(R.string.notification_cancel_build),
                                    getCancelPendingIntent());

            notificationManager.notify(notificationId, builder.build());
            isShowingNotification = true;
        }
    }

    private void updateNotification(String progress) {
        DesignActivity activity = getActivity();
        if (activity == null) return;
        if (!hasNotificationPermission()) return;

        NotificationCompat.Builder builder =
                new NotificationCompat.Builder(activity, CHANNEL_ID)
                        .setSmallIcon(R.drawable.ic_mtrl_code)
                        .setContentTitle(
                                Helper.getResString(R.string.notification_building_project))
                        .setContentText(progress)
                        .setOngoing(true)
                        .setProgress(0, 0, true)
                        .addAction(
                                R.drawable.ic_cancel_white_96dp,
                                Helper.getResString(R.string.notification_cancel_build),
                                getCancelPendingIntent());

        notificationManager.notify(notificationId, builder.build());
    }

    private PendingIntent getCancelPendingIntent() {
        DesignActivity activity = getActivity();
        if (activity == null) return null;

        Intent cancelIntent = new Intent(DesignBuildController.ACTION_CANCEL_BUILD);
        return PendingIntent.getBroadcast(
                activity,
                0,
                cancelIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void createNotificationChannelIfNeeded() {
        DesignActivity activity = getActivity();
        if (activity == null) return;

        CharSequence name = Helper.getResString(R.string.notification_channel_build);
        String description = Helper.getResString(R.string.notification_channel_build_description);
        int importance = NotificationManager.IMPORTANCE_LOW;
        NotificationChannel channel = new NotificationChannel(CHANNEL_ID, name, importance);
        channel.setDescription(description);
        notificationManager.createNotificationChannel(channel);
    }

    private void postToUi(DesignActivity activity, Runnable action) {
        if (activity == null || action == null) {
            return;
        }
        TaskHost.of(activity).postToUi(action);
    }

    private void updateRunButton(DesignActivity activity, boolean isRunning) {
        Context context = activity;
        MaterialButton btnRun = activity.findViewById(R.id.btn_run);
        MaterialButton btnOptions = activity.findViewById(R.id.btn_options);
        LinearLayout progressContainer = activity.findViewById(R.id.progress_container);
        btnRun.setBackgroundTintList(
                ColorStateList.valueOf(
                        ThemeUtils.getColor(
                                context,
                                isRunning ? R.attr.colorErrorContainer : R.attr.colorPrimary)));
        btnRun.setIcon(
                ContextCompat.getDrawable(
                        context, isRunning ? R.drawable.ic_mtrl_stop : R.drawable.ic_mtrl_run));
        btnRun.setIconTint(
                ColorStateList.valueOf(
                        ThemeUtils.getColor(
                                context,
                                isRunning
                                        ? R.attr.colorOnErrorContainer
                                        : R.attr.colorSurfaceContainerLowest)));
        btnRun.setTextColor(
                ColorStateList.valueOf(
                        ThemeUtils.getColor(
                                context,
                                isRunning
                                        ? R.attr.colorOnErrorContainer
                                        : R.attr.colorSurfaceContainerLowest)));
        btnRun.setText(Helper.getResString(isRunning ? R.string.design_stop : R.string.design_run));
        btnOptions.setEnabled(!isRunning);
        progressContainer.setVisibility(isRunning ? View.VISIBLE : View.GONE);
    }
}
