package pro.sketchware.activities.editor.manage.sound.fragments;

import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.RecyclerView;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.FabScrollListener;
import pro.sketchware.activities.editor.manage.sound.AddSoundActivity;
import pro.sketchware.activities.editor.manage.sound.ManageSoundActivity;
import pro.sketchware.activities.editor.manage.sound.SoundPlayingAdapter;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.FrManageSoundListBinding;
import pro.sketchware.databinding.ManageSoundBinding;
import pro.sketchware.databinding.ManageSoundListItemBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UIHelper;

public class SoundListFragment extends BaseFragment implements MenuProvider {

    private ActivityResultLauncher<Intent> addSoundLauncher;
    private ActivityResultLauncher<Intent> editSoundLauncher;
    private int editingPosition = RecyclerView.NO_POSITION;
    public ArrayList<ProjectResourceBean> sounds;
    public boolean isSelecting = false;
    private String sc_id;
    private Adapter adapter;
    private String dirPath = "";

    private FrManageSoundListBinding binding;
    private ManageSoundBinding actBinding;

    private void updateNoSoundsTextVisibility() {
        if (sounds.isEmpty()) {
            binding.tvGuide.setVisibility(View.VISIBLE);
            binding.soundList.setVisibility(View.GONE);
        } else {
            binding.soundList.setVisibility(View.VISIBLE);
            binding.tvGuide.setVisibility(View.GONE);
        }
    }

    private Intent soundIntent() {
        stopPlayback();
        return new Intent(requireContext(), AddSoundActivity.class)
                .putExtra("sc_id", sc_id)
                .putExtra("dir_path", dirPath)
                .putExtra("sound_names", ResourceNameValidator.namesInUse(sounds));
    }

    private void addSound() {
        addSoundLauncher.launch(soundIntent());
    }

