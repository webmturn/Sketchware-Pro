package pro.sketchware.activities.editor.manage.view.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.FabScrollListener;
import pro.sketchware.activities.editor.manage.view.ManageViewActivity;
import pro.sketchware.activities.editor.manage.view.PresetLayoutFactory;
import pro.sketchware.activities.editor.manage.view.PresetSettingActivity;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.ManageViewCustomListItemBinding;
import pro.sketchware.util.UIHelper;

public class CustomViewFilesFragment extends BaseFragment {
    public RecyclerView recyclerView;

    public String projectId;

    public ArrayList<ProjectFileBean> projectFiles;

    public FileListAdapter adapter = null;

    private boolean isSelectionMode;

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
        isSelectionMode = selectionModeEnabled;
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
        projectFiles.removeIf(
                file ->
                        file.isSelected
                                && file.fileType == ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW);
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
        recyclerView.addOnScrollListener(
                new FabScrollListener(((ManageViewActivity) requireActivity()).fab));
        adapter = new FileListAdapter();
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
        @Override
        public int getItemCount() {
            return projectFiles.size();
        }

        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            var file = projectFiles.get(position);
            var binding = holder.binding;
            boolean drawer = file.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER;
            boolean selectable = isSelectionMode && !drawer;
            holder.itemView.setClickable(selectable);
            holder.itemView.setLongClickable(!drawer);
            binding.deleteImgContainer.setVisibility(selectable ? View.VISIBLE : View.GONE);
            binding.imgActivity.setVisibility(selectable ? View.GONE : View.VISIBLE);
            binding.imgActivity.setImageResource(
                    drawer ? R.drawable.activity_0110 : R.drawable.activity_preset_1);
            binding.imgDelete.setImageResource(
                    file.isSelected
                            ? R.drawable.ic_checkmark_green_48dp
                            : R.drawable.ic_trashcan_white_48dp);
            String name = drawer ? file.fileName : file.getXmlName();
            if (drawer && name != null && name.startsWith("_")) name = name.substring(1);
            binding.tvScreenName.setText(name);
        }

        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int position) {
            return new ViewHolder(
                    ManageViewCustomListItemBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false));
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            private final ManageViewCustomListItemBinding binding;

            ViewHolder(ManageViewCustomListItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
                binding.chkSelect.setVisibility(View.GONE);
                itemView.setOnClickListener(
                        v -> {
                            if (isSelectionMode) toggleSelection();
                        });
                itemView.setOnLongClickListener(v -> toggleSelection());
                binding.imgPresetSetting.setOnClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION || UIHelper.isClickThrottled())
                                return;
                            presetLauncher.launch(
                                    PresetSettingActivity.editIntent(
                                            requireContext(), projectFiles.get(position)));
                        });
            }

            private boolean toggleSelection() {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return false;
                var file = projectFiles.get(position);
                if (file.fileType != ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW) return false;
                if (!isSelectionMode)
                    ((ManageViewActivity) requireActivity()).setSelectionMode(true);
                file.isSelected = !file.isSelected;
                notifyItemChanged(position);
                return true;
            }
        }
    }
}
