package pro.sketchware.activities.editor.manage.font;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.io.File;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.FabScrollListener;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.FrManageFontListBinding;
import pro.sketchware.databinding.ManageFontBinding;
import pro.sketchware.databinding.ManageFontListItemBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class ImportFontFragment extends BaseFragment implements MenuProvider {

    private ActivityResultLauncher<Intent> addFontLauncher;
    public String sc_id;
    public boolean isSelecting = false;
    public String dirPath = "";
    public ArrayList<ProjectResourceBean> projectResourceBeans;
    private FrManageFontListBinding binding;
    private FontAdapter adapter;
    private ManageFontBinding actBinding;

    public void handleResourceImport(ArrayList<ProjectResourceBean> resourceBeans) {
        ArrayList<ProjectResourceBean> newResourceBeans = new ArrayList<>();
        ArrayList<String> unavailableResourceNames = new ArrayList<>();

        for (ProjectResourceBean resourceBean : resourceBeans) {
            String resourceName = resourceBean.resName;
            if (isResourceNameExist(resourceName)) {
                unavailableResourceNames.add(resourceName);
            } else {
                ProjectResourceBean newResource =
                        new ProjectResourceBean(
                                ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                resourceName,
                                resourceBean.resFullName);
                newResource.isNew = true;
                newResourceBeans.add(newResource);
            }
        }

        if (!unavailableResourceNames.isEmpty()) {
            String unavailableMessage =
                    Helper.getResString(R.string.common_message_name_unavailable);
            String unavailableList = String.join(", ", unavailableResourceNames);
            String message = unavailableMessage + "\n[" + unavailableList + "]";
            SketchwareUtil.toast(message);
        } else {
            projectResourceBeans.addAll(newResourceBeans);
            adapter.notifyDataSetChanged();
        }

        toggleEmptyStateVisibility();
    }

    public void setSelectingMode(boolean state) {
        isSelecting = state;
        requireActivity().invalidateOptionsMenu();
        ((ManageFontActivity) requireActivity()).updateFabVisibility();
        actBinding.layoutBtnGroup.setVisibility(isSelecting ? View.VISIBLE : View.GONE);

        if (!isSelecting) {
            projectResourceBeans.forEach(bean -> bean.isSelected = false);
        }

        adapter.notifyDataSetChanged();
    }

    public boolean isResourceNameExist(String resourceName) {
        return projectResourceBeans.stream().anyMatch(bean -> bean.resName.equals(resourceName));
    }

    public ArrayList<ProjectResourceBean> getProjectResourceBeans() {
        return projectResourceBeans;
    }

    public final void toggleEmptyStateVisibility() {
        if (projectResourceBeans.isEmpty()) {
            binding.tvGuide.setVisibility(View.VISIBLE);
            binding.fontList.setVisibility(View.GONE);
        } else {
            binding.fontList.setVisibility(View.VISIBLE);
            binding.tvGuide.setVisibility(View.GONE);
        }
    }

    public void toFontActivity() {
        Intent intent = new Intent(getContext(), AddFontActivity.class);
        intent.putExtra("sc_id", sc_id);
        intent.putStringArrayListExtra(
                "font_names", ResourceNameValidator.namesInUse(projectResourceBeans));
        addFontLauncher.launch(intent);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addFontLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null) {
                                ProjectResourceBean resourceBean =
                                        result.getData().getParcelableExtra("resource_bean");
                                if (resourceBean == null) return;
                                projectResourceBeans.add(resourceBean);
                                adapter.notifyDataSetChanged();
                                toggleEmptyStateVisibility();
                                ((ManageFontActivity) requireActivity())
                                        .collectionFontsFragment.loadProjectResources();
                                SketchwareUtil.toast(
                                        Helper.getResString(
                                                R.string.design_manager_message_add_complete));
                            }
                        });
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sc_id = requireActivity().getIntent().getStringExtra("sc_id");
        var resources = ProjectDataManager.getResourceManager(sc_id);
        dirPath = resources.getFontDirPath();
        projectResourceBeans =
                savedInstanceState == null
                        ? null
                        : savedInstanceState.getParcelableArrayList("fonts");
        if (projectResourceBeans == null) {
            projectResourceBeans = new ArrayList<>();
            for (var item : resources.fonts) projectResourceBeans.add(item.clone());
        }

        adapter.notifyDataSetChanged();
        toggleEmptyStateVisibility();
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.manage_font_menu, menu);
        menu.findItem(R.id.menu_font_delete).setVisible(!isSelecting);
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater layoutInflater, ViewGroup root, Bundle bundle) {

        binding = FrManageFontListBinding.inflate(layoutInflater, root, false);

        MenuHost menuHost = requireActivity();
        menuHost.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        actBinding = ((ManageFontActivity) requireActivity()).binding;
        actBinding.btnCancel.setOnClickListener(view -> setSelectingMode(false));
        actBinding.btnDelete.setOnClickListener(
                view -> {
                    if (isSelecting) {

                        projectResourceBeans.removeIf(resource -> resource.isSelected);
                        setSelectingMode(false);
                        toggleEmptyStateVisibility();
                        SketchwareUtil.toast(
                                Helper.getResString(R.string.common_message_complete_delete));
                    }
                });

        binding.fontList.setLayoutManager(new LinearLayoutManager(requireContext()));
        adapter = new FontAdapter();
        binding.fontList.setAdapter(adapter);

        var fab = actBinding.fab;
        binding.fontList.addOnScrollListener(
                new FabScrollListener(
                        () -> !isSelecting && isResumed() && fab.isEnabled(),
                        fab::show,
                        fab::hide));
        actBinding.fab.setOnClickListener(
                view -> {
                    setSelectingMode(false);
                    toFontActivity();
                });

        return binding.getRoot();
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.menu_font_delete) {
            setSelectingMode(!isSelecting);
            return true;
        }
        return false;
    }

    @Override
    public void onSaveInstanceState(Bundle bundle) {
        bundle.putParcelableArrayList("fonts", projectResourceBeans);
        super.onSaveInstanceState(bundle);
    }

    public class FontAdapter extends RecyclerView.Adapter<FontAdapter.ViewHolder> {
        @Override
        public int getItemCount() {
            return projectResourceBeans.size();
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ProjectResourceBean resource = projectResourceBeans.get(position);

            if (isSelecting) {
                holder.binding.imgFont.setVisibility(View.GONE);
                holder.binding.deleteImgContainer.setVisibility(View.VISIBLE);
            } else {
                holder.binding.imgFont.setVisibility(View.VISIBLE);
                holder.binding.deleteImgContainer.setVisibility(View.GONE);
            }

            if (resource.isSelected) {
                holder.binding.imgDelete.setImageResource(R.drawable.ic_checkmark_green_48dp);
            } else {
                holder.binding.imgDelete.setImageResource(R.drawable.ic_trashcan_white_48dp);
            }

            holder.binding.chkSelect.setChecked(resource.isSelected);

            holder.binding.tvFontName.setText(resource.displayFileName());

            String fontPath;
            if (resource.isNew) {
                fontPath = resource.resFullName;
            } else {
                fontPath = new File(dirPath, resource.resFullName).getPath();
            }

            FontPreview.bind(holder.binding.tvFontPreview, fontPath, R.string.common_word_preview);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ManageFontListItemBinding binding =
                    ManageFontListItemBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            public ManageFontListItemBinding binding;

            public ViewHolder(ManageFontListItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;

                binding.tvFontPreview.setText(Helper.getResString(R.string.common_word_preview));
                binding.chkSelect.setVisibility(View.GONE);

                binding.layoutItem.setOnClickListener(
                        view -> {
                            if (isSelecting) toggleSelection();
                        });
                binding.layoutItem.setOnLongClickListener(
                        view -> {
                            if (getBindingAdapterPosition() == RecyclerView.NO_POSITION)
                                return true;
                            toggleSelection();
                            if (!isSelecting) setSelectingMode(true);
                            return true;
                        });
            }

            private void toggleSelection() {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                var resource = projectResourceBeans.get(position);
                resource.isSelected = !resource.isSelected;
                notifyItemChanged(position);
            }
        }
    }
}
