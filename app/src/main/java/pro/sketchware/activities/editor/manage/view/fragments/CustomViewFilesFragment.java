package pro.sketchware.activities.editor.manage.view.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.view.PresetLayoutFactory;
import pro.sketchware.activities.editor.manage.view.PresetSettingActivity;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.SelectableBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.util.UIHelper;

public class CustomViewFilesFragment extends BaseFragment {
    public RecyclerView recyclerView;

    public String projectId;

    public ArrayList<ProjectFileBean> projectFiles;

    public FileListAdapter adapter = null;

    public Boolean isSelectionMode = Boolean.valueOf(false);

    public TextView emptyText;

    private final PresetLayoutFactory presets = new PresetLayoutFactory();
    private final ActivityResultLauncher<Intent> presetLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(), this::applyPreset);

    private void applyPreset(ActivityResult result) {
        Intent data = result.getData();
        if (result.getResultCode() != Activity.RESULT_OK || data == null) return;
        ProjectFileBean preset = data.getParcelableExtra("preset_data");
        if (preset == null) return;
        for (int i = 0; i < projectFiles.size(); i++) {
            ProjectFileBean target = projectFiles.get(i);
            if (target.fileType == preset.fileType && target.fileName.equals(preset.fileName)) {
                presets.replaceViews(projectId, target, preset.presetName);
                adapter.notifyItemChanged(i);
                return;
            }
        }
    }

    public void addProjectFile(ProjectFileBean fileBean) {
        projectFiles.add(fileBean);
        adapter.notifyDataSetChanged();
    }

    public void addCustomView(String fileName) {
        boolean found = false;
        for (ProjectFileBean bean : projectFiles) {
            if (bean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER
                    && bean.fileName.equals(fileName)) {
                found = true;
                break;
            }
        }
        if (!found) {
            projectFiles.add(
                    new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, fileName));
            adapter.notifyDataSetChanged();
        }
    }

    public void setSelectionMode(boolean selectionModeEnabled) {
        isSelectionMode = Boolean.valueOf(selectionModeEnabled);
        deselectAll();
        adapter.notifyDataSetChanged();
    }

    public void removeCustomView(String fileName) {
        for (ProjectFileBean projectFileBean : projectFiles) {
            if (projectFileBean.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER
                    && projectFileBean.fileName.equals(fileName)) {
                projectFiles.remove(projectFileBean);
                break;
            }
        }
        adapter.notifyDataSetChanged();
    }

    public ArrayList<ProjectFileBean> getProjectFiles() {
        return projectFiles;
    }

    public void loadCustomViews() {
        ArrayList<ProjectFileBean> customViews =
                ProjectDataManager.getFileManager(projectId).getCustomViews();
        if (customViews == null) return;
        for (ProjectFileBean projectFileBean : customViews) projectFiles.add(projectFileBean);
    }

    public final void deselectAll() {
        for (ProjectFileBean bean : projectFiles) bean.isSelected = false;
    }

    public void removeSelectedFiles() {
        for (int idx = projectFiles.size() - 1; idx >= 0; idx--) {
            if (((SelectableBean) projectFiles.get(idx)).isSelected) {
                projectFiles.remove(idx);
            }
        }
        adapter.notifyDataSetChanged();
    }

    public void updateEmptyState() {
        ArrayList<ProjectFileBean> filesList = projectFiles;
        if (filesList != null)
            if (filesList.size() == 0) {
                emptyText.setVisibility(View.VISIBLE);
                recyclerView.setVisibility(View.GONE);
            } else {
                emptyText.setVisibility(View.GONE);
                recyclerView.setVisibility(View.VISIBLE);
            }
    }

    public void onActivityCreated(Bundle savedInstanceState) {
        super.onActivityCreated(savedInstanceState);
        if (savedInstanceState == null) {
            loadCustomViews();
        } else {
            projectId = savedInstanceState.getString("sc_id");
            projectFiles = savedInstanceState.getParcelableArrayList("custom_views");
        }
        recyclerView.getAdapter().notifyDataSetChanged();
        updateEmptyState();
    }

    public View onCreateView(
            LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        ViewGroup viewGroup =
                (ViewGroup) inflater.inflate(R.layout.fr_manage_view_list, container, false);
        projectFiles = new ArrayList<>();
        recyclerView = (RecyclerView) viewGroup.findViewById(R.id.list_activities);
        recyclerView.setHasFixedSize(true);
        recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        adapter = new FileListAdapter(this, recyclerView);
        recyclerView.setAdapter(adapter);
        if (savedInstanceState == null) {
            projectId = requireActivity().getIntent().getStringExtra("sc_id");
        } else {
            projectId = savedInstanceState.getString("sc_id");
        }
        emptyText = (TextView) viewGroup.findViewById(R.id.tv_guide);
        emptyText.setText(
                getString(R.string.design_manager_view_description_guide_create_custom_view));
        return viewGroup;
    }

    public void onSaveInstanceState(Bundle savedInstanceState) {
        savedInstanceState.putString("sc_id", projectId);
        savedInstanceState.putParcelableArrayList("custom_views", projectFiles);
        super.onSaveInstanceState(savedInstanceState);
    }

    public class FileListAdapter extends RecyclerView.Adapter<FileListAdapter.ViewHolder> {
        public int selectedPosition = -1;

        public final CustomViewFilesFragment outerAdapter;

        public FileListAdapter(CustomViewFilesFragment this$0, RecyclerView recyclerView) {
            outerAdapter = this$0;
            if (recyclerView.getLayoutManager() instanceof LinearLayoutManager)
                recyclerView.addOnScrollListener(new ViewFileScrollListener(this, this$0));
        }

        public int getItemCount() {
            return (outerAdapter.projectFiles != null) ? outerAdapter.projectFiles.size() : 0;
        }

        public void onBindViewHolder(ViewHolder holder, int position) {
            if (outerAdapter.isSelectionMode.booleanValue()) {
                holder.deleteContainer.setVisibility(View.VISIBLE);
                holder.activityIcon.setVisibility(View.GONE);
            } else {
                holder.deleteContainer.setVisibility(View.GONE);
                holder.activityIcon.setVisibility(View.VISIBLE);
            }
            ProjectFileBean projectFileBean = outerAdapter.projectFiles.get(position);
            holder.activityIcon.setImageResource(R.drawable.activity_preset_1);
            holder.checkbox.setChecked(((SelectableBean) projectFileBean).isSelected);
            position = projectFileBean.fileType;
            if (position == 1) {
                holder.screenName.setText(projectFileBean.getXmlName());
            } else if (position == 2) {
                holder.checkbox.setVisibility(View.GONE);
                holder.activityIcon.setImageResource(R.drawable.activity_0110);
                holder.screenName.setText(
                        projectFileBean.fileName != null && !projectFileBean.fileName.isEmpty()
                                ? projectFileBean.fileName.substring(1)
                                : "");
            }
            if (((SelectableBean) projectFileBean).isSelected) {
                holder.deleteIcon.setImageResource(R.drawable.ic_checkmark_green_48dp);
                return;
            }
            holder.deleteIcon.setImageResource(R.drawable.ic_trashcan_white_48dp);
        }

        public ViewHolder onCreateViewHolder(ViewGroup parent, int position) {
            return new ViewHolder(
                    this,
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.manage_view_custom_list_item, parent, false));
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            public CheckBox checkbox;

            public ImageView activityIcon;

            public ImageView deleteIcon;

            public TextView screenName;

            public LinearLayout deleteContainer;

            public ImageView presetIcon;

            public final CustomViewFilesFragment.FileListAdapter adapterRef;

            public ViewHolder(CustomViewFilesFragment.FileListAdapter this$0, View itemView) {
                super(itemView);
                adapterRef = this$0;
                checkbox = (CheckBox) itemView.findViewById(R.id.chk_select);
                activityIcon = (ImageView) itemView.findViewById(R.id.img_activity);
                screenName = (TextView) itemView.findViewById(R.id.tv_screen_name);
                deleteContainer = (LinearLayout) itemView.findViewById(R.id.delete_img_container);
                deleteIcon = (ImageView) itemView.findViewById(R.id.img_delete);
                presetIcon = (ImageView) itemView.findViewById(R.id.img_preset_setting);
                checkbox.setVisibility(View.GONE);
                itemView.setOnClickListener(new ViewFileClickListener(this, this$0));
                itemView.setOnLongClickListener(new ViewFileLongClickListener(this, this$0));
                presetIcon.setOnClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION || UIHelper.isClickThrottled())
                                return;
                            presetLauncher.launch(
                                    PresetSettingActivity.editIntent(
                                            requireContext(), projectFiles.get(position)));
                        });
            }
        }
    }
}
