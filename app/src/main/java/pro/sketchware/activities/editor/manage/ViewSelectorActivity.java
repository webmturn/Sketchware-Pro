package pro.sketchware.activities.editor.manage;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.view.AddCustomViewActivity;
import pro.sketchware.activities.editor.manage.view.AddViewActivity;
import pro.sketchware.activities.editor.manage.view.PresetLayoutFactory;
import pro.sketchware.activities.editor.manage.view.PresetSettingActivity;
import pro.sketchware.activities.editor.manage.view.ViewPresetRequestCodes;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.layout.ViewTypeNames;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectFileManager;
import pro.sketchware.databinding.FileSelectorPopupSelectXmlActivityItemBinding;
import pro.sketchware.databinding.FileSelectorPopupSelectXmlBinding;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.ThemeUtils;
import pro.sketchware.util.UI;
import pro.sketchware.util.UIHelper;

public class ViewSelectorActivity extends BaseAppCompatActivity {
    private ActivityResultLauncher<Intent> addActivityLauncher;
    private ActivityResultLauncher<Intent> editActivityLauncher;
    private ActivityResultLauncher<Intent> addCustomViewLauncher;
    private ActivityResultLauncher<Intent> presetLauncher;
    private int lastPresetRequestCode;
    private final int[] widgetTypeCounts = new int[ViewBean.VIEW_TYPE_COUNT];
    private final int TAB_ACTIVITY = ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY;
    private final int TAB_CUSTOM_VIEW = ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW;
    private ViewSelectorAdapter viewSelectorAdapter;
    private String sc_id;
    private ProjectFileBean projectFile;
    private String currentXml;
    private int selectedTab;
    private boolean isCustomView = false;
    private FileSelectorPopupSelectXmlBinding binding;

