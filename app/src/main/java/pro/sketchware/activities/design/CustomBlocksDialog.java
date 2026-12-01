package pro.sketchware.activities.design;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import pro.sketchware.R;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.block.ExtraBlockInfo;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.codegen.BlockLoader;
import pro.sketchware.core.codegen.ExtraBlockFile;
import pro.sketchware.databinding.DialogPaletteBinding;
import pro.sketchware.databinding.ItemCustomBlockBinding;
import pro.sketchware.databinding.ViewUsedCustomBlocksBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.widgets.ColorPickerDialog;

public class CustomBlocksDialog {

    private enum BlockStatus {
        IMPORTABLE,
        INSTALLED,
        MISSING
    }

    private record BlockRow(BlockBean block, BlockStatus status) {}

    private record LoadResult(
            CustomBlocksManager manager, List<BlockRow> rows, int missingBlocks) {}

    public void show(Activity context, String scId) {
        var dialogBinding = ViewUsedCustomBlocksBinding.inflate(context.getLayoutInflater());

        // Show with the loaded content so the window does not resize and recenter.
        var dialog =
                new MaterialAlertDialogBuilder(context)
                        .setTitle(Helper.getResString(R.string.used_custom_blocks))
                        .setPositiveButton(Helper.getResString(R.string.common_word_import), null)
                        .setNegativeButton(
                                Helper.getResString(R.string.common_word_dismiss),
                                (dialogInterface, which) -> dialogInterface.dismiss())
                        .setView(dialogBinding.getRoot())
                        .create();

        BackgroundTasks.callIoIfAlive(
                TaskHost.of(context),
                "CustomBlocksDialog",
                () -> {
                    CustomBlocksManager manager = new CustomBlocksManager(context, scId);
                    List<BlockRow> rows = new ArrayList<>();
                    int missingBlocks = 0;
                    for (BlockBean used : manager.getUsedBlocks()) {
                        BlockStatus status;
                        if (!BlockLoader.getBlockInfo(used.opCode).isMissing) {
                            status = BlockStatus.INSTALLED;
                        } else if (BlockLoader.getBlockFromProject(scId, used.opCode).isMissing) {
                            status = BlockStatus.MISSING;
                            missingBlocks++;
                        } else {
                            status = BlockStatus.IMPORTABLE;
                        }
                        rows.add(new BlockRow(used, status));
                    }
                    return new LoadResult(manager, rows, missingBlocks);
                },
                result -> {
                    if (result.rows().isEmpty()) {
                        dialogBinding.subtitle.setText(
                                Helper.getResString(R.string.custom_blocks_none_used));
                        dialogBinding.progressIndicator.setVisibility(View.GONE);
                        dialog.show();
                        return;
                    }

                    String subtitle =
                            String.format(
                                    Helper.getResString(R.string.custom_blocks_used_count),
                                    result.rows().size());
                    if (result.missingBlocks() > 0) {
                        String errorMsg =
                                result.missingBlocks() == 1
                                        ? Helper.getResString(R.string.custom_blocks_missing_one)
                                        : String.format(
                                                Helper.getResString(
                                                        R.string.custom_blocks_missing_multi),
                                                result.missingBlocks());
                        SketchwareUtil.toastError(errorMsg);
                    }

                    dialogBinding.subtitle.setText(subtitle);
                    dialogBinding.recyclerView.setAdapter(new BlocksAdapter(result.rows()));
                    dialogBinding.progressIndicator.setVisibility(View.GONE);
                    dialog.show();

                    dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                            .setOnClickListener(
                                    v -> {
                                        ArrayList<BlockBean> selectedBeans = new ArrayList<>();
                                        for (BlockRow row : result.rows()) {
                                            if (row.status() == BlockStatus.IMPORTABLE
                                                    && row.block().isSelected) {
                                                selectedBeans.add(row.block());
                                            }
                                        }

                                        if (selectedBeans.isEmpty()) {
                                            SketchwareUtil.toastError(
                                                    Helper.getResString(
                                                            R.string
                                                                    .blocks_error_select_at_least_one));
                                            return;
                                        }

                                        if (importAll(context, result.manager(), selectedBeans)) {
                                            dialog.dismiss();
                                        }
                                    });
                },
                error -> {
                    dialogBinding.subtitle.setText(
                            Helper.getResString(R.string.common_error_an_error_occurred));
                    dialogBinding.progressIndicator.setVisibility(View.GONE);
                    dialog.show();
                });
    }

