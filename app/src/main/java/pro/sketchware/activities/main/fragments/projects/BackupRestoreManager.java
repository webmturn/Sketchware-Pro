package pro.sketchware.activities.main.fragments.projects;

import android.app.Activity;
import android.os.AsyncTask;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.DefaultLifecycleObserver;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleOwner;
import androidx.lifecycle.MutableLiveData;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import dev.pranav.filepicker.FilePickerCallback;
import dev.pranav.filepicker.FilePickerDialogFragment;
import dev.pranav.filepicker.FilePickerOptions;
import java.io.File;
import java.io.IOException;
import java.lang.ref.WeakReference;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import pro.sketchware.R;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.BackupArchiveInspector;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.settings.ApplicationSettings;
import pro.sketchware.databinding.ProgressMsgBoxBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;

public class BackupRestoreManager {

    private final Activity act;

    // Needed to refresh the project list after restoring
    private ProjectsFragment projectsFragment;

    private HashMap<Integer, Boolean> backupDialogStates;
    private MutableLiveData<List<ArchiveInspection>> inspectionResults;

    private record ArchiveInspection(String path, boolean libraries, String failure) {}

    public BackupRestoreManager(Activity act) {
        this.act = act;
    }

    public BackupRestoreManager(Activity act, ProjectsFragment projectsFragment) {
        this.act = act;
        this.projectsFragment = projectsFragment;
    }

    public static String getRestoreIntegratedLocalLibrariesMessage(
            boolean restoringMultipleBackups,
            int currentRestoringIndex,
            int totalAmountOfBackups,
            String filename) {
        if (!restoringMultipleBackups) {
            return Helper.getResString(R.string.backup_restore_local_libs_single);
        } else {
            return String.format(
                    Helper.getResString(R.string.backup_restore_local_libs_multi),
                    filename,
                    currentRestoringIndex + 1,
                    totalAmountOfBackups);
        }
    }

