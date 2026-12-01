package pro.sketchware.activities.resourceseditor.components.fragments;

import android.os.Bundle;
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
import pro.sketchware.activities.resourceseditor.components.adapters.StylesAdapter;
import pro.sketchware.activities.resourceseditor.components.models.StyleModel;
import pro.sketchware.activities.resourceseditor.components.utils.StylesEditorManager;
import pro.sketchware.databinding.PropertyPopupParentAttrBinding;
import pro.sketchware.databinding.ResourcesEditorFragmentBinding;
import pro.sketchware.databinding.StyleEditorAddAttrBinding;
import pro.sketchware.databinding.StyleEditorAddBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class ThemesEditor extends ResourceEditorFragment {

    private final ResourceEditorSnapshotCache draftSnapshots = new ResourceEditorSnapshotCache();

    @Override
    protected void invalidateDraftSnapshot(Object changedModel) {
        if (changedModel == null) draftSnapshots.invalidateAll();
        else draftSnapshots.invalidate(changedModel);
    }

    private ResourcesEditorFragmentBinding binding;
    private ResourcesEditorActivity activity;

    public StylesAdapter adapter;
    private PropertyInputItem.AttributesAdapter attributesAdapter;

    private final ArrayList<StyleModel> themesList = new ArrayList<>();
    private HashMap<Integer, String> notesMap = new HashMap<>();

    public final StylesEditorManager themesEditorManager = new StylesEditorManager();

    private String filePath;

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        activity = (ResourcesEditorActivity) getActivity();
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
        return hasUnsavedChanges ? ResourceEditorDraftState.capture(themesList, notesMap) : null;
    }

    @Override
    public void restoreDraftState(@NonNull Bundle state, String filePath) {
        restoreSnapshot(ResourceEditorDraftState.fromLegacy(state, StyleModel.class), filePath);
    }

    @Nullable
    @Override
    public ResourceEditorDraftState.Snapshot snapshotDraft() {
        return hasUnsavedChanges ? draftSnapshots.capture(themesList, notesMap) : null;
    }

    @Override
    public void restoreSnapshot(
            @NonNull ResourceEditorDraftState.Snapshot snapshot, String filePath) {
        draftSnapshots.invalidateAll();
        ResourceEditorDraftState.apply(snapshot, themesList, notesMap);
        this.filePath = filePath;
        hasUnsavedChanges = true;
        adapter = new StylesAdapter(themesList, this, notesMap);
        binding.recyclerView.setAdapter(adapter);
        updateNoContentLayout();
    }

    public void updateThemesList(String filePath, int updateMode, boolean hasUnsavedChangesStatus) {
        if (hasUnsavedChangesStatus) markDraftChanged();
        else markDraftClean();
        this.filePath = filePath;
        boolean isSkippingMode = updateMode == 1;
        boolean isMergeAndReplace = updateMode == 2;

        ArrayList<StyleModel> existingThemes = new ArrayList<>(themesList);
        HashMap<Integer, String> existingNotes = new HashMap<>(notesMap);

        ArrayList<StyleModel> defaultStyles =
                themesEditorManager.parseStylesFile(FileUtil.readFileIfExist(filePath));
        HashMap<Integer, String> defaultNotes = new HashMap<>(themesEditorManager.notesMap);

        if (isSkippingMode) {
            HashSet<String> existingThemeNames = new HashSet<>();
            for (StyleModel existingStyle : themesList) {
                existingThemeNames.add(existingStyle.getStyleName());
            }

            for (StyleModel style : defaultStyles) {
                if (!existingThemeNames.contains(style.getStyleName())) {
                    themesList.add(style);
                }
            }
        } else {
            if (isMergeAndReplace) {
                HashSet<String> newThemeNames = new HashSet<>();
                for (StyleModel theme : defaultStyles) {
                    newThemeNames.add(theme.getStyleName());
                }

                themesList.removeIf(
                        existingStyle -> newThemeNames.contains(existingStyle.getStyleName()));
            } else {
                themesList.clear();
            }
            themesList.addAll(defaultStyles);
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
                                    existingThemes,
                                    existingNotes,
                                    defaultStyles,
                                    defaultNotes,
                                    themesList);
                    adapter = new StylesAdapter(themesList, this, notesMap);
                    binding.recyclerView.setAdapter(adapter);
                    activity.checkForInvalidResources();
                    updateNoContentLayout();
                    if (hasUnsavedChanges) {
                        this.filePath = activity.themesFilePath;
                    }
                });
    }

    private void updateNoContentLayout() {
        if (themesList.isEmpty()) {
            binding.noContentLayout.setVisibility(View.VISIBLE);
            binding.noContentTitle.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_title),
                            Helper.getResString(R.string.resource_type_themes)));
            binding.noContentBody.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_body),
                            Helper.getResString(R.string.resource_type_themes_lower)));
        } else {
            binding.noContentLayout.setVisibility(View.GONE);
        }
    }

    public void showAddThemeDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(activity);
        StyleEditorAddBinding binding = StyleEditorAddBinding.inflate(getLayoutInflater());
        dialog.setTitle(R.string.theme_title_create);
        dialog.setPositiveButton(
                R.string.common_word_create,
                (d, which) -> {
                    String themeName =
                            Objects.requireNonNull(binding.styleName.getText()).toString();
                    String parent =
                            Objects.requireNonNull(binding.styleParent.getText()).toString();
                    String header =
                            Objects.requireNonNull(binding.styleHeaderInput.getText()).toString();

                    if (themeName.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_theme_name_empty));
                        return;
                    }

                    StyleModel theme = new StyleModel(themeName, parent);
                    themesList.add(theme);
                    int notifyPosition = themesList.size() - 1;
                    if (!header.isEmpty()) {
                        notesMap.put(notifyPosition, header);
                    }
                    adapter = new StylesAdapter(themesList, this, notesMap);
                    ThemesEditor.this.binding.recyclerView.setAdapter(adapter);
                    updateNoContentLayout();
                    markDraftChanged(theme);
                });
        dialog.setNegativeButton(Helper.getResString(R.string.cancel), null);
        dialog.setView(binding.getRoot());
        dialog.show();
    }

    public void showEditThemeDialog(StyleModel theme, int originalIndex) {
        if (theme == null || originalIndex < 0) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(activity);
        StyleEditorAddBinding binding = StyleEditorAddBinding.inflate(getLayoutInflater());

        binding.styleName.setText(theme.getStyleName());
        binding.styleParent.setText(theme.getParent());
        if (notesMap.containsKey(originalIndex)) {
            binding.styleHeaderInput.setText(notesMap.get(originalIndex));
        }

        dialog.setTitle(R.string.theme_title_edit);
        dialog.setPositiveButton(
                R.string.common_word_edit,
                (d, which) -> {
                    String themeName =
                            Objects.requireNonNull(binding.styleName.getText()).toString();
                    String parent =
                            Objects.requireNonNull(binding.styleParent.getText()).toString();
                    String header =
                            Objects.requireNonNull(binding.styleHeaderInput.getText()).toString();
                    int currentIndex = themesList.indexOf(theme);

                    if (currentIndex < 0) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        return;
                    }

                    if (themeName.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_theme_name_empty));
                        return;
                    }

                    theme.setStyleName(themeName);
                    theme.setParent(parent);
                    if (header.isEmpty()) {
                        notesMap.remove(currentIndex);
                    } else {
                        notesMap.put(currentIndex, header);
                    }

                    adapter = new StylesAdapter(themesList, this, notesMap);
                    ThemesEditor.this.binding.recyclerView.setAdapter(adapter);
                    markDraftChanged(theme);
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
                                                theme.getStyleName()))
                                .setPositiveButton(
                                        R.string.common_word_yes,
                                        (d2, w) -> {
                                            int currentIndex = themesList.indexOf(theme);
                                            if (currentIndex < 0) {
                                                SketchwareUtil.toastError(
                                                        Helper.getResString(
                                                                R.string
                                                                        .common_error_an_error_occurred));
                                                d.dismiss();
                                                return;
                                            }
                                            themesList.remove(theme);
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
                                            adapter = new StylesAdapter(themesList, this, notesMap);
                                            ThemesEditor.this.binding.recyclerView.setAdapter(
                                                    adapter);
                                            d.dismiss();
                                            updateNoContentLayout();
                                            markDraftChanged(theme);
                                        })
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .create()
                                .show());
        dialog.setNegativeButton(R.string.common_word_cancel, null);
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

    public void showThemeAttributesDialog(StyleModel theme) {
        if (theme == null) {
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
                        theme.getStyleName()));

        attributesAdapter = new PropertyInputItem.AttributesAdapter();
        attributesAdapter.setOnItemClickListener(
                new PropertyInputItem.AttributesAdapter.ItemClickListener() {
                    @Override
                    public void onItemClick(LinkedHashMap<String, String> attributes, String attr) {
                        showAttributeDialog(theme, attr);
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
                                            theme.setAttributes(attributes);
                                            attributesAdapter.submitList(
                                                    new ArrayList<>(attributes.keySet()));
                                            markDraftChanged(theme);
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
        var attributes = theme.getAttributes();
        attributesAdapter.setAttributes(attributes);
        List<String> keys = new ArrayList<>(attributes.keySet());
        attributesAdapter.submitList(keys);

        binding.add.setOnClickListener(v -> showAttributeDialog(theme, ""));
    }

    private void showAttributeDialog(StyleModel theme, String attr) {
        boolean isEditing = !attr.isEmpty();

        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(activity);
        StyleEditorAddAttrBinding binding = StyleEditorAddAttrBinding.inflate(getLayoutInflater());

        if (isEditing) {
            binding.attrName.setText(attr);
            binding.attrValue.setText(theme.getAttribute(attr));
        }

        dialog.setTitle(isEditing ? R.string.attr_title_edit : R.string.attr_title_create);

        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (d, which) -> {
                    String attribute =
                            Objects.requireNonNull(binding.attrName.getText()).toString();
                    String value = Objects.requireNonNull(binding.attrValue.getText()).toString();

                    if (attribute.isEmpty() || value.isEmpty()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.error_fill_all_fields));
                        return;
                    }

                    if (!attribute.equals(attr)) theme.getAttributes().remove(attr);

                    theme.addAttribute(attribute, value);
                    attributesAdapter.submitList(new ArrayList<>(theme.getAttributes().keySet()));
                    attributesAdapter.notifyDataSetChanged();
                    markDraftChanged(theme);
                });

        dialog.setNegativeButton(Helper.getResString(R.string.cancel), null);
        dialog.setView(binding.getRoot());
        dialog.show();
    }

    @Override
    public String renderXml() {
        return themesEditorManager.convertStylesToXML(themesList, notesMap);
    }

    @Override
    public String resourcePath() {
        return filePath;
    }

    public ResourceEditorSaveResult.XmlWrite saveThemesFile() {
        if (!hasUnsavedChanges) return ResourceEditorSaveResult.XmlWrite.UNCHANGED;
        return writeResourceXml(filePath, renderXml());
    }
}
