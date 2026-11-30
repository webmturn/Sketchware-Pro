package pro.sketchware.activities.editor;

import android.annotation.SuppressLint;
import android.content.DialogInterface;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.OvershootInterpolator;
import android.widget.Button;
import android.widget.PopupMenu;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.FileProvider;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import dev.pranav.filepicker.FilePickerCallback;
import dev.pranav.filepicker.FilePickerDialogFragment;
import dev.pranav.filepicker.FilePickerOptions;
import dev.pranav.filepicker.SelectionMode;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.jetbrains.annotations.NotNull;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.code.SrcCodeEditor;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.DialogCreateNewFileLayoutBinding;
import pro.sketchware.databinding.DialogInputLayoutBinding;
import pro.sketchware.databinding.ManageFileBinding;
import pro.sketchware.databinding.ManageJavaItemHsBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class ManageAssetsActivity extends BaseAppCompatActivity {

    private final ArrayList<String> currentTree = new ArrayList<>();
    private String current_path;
    private AssetsAdapter assetsAdapter;
    private String sc_id;
    private AssetsImportViewModel importModel;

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
                                if (Objects.equals(
                                        Uri.parse(current_path).getPath(),
                                        Uri.parse(SketchwarePaths.getProjectAssetsPath(sc_id))
                                                .getPath())) {
                                    finish();
                                } else {
                                    current_path =
                                            current_path.substring(
                                                    0, current_path.lastIndexOf(File.separator));
                                    refresh();
                                }
                            }
                        });
        binding = ManageFileBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        sc_id = getIntent().getStringExtra("sc_id");
        if (sc_id == null) {
            finish();
            return;
        }
        setupUI();

        current_path = Uri.parse(SketchwarePaths.getProjectAssetsPath(sc_id)).getPath();
        if (savedInstanceState != null) {
            String restored = savedInstanceState.getString("assets_current_path");
            if (restored != null
                    && new File(restored).isDirectory()
                    && new File(restored)
                            .toPath()
                            .normalize()
                            .startsWith(new File(current_path).toPath().normalize())) {
                current_path = restored;
            }
        }

        refresh();
        importModel = new ViewModelProvider(this).get(AssetsImportViewModel.class);
        importModel
                .state()
                .observe(
                        this,
                        state -> {
                            boolean running = state != null && state.running();
                            binding.importNewButton.setEnabled(!running);
                            if (running) {
                                showLoadingDialog();
                                return;
                            }
                            dismissLoadingDialog();
                            if (state != null) {
                                importModel.clearCompleted();
                                refresh();
                                if (!state.failedFiles().isEmpty()) {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    R.string.error_import_file,
                                                    String.join(", ", state.failedFiles())));
                                }
                            }
                        });
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle state) {
        state.putString("assets_current_path", current_path);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onDestroy() {
        dismissLoadingDialog();
        super.onDestroy();
    }

    private void setupUI() {
        binding.topAppBar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));
        binding.showOptionsButton.setOnClickListener(view -> hideShowOptionsButton(false));
        binding.closeButton.setOnClickListener(view -> hideShowOptionsButton(true));
        binding.createNewButton.setOnClickListener(
                v -> {
                    showCreateDialog();
                    hideShowOptionsButton(true);
                });
        binding.importNewButton.setOnClickListener(
                v -> {
                    showImportDialog();
                    hideShowOptionsButton(true);
                });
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

    @SuppressLint("SetTextI18n")
    private void showCreateDialog() {
        DialogCreateNewFileLayoutBinding dialogBinding =
                DialogCreateNewFileLayoutBinding.inflate(getLayoutInflater());
        var inputText = dialogBinding.inputText;

        var dialog =
                new MaterialAlertDialogBuilder(this)
                        .setView(dialogBinding.getRoot())
                        .setTitle(R.string.manager_create_new_title)
                        .setMessage(Helper.getResString(R.string.create_file_extension_hint))
                        .setNegativeButton(
                                R.string.common_word_cancel,
                                (dialogInterface, i) -> dialogInterface.dismiss())
                        .setPositiveButton(R.string.common_word_create, null)
                        .create();

        dialog.setOnShowListener(
                dialogInterface -> {
                    Button positiveButton =
                            ((AlertDialog) dialogInterface)
                                    .getButton(DialogInterface.BUTTON_POSITIVE);
                    positiveButton.setOnClickListener(
                            view -> {
                                String editable = Helper.getText(inputText).trim();

                                if (editable.isEmpty()) {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(R.string.error_invalid_name_short));
                                    return;
                                }

                                boolean isFolder;
                                int checkedChipId = dialogBinding.chipGroupTypes.getCheckedChipId();
                                if (checkedChipId == R.id.chip_file) {
                                    isFolder = false;
                                } else if (checkedChipId == R.id.chip_folder) {
                                    isFolder = true;
                                } else {
                                    SketchwareUtil.toast(
                                            Helper.getResString(R.string.toast_select_file_type));
                                    return;
                                }

                                String targetPath =
                                        new File(current_path, editable).getAbsolutePath();
                                if (FileUtil.isExistFile(targetPath)) {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    isFolder
                                                            ? R.string.error_folder_already_exists
                                                            : R.string.error_file_exists));
                                    return;
                                }

                                if (isFolder) {
                                    FileUtil.makeDir(targetPath);
                                } else {
                                    FileUtil.writeFile(targetPath, "");
                                }

                                if (FileUtil.isExistFile(targetPath)) {
                                    refresh();
                                    SketchwareUtil.toast(
                                            Helper.getResString(
                                                    isFolder
                                                            ? R.string.toast_folder_created
                                                            : R.string.toast_file_created));
                                    dialogInterface.dismiss();
                                } else {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    isFolder
                                                            ? R.string.toast_failed_to_create_folder
                                                            : R.string
                                                                    .toast_failed_to_create_file));
                                }
                            });
                });

        dialogBinding.chipFile.setVisibility(View.VISIBLE);
        dialogBinding.chipFolder.setVisibility(View.VISIBLE);

        dialog.setView(dialogBinding.getRoot());
        dialog.show();

        dialog.getWindow()
                .setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        inputText.requestFocus();
    }

    private void showImportDialog() {
        FilePickerOptions options = new FilePickerOptions();
        options.setSelectionMode(SelectionMode.BOTH);
        options.setMultipleSelection(true);
        options.setTitle(Helper.getResString(R.string.manager_assets_select_files));

        FilePickerCallback callback =
                new FilePickerCallback() {
                    @Override
                    public void onFilesSelected(@NotNull List<? extends File> files) {
                        if (isFinishing() || isDestroyed()) return;
                        importModel.start(
                                TaskHost.of(ManageAssetsActivity.this),
                                files,
                                new File(current_path));
                    }
                };

        new FilePickerDialogFragment(options, callback)
                .show(getSupportFragmentManager(), "filePicker");
    }

    private void showRenameDialog(int position) {
        DialogInputLayoutBinding dialogBinding =
                DialogInputLayoutBinding.inflate(getLayoutInflater());

        var inputText = dialogBinding.inputText;

        var dialog =
                new MaterialAlertDialogBuilder(this)
                        .setTitle(
                                String.format(
                                        Helper.getResString(R.string.manager_rename_title),
                                        assetsAdapter.getFileName(position)))
                        .setView(dialogBinding.getRoot())
                        .setNegativeButton(
                                R.string.common_word_cancel,
                                (dialogInterface, i) -> dialogInterface.dismiss())
                        .setPositiveButton(
                                R.string.common_word_rename,
                                (dialogInterface, i) -> {
                                    String newName = Helper.getText(inputText);
                                    if (newName.isEmpty()) return;
                                    if (!FileUtil.renameFile(
                                            assetsAdapter.getItem(position),
                                            new File(current_path, newName).getAbsolutePath())) {
                                        SketchwareUtil.toastError(
                                                getString(R.string.nativelib_error_rename_failed));
                                        return;
                                    }
                                    refresh();
                                    SketchwareUtil.toast(
                                            getString(R.string.toast_renamed_successfully));
                                })
                        .create();

        inputText.setText(assetsAdapter.getFileName(position));

        dialog.show();

        dialog.getWindow()
                .setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        inputText.requestFocus();
    }

    private void showDeleteDialog(int position) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(
                        String.format(
                                Helper.getResString(R.string.manager_delete_title),
                                assetsAdapter.getFileName(position)))
                .setMessage(
                        Helper.getResString(
                                R.string.delete_confirm_format,
                                getString(
                                        assetsAdapter.isFolder(position)
                                                ? R.string.common_word_folder
                                                : R.string.common_word_file),
                                ""))
                .setPositiveButton(
                        R.string.common_word_delete,
                        (dialog, which) -> {
                            FileUtil.deleteFile(assetsAdapter.getItem(position));
                            refresh();
                            SketchwareUtil.toast(
                                    Helper.getResString(R.string.toast_deleted_successfully));
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .create()
                .show();
    }

    private void refresh() {
        if (!FileUtil.isExistFile(SketchwarePaths.getProjectAssetsPath(sc_id))) {
            FileUtil.makeDir(SketchwarePaths.getProjectAssetsPath(sc_id));
        }

        currentTree.clear();
        FileUtil.listDir(current_path, currentTree);
        Helper.sortPaths(currentTree);

        assetsAdapter = new AssetsAdapter();
        binding.filesListRecyclerView.setAdapter(assetsAdapter);
        if (currentTree.isEmpty()) {
            binding.noContentLayout.setVisibility(View.VISIBLE);
        } else {
            binding.noContentLayout.setVisibility(View.GONE);
        }
    }

    public class AssetsAdapter extends RecyclerView.Adapter<AssetsAdapter.AssetsViewHolder> {

        private static final String[] textExtensions = {
            ".txt",
            ".xml",
            ".java",
            ".json",
            ".csv",
            ".html",
            ".css",
            ".js",
            ".md",
            ".rtf",
            ".log",
            ".sql",
            ".yml",
            ".yaml",
            ".properties",
            ".ini",
            ".kt",
            ".toml",
            ".kts",
            ".php",
            ".py",
            ".ts",
            ".md",
            ".sh",
            ".c",
            ".h",
            ".hpp",
            ".cpp"
        };

        @NonNull
        @Override
        public AssetsViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            ManageJavaItemHsBinding binding =
                    ManageJavaItemHsBinding.inflate(inflater, parent, false);
            var layoutParams =
                    new RecyclerView.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT);
            binding.getRoot().setLayoutParams(layoutParams);
            return new AssetsViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(@NonNull AssetsViewHolder holder, int position) {
            var item = getItem(position);
            var binding = holder.binding;

            binding.title.setText(getFileName(position));
            binding.getRoot()
                    .setOnClickListener(
                            view -> {
                                if (isFolder(position)) {
                                    current_path = getItem(position);
                                    refresh();
                                } else {
                                    goEditFile(position);
                                }
                            });

            binding.getRoot()
                    .setOnLongClickListener(
                            view -> {
                                holder.binding.more.performClick();
                                return false;
                            });
            // Clear previous load to prevent stale images when views are recycled
            Glide.with(holder.binding.icon.getContext()).clear(holder.binding.icon);
            holder.binding.icon.setImageDrawable(null);

            if (isFolder(position)) {
                holder.binding.icon.setImageResource(R.drawable.ic_mtrl_folder);
            } else {
                try {
                    if (FileUtil.isImageFile(item)) {
                        Glide.with(holder.binding.icon.getContext())
                                .load(new File(item))
                                .into(holder.binding.icon);
                    } else {
                        holder.binding.icon.setImageResource(R.drawable.ic_mtrl_file);
                    }
                } catch (Exception ignored) {
                    holder.binding.icon.setImageResource(R.drawable.ic_mtrl_file);
                }
            }
            Helper.applyRipple(holder.itemView.getContext(), holder.binding.more);
            holder.binding.more.setOnClickListener(
                    v -> {
                        PopupMenu popupMenu = new PopupMenu(holder.itemView.getContext(), v);

                        if (!isFolder(position)) {
                            popupMenu
                                    .getMenu()
                                    .add(0, 0, 0, Helper.getResString(R.string.common_word_edit));
                        }

                        popupMenu
                                .getMenu()
                                .add(0, 1, 0, Helper.getResString(R.string.common_word_rename));
                        popupMenu
                                .getMenu()
                                .add(0, 2, 0, Helper.getResString(R.string.common_word_delete));

                        popupMenu.setOnMenuItemClickListener(
                                itemMenu -> {
                                    switch (itemMenu.getItemId()) {
                                        case 0 -> goEditFile(position);
                                        case 1 -> showRenameDialog(position);
                                        case 2 -> showDeleteDialog(position);
                                        default -> {
                                            return false;
                                        }
                                    }

                                    return true;
                                });
                        popupMenu.show();
                    });
        }

        @Override
        public int getItemCount() {
            return currentTree.size();
        }

        public String getItem(int position) {
            return currentTree.get(position);
        }

        public String getFileName(int position) {
            String item = getItem(position);
            return item.substring(item.lastIndexOf(File.separator) + 1);
        }

        public boolean isFolder(int position) {
            return FileUtil.isDirectory(getItem(position));
        }

        public void goEditFile(int position) {
            if (Arrays.stream(textExtensions).anyMatch(getItem(position)::endsWith)) {
                Intent launchIntent = new Intent();

                launchIntent.setClass(getApplicationContext(), SrcCodeEditor.class);
                launchIntent.putExtra("title", getFileName(position));
                launchIntent.putExtra("content", getItem(position));

                startActivity(launchIntent);
            } else {
                try {
                    Intent viewIntent = new Intent(Intent.ACTION_VIEW);
                    File file = new File(getItem(position));
                    Uri uri =
                            FileProvider.getUriForFile(
                                    getApplicationContext(), getPackageName() + ".provider", file);
                    viewIntent.setDataAndType(uri, "*/*");
                    viewIntent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    startActivity(viewIntent);
                } catch (android.content.ActivityNotFoundException ignored) {
                }
            }
        }

        public static class AssetsViewHolder extends RecyclerView.ViewHolder {
            ManageJavaItemHsBinding binding;

            public AssetsViewHolder(ManageJavaItemHsBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
