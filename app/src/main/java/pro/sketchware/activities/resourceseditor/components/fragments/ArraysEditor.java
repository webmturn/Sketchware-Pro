package pro.sketchware.activities.resourceseditor.components.fragments;

import android.content.Context;
import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import pro.sketchware.R;
import pro.sketchware.activities.editor.property.PropertyInputItem;
import pro.sketchware.activities.resourceseditor.ResourceEditorDraftState;
import pro.sketchware.activities.resourceseditor.ResourceEditorSaveResult;
import pro.sketchware.activities.resourceseditor.ResourceEditorSnapshotCache;
import pro.sketchware.activities.resourceseditor.ResourcesEditorActivity;
import pro.sketchware.activities.resourceseditor.components.adapters.ArraysAdapter;
import pro.sketchware.activities.resourceseditor.components.models.ArrayModel;
import pro.sketchware.activities.resourceseditor.components.utils.ArraysEditorManager;
import pro.sketchware.databinding.ArraysEditorAddAttrBinding;
import pro.sketchware.databinding.ArraysEditorAddBinding;
import pro.sketchware.databinding.PropertyPopupParentAttrBinding;
import pro.sketchware.databinding.ResourcesEditorFragmentBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class ArraysEditor extends ResourceEditorFragment {

    private final ResourceEditorSnapshotCache draftSnapshots = new ResourceEditorSnapshotCache();

    @Override
    protected void invalidateDraftSnapshot(Object changedModel) {
        if (changedModel == null) draftSnapshots.invalidateAll();
        else draftSnapshots.invalidate(changedModel);
    }

    private ResourcesEditorFragmentBinding binding;

    public ArraysAdapter adapter;
    private PropertyInputItem.AttributesAdapter attributesAdapter;

    private final ArrayList<ArrayModel> arraysList = new ArrayList<>();
    private HashMap<Integer, String> notesMap = new HashMap<>();

    public ArraysEditorManager arraysEditorManager;

    private String filePath;
    private ResourcesEditorActivity activity;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activity = (ResourcesEditorActivity) getActivity();
        arraysEditorManager = new ArraysEditorManager();
    }

    public enum ARRAYS_TYPES {
        STRING,
        INTEGER,
        OBJECT
    }

    public static String getArrayTypeLabel(Context context, ARRAYS_TYPES type) {
        return context.getString(
                switch (type) {
                    case STRING -> R.string.array_type_string;
                    case INTEGER -> R.string.array_type_integer;
                    case OBJECT -> R.string.array_type_object;
                });
    }

    private static void configureArrayTypePicker(
            Context context, ArraysEditorAddBinding binding, ARRAYS_TYPES selectedType) {
        binding.arrayType.setTag(selectedType);
        if (selectedType != null)
            binding.arrayType.setText(getArrayTypeLabel(context, selectedType));
        binding.arrayType.setOnClickListener(
                view -> {
                    ARRAYS_TYPES[] types = ARRAYS_TYPES.values();
                    String[] labels = new String[types.length];
                    for (int i = 0; i < types.length; i++)
                        labels[i] = getArrayTypeLabel(context, types[i]);
                    Object currentType = binding.arrayType.getTag();
                    int selectedIndex =
                            currentType instanceof ARRAYS_TYPES type ? type.ordinal() : -1;
                    new MaterialAlertDialogBuilder(context)
                            .setTitle(R.string.array_select_type)
                            .setSingleChoiceItems(
                                    labels,
                                    selectedIndex,
                                    (dialog, which) -> {
                                        binding.arrayType.setTag(types[which]);
                                        binding.arrayType.setText(labels[which]);
                                        dialog.dismiss();
                                    })
                            .show();
                });
    }

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        binding = ResourcesEditorFragmentBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Nullable
    @Override
    public Bundle saveDraftState() {
        return hasUnsavedChanges ? ResourceEditorDraftState.capture(arraysList, notesMap) : null;
    }

    @Override
    public void restoreDraftState(@NonNull Bundle state, String filePath) {
        restoreSnapshot(ResourceEditorDraftState.fromLegacy(state, ArrayModel.class), filePath);
    }

    @Nullable
    @Override
    public ResourceEditorDraftState.Snapshot snapshotDraft() {
        return hasUnsavedChanges ? draftSnapshots.capture(arraysList, notesMap) : null;
    }

    @Override
    public void restoreSnapshot(
            @NonNull ResourceEditorDraftState.Snapshot snapshot, String filePath) {
        draftSnapshots.invalidateAll();
        ResourceEditorDraftState.apply(snapshot, arraysList, notesMap);
        this.filePath = filePath;
        hasUnsavedChanges = true;
        adapter = new ArraysAdapter(arraysList, this, notesMap);
        binding.recyclerView.setAdapter(adapter);
        updateNoContentLayout();
    }

    public void updateArraysList(String filePath, int updateMode, boolean hasUnsavedChangesStatus) {
        if (hasUnsavedChangesStatus) markDraftChanged();
        else markDraftClean();
        this.filePath = filePath;
        boolean isSkippingMode = updateMode == 1;
        boolean isMergeAndReplace = updateMode == 2;

        ArrayList<ArrayModel> existingArrays = new ArrayList<>(arraysList);
        HashMap<Integer, String> existingNotes = new HashMap<>(notesMap);

        ArrayList<ArrayModel> defaultArrays =
                arraysEditorManager.parseArraysFile(FileUtil.readFileIfExist(filePath));
        HashMap<Integer, String> defaultNotes = new HashMap<>(arraysEditorManager.notesMap);

        if (isSkippingMode) {
            HashSet<String> existingArrayNames = new HashSet<>();
            for (ArrayModel existingArray : arraysList) {
                existingArrayNames.add(existingArray.getArrayName());
            }

            for (ArrayModel array : defaultArrays) {
                if (!existingArrayNames.contains(array.getArrayName())) {
                    arraysList.add(array);
                }
            }
        } else {
            if (isMergeAndReplace) {
                HashSet<String> newArrayNames = new HashSet<>();
                for (ArrayModel array : defaultArrays) {
                    newArrayNames.add(array.getArrayName());
                }

                arraysList.removeIf(
                        existingArray -> newArrayNames.contains(existingArray.getArrayName()));
            } else {
                arraysList.clear();
            }
            arraysList.addAll(defaultArrays);
        }

        activity.runOnUiThread(
                () -> {
                    if (!isAdded()
                            || getActivity() == null
                            || binding == null
                            || activity.isFinishing()
                            || activity.isDestroyed()) return;
                    notesMap =
                            rebuildNotesMap(
                                    existingArrays,
                                    existingNotes,
                                    defaultArrays,
                                    defaultNotes,
                                    arraysList);
                    adapter = new ArraysAdapter(arraysList, this, notesMap);
                    ArraysEditor.this.binding.recyclerView.setAdapter(adapter);
                    activity.checkForInvalidResources();
                    updateNoContentLayout();
                    if (hasUnsavedChangesStatus) {
                        this.filePath = activity.arrayFilePath;
                    }
                });
    }

    private void updateNoContentLayout() {
        if (arraysList.isEmpty()) {
            binding.noContentLayout.setVisibility(View.VISIBLE);
            binding.noContentTitle.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_title),
                            Helper.getResString(R.string.resource_type_arrays)));
            binding.noContentBody.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_body),
                            Helper.getResString(R.string.resource_type_arrays_lower)));
        } else {
            binding.noContentLayout.setVisibility(View.GONE);
        }
    }

    public void showAddArrayDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(requireActivity());
        ArraysEditorAddBinding binding = ArraysEditorAddBinding.inflate(getLayoutInflater());
        dialog.setTitle(R.string.array_title_create);

        configureArrayTypePicker(requireContext(), binding, null);

        dialog.setPositiveButton(
                R.string.common_word_create,
                (d, which) -> {
                    String arrayName =
                            Objects.requireNonNull(binding.arrayName.getText()).toString();
                    Object selectedType = binding.arrayType.getTag();
                    String header =
                            Objects.requireNonNull(binding.arrayHeaderInput.getText()).toString();

                    if (arrayName.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_array_name_empty));
                        return;
                    }

                    if (!(selectedType instanceof ARRAYS_TYPES arrayType)) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_array_type_not_selected));
                        return;
                    }

                    ArrayModel array = new ArrayModel(arrayName, arrayType);
                    arraysList.add(array);
                    int notifyPosition = arraysList.size() - 1;
                    if (!header.isEmpty()) {
                        notesMap.put(notifyPosition, header);
                    }
                    adapter = new ArraysAdapter(arraysList, this, notesMap);
                    ArraysEditor.this.binding.recyclerView.setAdapter(adapter);
                    updateNoContentLayout();
                    markDraftChanged(array);
                });

        dialog.setNegativeButton(Helper.getResString(R.string.cancel), null);
        dialog.setView(binding.getRoot());
        dialog.show();
    }

    private <T> HashMap<Integer, String> rebuildNotesMap(
            ArrayList<T> existingItems,
            HashMap<Integer, String> existingNotes,
            ArrayList<T> importedItems,
            HashMap<Integer, String> importedNotes,
            ArrayList<T> finalItems) {
        IdentityHashMap<T, Integer> existingIndexes = new IdentityHashMap<>();
        for (int i = 0; i < existingItems.size(); i++) {
            existingIndexes.put(existingItems.get(i), i);
        }

        IdentityHashMap<T, Integer> importedIndexes = new IdentityHashMap<>();
        for (int i = 0; i < importedItems.size(); i++) {
            importedIndexes.put(importedItems.get(i), i);
        }

        HashMap<Integer, String> rebuiltNotes = new HashMap<>();
        for (int i = 0; i < finalItems.size(); i++) {
            T item = finalItems.get(i);

            Integer importedIndex = importedIndexes.get(item);
            if (importedIndex != null && importedNotes.containsKey(importedIndex)) {
                rebuiltNotes.put(i, importedNotes.get(importedIndex));
                continue;
            }

            Integer existingIndex = existingIndexes.get(item);
            if (existingIndex != null && existingNotes.containsKey(existingIndex)) {
                rebuiltNotes.put(i, existingNotes.get(existingIndex));
            }
        }

        return rebuiltNotes;
    }

    public void showEditArrayDialog(ArrayModel array, int originalIndex) {
        if (array == null || originalIndex < 0) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(requireActivity());
        ArraysEditorAddBinding binding = ArraysEditorAddBinding.inflate(getLayoutInflater());

        binding.arrayName.setText(array.getArrayName());
        configureArrayTypePicker(requireContext(), binding, array.getArrayType());
        if (notesMap.containsKey(originalIndex)) {
            binding.arrayHeaderInput.setText(notesMap.get(originalIndex));
        }
        dialog.setTitle(R.string.array_title_edit);
        dialog.setPositiveButton(
                R.string.common_word_edit,
                (d, which) -> {
                    String arrayName =
                            Objects.requireNonNull(binding.arrayName.getText()).toString();
                    Object selectedType = binding.arrayType.getTag();
                    String header =
                            Objects.requireNonNull(binding.arrayHeaderInput.getText()).toString();
                    int currentIndex = arraysList.indexOf(array);

                    if (currentIndex < 0) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        return;
                    }

                    if (arrayName.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_array_name_empty));
                        return;
                    }

                    if (!(selectedType instanceof ARRAYS_TYPES arrayType)) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_array_type_not_selected));
                        return;
                    }

                    array.setArrayName(arrayName);
                    array.setArrayType(arrayType);
                    if (header.isEmpty()) {
                        notesMap.remove(currentIndex);
                    } else {
                        notesMap.put(currentIndex, header);
                    }
                    adapter = new ArraysAdapter(arraysList, this, notesMap);
                    ArraysEditor.this.binding.recyclerView.setAdapter(adapter);
                    markDraftChanged(array);
                });
        dialog.setNeutralButton(
                Helper.getResString(R.string.common_word_delete),
                (d, which) ->
                        new MaterialAlertDialogBuilder(requireContext())
                                .setTitle(R.string.common_word_warning)
                                .setMessage(
                                        String.format(
                                                Helper.getResString(
                                                        R.string.dialog_msg_delete_confirm),
                                                array.getArrayName()))
                                .setPositiveButton(
                                        R.string.common_word_yes,
                                        (d2, w) -> {
                                            int currentIndex = arraysList.indexOf(array);
                                            if (currentIndex < 0) {
                                                SketchwareUtil.toastError(
                                                        Helper.getResString(
                                                                R.string
                                                                        .common_error_an_error_occurred));
                                                d.dismiss();
                                                return;
                                            }
                                            arraysList.remove(array);
                                            notesMap.remove(currentIndex);
                                            HashMap<Integer, String> reindexedNotes =
                                                    new HashMap<>();
                                            for (java.util.Map.Entry<Integer, String> entry :
                                                    notesMap.entrySet()) {
                                                int noteIndex = entry.getKey();
                                                reindexedNotes.put(
                                                        noteIndex > currentIndex
                                                                ? noteIndex - 1
                                                                : noteIndex,
                                                        entry.getValue());
                                            }
                                            notesMap.clear();
                                            notesMap.putAll(reindexedNotes);
                                            adapter = new ArraysAdapter(arraysList, this, notesMap);
                                            ArraysEditor.this.binding.recyclerView.setAdapter(
                                                    adapter);
                                            d.dismiss();
                                            updateNoContentLayout();
                                            markDraftChanged(array);
                                        })
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .show());
        dialog.setNegativeButton(Helper.getResString(R.string.cancel), null);
        dialog.setView(binding.getRoot());
        dialog.show();
    }

    public void showArrayAttributesDialog(ArrayModel array) {
        if (array == null) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        BottomSheetDialog dialog = new BottomSheetDialog(requireContext());
        var binding = PropertyPopupParentAttrBinding.inflate(getLayoutInflater());
        dialog.setContentView(binding.getRoot());
        dialog.show();

        binding.title.setText(
                String.format(
                        Helper.getResString(R.string.resource_editor_attributes_title),
                        array.getArrayName()));

        attributesAdapter = new PropertyInputItem.AttributesAdapter();
        attributesAdapter.setOnItemClickListener(
                new PropertyInputItem.AttributesAdapter.ItemClickListener() {
                    @Override
                    public void onItemClick(LinkedHashMap<String, String> attributes, String attr) {
                        showAttributeDialog(array, attr);
                    }

                    @Override
                    public void onItemLongClick(
                            LinkedHashMap<String, String> attributes, String attr) {
                        new MaterialAlertDialogBuilder(requireContext())
                                .setTitle(R.string.common_word_warning)
                                .setMessage(
                                        String.format(
                                                Helper.getResString(
                                                        R.string.dialog_msg_delete_confirm),
                                                attr))
                                .setPositiveButton(
                                        R.string.common_word_yes,
                                        (d, w) -> {
                                            attributes.remove(attr);
                                            array.setAttributes(attributes);
                                            attributesAdapter.submitList(
                                                    new ArrayList<>(attributes.keySet()));
                                            markDraftChanged(array);
                                        })
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .create()
                                .show();
                    }
                });
        binding.recyclerView.setAdapter(attributesAdapter);
        var dividerItemDecoration =
                new DividerItemDecoration(
                        binding.recyclerView.getContext(), LinearLayoutManager.VERTICAL);
        binding.recyclerView.addItemDecoration(dividerItemDecoration);
        var attributes = array.getAttributes();
        attributesAdapter.setAttributes(attributes);
        List<String> keys = new ArrayList<>(attributes.keySet());
        attributesAdapter.submitList(keys);

        binding.add.setOnClickListener(v -> showAttributeDialog(array, ""));
    }

    private void showAttributeDialog(ArrayModel array, String attr) {
        boolean isEditing = !attr.isEmpty();

        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(requireActivity());
        ArraysEditorAddAttrBinding binding =
                ArraysEditorAddAttrBinding.inflate(getLayoutInflater());

        if (array.getArrayType() == ARRAYS_TYPES.INTEGER) {
            binding.itemValue.setInputType(
                    InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        } else {
            binding.itemValue.setInputType(InputType.TYPE_CLASS_TEXT);
        }

        if (isEditing) {
            binding.itemName.setText(attr);
            binding.itemValue.setText(array.getAttribute(attr));
        } else {
            binding.itemName.setText("item" + (array.getAttributes().keySet().size() + 1));
            binding.itemValue.requestFocus();
        }

        dialog.setTitle(
                isEditing ? R.string.array_item_title_edit : R.string.array_item_title_create);

        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (d, which) -> {
                    String attribute =
                            Objects.requireNonNull(binding.itemName.getText()).toString();
                    String value = Objects.requireNonNull(binding.itemValue.getText()).toString();

                    if (attribute.isEmpty() || value.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_fill_all_fields));
                        return;
                    }

                    if (!attribute.equals(attr)) array.getAttributes().remove(attr);

                    array.addAttribute(attribute, value);
                    attributesAdapter.submitList(new ArrayList<>(array.getAttributes().keySet()));
                    attributesAdapter.notifyDataSetChanged();
                    markDraftChanged(array);
                });

        dialog.setNegativeButton(Helper.getResString(R.string.cancel), null);
        dialog.setView(binding.getRoot());
        dialog.show();
    }

    @Override
    public String renderXml() {
        return arraysEditorManager.convertArraysToXML(arraysList, notesMap);
    }

    @Override
    public String resourcePath() {
        return filePath;
    }

    public ResourceEditorSaveResult.XmlWrite saveArraysFile() {
        if (!hasUnsavedChanges) return ResourceEditorSaveResult.XmlWrite.UNCHANGED;
        return writeResourceXml(filePath, renderXml());
    }
}