    private void editSound(int position) {
        editingPosition = position;
        editSoundLauncher.launch(soundIntent().putExtra("project_resource", sounds.get(position)));
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            editingPosition =
                    savedInstanceState.getInt("editing_position", RecyclerView.NO_POSITION);
        }
        addSoundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> handleSoundResult(result, RecyclerView.NO_POSITION));
        editSoundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            int position = editingPosition;
                            editingPosition = RecyclerView.NO_POSITION;
                            if (position >= 0 && position < sounds.size())
                                handleSoundResult(result, position);
                        });
    }

    private void handleSoundResult(ActivityResult result, int position) {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null || !isAdded())
            return;
        ProjectResourceBean sound = result.getData().getParcelableExtra("project_resource");
        if (sound == null) return;
        if (position == RecyclerView.NO_POSITION) {
            sounds.add(sound);
            adapter.notifyItemInserted(sounds.size() - 1);
            SketchwareUtil.toast(getString(R.string.design_manager_message_add_complete));
        } else {
            sounds.set(position, sound);
            adapter.notifyItemChanged(position);
            SketchwareUtil.toast(getString(R.string.design_manager_message_edit_complete));
        }
        updateNoSoundsTextVisibility();
        ((ManageSoundActivity) requireActivity()).collectionSounds.loadProjectSounds();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        sc_id = requireActivity().getIntent().getStringExtra("sc_id");
        var resources = ProjectDataManager.getResourceManager(sc_id);
        dirPath = resources.getSoundDirPath();
        sounds =
                savedInstanceState == null
                        ? null
                        : savedInstanceState.getParcelableArrayList("sounds");
        if (sounds == null) {
            sounds = new ArrayList<>();
            for (var item : resources.sounds) sounds.add(item.clone());
        }

        adapter.notifyDataSetChanged();
        updateNoSoundsTextVisibility();
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater inflater) {
        inflater.inflate(R.menu.manage_sound_menu, menu);
        menu.findItem(R.id.menu_sound_delete).setVisible(!isSelecting);
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        MenuHost menuHost = requireActivity();
        menuHost.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);

        actBinding = ((ManageSoundActivity) requireActivity()).binding;
        binding = FrManageSoundListBinding.inflate(inflater, container, false);

        actBinding.btnDelete.setOnClickListener(
                view -> {
                    if (sounds.isEmpty()) {
                        SketchwareUtil.toast(
                                Helper.getResString(R.string.common_message_no_item_delete));
                    } else if (!UIHelper.isClickThrottled() && isSelecting) {
                        for (int i = sounds.size() - 1; i >= 0; i--) {
                            ProjectResourceBean projectResourceBean = sounds.get(i);
                            projectResourceBean.curSoundPosition = 0;
                            if (projectResourceBean.isSelected) {
                                sounds.remove(i);
                            }
                        }
                        adapter.notifyDataSetChanged();
                        adapter.stopPlayback();
                        SketchwareUtil.toast(
                                Helper.getResString(R.string.common_message_complete_delete));
                    }
                    setSelecting(false);
                    updateNoSoundsTextVisibility();
                });

        actBinding.btnCancel.setOnClickListener(view -> setSelecting(false));
        var fab = actBinding.fab;
        binding.soundList.addOnScrollListener(
                new FabScrollListener(
                        () -> !isSelecting && isResumed() && fab.isEnabled(),
                        fab::show,
                        fab::hide));
        adapter = new Adapter();
        binding.soundList.setAdapter(adapter);
        actBinding.fab.setOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        setSelecting(false);
                        addSound();
                    }
                });
        return binding.getRoot();
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.menu_sound_add) {
            setSelecting(false);
            addSound();
            return true;
        } else if (itemId == R.id.menu_sound_delete) {
            setSelecting(!isSelecting);
            return true;
        }
        return false;
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putParcelableArrayList("sounds", sounds);
        outState.putInt("editing_position", editingPosition);
        super.onSaveInstanceState(outState);
    }

    public void stopPlayback() {
        adapter.stopPlayback();
    }

    private void unselectAll() {
        for (ProjectResourceBean projectResourceBean : sounds) {
            projectResourceBean.isSelected = false;
        }
    }

    private boolean isResourceUnavailable(String name) {
        for (ProjectResourceBean projectResourceBean : sounds) {
            if (projectResourceBean.resName.equals(name)) {
                return true;
            }
        }
        return false;
    }

    public void setSelecting(boolean state) {
        isSelecting = state;
        requireActivity().invalidateOptionsMenu();
        unselectAll();
        if (isSelecting) {
            stopPlayback();
            actBinding.fab.hide();
            actBinding.layoutBtnGroup.setVisibility(View.VISIBLE);
        } else {
            actBinding.fab.show();
            actBinding.layoutBtnGroup.setVisibility(View.GONE);
        }
        adapter.notifyDataSetChanged();
    }

    public void handleImportedResources(ArrayList<ProjectResourceBean> resourceList) {
        ArrayList<ProjectResourceBean> newResources = new ArrayList<>();
        ArrayList<String> unavailableResourceNames = new ArrayList<>();

        for (ProjectResourceBean resource : resourceList) {
            if (isResourceUnavailable(resource.resName)) {
                unavailableResourceNames.add(resource.resName);
            } else {
                ProjectResourceBean newResource =
                        new ProjectResourceBean(
                                ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                resource.resName,
                                resource.resFullName);
                newResource.isNew = true;
                newResources.add(newResource);
            }
        }

        if (!unavailableResourceNames.isEmpty()) {
            StringBuilder unavailableNames = new StringBuilder();
            for (String name : unavailableResourceNames) {
                if (unavailableNames.length() > 0) {
                    unavailableNames.append(", ");
                }
                unavailableNames.append(name);
            }
            SketchwareUtil.toast(
                    Helper.getResString(R.string.common_message_name_unavailable)
                            + "\n["
                            + unavailableNames
                            + "]");
        } else {
            sounds.addAll(newResources);
            adapter.notifyDataSetChanged();
        }

        updateNoSoundsTextVisibility();
    }

    private class Adapter extends SoundPlayingAdapter<Adapter.ViewHolder> {
        private final LayoutInflater inflater;

        Adapter() {
            super(requireActivity());
            inflater = LayoutInflater.from(requireActivity());
        }

        @Override
        public ProjectResourceBean getData(int position) {
            return sounds.get(position);
        }

        @Override
        public Path getAudio(int position) {
            var bean = sounds.get(position);
            return bean.isNew ? Paths.get(bean.resFullName) : Paths.get(dirPath, bean.resFullName);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ProjectResourceBean bean = sounds.get(position);

            bindSound(holder, holder.binding, position, isSelecting);
            holder.binding.deleteImgContainer.setVisibility(isSelecting ? View.VISIBLE : View.GONE);
            holder.binding.imgDelete.setImageResource(
                    bean.isSelected
                            ? R.drawable.ic_checkmark_green_48dp
                            : R.drawable.ic_trashcan_white_48dp);
            holder.binding.imgPlay.setImageResource(
                    isPlaying(position)
                            ? R.drawable.ic_mtrl_circle_pause
                            : R.drawable.ic_mtrl_circle_play);
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            ManageSoundListItemBinding binding =
                    ManageSoundListItemBinding.inflate(inflater, parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public int getItemCount() {
            return sounds.size();
        }

        private class ViewHolder extends SoundPlayingAdapter.ViewHolder {
            private final ManageSoundListItemBinding binding;

            public ViewHolder(@NonNull ManageSoundListItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;

                binding.chkSelect.setVisibility(View.GONE);

                binding.imgPlay.setOnClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (isSelecting
                                    || position == RecyclerView.NO_POSITION
                                    || UIHelper.isClickThrottled()) return;
                            soundPlayer.onPlayPressed(position);
                        });

                binding.layoutItem.setOnClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION || UIHelper.isClickThrottled())
                                return;
                            if (isSelecting) toggleSelection(position);
                            else editSound(position);
                        });

                binding.layoutItem.setOnLongClickListener(
                        v -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION) return true;
                            if (!isSelecting) setSelecting(true);
                            toggleSelection(position);
                            return true;
                        });
            }

            private void toggleSelection(int position) {
                var sound = sounds.get(position);
                sound.isSelected = !sound.isSelected;
                notifyItemChanged(position);
            }
        }
    }
}