    public void backup(String sc_id, String project_name) {
        final String localLibrariesTag = "local libraries";
        final String customBlocksTag = "Custom Blocks";
        backupDialogStates = new HashMap<>();
        backupDialogStates.put(0, false);
        backupDialogStates.put(1, false);

        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(act);
        dialog.setIcon(R.drawable.ic_backup);
        dialog.setTitle(R.string.backup_title_options);

        LinearLayout checkboxContainer = new LinearLayout(act);
        checkboxContainer.setOrientation(LinearLayout.VERTICAL);
        checkboxContainer.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT));
        int dip = SketchwareUtil.dpToPx(8);
        checkboxContainer.setPadding(dip, dip, dip, dip);

        CompoundButton.OnCheckedChangeListener listener =
                (buttonView, isChecked) -> {
                    int index;
                    Object tag = buttonView.getTag();
                    if (tag instanceof String) {
                        switch ((String) tag) {
                            case localLibrariesTag:
                                index = 0;
                                break;

                            case customBlocksTag:
                                index = 1;
                                break;

                            default:
                                return;
                        }
                        backupDialogStates.put(index, isChecked);
                    }
                };

        CheckBox includeLocalLibraries = new CheckBox(act);
        includeLocalLibraries.setTag(localLibrariesTag);
        includeLocalLibraries.setText(R.string.backup_include_local_libs);
        includeLocalLibraries.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        includeLocalLibraries.setOnCheckedChangeListener(listener);
        checkboxContainer.addView(includeLocalLibraries);

        CheckBox includeUsedCustomBlocks = new CheckBox(act);
        includeUsedCustomBlocks.setTag(customBlocksTag);
        includeUsedCustomBlocks.setText(R.string.backup_include_custom_blocks);
        includeUsedCustomBlocks.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT));
        includeUsedCustomBlocks.setOnCheckedChangeListener(listener);
        checkboxContainer.addView(includeUsedCustomBlocks);

        dialog.setView(checkboxContainer);
        dialog.setPositiveButton(
                R.string.backup_button_back_up,
                (v, which) -> {
                    v.dismiss();
                    doBackup(sc_id, project_name);
                });
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }

    private void doBackup(String sc_id, String project_name) {
        new BackupAsyncTask(new WeakReference<>(act), sc_id, project_name, backupDialogStates)
                .execute("");
    }

    /*** Restore ***/

    public void restore() {
        FilePickerOptions options = new FilePickerOptions();
        options.setMultipleSelection(true);
        options.setExtensions(new String[] {BackupFactory.EXTENSION});
        options.setTitle(
                String.format(
                        Helper.getResString(R.string.backup_select_to_restore),
                        BackupFactory.EXTENSION));

        String lastDir = ApplicationSettings.getLastRestoreDirectory();
        if (!lastDir.isEmpty() && new File(lastDir).isDirectory()) {
            options.setInitialDirectory(lastDir);
        }

        FilePickerCallback callback =
                new FilePickerCallback() {
                    @Override
                    public void onFilesSelected(@NotNull List<? extends File> files) {
                        if (act.isFinishing()
                                || act.isDestroyed()
                                || projectsFragment.getView() == null) return;
                        if (!files.isEmpty()) {
                            File parent = files.get(0).getParentFile();
                            if (parent != null) {
                                ApplicationSettings.setLastRestoreDirectory(
                                        parent.getAbsolutePath());
                            }
                        }
                        inspectAndRestore(files, false);
                    }
                };

        new FilePickerDialogFragment(options, callback)
                .show(projectsFragment.getChildFragmentManager(), "file_picker");
    }

    public void inspectAndRestore(List<? extends File> files, boolean restoreLibrariesIfAbsent) {
        inspectAndRestore(files, restoreLibrariesIfAbsent, null);
    }

    /** Takes ownership of the cache copy produced by SingleCopyTask. */
    public void restoreImportedBackup(File copy) {
        File directory = copy.getParentFile();
        if (directory == null
                || !act.getCacheDir().equals(directory.getParentFile())
                || !directory.getName().startsWith(SingleCopyTask.CACHE_DIRECTORY_PREFIX)) {
            throw new IllegalArgumentException("Expected a cached backup import");
        }
        inspectAndRestore(List.of(copy), true, new ImportedBackup(copy, TaskHost.of(act)));
    }

    private void inspectAndRestore(
            List<? extends File> files, boolean restoreLibrariesIfAbsent, ImportedBackup imported) {
        Runnable discard = imported == null ? () -> {} : imported::discard;
        View sourceView = projectsFragment == null ? null : projectsFragment.getView();
        if (files.isEmpty()
                || !canPresentRestore(sourceView)
                || !(act instanceof LifecycleOwner activityOwner)
                || (inspectionResults != null && inspectionResults.getValue() == null)) {
            discard.run();
            return;
        }
        LifecycleOwner owner =
                projectsFragment == null ? activityOwner : projectsFragment.getViewLifecycleOwner();
        Lifecycle lifecycle = owner.getLifecycle();
        if (lifecycle.getCurrentState() == Lifecycle.State.DESTROYED) {
            discard.run();
            return;
        }
        List<File> selected = List.copyOf(files);
        MutableLiveData<List<ArchiveInspection>> results = new MutableLiveData<>();
        inspectionResults = results;
        DefaultLifecycleObserver cleanupInspection =
                new DefaultLifecycleObserver() {
                    @Override
                    public void onDestroy(@NotNull LifecycleOwner destroyed) {
                        // The worker still owns the copy if it hasn't finished reading the archive.
                        if (results.getValue() != null) discard.run();
                    }
                };
        if (imported != null) lifecycle.addObserver(cleanupInspection);
        AlertDialog progress =
                new MaterialAlertDialogBuilder(act)
                        .setTitle(R.string.common_word_please_wait)
                        .setMessage(Helper.getResString(R.string.common_message_loading))
                        .setCancelable(false)
                        .create();
        dismissWithOwner(progress, owner, null);
        progress.show();
        results.observe(
                owner,
                inspected -> {
                    results.removeObservers(owner);
                    if (imported != null) lifecycle.removeObserver(cleanupInspection);
                    progress.dismiss();
                    if (!canPresentRestore(sourceView)) {
                        discard.run();
                        return;
                    }
                    for (int i = 0; i < inspected.size(); i++) {
                        ArchiveInspection archive = inspected.get(i);
                        if (archive.failure() != null) {
                            discard.run();
                            SketchwareUtil.toastError(
                                    Helper.getResString(
                                            R.string.backup_error_restore, archive.failure()),
                                    Toast.LENGTH_LONG);
                        } else if (archive.libraries()) {
                            AlertDialog question =
                                    new MaterialAlertDialogBuilder(act)
                                            .setTitle(R.string.common_word_warning)
                                            .setMessage(
                                                    getRestoreIntegratedLocalLibrariesMessage(
                                                            inspected.size() > 1,
                                                            i,
                                                            inspected.size(),
                                                            FileUtil.getFileNameNoExtension(
                                                                    archive.path())))
                                            .setPositiveButton(
                                                    R.string.backup_button_copy_libs,
                                                    (dialog, which) -> {
                                                        if (canPresentRestore(sourceView))
                                                            restoreArchive(
                                                                    archive.path(), true, imported);
                                                    })
                                            .setNegativeButton(
                                                    R.string.backup_button_dont_copy_libs,
                                                    (dialog, which) -> {
                                                        if (canPresentRestore(sourceView))
                                                            restoreArchive(
                                                                    archive.path(),
                                                                    false,
                                                                    imported);
                                                    })
                                            .setNeutralButton(R.string.common_word_cancel, null)
                                            .create();
                            dismissWithOwner(question, owner, discard);
                            question.show();
                        } else {
                            restoreArchive(archive.path(), restoreLibrariesIfAbsent, imported);
                        }
                    }
                });
        BackgroundTasks.runIo(
                TaskHost.of(act),
                "BackupInspection",
                () -> {
                    List<ArchiveInspection> inspected = inspectArchives(selected);
                    if (imported == null) {
                        results.postValue(inspected);
                        return;
                    }
                    BackgroundTasks.postMain(
                            () -> {
                                if (lifecycle.getCurrentState() == Lifecycle.State.DESTROYED) {
                                    discard.run();
                                }
                                results.setValue(inspected);
                            });
                },
                null,
                null);
    }

    private boolean canPresentRestore(View sourceView) {
        return !act.isFinishing()
                && !act.isDestroyed()
                && (projectsFragment == null
                        || (sourceView != null
                                && projectsFragment.isAdded()
                                && projectsFragment.getActivity() == act
                                && projectsFragment.getView() == sourceView));
    }

    private static List<ArchiveInspection> inspectArchives(List<File> files) {
        ArrayList<ArchiveInspection> inspected = new ArrayList<>();
        for (File file : files) {
            String path = file.getPath();
            try {
                path = file.getAbsolutePath();
                inspected.add(
                        new ArchiveInspection(
                                path,
                                BackupArchiveInspector.containsEntry(file, "local_libs"),
                                null));
            } catch (Exception e) {
                LogUtil.e("BackupInspection", "Failed to inspect " + file.getName(), e);
                inspected.add(
                        new ArchiveInspection(path, false, file.getName() + ": " + e.getMessage()));
            }
        }
        return List.copyOf(inspected);
    }

    private static void dismissWithOwner(
            AlertDialog dialog, LifecycleOwner owner, Runnable afterDismiss) {
        DefaultLifecycleObserver cleanup =
                new DefaultLifecycleObserver() {
                    @Override
                    public void onDestroy(@NotNull LifecycleOwner destroyed) {
                        dialog.dismiss();
                    }
                };
        owner.getLifecycle().addObserver(cleanup);
        dialog.setOnDismissListener(
                ignored -> {
                    owner.getLifecycle().removeObserver(cleanup);
                    if (afterDismiss != null) afterDismiss.run();
                });
    }

    public void doRestore(String file, boolean restoreLocalLibs) {
        startRestore(file, restoreLocalLibs, null);
    }

    private void restoreArchive(String file, boolean restoreLocalLibs, ImportedBackup imported) {
        if (imported == null) {
            doRestore(file, restoreLocalLibs);
        } else {
            File copy = imported.take();
            if (copy != null) startRestore(file, restoreLocalLibs, copy);
        }
    }

    private void startRestore(String file, boolean restoreLocalLibs, File importedCopy) {
        new RestoreAsyncTask(
                        new WeakReference<>(act),
                        file,
                        restoreLocalLibs,
                        projectsFragment,
                        importedCopy)
                .execute("");
    }

    private static void deleteImportedCopy(File copy) {
        try {
            Files.deleteIfExists(copy.toPath());
            Files.deleteIfExists(copy.getParentFile().toPath());
        } catch (IOException | SecurityException e) {
            LogUtil.e("BackupRestore", "Failed to delete imported copy " + copy.getName(), e);
        }
    }

    private static final class ImportedBackup {
        private final TaskHost host;
        private File copy;

        ImportedBackup(File copy, TaskHost host) {
            this.copy = copy;
            this.host = host;
        }

        File take() {
            File file = copy;
            copy = null;
            return file;
        }

        void discard() {
            File file = take();
            if (file != null) {
                BackgroundTasks.runIo(
                        host, "BackupRestore", () -> deleteImportedCopy(file), null, null);
            }
        }
    }

    private static class BackupAsyncTask extends AsyncTask<String, Integer, String> {

        private final String sc_id;
        private final String project_name;
        private final HashMap<Integer, Boolean> options;
        private final WeakReference<Activity> activityWeakReference;
        private BackupFactory backupFactory;
        private AlertDialog dlg;

        BackupAsyncTask(
                WeakReference<Activity> activityWeakReference,
                String sc_id,
                String project_name,
                HashMap<Integer, Boolean> options) {
            this.activityWeakReference = activityWeakReference;
            this.sc_id = sc_id;
            this.project_name = project_name;
            this.options = options;
        }

        @Override
        protected void onPreExecute() {
            var act = activityWeakReference.get();
            if (act == null) return;
            ProgressMsgBoxBinding loadingDialogBinding =
                    ProgressMsgBoxBinding.inflate(LayoutInflater.from(act));
            loadingDialogBinding.tvProgress.setText(R.string.backup_msg_creating);
            dlg =
                    new MaterialAlertDialogBuilder(act)
                            .setTitle(R.string.common_word_please_wait)
                            .setCancelable(false)
                            .setView(loadingDialogBinding.getRoot())
                            .create();
            dlg.show();
        }

        @Override
        protected String doInBackground(String... params) {
            var act = activityWeakReference.get();
            if (act == null) return "";
            backupFactory = new BackupFactory(sc_id);
            backupFactory.setBackupLocalLibs(options.get(0));
            backupFactory.setBackupCustomBlocks(options.get(1));

            backupFactory.backup(act, project_name);

            return "";
        }

        @Override
        protected void onPostExecute(String _result) {
            if (dlg != null) dlg.dismiss();
            if (backupFactory == null) return;

            if (backupFactory.getOutFile() != null) {
                SketchwareUtil.toast(
                        String.format(
                                Helper.getResString(R.string.backup_msg_success),
                                backupFactory.getOutFile().getAbsolutePath()));
            } else {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.backup_error_prefix),
                                backupFactory.error),
                        Toast.LENGTH_LONG);
            }
        }
    }

    private static class RestoreAsyncTask extends AsyncTask<String, Integer, String> {

        private final WeakReference<Activity> activityWeakReference;
        private final String file;
        private final ProjectsFragment projectsFragment;
        private final boolean restoreLocalLibs;
        private final File importedCopy;
        private BackupFactory backupFactory;
        private AlertDialog dlg;
        private boolean error = false;

        RestoreAsyncTask(
                WeakReference<Activity> activityWeakReference,
                String file,
                boolean restoreLocalLibraries,
                ProjectsFragment projectsFragment,
                File importedCopy) {
            this.activityWeakReference = activityWeakReference;
            this.file = file;
            this.projectsFragment = projectsFragment;
            this.importedCopy = importedCopy;
            restoreLocalLibs = restoreLocalLibraries;
        }

        @Override
        protected void onPreExecute() {
            var act = activityWeakReference.get();
            if (act == null) return;
            ProgressMsgBoxBinding loadingDialogBinding =
                    ProgressMsgBoxBinding.inflate(LayoutInflater.from(act));
            loadingDialogBinding.tvProgress.setText(R.string.backup_msg_restoring);
            dlg =
                    new MaterialAlertDialogBuilder(act)
                            .setTitle(R.string.common_word_please_wait)
                            .setCancelable(false)
                            .setView(loadingDialogBinding.getRoot())
                            .create();
            dlg.show();
        }

        @Override
        protected String doInBackground(String... params) {
            try {
                backupFactory = new BackupFactory(ProjectListManager.getNextProjectId());
                backupFactory.setBackupLocalLibs(restoreLocalLibs);
                try {
                    backupFactory.restore(new File(file));
                } catch (Exception e) {
                    backupFactory.error = android.util.Log.getStackTraceString(e);
                    error = true;
                }
            } finally {
                if (importedCopy != null) deleteImportedCopy(importedCopy);
            }

            return "";
        }

        @Override
        protected void onPostExecute(String _result) {
            if (dlg != null) dlg.dismiss();

            if (!backupFactory.isRestoreSuccess() || error) {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.backup_error_restore),
                                backupFactory.error),
                        Toast.LENGTH_LONG);
            } else if (projectsFragment != null) {
                projectsFragment.refreshProjectsList();
                SketchwareUtil.toast(Helper.getResString(R.string.backup_toast_restored));
            } else {
                SketchwareUtil.toast(
                        Helper.getResString(R.string.backup_toast_restored_refresh),
                        Toast.LENGTH_LONG);
            }
        }
    }
}
