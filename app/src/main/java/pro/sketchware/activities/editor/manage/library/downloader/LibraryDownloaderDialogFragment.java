package pro.sketchware.activities.editor.manage.library.downloader;

import static android.net.ConnectivityManager.NetworkCallback;
import static pro.sketchware.core.library.LocalLibrariesUtil.createLibraryMap;

import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.cosmic.ide.dependency.resolver.api.Artifact;
import pro.sketchware.R;
import pro.sketchware.activities.editor.manage.library.downloader.DependencyDownloadItem.DownloadState;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.build.BuildDefaults;
import pro.sketchware.core.build.BuildSettings;
import pro.sketchware.core.build.dependency.DependencyResolver;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.library.LocalLibrariesUtil;
import pro.sketchware.core.library.LocalLibraryImportPackageIndex;
import pro.sketchware.core.project.ProjectSettings;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.LibraryDownloaderDialogBinding;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class LibraryDownloaderDialogFragment extends BottomSheetDialogFragment {
    private LibraryDownloaderDialogBinding binding;

    private DependencyDownloadAdapter dependencyAdapter;
    private final List<DependencyDownloadItem> downloadItems = new ArrayList<>();
    private ExecutorService downloadExecutor;

    private final Gson gson = new Gson();
    private BuildSettings buildSettings;
    private int minSdk;

    private boolean notAssociatedWithProject;
    private String dependencyName;
    private String localLibFile;
    private OnLibraryDownloadedTask onLibraryDownloadedTask;

    private ConnectivityManager connectivityManager;
    private NetworkCallback networkCallback;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = LibraryDownloaderDialogBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        if (downloadExecutor != null && !downloadExecutor.isShutdown()) {
            downloadExecutor.shutdownNow();
        }
        unregisterNetworkCallback();
        binding = null;
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        Bundle args = getArguments();
        if (args == null) {
            dismissAllowingStateLoss();
            return;
        }

        dependencyAdapter = new DependencyDownloadAdapter();
        binding.dependenciesRecyclerView.setAdapter(dependencyAdapter);
        binding.dependenciesRecyclerView.setLayoutManager(
                new LinearLayoutManager(requireContext()));

        downloadExecutor = Executors.newSingleThreadExecutor();

        notAssociatedWithProject = args.getBoolean("notAssociatedWithProject", false);
        buildSettings = (BuildSettings) args.getSerializable("buildSettings");
        minSdk =
                args.getInt(
                        ProjectSettings.SETTING_MINIMUM_SDK_VERSION,
                        BuildDefaults.VAR_DEFAULT_MIN_SDK_VERSION);
        localLibFile = args.getString("localLibFile");
        if (buildSettings == null || (!notAssociatedWithProject && localLibFile == null)) {
            dismissAllowingStateLoss();
            return;
        }

        binding.btnDownload.setOnClickListener(v -> initDownloadFlow());

        connectivityManager =
                (ConnectivityManager)
                        requireContext().getSystemService(Context.CONNECTIVITY_SERVICE);
        registerNetworkCallback();
    }

    private void registerNetworkCallback() {
        networkCallback =
                new NetworkCallback() {
                    @Override
                    public void onAvailable(@NonNull Network network) {
                        super.onAvailable(network);
                        var activity = getActivity();
                        if (activity != null) {
                            activity.runOnUiThread(
                                    () -> {
                                        if (binding != null) binding.btnDownload.setEnabled(true);
                                    });
                        }
                    }

                    @Override
                    public void onLost(@NonNull Network network) {
                        super.onLost(network);
                        var activity = getActivity();
                        if (activity != null) {
                            activity.runOnUiThread(
                                    () -> {
                                        if (binding != null) binding.btnDownload.setEnabled(false);
                                    });
                        }
                    }
                };
        connectivityManager.registerDefaultNetworkCallback(networkCallback);
        // Initial check
        binding.btnDownload.setEnabled(isNetworkAvailable());
    }

    private void unregisterNetworkCallback() {
        if (connectivityManager != null && networkCallback != null) {
            connectivityManager.unregisterNetworkCallback(networkCallback);
        }
    }

    public void setOnLibraryDownloadedTask(OnLibraryDownloadedTask onLibraryDownloadedTask) {
        this.onLibraryDownloadedTask = onLibraryDownloadedTask;
    }

    private void initDownloadFlow() {
        dependencyName = Helper.getText(binding.dependencyInput).trim();
        if (dependencyName.isEmpty()) {
            binding.dependencyInputLayout.setError(
                    Helper.getResString(R.string.error_enter_dependency));
            binding.dependencyInputLayout.setErrorEnabled(true);
            return;
        }

        var parts = dependencyName.split(":");
        if (parts.length != 3) {
            binding.dependencyInputLayout.setError(
                    Helper.getResString(R.string.error_invalid_dependency_format));
            binding.dependencyInputLayout.setErrorEnabled(true);
            return;
        }

        showDownloadConfirmationDialog(parts[0], parts[1], parts[2]);
    }

    private void showDownloadConfirmationDialog(String group, String artifact, String version) {
        boolean skipSubdependencies = binding.cbSkipSubdependencies.isChecked();

        String message;
        if (skipSubdependencies) {
            message = Helper.getResString(R.string.library_confirm_download, dependencyName);
        } else {
            message =
                    Helper.getResString(
                            R.string.library_confirm_download_dependencies, dependencyName);
        }

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.library_download_confirm_title)
                .setMessage(message)
                .setPositiveButton(
                        R.string.common_word_download,
                        (dialog, which) -> startDownloadProcess(group, artifact, version))
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private void startDownloadProcess(String group, String artifact, String version) {
        if (binding == null) return;
        binding.dependencyInputLayout.setErrorEnabled(false);

        downloadItems.clear();
        dependencyAdapter.setDependencies(downloadItems);
        binding.dependencyInfo.setVisibility(View.GONE);
        binding.overallProgress.setVisibility(View.VISIBLE);
        binding.dependenciesRecyclerView.setVisibility(View.VISIBLE);

        setDownloadState(true);

        boolean skipSubDeps = binding.cbSkipSubdependencies.isChecked();
        var handler = new Handler(Looper.getMainLooper());

        downloadExecutor.execute(
                () -> {
                    try {
                        var resolver =
                                new DependencyResolver(
                                        group,
                                        artifact,
                                        version,
                                        skipSubDeps,
                                        buildSettings,
                                        minSdk);
                        BuiltInLibraries.maybeExtractAndroidJar(
                                (message, progress) ->
                                        handler.post(
                                                () -> {
                                                    if (binding != null)
                                                        binding.overallProgress.setIndeterminate(
                                                                true);
                                                }));
                        BuiltInLibraries.maybeExtractCoreLambdaStubsJar();

                        resolver.resolveDependency(downloadCallback(handler));
                    } catch (Throwable e) {
                        handler.post(
                                () -> {
                                    setDownloadState(false);
                                    var activity = getActivity();
                                    if (activity != null
                                            && !activity.isFinishing()
                                            && !activity.isDestroyed())
                                        SketchwareUtil.showAnErrorOccurredDialog(
                                                activity,
                                                Helper.getResString(
                                                        R.string.library_resolution_failed,
                                                        dependencyName,
                                                        e.getMessage()));
                                });
                    }
                });
    }

    private DependencyResolver.DependencyResolverCallback downloadCallback(Handler handler) {
        return new DependencyResolver.DependencyResolverCallback() {
            @Override
            public void onResolving(@NonNull Artifact artifact, @NonNull Artifact dependency) {
                handler.post(() -> updateDependencyState(dependency, DownloadState.RESOLVING));
            }

            @Override
            public void onResolutionComplete(@NonNull Artifact dep) {
                handler.post(() -> updateDependencyState(dep, DownloadState.COMPLETED));
            }

            @Override
            public void onArtifactNotFound(@NonNull Artifact dep) {
                handler.post(
                        () ->
                                showResolutionError(
                                        dep,
                                        Helper.getResString(
                                                R.string.error_dependencies_not_found)));
            }

            @Override
            public void onSkippingResolution(@NonNull Artifact dep) {
                onResolutionComplete(dep);
            }

            @Override
            public void invalidPackaging(@NonNull Artifact dep) {
                handler.post(
                        () ->
                                showResolutionError(
                                        dep,
                                        Helper.getResString(R.string.error_invalid_packaging)));
            }

            @Override
            public void onDownloadStart(@NonNull Artifact dep) {
                handler.post(
                        () -> {
                            updateDependencyState(dep, DownloadState.DOWNLOADING);
                            updateOverallProgress();
                        });
            }

            @Override
            public void onDownloadEnd(@NonNull Artifact dep) {
                handler.post(
                        () -> {
                            updateDependencyState(dep, DownloadState.COMPLETED);
                            updateOverallProgress();
                        });
            }

            @Override
            public void onDownloadError(@NonNull Artifact dep, @NonNull Throwable e) {
                Log.e("LibraryDownloader", "Download failed for " + dep, e);
                handler.post(
                        () -> {
                            if (binding == null) return;
                            if (isStoragePermissionError(e)) {
                                findOrCreateDependencyItem(dep)
                                        .setError(
                                                Helper.getResString(
                                                        R.string
                                                                .common_message_permission_storage));
                                setDownloadState(false);
                                showStorageAccessError();
                            } else {
                                showResolutionError(dep, e.getMessage());
                            }
                        });
            }

            @Override
            public void unzipping(@NonNull Artifact artifact) {
                handler.post(() -> updateDependencyState(artifact, DownloadState.UNZIPPING));
            }

            @Override
            public void dexing(@NonNull Artifact dep) {
                handler.post(() -> updateDependencyState(dep, DownloadState.DEXING));
            }

            @Override
            public void onResolutionTimeout(@NonNull Artifact dep) {
                handler.post(
                        () ->
                                SketchwareUtil.toast(
                                        Helper.getResString(
                                                R.string.library_resolution_timeout,
                                                dep.getArtifactId())));
            }

            @Override
            public void dexingFailed(@NonNull Artifact dependency, @NonNull Exception e) {
                Log.e("LibraryDownloader", "Dexing failed for " + dependency, e);
                handler.post(
                        () ->
                                showResolutionError(
                                        dependency,
                                        Helper.getResString(
                                                R.string.error_dexing_failed_format,
                                                e.getMessage())));
            }

            @Override
            public void onTaskCompleted(@NonNull List<String> dependencies) {
                handler.post(
                        () -> {
                            var coordinates = buildDependencyCoordinates(dependencies);
                            Runnable finish =
                                    () ->
                                            finalizeDownloadedLibraries(
                                                    dependencies, coordinates, handler);
                            if (downloadExecutor != null && !downloadExecutor.isShutdown()) {
                                downloadExecutor.execute(finish);
                            } else {
                                BackgroundTasks.runIo(
                                        TaskHost.of(LibraryDownloaderDialogFragment.this),
                                        "LibraryDownloaderDialogFragment",
                                        finish::run,
                                        null,
                                        null);
                            }
                        });
            }
        };
    }

    private void showResolutionError(Artifact dep, String message) {
        if (binding == null) return;
        if (message == null || message.isEmpty())
            message = Helper.getResString(R.string.library_download_unknown_error);
        findOrCreateDependencyItem(dep).setError(message);
        setDownloadState(false);
        var activity = getActivity();
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            SketchwareUtil.showAnErrorOccurredDialog(
                    activity,
                    Helper.getResString(R.string.library_resolution_failed, dep, message));
        }
    }

    private DependencyDownloadItem findOrCreateDependencyItem(Artifact artifact) {
        for (DependencyDownloadItem item : downloadItems) {
            if (item.getArtifact().equals(artifact)) {
                return item;
            }
        }
        DependencyDownloadItem newItem = new DependencyDownloadItem(artifact);
        downloadItems.add(newItem);
        dependencyAdapter.addDependency(newItem);
        return newItem;
    }

    private Map<String, String> buildDependencyCoordinates(List<String> dependencyNames) {
        Map<String, String> dependencyCoordinates = new HashMap<>();
        java.util.Set<String> includedLibraries = new java.util.HashSet<>(dependencyNames);

        if (dependencyName != null) {
            String[] parts = dependencyName.split(":");
            if (parts.length == 3) {
                String libraryName = parts[1] + "-v" + parts[2];
                if (includedLibraries.contains(libraryName)) {
                    dependencyCoordinates.put(libraryName, dependencyName);
                }
            }
        }

        for (DependencyDownloadItem item : downloadItems) {
            Artifact artifact = item.getArtifact();
            String libraryName = artifact.getArtifactId() + "-v" + artifact.getVersion();
            if (includedLibraries.contains(libraryName)) {
                dependencyCoordinates.put(
                        libraryName,
                        artifact.getGroupId()
                                + ":"
                                + artifact.getArtifactId()
                                + ":"
                                + artifact.getVersion());
            }
        }

        return dependencyCoordinates;
    }

    private void persistDependencyCoordinates(Map<String, String> dependencyCoordinates)
            throws IOException {
        for (Map.Entry<String, String> entry : dependencyCoordinates.entrySet()) {
            File library = LocalLibrariesUtil.getLocalLibraryDirectory(entry.getKey());
            DefinitionFiles.writeText(new File(library, "maven-coordinate"), entry.getValue());
        }
    }

    private void finalizeDownloadedLibraries(
            List<String> dependencies, Map<String, String> dependencyCoordinates, Handler handler) {
        try {
            persistDependencyCoordinates(dependencyCoordinates);
            for (String name : dependencies) {
                LocalLibraryImportPackageIndex.rebuildPackages(
                        LocalLibrariesUtil.getLocalLibraryDirectory(name));
            }
            if (!notAssociatedWithProject) {
                File config = new File(localLibFile);
                ArrayList<HashMap<String, Object>> enabledLibs =
                        gson.fromJson(DefinitionFiles.read(config), Helper.TYPE_MAP_LIST);
                if (enabledLibs == null) enabledLibs = new ArrayList<>();

                // Remove existing entries for these libraries to avoid duplicates on re-download.
                java.util.Set<String> newNames = new java.util.HashSet<>(dependencies);
                enabledLibs.removeIf(m -> newNames.contains(String.valueOf(m.get("name"))));
                for (String name : dependencies) {
                    enabledLibs.add(createLibraryMap(name, dependencyCoordinates.get(name)));
                }
                String updated = gson.toJson(enabledLibs);
                DefinitionFiles.writeText(config, updated);
                if (!updated.equals(DefinitionFiles.read(config))) {
                    throw new IOException("Could not update " + config.getName());
                }
            }

            handler.post(
                    () -> {
                        SketchwareUtil.toast(
                                Helper.getResString(R.string.toast_library_downloaded));
                        if (getActivity() == null) return;
                        dismiss();
                        if (onLibraryDownloadedTask != null) onLibraryDownloadedTask.invoke();
                    });
        } catch (Throwable e) {
            handler.post(
                    () -> {
                        setDownloadState(false);
                        String errorMessage =
                                Helper.getResString(
                                        R.string.library_finalize_failed,
                                        dependencyName,
                                        e.getMessage());
                        var activity = getActivity();
                        if (activity != null
                                && !activity.isFinishing()
                                && !activity.isDestroyed()) {
                            SketchwareUtil.showAnErrorOccurredDialog(activity, errorMessage);
                        } else {
                            SketchwareUtil.toastError(errorMessage);
                        }
                    });
        }
    }

    private void updateDependencyState(Artifact artifact, DownloadState state) {
        if (binding == null) return;
        var item = findOrCreateDependencyItem(artifact);
        item.setState(state);
        dependencyAdapter.updateDependency(item);
    }

    private void updateOverallProgress() {
        if (binding == null) return;
        int completed = 0;
        for (DependencyDownloadItem item : downloadItems) {
            if (item.isCompleted()) completed++;
        }

        if (!downloadItems.isEmpty()) {
            binding.overallProgress.setIndeterminate(false);
            binding.overallProgress.setProgress((completed * 100) / downloadItems.size());
        }
    }

    private void setDownloadState(boolean downloading) {
        if (binding == null) return;
        if (downloading) {
            binding.btnDownload.setVisibility(View.GONE);
        } else {
            binding.btnDownload.setVisibility(View.VISIBLE);
            binding.btnDownload.setEnabled(true);
        }

        binding.dependencyInput.setEnabled(!downloading);
        binding.cbSkipSubdependencies.setEnabled(!downloading);
        setCancelable(!downloading);

        if (!downloading) {
            downloadItems.removeIf(item -> !item.isError());
            dependencyAdapter.setDependencies(downloadItems);
            binding.dependencyInfo.setVisibility(
                    downloadItems.isEmpty() ? View.VISIBLE : View.GONE);
            binding.overallProgress.setVisibility(View.GONE);
            binding.dependenciesRecyclerView.setVisibility(
                    downloadItems.isEmpty() ? View.GONE : View.VISIBLE);
        }
    }

    private boolean isStoragePermissionError(Throwable e) {
        // Walk the cause chain looking for EPERM / "Operation not permitted"
        Throwable current = e;
        while (current != null) {
            String msg = current.getMessage();
            if (msg != null && (msg.contains("Operation not permitted") || msg.contains("EPERM"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private void showStorageAccessError() {
        if (!isAdded()) return;
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.common_message_permission_title_storage)
                .setMessage(
                        Helper.getResString(R.string.common_message_permission_storage)
                                + Helper.getResString(
                                        R.string.library_storage_path,
                                        SketchwarePaths.getLocalLibsDir().getAbsolutePath()))
                .setPositiveButton(
                        R.string.common_word_settings,
                        (dialog, which) -> {
                            try {
                                Intent intent =
                                        new Intent(
                                                android.provider.Settings
                                                        .ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                                android.net.Uri.parse(
                                                        "package:"
                                                                + requireContext()
                                                                        .getPackageName()));
                                intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                startActivity(intent);
                            } catch (Exception e) {
                                // Fallback: open general app settings
                                try {
                                    Intent intent =
                                            new Intent(
                                                    android.provider.Settings
                                                            .ACTION_APPLICATION_DETAILS_SETTINGS,
                                                    android.net.Uri.parse(
                                                            "package:"
                                                                    + requireContext()
                                                                            .getPackageName()));
                                    startActivity(intent);
                                } catch (Exception ignored) {
                                    Log.e(
                                            "LibraryDownloader",
                                            "Failed to open app settings screen",
                                            ignored);
                                }
                            }
                            dialog.dismiss();
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private boolean isNetworkAvailable() {
        NetworkCapabilities capabilities =
                connectivityManager.getNetworkCapabilities(connectivityManager.getActiveNetwork());
        return capabilities != null
                && (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)
                        || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                        || capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET));
    }

    public interface OnLibraryDownloadedTask {
        void invoke();
    }
}