    private boolean importAll(
            Context context, CustomBlocksManager customBlocksManager, ArrayList<BlockBean> list) {
        ArrayList<HashMap<String, Object>> blocksList = new ArrayList<>();
        String paletteDir = ExtraBlockFile.getExtraBlocksPaletteFile().getAbsolutePath();
        String blocksDir = ExtraBlockFile.getExtraBlocksDataFile().getAbsolutePath();

        ArrayList<HashMap<String, Object>> allBlocksList;
        ArrayList<HashMap<String, Object>> paletteList;
        try {
            allBlocksList = loadJsonList(blocksDir);
            paletteList = loadJsonList(paletteDir);
        } catch (IOException | JsonParseException e) {
            LogUtil.w("CustomBlocksDialog", "Failed to read import destination", e);
            String message = Helper.getResString(R.string.blocks_error_import, e.getMessage());
            if (context instanceof Activity activity) {
                SketchwareUtil.showAnErrorOccurredDialog(activity, message);
            } else {
                SketchwareUtil.toastError(message);
            }
            return false;
        }

        ArrayList<String> paletteNames = new ArrayList<>();
        ArrayList<Integer> paletteIndices = new ArrayList<>();
        for (int i = 0; i < paletteList.size(); i++) {
            HashMap<String, Object> map = paletteList.get(i);
            if (map != null && map.get("name") instanceof String name) {
                paletteNames.add(name);
                paletteIndices.add(i + 9);
            }
        }

        if (paletteNames.isEmpty()) {
            showCreatePaletteDialog(
                    context,
                    paletteList,
                    paletteDir,
                    customBlocksManager,
                    list,
                    blocksList,
                    allBlocksList,
                    blocksDir);
            return true;
        }

        AtomicInteger selectedPalette = new AtomicInteger(paletteNames.size() - 1);

        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.blocks_title_import_to)
                .setSingleChoiceItems(
                        paletteNames.toArray(new String[0]),
                        selectedPalette.get(),
                        (dialog, which) -> selectedPalette.set(which))
                .setNegativeButton(
                        R.string.blocks_button_create_palette,
                        (dialog, which) -> {
                            showCreatePaletteDialog(
                                    context,
                                    paletteList,
                                    paletteDir,
                                    customBlocksManager,
                                    list,
                                    blocksList,
                                    allBlocksList,
                                    blocksDir);
                            dialog.dismiss();
                        })
                .setPositiveButton(
                        R.string.common_word_import,
                        (dialog, which) -> {
                            addBlocksToList(
                                    customBlocksManager,
                                    list,
                                    blocksList,
                                    paletteIndices.get(selectedPalette.get()));
                            allBlocksList.addAll(blocksList);
                            FileUtil.writeFile(blocksDir, new Gson().toJson(allBlocksList));
                            BlockLoader.refresh();
                            SketchwareUtil.toast(
                                    Helper.getResString(R.string.blocks_toast_blocks_imported));
                        })
                .show();
        return true;
    }

    private ArrayList<HashMap<String, Object>> loadJsonList(String path) throws IOException {
        String content;
        try {
            content =
                    new String(Files.readAllBytes(new File(path).toPath()), StandardCharsets.UTF_8);
        } catch (NoSuchFileException e) {
            return new ArrayList<>();
        }
        if (content.trim().isEmpty()) return new ArrayList<>();
        try {
            ArrayList<HashMap<String, Object>> parsed =
                    new Gson().fromJson(content, Helper.TYPE_MAP_LIST);
            return parsed != null ? parsed : new ArrayList<>();
        } catch (JsonParseException e) {
            throw new JsonParseException(path + ": " + e.getMessage(), e);
        }
    }

    private void showCreatePaletteDialog(
            Context context,
            ArrayList<HashMap<String, Object>> paletteList,
            String paletteDir,
            CustomBlocksManager customBlocksManager,
            ArrayList<BlockBean> list,
            ArrayList<HashMap<String, Object>> blocksList,
            ArrayList<HashMap<String, Object>> allBlocksList,
            String blocksDir) {

        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context);
        dialog.setIcon(R.drawable.icon_style_white_96);
        dialog.setTitle(R.string.blocks_title_create_palette);

        if (!(context instanceof Activity activity)) return;
        DialogPaletteBinding binding = DialogPaletteBinding.inflate(activity.getLayoutInflater());

        binding.openColorPalette.setOnClickListener(
                v -> {
                    ColorPickerDialog colorPicker = new ColorPickerDialog(activity, 0, true, false);
                    colorPicker.setColorPickerCallback(
                            new ColorPickerDialog.OnColorPickedListener() {
                                @Override
                                public void onColorPicked(int colorInt) {
                                    binding.colorEditText.setText(getHexColor(colorInt));
                                }

                                @Override
                                public void onResourceColorPicked(String resourceName, int color) {}
                            });
                    colorPicker.showAtLocation(binding.openColorPalette, Gravity.CENTER, 0, 0);
                });

        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(Helper.getResString(R.string.common_word_save), null);
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        var paletteDialog = dialog.show();
        paletteDialog
                .getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String name = Helper.getText(binding.nameEditText);
                            String color = Helper.getText(binding.colorEditText);

                            if (!validateInput(binding, name, color)) return;

                            HashMap<String, Object> newPalette = new HashMap<>();
                            newPalette.put("name", name);
                            newPalette.put("color", "#" + color);
                            paletteList.add(newPalette);
                            FileUtil.writeFile(paletteDir, new Gson().toJson(paletteList));

                            addBlocksToList(
                                    customBlocksManager, list, blocksList, paletteList.size() + 8);
                            allBlocksList.addAll(blocksList);
                            FileUtil.writeFile(blocksDir, new Gson().toJson(allBlocksList));
                            BlockLoader.refresh();
                            SketchwareUtil.toast(
                                    Helper.getResString(R.string.blocks_toast_blocks_imported));
                            paletteDialog.dismiss();
                        });
    }

    private boolean validateInput(DialogPaletteBinding binding, String name, String color) {
        binding.name.setError(null);
        binding.color.setError(null);
        if (name.isEmpty()) {
            binding.name.setError(Helper.getResString(R.string.error_name_cannot_be_empty));
            binding.name.requestFocus();
            return false;
        }
        if (color.isEmpty()) {
            binding.color.setError(Helper.getResString(R.string.error_color_cannot_be_empty));
            binding.color.requestFocus();
            return false;
        }
        try {
            Color.parseColor("#" + color);
        } catch (IllegalArgumentException e) {
            binding.color.setError(Helper.getResString(R.string.error_invalid_hex_color));
            binding.color.requestFocus();
            return false;
        }
        return true;
    }

    private void addBlocksToList(
            CustomBlocksManager customBlocksManager,
            ArrayList<BlockBean> list,
            ArrayList<HashMap<String, Object>> blocksList,
            int paletteIndex) {
        for (BlockBean block : list) {
            try {
                HashMap<String, Object> blockData = new HashMap<>();
                blockData.put("name", block.opCode);
                blockData.put("type", block.type);
                blockData.put("typeName", block.typeName);
                blockData.put("spec", block.spec);
                blockData.put("color", getHexColor(block.color));
                blockData.put("spec2", customBlocksManager.getCustomBlockSpec2(block.opCode));
                blockData.put("code", customBlocksManager.getCustomBlockCode(block.opCode));
                ExtraBlockInfo definition = customBlocksManager.getExtraBlockInfo(block.opCode);
                if (definition != null && !definition.getImports().isEmpty()) {
                    blockData.put("imports", definition.getImports());
                }
                blockData.put("palette", String.valueOf(paletteIndex));
                blocksList.add(blockData);
            } catch (Exception e) {
                LogUtil.w("CustomBlocksDialog", "Failed to process block data: " + block.opCode, e);
            }
        }
    }

    private String getHexColor(int color) {
        return String.format("#%06X", (0xFFFFFF & color));
    }

    private BlockView createBlock(Context context, BlockBean blockBean) {
        BlockView block =
                new BlockView(
                        context,
                        Integer.parseInt(blockBean.id),
                        blockBean.spec,
                        blockBean.type,
                        blockBean.typeName,
                        blockBean.opCode);
        block.blockColor = blockBean.color;
        return block;
    }

    private class BlocksAdapter extends RecyclerView.Adapter<BlocksAdapter.ViewHolder> {
        private final List<BlockRow> rows;
        private final HashMap<Integer, BlockView> previews = new HashMap<>();

        BlocksAdapter(List<BlockRow> rows) {
            this.rows = rows;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(
                    ItemCustomBlockBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            BlockRow row = rows.get(position);
            BlockBean block = row.block();
            ItemCustomBlockBinding binding = holder.binding;
            if (row.status() == BlockStatus.MISSING) {
                binding.tvBlockId.setText(R.string.blocks_error_missing);
            } else {
                binding.tvBlockId.setText(block.opCode);
            }

            BlockView preview = previews.get(position);
            if (preview == null) {
                preview = createBlock(holder.itemView.getContext(), block);
                previews.put(position, preview);
            }
            binding.customBlocksContainer.removeAllViews();
            ViewParent parent = preview.getParent();
            if (parent instanceof ViewGroup group) {
                group.removeView(preview);
            }
            binding.customBlocksContainer.addView(preview);
            binding.blockPreviewScroll.scrollTo(0, 0);

            boolean importable = row.status() == BlockStatus.IMPORTABLE;
            binding.checkBox.setOnCheckedChangeListener(null);
            binding.checkBox.setChecked(importable && block.isSelected);
            binding.checkBox.setEnabled(importable);
            binding.checkBox.setOnCheckedChangeListener(
                    (button, checked) -> block.isSelected = checked);
            binding.getRoot()
                    .setOnClickListener(
                            view -> {
                                if (importable) {
                                    binding.checkBox.performClick();
                                } else {
                                    int error =
                                            row.status() == BlockStatus.MISSING
                                                    ? R.string.blocks_error_missing
                                                    : R.string.blocks_error_already_exists;
                                    SketchwareUtil.toastError(Helper.getResString(error));
                                }
                            });
        }

        @Override
        public int getItemCount() {
            return rows.size();
        }

        class ViewHolder extends RecyclerView.ViewHolder {
            private final ItemCustomBlockBinding binding;

            ViewHolder(ItemCustomBlockBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
