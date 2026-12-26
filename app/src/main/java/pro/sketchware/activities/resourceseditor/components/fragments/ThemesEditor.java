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
        refreshAdapter();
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
                    refreshAdapter();
                    activity.checkForInvalidResources();
                    updateNoContentLayout();
                    if (hasUnsavedChanges) {
                        this.filePath = activity.themesFilePath;
                    }
                });
    }

    private void refreshAdapter() {
        adapter = new StylesAdapter(themesList, this, notesMap);
        adapter.filter(activity.getResourceSearchQuery());
        binding.recyclerView.setAdapter(adapter);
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
        showEditThemeDialog(null);
    }

    public void showEditThemeDialog(@Nullable StyleModel theme) {
        new StyleEditorDialog(
                        this,
                        themesList,
                        notesMap,
                        () -> {
                            refreshAdapter();
                            updateNoContentLayout();
                        })
                .show(theme);
    }

    public void showThemeAttributesDialog(StyleModel theme) {
        if (theme == null) {
            SketchwareUtil.toastError(Helper.getResString(R.string.common_error_an_error_occurred));
            return;
        }
        new ResourceAttributesDialog(this, theme).show(theme.getStyleName());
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
