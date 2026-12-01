package pro.sketchware.activities.editor;

import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.PopupMenu;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.view.WindowInsetsCompat;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import dev.pranav.filepicker.FilePickerCallback;
import dev.pranav.filepicker.FilePickerDialogFragment;
import dev.pranav.filepicker.FilePickerOptions;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.FileResConfig;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.DialogCreateNewFileLayoutBinding;
import pro.sketchware.databinding.DialogInputLayoutBinding;
import pro.sketchware.databinding.ManageFileBinding;
import pro.sketchware.databinding.ManageJavaItemHsBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UI;

public class ManageNativelibsActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private FilePickerDialogFragment filePicker;
    private FileResConfig frc;
    private String numProj;
    private String nativeLibrariesPath;
    private NativeLibraryViewModel libraryModel;

    private ManageFileBinding binding;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        enableEdgeToEdgeNoContrast();
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                nativeLibrariesPath =
                                        nativeLibrariesPath.substring(
                                                0, nativeLibrariesPath.lastIndexOf("/"));
                                if (nativeLibrariesPath.contains("native_libs")) {
                                    handleAdapter(nativeLibrariesPath);
                                    handleFab();
                                } else {
                                    finish();
                                }
                            }
                        });
        binding = ManageFileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        numProj = getIntent().getStringExtra("sc_id");
        if (numProj == null) {
            finish();
            return;
        }

        frc = new FileResConfig(numProj);

        setupDialog();
        checkDir(savedInstanceState);
        setupUI();
        libraryModel = new ViewModelProvider(this).get(NativeLibraryViewModel.class);
        libraryModel
                .state()
                .observe(
                        this,
                        state -> {
                            boolean running = state != null && state.running();
                            binding.showOptionsButton.setEnabled(!running);
                            if (running) {
                                showLoadingDialog();
                                return;
                            }
                            dismissLoadingDialog();
                            if (state != null) {
                                libraryModel.clearCompleted();
                                handleAdapter(nativeLibrariesPath);
                                handleFab();
                                if (!state.failedFiles().isEmpty()) {
                                    int message =
                                            state.operation()
                                                            == NativeLibraryViewModel.Operation
                                                                    .IMPORT
                                                    ? R.string.nativelib_error_import
                                                    : R.string.nativelib_error_delete_failed;
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    message,
                                                    String.join(", ", state.failedFiles())));
                                } else if (state.operation()
                                        == NativeLibraryViewModel.Operation.DELETE_FOLDER) {
                                    SketchwareUtil.toast(
                                            Helper.getResString(R.string.nativelib_toast_deleted));
                                }
                            }
                        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        state.putString("native_current_path", nativeLibrariesPath);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onDestroy() {
        dismissLoadingDialog();
        super.onDestroy();
    }

    private void checkDir(Bundle savedInstanceState) {
        if (!FileUtil.isExistFile(SketchwarePaths.getProjectNativeLibsPath(numProj))) {
            FileUtil.makeDir(SketchwarePaths.getProjectNativeLibsPath(numProj));
            FileUtil.makeDir(SketchwarePaths.getProjectNativeLibsPath(numProj) + "/armeabi");
            FileUtil.makeDir(SketchwarePaths.getProjectNativeLibsPath(numProj) + "/armeabi-v7a");
            FileUtil.makeDir(SketchwarePaths.getProjectNativeLibsPath(numProj) + "/arm64-v8a");
            FileUtil.makeDir(SketchwarePaths.getProjectNativeLibsPath(numProj) + "/x86");
        }
        nativeLibrariesPath = SketchwarePaths.getProjectNativeLibsPath(numProj);
        if (savedInstanceState != null) {
            String restored = savedInstanceState.getString("native_current_path");
            if (restored != null
                    && new File(restored).isDirectory()
                    && new File(restored)
                            .toPath()
                            .normalize()
                            .startsWith(new File(nativeLibrariesPath).toPath().normalize())) {
                nativeLibrariesPath = restored;
            }
        }
        handleAdapter(nativeLibrariesPath);
        handleFab();
    }

    private void handleAdapter(String directoryPath) {
        ArrayList<String> nativelibsFile = frc.getNativelibsFile(directoryPath);
        Helper.sortPaths(nativelibsFile);
        CustomAdapter adapter = new CustomAdapter(nativelibsFile);
        binding.filesListRecyclerView.setAdapter(adapter);

        binding.noContentLayout.setVisibility(nativelibsFile.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private boolean isInMainDirectory() {
        return nativeLibrariesPath.equals(SketchwarePaths.getProjectNativeLibsPath(numProj));
    }

    private void handleFab() {
        if (isInMainDirectory()) {
            binding.showOptionsButton.setText(Helper.getResString(R.string.nativelib_new_folder));
        } else {
            binding.showOptionsButton.setText(
                    Helper.getResString(R.string.nativelib_import_library));
        }
    }

    private void setupUI() {
        binding.topAppBar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        binding.topAppBar.setTitle(R.string.manager_nativelibs_title);

        binding.closeButton.setOnClickListener(view -> hideShowOptionsButton(true));
        binding.createNewButton.setOnClickListener(
                v -> {
                    createNewDialog();
                    hideShowOptionsButton(true);
                });
        binding.showOptionsButton.setOnClickListener(
                v -> {
                    if (isInMainDirectory()) {
                        createNewDialog();
                    } else {
                        filePicker.show(getSupportFragmentManager(), "filePicker");
                    }
                });

        UI.addWindowInsetToMargin(
                binding.createNewButton,
                WindowInsetsCompat.Type.navigationBars(),
                true,
                true,
                true,
                true);
    }

    private void hideShowOptionsButton(boolean isHide) {
        binding.optionsLayout
                .animate()
                .translationY(isHide ? 300 : 0)
                .alpha(isHide ? 0 : 1)
                .setInterpolator(new OvershootInterpolator());

        binding.showOptionsButton
                .animate()
                .translationY(isHide ? 0 : 300)
                .alpha(isHide ? 1 : 0)
                .setInterpolator(new OvershootInterpolator());
    }

    @Override
    public void onClick(View v) {
        if (v == binding.showOptionsButton) {
            createNewDialog();
        }
    }

    private void createNewDialog() {
        DialogCreateNewFileLayoutBinding dialogBinding =
                DialogCreateNewFileLayoutBinding.inflate(getLayoutInflater());
        var inputText = dialogBinding.inputText;
        var textInputLayout = dialogBinding.textInputLayout;

        var dialog =
                new MaterialAlertDialogBuilder(this)
                        .setView(dialogBinding.getRoot())
                        .setTitle(R.string.manager_create_new_title)
                        .setMessage(R.string.nativelib_create_folder_msg)
                        .setNegativeButton(
                                R.string.common_word_cancel,
                                (dialogInterface, i) -> dialogInterface.dismiss())
                        .setPositiveButton(R.string.common_word_create, null)
                        .create();

        dialogBinding.chipGroupTypes.setVisibility(View.GONE);
        textInputLayout.setHint(Helper.getResString(R.string.nativelib_hint_folder_name));

        inputText.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        textInputLayout.setError(null);
                    }

                    @Override
                    public void afterTextChanged(Editable editable) {}
                });

        dialog.setOnShowListener(
                dialogInterface -> {
                    Button positiveButton =
                            ((AlertDialog) dialogInterface)
                                    .getButton(DialogInterface.BUTTON_POSITIVE);
                    positiveButton.setOnClickListener(
                            view -> {
                                String name = Helper.getText(inputText);

                                if (name.isEmpty()) {
                                    textInputLayout.setError(
                                            Helper.getResString(
                                                    R.string.error_invalid_folder_name));
                                    return;
                                }
                                textInputLayout.setError(null);

                                String path =
                                        SketchwarePaths.getProjectNativeLibsPath(numProj)
                                                + "/"
                                                + name;

                                if (FileUtil.isExistFile(path)) {
                                    textInputLayout.setError(
                                            Helper.getResString(
                                                    R.string.error_folder_already_exists));
                                    return;
                                }
                                textInputLayout.setError(null);

                                FileUtil.makeDir(path);
                                handleAdapter(nativeLibrariesPath);
                                SketchwareUtil.toast(
                                        Helper.getResString(
                                                R.string.nativelib_toast_created_folder));

                                dialog.dismiss();
                            });

                    dialog.getWindow()
                            .setSoftInputMode(
                                    WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
                    inputText.requestFocus();
                });

        dialog.show();
    }

    private void setupDialog() {
        FilePickerOptions options = new FilePickerOptions();
        options.setTitle(Helper.getResString(R.string.manager_nativelibs_select_files));
        options.setMultipleSelection(true);
        options.setExtensions(new String[] {"so"});
        FilePickerCallback callback =
                new FilePickerCallback() {
                    @Override
                    public void onFilesSelected(@NotNull List<? extends File> files) {
                        if (isFinishing() || isDestroyed()) return;
                        libraryModel.importFiles(
                                TaskHost.of(ManageNativelibsActivity.this),
                                files,
                                new File(nativeLibrariesPath));
                    }
                };

        filePicker = new FilePickerDialogFragment(options, callback);
    }

    private void showRenameDialog(String path) {
        DialogInputLayoutBinding dialogBinding =
                DialogInputLayoutBinding.inflate(getLayoutInflater());
        var inputText = dialogBinding.inputText;

        var dialog =
                new MaterialAlertDialogBuilder(this)
                        .setTitle(R.string.common_word_rename)
                        .setView(dialogBinding.getRoot())
                        .setNegativeButton(
                                R.string.common_word_cancel,
                                (dialogInterface, i) -> dialogInterface.dismiss())
                        .setPositiveButton(
                                R.string.common_word_rename,
                                (dialogInterface, i) -> {
                                    String newName = Helper.getText(inputText);
                                    if (!newName.isEmpty()) {
                                        if (FileUtil.renameFile(
                                                path,
                                                path.substring(0, path.lastIndexOf(File.separator))
                                                        + File.separator
                                                        + newName)) {
                                            SketchwareUtil.toast(
                                                    Helper.getResString(
                                                            R.string.nativelib_toast_renamed));
                                        } else {
                                            SketchwareUtil.toastError(
                                                    Helper.getResString(
                                                            R.string
                                                                    .nativelib_error_rename_failed));
                                        }
                                        handleAdapter(nativeLibrariesPath);
                                        handleFab();
                                    } else {
                                        SketchwareUtil.toast(
                                                Helper.getResString(
                                                        R.string.nativelib_toast_nothing_changed));
                                    }
                                    dialogInterface.dismiss();
                                })
                        .create();

        try {
            inputText.setText(path.substring(path.lastIndexOf("/") + 1));
        } catch (Exception ignored) {
            LogUtil.w("ManageNativelibsActivity", "Failed to extract filename from path", ignored);
        }

        dialog.show();

        dialog.getWindow()
                .setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        inputText.requestFocus();
    }

    private class CustomAdapter extends RecyclerView.Adapter<CustomAdapter.ViewHolder> {
        private final ArrayList<String> data;

        public CustomAdapter(ArrayList<String> arrayList) {
            data = arrayList;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ManageJavaItemHsBinding binding =
                    ManageJavaItemHsBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            String path = data.get(position);
            var binding = holder.binding;

            if (FileUtil.isDirectory(path)) {
                binding.more.setVisibility(View.GONE);
            } else {
                binding.more.setVisibility(View.VISIBLE);
            }

            binding.title.setText(Uri.parse(path).getLastPathSegment());
            binding.icon.setImageResource(
                    FileUtil.isDirectory(path)
                            ? R.drawable.ic_mtrl_folder
                            : R.drawable.ic_mtrl_file);

            binding.more.setOnClickListener(
                    v -> {
                        PopupMenu menu = new PopupMenu(ManageNativelibsActivity.this, v);
                        menu.inflate(R.menu.popup_menu_double);

                        menu.getMenu().getItem(0).setVisible(false);
                        menu.getMenu().getItem(1).setVisible(false);
                        menu.getMenu().getItem(2).setVisible(false);

                        menu.setOnMenuItemClickListener(
                                item -> {
                                    int id = item.getItemId();
                                    if (id == R.id.delete) {
                                        libraryModel.delete(
                                                TaskHost.of(ManageNativelibsActivity.this),
                                                new File(path),
                                                false);
                                    } else if (id == R.id.rename) {
                                        showRenameDialog(path);
                                    } else {
                                        return false;
                                    }

                                    return true;
                                });
                        menu.show();
                    });

            binding.getRoot()
                    .setOnLongClickListener(
                            view -> {
                                if (FileUtil.isDirectory(path)) {
                                    PopupMenu menu =
                                            new PopupMenu(ManageNativelibsActivity.this, view);
                                    menu.getMenu()
                                            .add(
                                                    Menu.NONE,
                                                    R.id.delete,
                                                    Menu.NONE,
                                                    R.string.common_word_delete);
                                    menu.setOnMenuItemClickListener(
                                            item -> {
                                                libraryModel.delete(
                                                        TaskHost.of(ManageNativelibsActivity.this),
                                                        new File(path),
                                                        true);

                                                return true;
                                            });
                                    menu.show();
                                }
                                return true;
                            });

            binding.getRoot()
                    .setOnClickListener(
                            v -> {
                                if (FileUtil.isDirectory(path)) {
                                    nativeLibrariesPath = path;
                                    handleAdapter(nativeLibrariesPath);
                                    handleFab();
                                }
                            });
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            private final ManageJavaItemHsBinding binding;

            public ViewHolder(ManageJavaItemHsBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
