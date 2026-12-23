package pro.sketchware.activities.editor.manage.view.fragments;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Resources;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.view.AddViewActivity;
import pro.sketchware.activities.editor.manage.view.ManageViewActivity;
import pro.sketchware.activities.editor.manage.view.PresetLayoutFactory;
import pro.sketchware.activities.editor.manage.view.PresetSettingActivity;
import pro.sketchware.activities.editor.manage.view.ViewPresetRequestCodes;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.layout.ViewTypeNames;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.databinding.ManageViewListItemBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;

public class ViewFilesFragment extends BaseFragment {

    private static final int REQUEST_CODE_PRESET_ACTIVITY = ViewPresetRequestCodes.ACTIVITY;
    private static final int REQUEST_CODE_ADD_VIEW_ACTIVITY = 265;
    private ActivityResultLauncher<Intent> addViewLauncher;
    private ActivityResultLauncher<Intent> presetLauncher;
    private final int[] widgetIdCounters = new int[ViewBean.VIEW_TYPE_COUNT];
    private RecyclerView activitiesList;
    private Boolean isSelectionMode = false;
    private TextView tvGuide;
    private ProjectFilesAdapter projectFilesAdapter = null;
    private String sc_id;
    private String isAppCompatUsed = "N";
    private ArrayList<ProjectFileBean> activitiesFiles;

    public final String generateWidgetId(int beanType, String xmlName) {
        String baseName = ViewTypeNames.getIdPrefix(beanType);
        int[] nameCounters = widgetIdCounters;
        int counter = nameCounters[beanType] + 1;
        nameCounters[beanType] = counter;
        String candidateId = baseName + counter;
        ArrayList<ViewBean> viewBeans =
                ProjectDataManager.getProjectDataManager(sc_id).getViews(xmlName);
        xmlName = candidateId;

        while (true) {
            boolean nameExists = false;
            for (ViewBean viewBean : viewBeans) {
                if (xmlName.equals(viewBean.id)) {
                    nameExists = true;
                    break;
                }
            }

            if (!nameExists) {
                return xmlName;
            }

            counter = nameCounters[beanType] + 1;
            nameCounters[beanType] = counter;
            xmlName = baseName + counter;
        }
    }

    public final ArrayList<ViewBean> getPresetViews(String presetName) {
        return PresetLayoutFactory.getActivityPresetViews(presetName);
    }

    public void addProjectFile(ProjectFileBean projectFile) {
        activitiesFiles.add(projectFile);
        projectFilesAdapter.notifyDataSetChanged();
    }

    public void setSelectionMode(boolean enabled) {
        isSelectionMode = enabled;
        clearSelection();
        projectFilesAdapter.notifyDataSetChanged();
    }

    public final void updateProjectFileOptions(ProjectFileBean projectFileBean) {
        int position = projectFilesAdapter.layoutPosition;
        if (position < 0 || position >= activitiesFiles.size()) return;
        ProjectFileBean newProjectFile = activitiesFiles.get(position);
        newProjectFile.keyboardSetting = projectFileBean.keyboardSetting;
        newProjectFile.orientation = projectFileBean.orientation;
        newProjectFile.options = projectFileBean.options;

        String drawerName = ProjectFileBean.getDrawerName(newProjectFile.fileName);
        if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            ((ManageViewActivity) getActivity()).addCustomView(drawerName);
        } else {
            ((ManageViewActivity) getActivity()).removeCustomView(drawerName);
        }

