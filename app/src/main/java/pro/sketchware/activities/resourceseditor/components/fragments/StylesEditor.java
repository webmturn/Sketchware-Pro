package pro.sketchware.activities.resourceseditor.components.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import pro.sketchware.R;
import pro.sketchware.activities.resourceseditor.ResourceEditorDraftState;
import pro.sketchware.activities.resourceseditor.ResourceEditorSaveResult;
import pro.sketchware.activities.resourceseditor.ResourceEditorSnapshotCache;
import pro.sketchware.activities.resourceseditor.ResourcesEditorActivity;
import pro.sketchware.activities.resourceseditor.components.adapters.StylesAdapter;
import pro.sketchware.activities.resourceseditor.components.models.StyleModel;
import pro.sketchware.activities.resourceseditor.components.utils.StylesEditorManager;
import pro.sketchware.databinding.ResourcesEditorFragmentBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class StylesEditor extends ResourceEditorFragment {

    private final ResourceEditorSnapshotCache draftSnapshots = new ResourceEditorSnapshotCache();

    @Override
    protected void invalidateDraftSnapshot(Object changedModel) {
        if (changedModel == null) draftSnapshots.invalidateAll();
        else draftSnapshots.invalidate(changedModel);
    }

    private ResourcesEditorFragmentBinding binding;

    public StylesAdapter adapter;

    private final ArrayList<StyleModel> stylesList = new ArrayList<>();
    private HashMap<Integer, String> notesMap = new HashMap<>();

    public final StylesEditorManager stylesEditorManager = new StylesEditorManager();

    private String filePath;
    private ResourcesEditorActivity activity;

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
        return hasUnsavedChanges ? ResourceEditorDraftState.capture(stylesList, notesMap) : null;
    }

    @Override
    public void restoreDraftState(@NonNull Bundle state, String filePath) {
        restoreSnapshot(ResourceEditorDraftState.fromLegacy(state, StyleModel.class), filePath);
    }

    @Nullable
    @Override
    public ResourceEditorDraftState.Snapshot snapshotDraft() {
        return hasUnsavedChanges ? draftSnapshots.capture(stylesList, notesMap) : null;
    }

    @Override
    public void restoreSnapshot(
            @NonNull ResourceEditorDraftState.Snapshot snapshot, String filePath) {
        draftSnapshots.invalidateAll();
        ResourceEditorDraftState.apply(snapshot, stylesList, notesMap);
        this.filePath = filePath;
        hasUnsavedChanges = true;
        refreshAdapter();
        updateNoContentLayout();
    }

    public void updateStylesList(String filePath, int updateMode, boolean hasUnsavedChangesStatus) {
        if (hasUnsavedChangesStatus) markDraftChanged();
        else markDraftClean();
        this.filePath = filePath;
        boolean isSkippingMode = updateMode == 1;
        boolean isMergeAndReplace = updateMode == 2;

        ArrayList<StyleModel> existingStyles = new ArrayList<>(stylesList);
        HashMap<Integer, String> existingNotes = new HashMap<>(notesMap);

        ArrayList<StyleModel> defaultStyles;

        if ((activity.variant.isEmpty() || hasUnsavedChanges) && !FileUtil.isExistFile(filePath)) {
            String generatedContent = activity.projectFilePaths.getXMLStyle();
            defaultStyles = stylesEditorManager.parseStylesFile(generatedContent);
        } else {
            defaultStyles = stylesEditorManager.parseStylesFile(FileUtil.readFileIfExist(filePath));
        }

        HashMap<Integer, String> defaultNotes = new HashMap<>(stylesEditorManager.notesMap);

        if (isSkippingMode) {
            HashSet<String> existingStyleNames = new HashSet<>();
            for (StyleModel existingStyle : stylesList) {
                existingStyleNames.add(existingStyle.getStyleName());
            }

            for (StyleModel style : defaultStyles) {
                if (!existingStyleNames.contains(style.getStyleName())) {
                    stylesList.add(style);
                }
            }
        } else {
            if (isMergeAndReplace) {
                HashSet<String> newStyleNames = new HashSet<>();
                for (StyleModel style : defaultStyles) {
                    newStyleNames.add(style.getStyleName());
                }

                stylesList.removeIf(
                        existingStyle -> newStyleNames.contains(existingStyle.getStyleName()));
            } else {
                stylesList.clear();
            }
            stylesList.addAll(defaultStyles);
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
                                    existingStyles,
                                    existingNotes,
                                    defaultStyles,
                                    defaultNotes,
                                    stylesList);
                    refreshAdapter();
                    activity.checkForInvalidResources();
                    updateNoContentLayout();
                    if (hasUnsavedChanges) {
                        this.filePath = activity.stylesFilePath;
                    }
                });
    }

    private void refreshAdapter() {
        adapter = new StylesAdapter(stylesList, this, notesMap);
        adapter.filter(activity.getResourceSearchQuery());
        binding.recyclerView.setAdapter(adapter);
    }

    private void updateNoContentLayout() {
        if (stylesList.isEmpty()) {
            binding.noContentLayout.setVisibility(View.VISIBLE);
            binding.noContentTitle.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_title),
                            Helper.getResString(R.string.resource_type_styles)));
            binding.noContentBody.setText(
                    String.format(
                            Helper.getResString(R.string.resource_manager_no_list_body),
                            Helper.getResString(R.string.resource_type_styles_lower)));
        } else {
            binding.noContentLayout.setVisibility(View.GONE);
        }
    }

    public void showAddStyleDialog() {
        showEditStyleDialog(null);
    }

    public void showEditStyleDialog(@Nullable StyleModel style) {
        new StyleEditorDialog(
                        this,
                        stylesList,
                        notesMap,
                        () -> {
                            refreshAdapter();
                            updateNoContentLayout();
                        })
                .show(style);
    }

    public void showStyleAttributesDialog(StyleModel style) {
        if (style == null) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        new ResourceAttributesDialog(this, style).show(style.getStyleName());
    }

    @Override
    public String renderXml() {
        return stylesEditorManager.convertStylesToXML(stylesList, notesMap);
    }

    @Override
    public String resourcePath() {
        return filePath;
    }

    public ResourceEditorSaveResult.XmlWrite saveStylesFile() {
        if (!hasUnsavedChanges) return ResourceEditorSaveResult.XmlWrite.UNCHANGED;
        return writeResourceXml(filePath, renderXml());
    }
}
