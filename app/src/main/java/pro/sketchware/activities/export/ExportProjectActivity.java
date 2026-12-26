package pro.sketchware.activities.export;

import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.appcompat.widget.Toolbar;
import androidx.core.content.FileProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashMap;
import java.util.concurrent.ExecutorService;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.build.BuildProgressReceiver;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.build.ProjectFilePaths.ExportType;
import pro.sketchware.core.build.compiler.AppBundleCompiler;
import pro.sketchware.core.build.compiler.KotlinCompilerBridge;
import pro.sketchware.core.codegen.GradleLocalLibraries;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.project.LibraryManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectFileManager;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.StringfogHandler;
import pro.sketchware.core.resources.GradleResourceStyles;
import pro.sketchware.core.validation.VersionCodeValidator;
import pro.sketchware.third_party.kellinwood.security.zipsigner.optional.LoadKeystoreException;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.MapValueHelper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.io.ZipUtil;

public class ExportProjectActivity extends BaseAppCompatActivity {

    /** /sdcard/sketchware/export_src */
    private String export_src_full_path;

    private String export_src_filename;
    private String sc_id;
    private HashMap<String, Object> sc_metadata = null;
    private ProjectFilePaths project_metadata = null;
    private BuildingAsyncTask currentBuildingTask;