    private int getViewIcon(int i) {
        String replace = String.format("%4s", Integer.toBinaryString(i)).replace(' ', '0');
        int resId =
                getApplicationContext()
                        .getResources()
                        .getIdentifier(
                                "activity_" + replace,
                                "drawable",
                                getApplicationContext().getPackageName());
        return resId != 0 ? resId : R.drawable.default_image;
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.ani_fade_in, R.anim.ani_fade_out);
    }

    private ArrayList<String> getScreenNames() {
        ArrayList<String> screenNames = new ArrayList<>();
        ArrayList<ProjectFileBean> activities =
                ProjectDataManager.getFileManager(sc_id).getActivities();
        if (activities != null) {
            for (ProjectFileBean projectFileBean : activities) {
                screenNames.add(projectFileBean.fileName);
            }
        }
        ArrayList<ProjectFileBean> customViews =
                ProjectDataManager.getFileManager(sc_id).getCustomViews();
        if (customViews != null) {
            for (ProjectFileBean projectFileBean : customViews) {
                screenNames.add(projectFileBean.fileName);
            }
        }
        return screenNames;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        enableEdgeToEdgeNoContrast();
        super.onCreate(savedInstanceState);
        addActivityLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                ProjectFileBean projectFile =
                                        result.getData().getParcelableExtra("project_file");
                                if (projectFile == null) return;
                                ProjectDataManager.getFileManager(sc_id)
                                        .addProjectFile(projectFile);
                                if (projectFile.hasActivityOption(
                                        ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                                    ProjectDataManager.getFileManager(sc_id)
                                            .addFile(2, projectFile.getDrawerName());
                                }
                                if (result.getData().hasExtra("preset_views")) {
                                    addPresetViews(
                                            projectFile,
                                            result.getData()
                                                    .getParcelableArrayListExtra("preset_views"));
                                }
                                ProjectDataManager.getFileManager(sc_id).refreshNameLists();
                                ProjectDataManager.getFileManager(sc_id).saveToBackup();
                                viewSelectorAdapter.notifyDataSetChanged();
                            }
                        });
        editActivityLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                ProjectFileBean projectFile =
                                        result.getData().getParcelableExtra("project_file");
                                if (projectFile == null) return;
                                ProjectFileBean activity =
                                        ProjectDataManager.getFileManager(sc_id)
                                                .getActivities()
                                                .get(viewSelectorAdapter.selectedItem);
                                activity.keyboardSetting = projectFile.keyboardSetting;
                                activity.orientation = projectFile.orientation;
                                activity.options = projectFile.options;
                                if (projectFile.hasActivityOption(
                                        ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                                    if (ProjectDataManager.getFileManager(sc_id)
                                                    .getFileByXmlName(
                                                            projectFile.getDrawerXmlName())
                                            == null) {
                                        ProjectDataManager.getFileManager(sc_id)
                                                .addFile(2, projectFile.getDrawerName());
                                    }
                                } else {
                                    ProjectDataManager.getFileManager(sc_id)
                                            .removeFile(2, projectFile.getDrawerName());
                                }
                                if (projectFile.hasActivityOption(
                                                ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                                        || projectFile.hasActivityOption(
                                                ProjectFileBean.OPTION_ACTIVITY_FAB)) {
                                    ProjectDataManager.getLibraryManager(sc_id).getCompat().useYn =
                                            "Y";
                                }
                                viewSelectorAdapter.notifyItemChanged(
                                        viewSelectorAdapter.selectedItem);
                                Intent intent = new Intent();
                                intent.putExtra("project_file", projectFile);
                                setResult(RESULT_OK, intent);
                            }
                        });
        addCustomViewLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                ProjectFileBean projectFile =
                                        result.getData().getParcelableExtra("project_file");
                                if (projectFile == null) return;
                                ProjectDataManager.getFileManager(sc_id)
                                        .addProjectFile(projectFile);
                                if (result.getData().hasExtra("preset_views")) {
                                    addPresetViews(
                                            projectFile,
                                            result.getData()
                                                    .getParcelableArrayListExtra("preset_views"));
                                }
                                ProjectDataManager.getFileManager(sc_id).refreshNameLists();
                                ProjectDataManager.getFileManager(sc_id).saveToBackup();
                                viewSelectorAdapter.notifyDataSetChanged();
                            }
                        });
        presetLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                ProjectFileBean presetData =
                                        result.getData().getParcelableExtra("preset_data");
                                if (presetData == null) return;
                                if (lastPresetRequestCode == ViewPresetRequestCodes.ACTIVITY) {
                                    ProjectFileBean activity =
                                            ProjectDataManager.getFileManager(sc_id)
                                                    .getActivities()
                                                    .get(viewSelectorAdapter.selectedItem);
                                    activity.keyboardSetting = presetData.keyboardSetting;
                                    activity.orientation = presetData.orientation;
                                    activity.options = presetData.options;
                                    if (presetData.hasActivityOption(
                                                    ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                                            || presetData.hasActivityOption(
                                                    ProjectFileBean.OPTION_ACTIVITY_FAB)) {
                                        ProjectDataManager.getLibraryManager(sc_id)
                                                        .getCompat()
                                                        .useYn =
                                                "Y";
                                    }
                                    replaceWithPresetViews(
                                            presetData, activity, lastPresetRequestCode);
                                    ProjectDataManager.getFileManager(sc_id).refreshNameLists();
                                    viewSelectorAdapter.notifyDataSetChanged();
                                    Intent resultIntent = new Intent();
                                    resultIntent.putExtra("project_file", activity);
                                    setResult(RESULT_OK, resultIntent);
                                } else {
                                    ProjectFileBean customView =
                                            ProjectDataManager.getFileManager(sc_id)
                                                    .getCustomViews()
                                                    .get(viewSelectorAdapter.selectedItem);
                                    replaceWithPresetViews(
                                            presetData, customView, lastPresetRequestCode);
                                    ProjectDataManager.getFileManager(sc_id).refreshNameLists();
                                    viewSelectorAdapter.notifyDataSetChanged();
                                    Intent resultIntent = new Intent();
                                    resultIntent.putExtra("project_file", customView);
                                    setResult(RESULT_OK, resultIntent);
                                }
                            }
                        });
        binding = FileSelectorPopupSelectXmlBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (savedInstanceState == null) {
            Intent intent = getIntent();
            sc_id = intent.getStringExtra("sc_id");
            currentXml = intent.getStringExtra("current_xml");
            isCustomView = intent.getBooleanExtra("is_custom_view", false);
        } else {
            sc_id = savedInstanceState.getString("sc_id");
            currentXml = savedInstanceState.getString("current_xml");
            isCustomView = savedInstanceState.getBoolean("is_custom_view");
        }

        if (isCustomView) {
            selectedTab = TAB_CUSTOM_VIEW;
        } else {
            selectedTab = TAB_ACTIVITY;
        }

        binding.optionsSelector.check(
                selectedTab == TAB_ACTIVITY ? R.id.option_view : R.id.option_custom_view);
        binding.emptyMessage.setText(R.string.design_manager_view_message_no_view);
        viewSelectorAdapter = new ViewSelectorAdapter();
        binding.listXml.setHasFixedSize(true);
        binding.listXml.setAdapter(viewSelectorAdapter);
        binding.listXml.addOnScrollListener(
                new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                        if (dy > 0) {
                            binding.createNewView.hide();
                        } else {
                            binding.createNewView.show();
                        }
                    }
                });
        binding.optionsSelector.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (isChecked) {
                        if (checkedId == R.id.option_view) {
                            selectedTab = TAB_ACTIVITY;
                        } else if (checkedId == R.id.option_custom_view) {
                            selectedTab = TAB_CUSTOM_VIEW;
                        }
                        viewSelectorAdapter.notifyDataSetChanged();
                        binding.emptyMessage.setVisibility(
                                viewSelectorAdapter.getItemCount() == 0 ? View.VISIBLE : View.GONE);
                    }
                });
        binding.createNewView.setOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        if (selectedTab == TAB_ACTIVITY) {
                            Intent intent =
                                    new Intent(getApplicationContext(), AddViewActivity.class);
                            intent.putStringArrayListExtra("screen_names", getScreenNames());
                            intent.putExtra("request_code", 264);
                            addActivityLauncher.launch(intent);
                        } else if (selectedTab == TAB_CUSTOM_VIEW) {
                            Intent intent =
                                    new Intent(
                                            getApplicationContext(), AddCustomViewActivity.class);
                            intent.putStringArrayListExtra("screen_names", getScreenNames());
                            addCustomViewLauncher.launch(intent);
                        }
                    }
                });
        binding.container.setOnClickListener(v -> finish());
        overridePendingTransition(R.anim.ani_fade_in, R.anim.ani_fade_out);

        UI.addSystemWindowInsetToPadding(binding.container, true, true, true, false);
        UI.addSystemWindowInsetToMargin(binding.createNewView, false, false, false, true);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putString("sc_id", sc_id);
        outState.putString("current_xml", currentXml);
        outState.putBoolean("is_custom_view", isCustomView);
        super.onSaveInstanceState(outState);
    }

    private void addPresetViews(ProjectFileBean projectFile, ArrayList<ViewBean> presetViews) {
        ProjectDataManager.getProjectDataManager(sc_id);
        for (ViewBean view : ProjectDataStore.getSortedRootViews(presetViews)) {
            view.id = generateUniqueViewId(view.type, projectFile.getXmlName());
            ProjectDataManager.getProjectDataManager(sc_id).addView(projectFile.getXmlName(), view);
            if (view.type == ViewBean.VIEW_TYPE_WIDGET_BUTTON
                    && projectFile.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                ProjectDataManager.getProjectDataManager(sc_id)
                        .addEvent(projectFile.getJavaName(), 1, view.type, view.id, "onClick");
            }
        }
    }

    private void replaceWithPresetViews(
            ProjectFileBean presetData, ProjectFileBean projectFile, int requestCode) {
        ArrayList<ViewBean> d =
                ProjectDataManager.getProjectDataManager(sc_id).getViews(projectFile.getXmlName());
        for (int size = d.size() - 1; size >= 0; size--) {
            ProjectDataManager.getProjectDataManager(sc_id).removeView(projectFile, d.get(size));
        }
        ArrayList<ViewBean> a = getPresetViews(presetData.presetName, requestCode);
        ProjectDataManager.getProjectDataManager(sc_id);
        for (ViewBean view : ProjectDataStore.getSortedRootViews(a)) {
            view.id = generateUniqueViewId(view.type, projectFile.getXmlName());
            ProjectDataManager.getProjectDataManager(sc_id).addView(projectFile.getXmlName(), view);
            if (view.type == ViewBean.VIEW_TYPE_WIDGET_BUTTON
                    && projectFile.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                ProjectDataManager.getProjectDataManager(sc_id)
                        .addEvent(projectFile.getJavaName(), 1, view.type, view.id, "onClick");
            }
        }
    }

    private ArrayList<ViewBean> getPresetViews(String presetName, int requestCode) {
        ArrayList<ViewBean> views = new ArrayList<>();
        return switch (requestCode) {
            case ViewPresetRequestCodes.ACTIVITY ->
                    PresetLayoutFactory.getActivityPresetViews(presetName);
            case ViewPresetRequestCodes.LIST_ITEM ->
                    PresetLayoutFactory.getListItemPresetViews(presetName);
            case ViewPresetRequestCodes.DRAWER ->
                    PresetLayoutFactory.getDrawerPresetViews(presetName);
            default -> views;
        };
    }

    private String generateUniqueViewId(int viewType, String xmlName) {
        String typeName = ViewTypeNames.getIdPrefix(viewType);
        StringBuilder sb = new StringBuilder();
        sb.append(typeName);
        int count = widgetTypeCounts[viewType] + 1;
        widgetTypeCounts[viewType] = count;
        sb.append(count);
        String candidateId = sb.toString();
        ArrayList<ViewBean> views =
                ProjectDataManager.getProjectDataManager(sc_id).getViews(xmlName);
        while (true) {
            boolean isDuplicate = false;
            for (ViewBean viewBean : views) {
                if (candidateId.equals(viewBean.id)) {
                    isDuplicate = true;
                    break;
                }
            }
            if (!isDuplicate) {
                return candidateId;
            }
            sb = new StringBuilder();
            sb.append(typeName);
            count = widgetTypeCounts[viewType] + 1;
            widgetTypeCounts[viewType] = count;
            sb.append(count);
            candidateId = sb.toString();
        }
    }

    private int getRequestCode(ProjectFileBean projectFileBean) {
        if (selectedTab == 0) {
            return ViewPresetRequestCodes.ACTIVITY;
        }
        return projectFileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW
                ? ViewPresetRequestCodes.LIST_ITEM
                : ViewPresetRequestCodes.DRAWER;
    }

    private class ViewSelectorAdapter extends RecyclerView.Adapter<ViewSelectorAdapter.ViewHolder> {
        private int selectedItem = -1;

        @Override
        public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
            if (selectedTab == TAB_ACTIVITY) {
                viewHolder.itemBinding.tvFilename.setVisibility(View.VISIBLE);
                viewHolder.itemBinding.tvLinkedFilename.setVisibility(View.VISIBLE);
                ProjectFileBean projectFileBean =
                        ProjectDataManager.getFileManager(sc_id).getActivities().get(position);
                String xmlName = projectFileBean.getXmlName();
                if (currentXml.equals(xmlName)) {
                    viewHolder.itemBinding.cardView.setStrokeColor(
                            ThemeUtils.getColor(ViewSelectorActivity.this, R.attr.colorPrimary));
                    viewHolder.itemBinding.cardView.setStrokeWidth(SketchwareUtil.dpToPx(3f));
                } else {
                    viewHolder.itemBinding.cardView.setStrokeWidth(SketchwareUtil.dpToPx(0f));
                }
                String javaName = projectFileBean.getJavaName();
                viewHolder.itemBinding.imgEdit.setVisibility(View.VISIBLE);
                viewHolder.itemBinding.imgView.setImageResource(
                        getViewIcon(projectFileBean.options));
                viewHolder.itemBinding.tvFilename.setText(xmlName);
                viewHolder.itemBinding.tvLinkedFilename.setVisibility(View.VISIBLE);
                viewHolder.itemBinding.tvLinkedFilename.setText(javaName);
            } else if (selectedTab == TAB_CUSTOM_VIEW) {
                viewHolder.itemBinding.imgEdit.setVisibility(View.GONE);
                viewHolder.itemBinding.tvLinkedFilename.setVisibility(View.GONE);
                ProjectFileBean customView =
                        ProjectDataManager.getFileManager(sc_id).getCustomViews().get(position);
                if (currentXml.equals(customView.getXmlName())) {
                    viewHolder.itemBinding.cardView.setStrokeColor(
                            ThemeUtils.getColor(ViewSelectorActivity.this, R.attr.colorPrimary));
                    viewHolder.itemBinding.cardView.setStrokeWidth(SketchwareUtil.dpToPx(3f));
                } else {
                    viewHolder.itemBinding.cardView.setStrokeWidth(SketchwareUtil.dpToPx(0f));
                }
                if (customView.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER) {
                    viewHolder.itemBinding.imgView.setImageResource(getViewIcon(4));
                    viewHolder.itemBinding.tvFilename.setText(
                            customView.fileName != null && !customView.fileName.isEmpty()
                                    ? customView.fileName.substring(1)
                                    : "");
                } else {
                    viewHolder.itemBinding.imgView.setImageResource(getViewIcon(3));
                    viewHolder.itemBinding.tvFilename.setText(customView.getXmlName());
                }
            }
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            FileSelectorPopupSelectXmlActivityItemBinding binding =
                    FileSelectorPopupSelectXmlActivityItemBinding.inflate(inflater, parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public int getItemCount() {
            binding.emptyMessage.setVisibility(View.GONE);
            ProjectFileManager ProjectFileManager = ProjectDataManager.getFileManager(sc_id);
            ArrayList<ProjectFileBean> list =
                    switch (selectedTab) {
                        case TAB_ACTIVITY -> ProjectFileManager.getActivities();
                        case TAB_CUSTOM_VIEW -> ProjectFileManager.getCustomViews();
                        default -> null;
                    };
            int size = list != null ? list.size() : 0;
            if (size == 0) {
                binding.emptyMessage.setVisibility(View.VISIBLE);
            }
            return size;
        }

        private class ViewHolder extends RecyclerView.ViewHolder {
            private final FileSelectorPopupSelectXmlActivityItemBinding itemBinding;

            public ViewHolder(@NonNull FileSelectorPopupSelectXmlActivityItemBinding binding) {
                super(binding.getRoot());
                itemBinding = binding;
                itemBinding.cardView.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                selectedItem = pos;
                                ProjectFileManager ProjectFileManager =
                                        ProjectDataManager.getFileManager(sc_id);
                                ArrayList<ProjectFileBean> list =
                                        switch (selectedTab) {
                                            case TAB_ACTIVITY -> ProjectFileManager.getActivities();
                                            case TAB_CUSTOM_VIEW ->
                                                    ProjectFileManager.getCustomViews();
                                            default -> null;
                                        };
                                if (list != null) {
                                    projectFile = list.get(pos);
                                }
                                Intent intent = new Intent();
                                intent.putExtra("project_file", projectFile);
                                setResult(RESULT_OK, intent);
                                finish();
                            }
                        });
                itemBinding.actionContainer.setOnClickListener(
                        v -> {
                            if (selectedTab == TAB_ACTIVITY && !UIHelper.isClickThrottled()) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                selectedItem = pos;
                                Intent intent =
                                        new Intent(getApplicationContext(), AddViewActivity.class);
                                intent.putExtra(
                                        "project_file",
                                        ProjectDataManager.getFileManager(sc_id)
                                                .getActivities()
                                                .get(pos));
                                intent.putExtra("request_code", 265);
                                editActivityLauncher.launch(intent);
                            }
                        });
                itemBinding.imgPresetSetting.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                selectedItem = pos;
                                int requestCode =
                                        getRequestCode(
                                                ProjectDataManager.getFileManager(sc_id)
                                                        .getActivities()
                                                        .get(pos));
                                Intent intent =
                                        new Intent(
                                                getApplicationContext(),
                                                PresetSettingActivity.class);
                                intent.putExtra("request_code", requestCode);
                                intent.putExtra("edit_mode", true);
                                lastPresetRequestCode = requestCode;
                                presetLauncher.launch(intent);
                            }
                        });
            }
        }
    }
}
