package pro.sketchware.activities.editor.manage.sound.fragments;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.nio.file.Path;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.MediaPagerAdapter;
import pro.sketchware.activities.editor.manage.sound.ManageSoundActivity;
import pro.sketchware.activities.editor.manage.sound.ManageSoundImportActivity;
import pro.sketchware.activities.editor.manage.sound.SoundPlayingAdapter;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.SoundCollectionManager;
import pro.sketchware.databinding.FrManageSoundListBinding;
import pro.sketchware.databinding.ManageSoundBinding;
import pro.sketchware.databinding.ManageSoundListItemBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;

public class SoundImportFragment extends BaseFragment {
    private ArrayList<ProjectResourceBean> sounds;
    private Adapter adapter;

    private FrManageSoundListBinding binding;
    private ManageSoundBinding actBinding;

    private ActivityResultLauncher<Intent> importSoundsHandler;

    private void updateImportSoundsText() {
        int selectedSounds =
                (int)
                        sounds.stream()
                                .filter(projectResourceBean -> projectResourceBean.isSelected)
                                .count();
        if (selectedSounds > 0) {
            actBinding.btnImport.setText(
                    Helper.getResString(R.string.common_word_import_count, selectedSounds));
            actBinding.layoutBtnImport.setVisibility(View.VISIBLE);
        } else {
            actBinding.layoutBtnImport.setVisibility(View.GONE);
        }
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        importSoundsHandler =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null
                                    && isAdded()) {
                                ArrayList<ProjectResourceBean> importedSounds =
                                        result.getData().getParcelableArrayListExtra("results");
                                if (importedSounds != null) {
                                    handleImportedSounds(importedSounds);
                                }
                            }
                        });
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {

        actBinding = ((ManageSoundActivity) requireActivity()).binding;
        binding = FrManageSoundListBinding.inflate(inflater, container, false);

        binding.soundList.setLayoutManager(
                new LinearLayoutManager(requireContext(), LinearLayoutManager.VERTICAL, false));
        adapter = new Adapter();
        binding.soundList.setAdapter(adapter);
        binding.tvGuide.setText(R.string.design_manager_sound_description_guide_add_sound);
        actBinding.btnImport.setOnClickListener(
                view -> {
                    if (!UIHelper.isClickThrottled()) {
                        stopPlayback();
                        ArrayList<ProjectResourceBean> selectedSounds = new ArrayList<>();
                        for (ProjectResourceBean next : sounds) {
                            if (next.isSelected) {
                                selectedSounds.add(
                                        new ProjectResourceBean(
                                                ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                                                next.resName,
                                                SoundCollectionManager.getInstance()
                                                        .getResourceFile(next)
                                                        .getPath()));
                            }
                        }
                        if (!selectedSounds.isEmpty()) {
                            ArrayList<ProjectResourceBean> d =
                                    ((ManageSoundActivity) requireActivity()).projectSounds.sounds;
                            Intent intent =
                                    new Intent(requireActivity(), ManageSoundImportActivity.class);
                            intent.putParcelableArrayListExtra("project_sounds", d);
                            intent.putParcelableArrayListExtra(
                                    "selected_collections", selectedSounds);
                            importSoundsHandler.launch(intent);
                        }
                        resetSelection();
                    }
                });
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        loadProjectSounds();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        SoundCollectionManager.getInstance().clearCollections();
    }

    public void stopPlayback() {
        adapter.stopPlayback();
    }

    public void loadProjectSounds() {
        sounds = SoundCollectionManager.getInstance().getResources();
        adapter.notifyDataSetChanged();
        showOrHideNoSoundsText();
    }

    public void resetSelection() {
        sounds.forEach(projectResourceBean -> projectResourceBean.isSelected = false);
        adapter.notifyDataSetChanged();
        actBinding.layoutBtnImport.setVisibility(View.GONE);
    }

    public boolean isSelecting() {
        return sounds.stream().anyMatch(resource -> resource.isSelected);
    }

    private void showOrHideNoSoundsText() {
        if (sounds.isEmpty()) {
            binding.tvGuide.setVisibility(View.VISIBLE);
            binding.soundList.setVisibility(View.GONE);
        } else {
            binding.soundList.setVisibility(View.VISIBLE);
            binding.tvGuide.setVisibility(View.GONE);
        }
    }

    private void handleImportedSounds(ArrayList<ProjectResourceBean> resourceBeans) {
        ArrayList<ProjectResourceBean> beans = new ArrayList<>();
        for (ProjectResourceBean next : resourceBeans) {
            beans.add(
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                            next.resName,
                            next.resFullName));
        }
        if (!beans.isEmpty()) {
            ((ManageSoundActivity) requireActivity()).projectSounds.handleImportedResources(beans);
            ((ManageSoundActivity) requireActivity())
                    .binding.viewPager.setCurrentItem(MediaPagerAdapter.PROJECT);
        }
    }

    private class Adapter extends SoundPlayingAdapter<Adapter.ViewHolder> {
        private final LayoutInflater inflater;

        public Adapter() {
            super(requireActivity());
            inflater = LayoutInflater.from(requireActivity());
        }

        @Override
        public ProjectResourceBean getData(int position) {
            return sounds.get(position);
        }

        @Override
        public Path getAudio(int position) {
            return SoundCollectionManager.getInstance().getResourceFile(getData(position)).toPath();
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            bindSound(holder, holder.binding, position, false);
            holder.binding.chkSelect.setChecked(getData(position).isSelected);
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

                binding.imgPlay.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int pos = getBindingAdapterPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                soundPlayer.onPlayPressed(pos);
                            }
                        });

                binding.chkSelect.setVisibility(View.VISIBLE);
                binding.getRoot().setOnClickListener(view -> binding.chkSelect.performClick());
                binding.chkSelect.setOnClickListener(
                        view -> {
                            int position = getBindingAdapterPosition();
                            if (position == RecyclerView.NO_POSITION) return;
                            getData(position).isSelected = binding.chkSelect.isChecked();
                            updateImportSoundsText();
                        });
            }
        }
    }
}