        if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                || projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB)) {
            ProjectDataManager.getLibraryManager(sc_id).getCompat().useYn = "Y";
        }
    }

    public ArrayList<ProjectFileBean> getActivitiesFiles() {
        return activitiesFiles;
    }

    public final void applyPreset(ProjectFileBean presetFile) {
        int position = projectFilesAdapter.layoutPosition;
        if (position < 0 || position >= activitiesFiles.size()) return;
        ProjectFileBean projectFileBean = activitiesFiles.get(position);

        ArrayList<ViewBean> fileViewBeans =
                ProjectDataManager.getProjectDataManager(sc_id)
                        .getViews(projectFileBean.getXmlName());
        for (int i = fileViewBeans.size() - 1; i >= 0; --i) {
            ProjectDataManager.getProjectDataManager(sc_id)
                    .removeView(projectFileBean, fileViewBeans.get(i));
        }

        ArrayList<ViewBean> presetViews = getPresetViews(presetFile.presetName);
        for (ViewBean viewBean : ProjectDataStore.getSortedRootViews(presetViews)) {
            viewBean.id = generateWidgetId(viewBean.type, projectFileBean.getXmlName());
            ProjectDataManager.getProjectDataManager(sc_id)
                    .addView(projectFileBean.getXmlName(), viewBean);
            if (viewBean.type == ViewBean.VIEW_TYPE_WIDGET_BUTTON
                    && projectFileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                ProjectDataManager.getProjectDataManager(sc_id)
                        .addEvent(
                                projectFileBean.getJavaName(),
                                EventBean.EVENT_TYPE_VIEW,
                                viewBean.type,
                                viewBean.id,
                                "onClick");
            }
        }
    }

    public void loadProjectFiles() {
        sc_id = requireActivity().getIntent().getStringExtra("sc_id");
        isAppCompatUsed = requireActivity().getIntent().getStringExtra("compatUseYn");
        ArrayList<ProjectFileBean> projectFiles =
                ProjectDataManager.getFileManager(sc_id).getActivities();
        if (projectFiles != null) {
            boolean isMainActivityFile = false;
            for (ProjectFileBean projectFileBean : projectFiles) {
                if (projectFileBean.fileName.equals("main")) {
                    activitiesFiles.add(0, projectFileBean);
                    isMainActivityFile = true;
                } else {
                    activitiesFiles.add(projectFileBean);
                }
            }
            if (!isMainActivityFile) {
                activitiesFiles.add(
                        0, new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY, "main"));
            }
        }
    }

    public final void clearSelection() {
        for (ProjectFileBean projectFileBean : activitiesFiles) {
            projectFileBean.isSelected = false;
        }
    }

    public void removeSelectedFiles() {
        for (int idx = activitiesFiles.size() - 1; idx >= 0; idx--) {
            ProjectFileBean projectFileBean = activitiesFiles.get(idx);
            if (projectFileBean.isSelected) {
                activitiesFiles.remove(idx);
                if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                    ((ManageViewActivity) getActivity())
                            .removeCustomView(
                                    ProjectFileBean.getDrawerName(projectFileBean.fileName));
                }
            }
        }
        projectFilesAdapter.notifyDataSetChanged();
    }

    public void updateGuideVisibility() {
        if (activitiesFiles != null) {
            if (activitiesFiles.isEmpty()) {
                tvGuide.setVisibility(View.VISIBLE);
                activitiesList.setVisibility(View.GONE);
            } else {
                activitiesList.setVisibility(View.VISIBLE);
                tvGuide.setVisibility(View.GONE);
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addViewLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null
                                    && isAdded()) {
                                ProjectFileBean projectFileBean =
                                        result.getData().getParcelableExtra("project_file");
                                if (projectFileBean == null) return;
                                updateProjectFileOptions(projectFileBean);
                                if (projectFilesAdapter.layoutPosition >= 0
                                        && projectFilesAdapter.layoutPosition
                                                < activitiesFiles.size()) {
                                    projectFilesAdapter.notifyItemChanged(
                                            projectFilesAdapter.layoutPosition);
                                }
                            }
                        });
        presetLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null
                                    && isAdded()) {
                                ProjectFileBean projectFileBean =
                                        result.getData().getParcelableExtra("preset_data");
                                if (projectFileBean == null) return;
                                updateProjectFileOptions(projectFileBean);
                                applyPreset(projectFileBean);
                                if (projectFilesAdapter.layoutPosition >= 0
                                        && projectFilesAdapter.layoutPosition
                                                < activitiesFiles.size()) {
                                    projectFilesAdapter.notifyItemChanged(
                                            projectFilesAdapter.layoutPosition);
                                }
                            }
                        });
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        if (savedInstanceState == null) {
            loadProjectFiles();
        } else {
            sc_id = savedInstanceState.getString("sc_id");
            isAppCompatUsed = savedInstanceState.getString("compatUseYn");
            activitiesFiles = savedInstanceState.getParcelableArrayList("activities");
        }

        projectFilesAdapter.notifyDataSetChanged();
        updateGuideVisibility();
    }

    @Override
    public View onCreateView(
            LayoutInflater layoutInflater, ViewGroup parent, Bundle savedInstanceState) {
        ViewGroup root =
                (ViewGroup) layoutInflater.inflate(R.layout.fr_manage_view_list, parent, false);
        activitiesFiles = new ArrayList<>();
        activitiesList = root.findViewById(R.id.list_activities);
        activitiesList.setHasFixedSize(true);
        activitiesList.setLayoutManager(new LinearLayoutManager(getContext()));
        projectFilesAdapter = new ProjectFilesAdapter(activitiesList);
        activitiesList.setAdapter(projectFilesAdapter);
        tvGuide = root.findViewById(R.id.tv_guide);
        tvGuide.setText(R.string.design_manager_view_description_guide_create_activity);
        return root;
    }

    @Override
    public void onSaveInstanceState(Bundle newState) {
        newState.putString("sc_id", sc_id);
        newState.putString("compatUseYn", isAppCompatUsed);
        newState.putParcelableArrayList("activities", activitiesFiles);
        super.onSaveInstanceState(newState);
    }

    public class ProjectFilesAdapter extends RecyclerView.Adapter<ProjectFilesAdapter.ViewHolder> {
        public int layoutPosition = -1;

        public ProjectFilesAdapter(RecyclerView recyclerView) {
            if (recyclerView.getLayoutManager() instanceof LinearLayoutManager) {
                recyclerView.addOnScrollListener(
                        new RecyclerView.OnScrollListener() {
                            @Override
                            public void onScrolled(
                                    @NonNull RecyclerView recyclerView, int dx, int dy) {
                                super.onScrolled(recyclerView, dx, dy);
                                if (dy > 2) {
                                    if (((ManageViewActivity) requireActivity()).fab.isEnabled()) {
                                        ((ManageViewActivity) requireActivity()).fab.hide();
                                    }
                                } else if (dy < -2
                                        && ((ManageViewActivity) requireActivity())
                                                .fab.isEnabled()) {
                                    ((ManageViewActivity) requireActivity()).fab.show();
                                }
                            }
                        });
            }
        }

        @Override
        public int getItemCount() {
            return activitiesFiles != null ? activitiesFiles.size() : 0;
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
            ProjectFileBean projectFileBean = activitiesFiles.get(position);

            // Displaying selection state
            viewHolder.binding.chkSelect.setChecked(projectFileBean.isSelected);
            viewHolder.binding.chkSelect.setVisibility(
                    position == 0 ? View.GONE : isSelectionMode ? View.VISIBLE : View.GONE);
            viewHolder.binding.imgActivity.setVisibility(
                    isSelectionMode && position != 0 ? View.GONE : View.VISIBLE);

            viewHolder.binding.imgActivity.setImageResource(
                    getImageResByOptions(projectFileBean.options));
            viewHolder.binding.tvScreenName.setText(projectFileBean.getXmlName());
            viewHolder.binding.tvActivityName.setText(projectFileBean.getJavaName());
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ManageViewListItemBinding binding =
                    ManageViewListItemBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        private int getImageResByOptions(int options) {
            String option = String.format("%4s", Integer.toBinaryString(options)).replace(' ', '0');
            Resources resources = getContext().getResources();
            int resId =
                    resources.getIdentifier(
                            "activity_" + option, "drawable", getContext().getPackageName());
            return resId != 0 ? resId : R.drawable.default_image;
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            private final ManageViewListItemBinding binding;

            public ViewHolder(ManageViewListItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;

                binding.viewItem.setOnClickListener(
                        view -> {
                            if (!UIHelper.isClickThrottled()) {
                                layoutPosition = getBindingAdapterPosition();
                                if (layoutPosition == RecyclerView.NO_POSITION
                                        || layoutPosition < 0
                                        || layoutPosition >= activitiesFiles.size()) return;
                                ProjectFileBean projectFileBean =
                                        activitiesFiles.get(layoutPosition);

                                if (isSelectionMode) {
                                    if (layoutPosition != 0) {
                                        projectFileBean.isSelected = !projectFileBean.isSelected;
                                        binding.chkSelect.setChecked(projectFileBean.isSelected);
                                        notifyItemChanged(layoutPosition);
                                    }
                                } else {
                                    Intent intent = new Intent(getContext(), AddViewActivity.class);
                                    intent.putStringArrayListExtra(
                                            "screen_names",
                                            ((ManageViewActivity) requireActivity())
                                                    .getProjectLayoutFiles());
                                    intent.putExtra("project_file", projectFileBean);
                                    intent.putExtra("request_code", REQUEST_CODE_ADD_VIEW_ACTIVITY);
                                    addViewLauncher.launch(intent);
                                }
                            }
                        });

                binding.viewItem.setOnLongClickListener(
                        view -> {
                            layoutPosition = getBindingAdapterPosition();
                            if (layoutPosition == RecyclerView.NO_POSITION
                                    || layoutPosition < 0
                                    || layoutPosition >= activitiesFiles.size()) return true;
                            if (layoutPosition == 0) {
                                Toast.makeText(
                                                getContext(),
                                                Helper.getResString(
                                                        R.string.error_main_activity_cannot_delete),
                                                Toast.LENGTH_SHORT)
                                        .show();
                                return true;
                            }
                            ((ManageViewActivity) getActivity()).setSelectionMode(true);
                            ProjectFileBean projectFileBean = activitiesFiles.get(layoutPosition);
                            projectFileBean.isSelected = !projectFileBean.isSelected;
                            binding.chkSelect.setChecked(projectFileBean.isSelected);
                            notifyItemChanged(layoutPosition);
                            return true;
                        });

                binding.imgPresetSetting.setOnClickListener(
                        view -> {
                            if (!UIHelper.isClickThrottled()) {
                                layoutPosition = getBindingAdapterPosition();
                                if (layoutPosition == RecyclerView.NO_POSITION
                                        || layoutPosition < 0
                                        || layoutPosition >= activitiesFiles.size()) return;
                                Intent intent =
                                        new Intent(getContext(), PresetSettingActivity.class);
                                intent.putExtra("request_code", REQUEST_CODE_PRESET_ACTIVITY);
                                intent.putExtra("edit_mode", true);
                                presetLauncher.launch(intent);
                            }
                        });
            }
        }
    }
}