    private Button sign_apk_button;
    private Button export_aab_button;
    private Button export_source_button;
    private TextView sign_apk_output_path;
    private Button export_source_send_button;
    private LinearLayout sign_apk_output_stage;
    private TextView export_source_output_path;
    private LinearLayout export_source_output_stage;
    private com.airbnb.lottie.LottieAnimationView sign_apk_loading_anim;
    private com.airbnb.lottie.LottieAnimationView export_source_loading_anim;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.export_project);

        ImageView sign_apk_ic = findViewById(R.id.sign_apk_ic);
        ImageView export_aab_ic = findViewById(R.id.export_aab_ic);
        TextView sign_apk_title = findViewById(R.id.sign_apk_title);
        sign_apk_button = findViewById(R.id.sign_apk_button);
        ImageView export_source_ic = findViewById(R.id.export_source_ic);
        TextView export_aab_title = findViewById(R.id.export_aab_title);
        export_aab_button = findViewById(R.id.export_aab_button);
        TextView export_source_title = findViewById(R.id.export_source_title);
        sign_apk_output_path = findViewById(R.id.sign_apk_output_path);
        export_source_button = findViewById(R.id.export_source_button);
        sign_apk_output_stage = findViewById(R.id.sign_apk_output_stage);
        sign_apk_loading_anim = findViewById(R.id.sign_apk_loading_anim);
        export_source_output_path = findViewById(R.id.export_source_output_path);
        export_source_send_button = findViewById(R.id.export_source_send_button);
        export_source_output_stage = findViewById(R.id.export_source_output_stage);
        export_source_loading_anim = findViewById(R.id.export_source_loading_anim);

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        findViewById(R.id.layout_main_logo).setVisibility(View.GONE);
        getSupportActionBar()
                .setTitle(Helper.getResString(R.string.myprojects_export_project_actionbar_title));
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));

        if (savedInstanceState == null) {
            sc_id = getIntent().getStringExtra("sc_id");
        } else {
            sc_id = savedInstanceState.getString("sc_id");
        }

        sc_metadata = ProjectListManager.getProjectById(sc_id);
        if (sc_metadata == null) {
            SketchwareUtil.toast(getString(R.string.project_load_failed_title));
            finish();
            return;
        }
        project_metadata =
                new ProjectFilePaths(
                        getApplicationContext(), SketchwarePaths.getMyscPath(sc_id), sc_metadata);

        export_src_full_path = SketchwarePaths.getSketchwarePath() + File.separator + "export_src";
        initializeSignApkViews();
        initializeExportSrcViews();
        initializeAppBundleExportViews();
    }

    @Override
    public void onDestroy() {
        if (currentBuildingTask != null) {
            currentBuildingTask.cancelBuild();
            currentBuildingTask = null;
        }
        dismissProgressDialog();
        super.onDestroy();
        if (sign_apk_loading_anim.isAnimating()) {
            sign_apk_loading_anim.cancelAnimation();
        }
        if (export_source_loading_anim.isAnimating()) {
            export_source_loading_anim.cancelAnimation();
        }
    }

    @Override
    public void onSaveInstanceState(Bundle savedInstanceState) {
        savedInstanceState.putString("sc_id", sc_id);
        super.onSaveInstanceState(savedInstanceState);
    }

    private void showSignedApkOutput(Path output) {
        sign_apk_output_stage.setVisibility(View.VISIBLE);
        sign_apk_button.setVisibility(View.GONE);
        if (sign_apk_loading_anim.isAnimating()) {
            sign_apk_loading_anim.cancelAnimation();
        }
        sign_apk_loading_anim.setVisibility(View.GONE);
        sign_apk_output_path.setText(
                SketchwarePaths.toExternalStorageRelativePath(output.toString()));
        SketchwareUtil.toast(Helper.getResString(R.string.sign_apk_title_export_apk_file));
    }

    private void showBundleOutput(Path output) {
        new MaterialAlertDialogBuilder(this)
                .setIcon(R.drawable.open_box_48)
                .setTitle(R.string.export_aab_finished_title)
                .setMessage(getString(R.string.export_aab_finished_message, output.getFileName()))
                .setPositiveButton(R.string.common_word_ok, null)
                .show();
    }

    static final class ExportData {
        private final ProjectFileManager files;
        private final ResourceManager resources;
        private final ProjectDataStore data;
        private final LibraryManager libraries;

        ExportData(String projectId) throws IOException {
            files = new ProjectFileManager(projectId);
            files.loadFromData();
            checkRead("file", files.getLoadFailure());
            resources = new ResourceManager(projectId);
            resources.loadFromData();
            checkRead("resource", resources.getLoadFailure());
            data = new ProjectDataStore(projectId);
            data.loadViewFromData();
            checkRead("view", data.getLoadFailure());
            data.loadLogicFromData();
            checkRead("logic", data.getLoadFailure());
            libraries = new LibraryManager(projectId);
            libraries.loadFromData();
            checkRead("library", libraries.getLoadFailure());
        }

        private static void checkRead(String name, IOException error) throws IOException {
            if (error != null) {
                throw new IOException("Failed to read project metadata: " + name, error);
            }
        }

        void copyResources(ProjectFilePaths project) throws IOException {
            resources.copyImagesToDir(project.resDirectoryPath + File.separator + "drawable-xhdpi");
            resources.copySoundsToDir(project.importedSoundsPath);
            resources.copyFontsToDir(project.fontsPath);
        }

        void generateFiles(ProjectBuilder builder, ExportType type) {
            var project = builder.projectFilePaths;
            project.initializeMetadata(libraries, files, data, type);
            builder.buildBuiltInLibraryInformation();
            project.generateProjectFiles(
                    files, data, libraries, builder.getBuiltInLibraryManager());
        }
    }

    private String exportSrc() throws IOException {
        var project = new ExportData(sc_id);
        FileUtil.deleteFile(project_metadata.projectMyscPath);

        /* Extract project type template */
        project_metadata.extractAssetsToRes(
                getApplicationContext(),
                SketchwarePaths.getResourceZipPath(
                        VersionCodeValidator.isValid(sc_id) ? "600" : sc_id));

        /* Start generating project files */
        project.generateFiles(
                new ProjectBuilder(this, project_metadata), ExportType.ANDROID_STUDIO);
        project_metadata.copyProjectIcon(sc_metadata);
        project_metadata.deleteValuesV21Directory();
        project.copyResources(project_metadata);
        project_metadata.cleanBuildCache();

        /* It makes no sense that those methods aren't static */
        File pathJava = new File(SketchwarePaths.getProjectJavaPath(sc_id));
        File pathResources = new File(SketchwarePaths.getProjectResourcePath(sc_id));
        File pathAssets = new File(SketchwarePaths.getProjectAssetsPath(sc_id));
        File pathNativeLibraries = new File(SketchwarePaths.getProjectNativeLibsPath(sc_id));

        if (pathJava.exists()) {
            FileUtil.copyDirectory(
                    pathJava,
                    new File(
                            project_metadata.javaFilesPath
                                    + File.separator
                                    + project_metadata.packageNameAsFolders));
        }
        if (pathResources.exists()) {
            GradleResourceStyles.copyResources(
                    pathResources, new File(project_metadata.resDirectoryPath));
        }
        String pathProguard = SketchwarePaths.getProjectProguardRulesPath(sc_id);
        if (FileUtil.isExistFile(pathProguard)) {
            FileUtil.copyFile(pathProguard, project_metadata.proguardFilePath);
        }
        if (pathAssets.exists()) {
            FileUtil.copyDirectory(pathAssets, new File(project_metadata.assetsPath));
        }
        if (pathNativeLibraries.exists()) {
            FileUtil.copyDirectory(
                    pathNativeLibraries, new File(project_metadata.generatedFilesPath, "jniLibs"));
        }

        Path libs = new File(project_metadata.appDirectoryPath, "libs").toPath();
        GradleLocalLibraries.copyAars(project_metadata.sc_id, libs);
        GradleLocalLibraries.copyYouTubePlayer(getAssets(), project_metadata.buildConfig, libs);
        String exportedFilename = MapValueHelper.getString(sc_metadata, "my_ws_name") + ".zip";

        Path exportFile =
                Paths.get(SketchwarePaths.getSketchwarePath(), "export_src", exportedFilename);
        ZipUtil.zipDirectory(Paths.get(project_metadata.projectMyscPath), exportFile);
        project_metadata.prepareBuildDirectories();
        return exportedFilename;
    }

    private void initializeAppBundleExportViews() {
        export_aab_button.setOnClickListener(
                view -> {
                    MaterialAlertDialogBuilder confirmationDialog =
                            new MaterialAlertDialogBuilder(this);
                    confirmationDialog.setTitle(
                            Helper.getResString(R.string.export_title_important_note));
                    confirmationDialog.setMessage(
                            Helper.getResString(R.string.export_aab_sign_note));
                    confirmationDialog.setIcon(R.drawable.ic_mtrl_info);

                    confirmationDialog.setPositiveButton(
                            Helper.getResString(R.string.export_btn_understood),
                            (v, which) -> {
                                showAabSigningDialog();
                                v.dismiss();
                            });
                    confirmationDialog.show();
                });
    }

    private void showAabSigningDialog() {
        GetKeyStoreCredentialsDialog credentialsDialog =
                new GetKeyStoreCredentialsDialog(
                        this,
                        R.drawable.ic_mtrl_key,
                        Helper.getResString(R.string.export_aab_sign_dialog_title),
                        Helper.getResString(R.string.export_aab_sign_dialog_desc));
        credentialsDialog.setListener(credentials -> startBuild(ExportType.AAB, credentials));
        credentialsDialog.show();
    }

    /** Initialize Export to Android Studio views */
    private void initializeExportSrcViews() {
        export_source_loading_anim.setVisibility(View.GONE);
        export_source_output_stage.setVisibility(View.GONE);
        export_source_button.setOnClickListener(
                v -> {
                    export_source_button.setVisibility(View.GONE);
                    export_source_output_stage.setVisibility(View.GONE);
                    export_source_loading_anim.setVisibility(View.VISIBLE);
                    export_source_loading_anim.playAnimation();
                    BackgroundTasks.callIo(
                            TaskHost.of(this),
                            "ExportProjectActivity",
                            this::exportSrc,
                            this::initializeAfterExportedSourceViews,
                            error -> {
                                Log.e("ExportProjectActivity", "Failed to export source", error);
                                SketchwareUtil.showAnErrorOccurredDialog(
                                        this, Log.getStackTraceString(error));
                                export_source_output_stage.setVisibility(View.GONE);
                                if (export_source_loading_anim.isAnimating()) {
                                    export_source_loading_anim.cancelAnimation();
                                }
                                export_source_loading_anim.setVisibility(View.GONE);
                                export_source_button.setVisibility(View.VISIBLE);
                            });
                });
        export_source_send_button.setOnClickListener(v -> shareExportedSourceCode());
    }

    /** Initialize APK Export views */
    private void initializeSignApkViews() {
        sign_apk_loading_anim.setVisibility(View.GONE);
        sign_apk_output_stage.setVisibility(View.GONE);

        sign_apk_button.setOnClickListener(
                view -> {
                    MaterialAlertDialogBuilder confirmationDialog =
                            new MaterialAlertDialogBuilder(this);
                    confirmationDialog.setTitle(
                            Helper.getResString(R.string.export_title_important_note));
                    confirmationDialog.setMessage(
                            Helper.getResString(R.string.export_apk_sign_note));
                    confirmationDialog.setIcon(R.drawable.ic_mtrl_info);

                    confirmationDialog.setPositiveButton(
                            Helper.getResString(R.string.export_btn_understood),
                            (v, which) -> {
                                showApkSigningDialog();
                                v.dismiss();
                            });
                    confirmationDialog.show();
                });
    }

    private void showApkSigningDialog() {
        GetKeyStoreCredentialsDialog credentialsDialog =
                new GetKeyStoreCredentialsDialog(
                        this,
                        R.drawable.ic_mtrl_key,
                        Helper.getResString(R.string.export_apk_sign_dialog_title),
                        Helper.getResString(R.string.export_apk_sign_dialog_desc));
        credentialsDialog.setListener(
                credentials -> {
                    sign_apk_button.setVisibility(View.GONE);
                    sign_apk_output_stage.setVisibility(View.GONE);
                    sign_apk_loading_anim.setVisibility(View.VISIBLE);
                    sign_apk_loading_anim.playAnimation();

                    startBuild(ExportType.SIGN_APP, credentials);
                });
        credentialsDialog.show();
    }

    private void startBuild(ExportType type, GetKeyStoreCredentialsDialog.Credentials credentials) {
        currentBuildingTask = new BuildingAsyncTask(this, new PackageExport(type, credentials));
        currentBuildingTask.execute();
    }

    private void shareExportedSourceCode() {
        if (!export_src_filename.isEmpty()) {
            Intent intent = new Intent(Intent.ACTION_SEND);
            intent.setType("plain/text");
            intent.putExtra(
                    Intent.EXTRA_SUBJECT,
                    Helper.getResString(
                            R.string.myprojects_export_src_title_email_subject,
                            export_src_filename));
            intent.putExtra(
                    Intent.EXTRA_TEXT,
                    Helper.getResString(
                            R.string.myprojects_export_src_title_email_body, export_src_filename));
            String filePath = export_src_full_path + File.separator + export_src_filename;
            intent.putExtra(
                    Intent.EXTRA_STREAM,
                    FileProvider.getUriForFile(
                            getApplicationContext(),
                            getApplicationContext().getPackageName() + ".provider",
                            new File(filePath)));
            intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            intent.addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
            startActivity(
                    Intent.createChooser(
                            intent,
                            Helper.getResString(
                                    R.string.myprojects_export_src_chooser_title_email)));
        }
    }

    /** Set content of exported source views */
    private void initializeAfterExportedSourceViews(String exportedSrcFilename) {
        export_src_filename = exportedSrcFilename;
        export_source_loading_anim.cancelAnimation();
        export_source_loading_anim.setVisibility(View.GONE);
        export_source_output_stage.setVisibility(View.VISIBLE);
        export_source_output_path.setText(
                SketchwarePaths.toExternalStorageRelativePath(export_src_full_path)
                        + File.separator
                        + export_src_filename);
    }

    private static class BuildingAsyncTask
            implements DialogInterface.OnCancelListener, BuildProgressReceiver {
        private final WeakReference<ExportProjectActivity> activity;
        private final TaskHost taskHost;
        private final ProjectFilePaths project_metadata;
        private final PackageExport export;
        private Path output;
        private final ExecutorService executorService =
                BackgroundTasks.createSingleThreadExecutor("ExportBuild");

        private volatile boolean canceled = false;
        private volatile boolean failed = false;
        private String errorMessage;

        BuildingAsyncTask(ExportProjectActivity exportProjectActivity, PackageExport export) {
            this.export = export;
            activity = new WeakReference<>(exportProjectActivity);
            taskHost = TaskHost.of(exportProjectActivity);
            project_metadata = exportProjectActivity.project_metadata;
            // Make a simple ProgressDialog show and set its OnCancelListener
            exportProjectActivity.showProgressDialogWithCancel(
                    (DialogInterface.OnCancelListener) this);
            // Allow user to use back button
            exportProjectActivity.progressDialog.setCancelable(false);
        }

        public void execute() {
            onPreExecute();
            executorService.execute(
                    () -> {
                        try {
                            doWork();
                        } finally {
                            onPostExecute();
                        }
                    });
        }

        private void onPostExecute() {
            executorService.shutdown();
            var act = activity.get();
            if (!isActivityAlive(act)) {
                return;
            }
            postToUi(
                    act,
                    () -> {
                        act.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                        act.dismissProgressDialog();
                        if (failed || canceled) {
                            if (export.type == ExportType.SIGN_APP) {
                                act.sign_apk_loading_anim.cancelAnimation();
                                act.sign_apk_loading_anim.setVisibility(View.GONE);
                                act.sign_apk_button.setVisibility(View.VISIBLE);
                            }
                            if (failed) SketchwareUtil.showAnErrorOccurredDialog(act, errorMessage);
                        } else if (export.type == ExportType.SIGN_APP) {
                            act.showSignedApkOutput(output);
                        } else {
                            act.showBundleOutput(output);
                        }
                        if (act.currentBuildingTask == this) {
                            act.currentBuildingTask = null;
                        }
                    });
        }

        private void publishProgress(String progress) {
            onProgressUpdate(progress);
        }

        /** BaseAsyncTask's doWork() - runs in background thread */
        public void doWork() {
            if (canceled) {
                return;
            }

            var act = activity.get();
            if (act == null) {
                canceled = true;
                return;
            }
            var context = act.getApplicationContext();
            String sc_id = act.sc_id;

            try {
                publishProgress(Helper.getResString(R.string.design_run_title_ready_to_build));
                var project = new ExportData(sc_id);
                if (canceled) {
                    return;
                }
                publishProgress(Helper.getResString(R.string.build_progress_deleting_temp));
                FileUtil.deleteFile(project_metadata.projectMyscPath);
                project_metadata.createBuildDirectories(context);
                if (canceled) {
                    return;
                }
                project_metadata.extractAssetsToRes(
                        context, SketchwarePaths.getResourceZipPath("600"));
                if (canceled) {
                    return;
                }
                project_metadata.copyProjectIcon(project_metadata.metadata);
                project_metadata.deleteValuesV21Directory();
                project.copyResources(project_metadata);

                ProjectBuilder builder = new ProjectBuilder(this, context, project_metadata);
                boolean buildingAppBundle = export.type == ExportType.AAB;
                builder.setBuildAppBundle(buildingAppBundle);

                project.generateFiles(builder, export.type);
                if (canceled) {
                    return;
                }

                /* Check AAPT/AAPT2 */
                publishProgress(Helper.getResString(R.string.build_progress_extracting_aapt2));
                builder.maybeExtractAapt2();
                if (canceled) {
                    return;
                }

                /* Check built-in libraries */
                publishProgress(Helper.getResString(R.string.build_progress_extracting_libraries));
                BuiltInLibraries.extractCompileAssets(this);
                if (canceled) {
                    return;
                }

                builder.buildBuiltInLibraryInformation();

                publishProgress(Helper.getResString(R.string.build_progress_aapt2_running));
                builder.compileResources();
                if (canceled) {
                    return;
                }

                KotlinCompilerBridge.compileKotlinCodeIfPossible(this, builder);
                if (canceled) {
                    return;
                }

                publishProgress(Helper.getResString(R.string.build_progress_java_compiling));
                builder.compileJavaCode();
                if (canceled) {
                    return;
                }

                /* Encrypt Strings in classes if enabled */
                StringfogHandler stringfogHandler = new StringfogHandler(project_metadata.sc_id);
                stringfogHandler.start(this, builder);
                if (canceled) {
                    return;
                }

                /* Obfuscate classes if enabled */
                builder.proguard.start(this, builder);
                if (canceled) {
                    return;
                }

                /* Create DEX file(s) */
                publishProgress(builder.getDxRunningText());
                builder.createDexFilesFromClasses();
                if (canceled) {
                    return;
                }

                /* Merge DEX file(s) with libraries' dexes */
                publishProgress(Helper.getResString(R.string.build_progress_merging_dex));
                builder.getDexFilesReady();
                if (canceled) {
                    return;
                }

                Path input;
                if (buildingAppBundle) {
                    AppBundleCompiler compiler = new AppBundleCompiler(builder);
                    publishProgress(Helper.getResString(R.string.build_progress_creating_module));
                    compiler.createModuleMainArchive();
                    publishProgress(Helper.getResString(R.string.build_progress_building_bundle));
                    compiler.buildBundle();

                    input =
                            AppBundleCompiler.getDefaultAppBundleOutputFile(project_metadata)
                                    .toPath();
                    publishProgress(Helper.getResString(R.string.build_progress_signing_bundle));
                } else {
                    publishProgress(Helper.getResString(R.string.build_progress_building_apk));
                    builder.buildApk();
                    if (canceled) {
                        return;
                    }

                    publishProgress(Helper.getResString(R.string.build_progress_aligning_apk));
                    builder.runZipalign(
                            builder.projectFilePaths.unsignedUnalignedApkPath,
                            builder.projectFilePaths.unsignedAlignedApkPath);
                    if (canceled) {
                        return;
                    }

                    publishProgress(Helper.getResString(R.string.build_progress_signing_apk));
                    input = Paths.get(project_metadata.unsignedAlignedApkPath);
                }
                if (!canceled) {
                    output = export.write(input, project_metadata.projectName, () -> canceled);
                }
            } catch (Throwable throwable) {
                failed = true;
                if (throwable instanceof LoadKeystoreException
                        && "Incorrect password, or integrity check failed."
                                .equals(throwable.getMessage())) {
                    errorMessage = Helper.getResString(R.string.export_keystore_invalid);
                } else {
                    Log.e("AppExporter", throwable.getMessage(), throwable);
                    errorMessage = Log.getStackTraceString(throwable);
                }

                cancelBuild();
            }
        }

        @Override
        public void onCancel(DialogInterface dialog) {
            var act = activity.get();
            if (!isActivityAlive(act)) return;
            if (!act.progressDialog.isCancelable()) {
                act.progressDialog.setCancelable(true);
                act.showProgressDialogWithCancel((DialogInterface.OnCancelListener) this);
                publishProgress(Helper.getResString(R.string.build_progress_canceling));
                canceled = true;
            }
        }

        public void onPreExecute() {
            var act = activity.get();
            if (!isActivityAlive(act)) return;
            act.getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }

        public void onProgressUpdate(String... strArr) {
            // Update the ProgressDialog's text
            var act = activity.get();
            if (!isActivityAlive(act)) return;
            postToUi(act, () -> act.setProgressMessage(strArr[0]));
        }

        public void cancelBuild() {
            canceled = true;
        }

        private boolean isActivityAlive(ExportProjectActivity activity) {
            return activity != null && taskHost.isAlive();
        }

        private void postToUi(ExportProjectActivity activity, Runnable action) {
            if (activity == null || action == null) {
                return;
            }
            taskHost.postToUi(action);
        }

        @Override
        public void onProgress(String progress, int step) {
            publishProgress(progress);
        }
    }
}
