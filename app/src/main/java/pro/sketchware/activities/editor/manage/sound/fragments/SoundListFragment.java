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
import android.widget.ProgressBar;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Locale;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseFragment;
import pro.sketchware.activities.editor.manage.sound.AddSoundActivity;
import pro.sketchware.activities.editor.manage.sound.ManageSoundActivity;
import pro.sketchware.activities.editor.manage.sound.SoundPlayingAdapter;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.databinding.FrManageSoundListBinding;
import pro.sketchware.databinding.ManageSoundBinding;
import pro.sketchware.databinding.ManageSoundListItemBinding;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UIHelper;

public class SoundListFragment extends BaseFragment implements MenuProvider {

    private ActivityResultLauncher<Intent> addSoundLauncher;
    private ActivityResultLauncher<Intent> editSoundLauncher;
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

    private void addSound() {
        stopPlayback();
        Intent intent = new Intent(getContext(), AddSoundActivity.class);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("dir_path", dirPath);
        intent.putExtra("sound_names", getSoundsNames());
        addSoundLauncher.launch(intent);
    }

    private void editSound() {
        if (adapter.lastSelectedSound < 0 || adapter.lastSelectedSound >= sounds.size()) {
            return;
        }
        Intent intent = new Intent(getContext(), AddSoundActivity.class);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("dir_path", dirPath);
        intent.putExtra("sound_names", getSoundsNames());
        intent.putExtra("request_code", 270);
        intent.putExtra("project_resource", sounds.get(adapter.lastSelectedSound));
        editSoundLauncher.launch(intent);
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        addSoundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null
                                    && isAdded()) {
                                ProjectResourceBean sound =
                                        result.getData().getParcelableExtra("project_resource");
                                if (sound == null) return;
                                sounds.add(sound);
                                SketchwareUtil.toast(
                                        Helper.getResString(
                                                R.string.design_manager_message_add_complete));
                                adapter.notifyDataSetChanged();
                                updateNoSoundsTextVisibility();
                                ((ManageSoundActivity) requireActivity())
                                        .collectionSounds.loadProjectSounds();
                            }
                        });
        editSoundLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == Activity.RESULT_OK
                                    && result.getData() != null
                                    && isAdded()) {
                                ProjectResourceBean sound =
                                        result.getData().getParcelableExtra("project_resource");
                                if (sound == null
                                        || adapter.lastSelectedSound < 0
                                        || adapter.lastSelectedSound >= sounds.size()) return;
                                sounds.set(adapter.lastSelectedSound, sound);
                                SketchwareUtil.toast(
                                        Helper.getResString(
                                                R.string.design_manager_message_edit_complete));
                                adapter.notifyDataSetChanged();
                                updateNoSoundsTextVisibility();
                                ((ManageSoundActivity) requireActivity())
                                        .collectionSounds.loadProjectSounds();
                            }
                        });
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
        adapter = new Adapter(binding.soundList);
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

    private ArrayList<String> getSoundsNames() {
        ArrayList<String> soundNames = new ArrayList<>();
        soundNames.add("app_icon");
        for (ProjectResourceBean projectResourceBean : sounds) {
            soundNames.add(projectResourceBean.resName);
        }
        return soundNames;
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
        private int lastSelectedSound = -1;

        public Adapter(RecyclerView recyclerView) {
            super(requireActivity());
            inflater = LayoutInflater.from(requireActivity());
            if (recyclerView.getLayoutManager() instanceof LinearLayoutManager) {
                recyclerView.addOnScrollListener(
                        new RecyclerView.OnScrollListener() {
                            @Override
                            public void onScrolled(
                                    @NonNull RecyclerView recyclerView, int dx, int dy) {
                                super.onScrolled(recyclerView, dx, dy);
                                if (dy > 2 && actBinding.fab.isEnabled()) {
                                    actBinding.fab.hide();
                                } else if (dy < -2 && actBinding.fab.isEnabled()) {
                                    actBinding.fab.show();
                                }
                            }
                        });
            }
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

            if (!isSelecting) {
                var audioMetadata = holder.audioMetadata;
                var audio = getAudio(position);
                if (audioMetadata == null || !audioMetadata.getSource().equals(audio)) {
                    holder.audioMetadata = null;
                    holder.binding.imgAlbum.setImageResource(R.drawable.default_album_art_200dp);
                    AudioMetadata.fromPathAsync(
                            audio,
                            metadata -> {
                                if (holder.getBindingAdapterPosition() == position) {
                                    holder.audioMetadata = metadata;
                                    bean.totalSoundDuration = metadata.getDurationInMs();
                                    metadata.setEmbeddedPictureAsAlbumCover(
                                            requireActivity(), holder.binding.imgAlbum);
                                    int durationInS = bean.totalSoundDuration / 1000;
                                    holder.binding.tvEndtime.setText(
                                            String.format(
                                                    Locale.US,
                                                    "%d:%02d",
                                                    durationInS / 60,
                                                    durationInS % 60));
                                    holder.binding.progPlaytime.setMax(
                                            bean.totalSoundDuration / 100);
                                }
                            });
                }
                holder.binding.imgAlbum.setVisibility(View.VISIBLE);
                holder.binding.deleteImgContainer.setVisibility(View.GONE);
            } else {
                holder.binding.imgAlbum.setVisibility(View.GONE);
                holder.binding.deleteImgContainer.setVisibility(View.VISIBLE);
            }

            holder.binding.imgDelete.setImageResource(
                    bean.isSelected
                            ? R.drawable.ic_checkmark_green_48dp
                            : R.drawable.ic_trashcan_white_48dp);

            int positionInS = bean.curSoundPosition / 1000;
            int totalDurationInS = bean.totalSoundDuration / 1000;
            holder.binding.tvCurrenttime.setText(
                    String.format(Locale.US, "%d:%02d", positionInS / 60, positionInS % 60));
            holder.binding.tvEndtime.setText(
                    String.format(
                            Locale.US, "%d:%02d", totalDurationInS / 60, totalDurationInS % 60));

            holder.binding.chkSelect.setChecked(bean.isSelected);
            holder.binding.tvSoundName.setText(bean.resName);

            boolean playing =
                    position == soundPlayer.getNowPlayingPosition() && soundPlayer.isPlaying();
            holder.binding.imgPlay.setImageResource(
                    playing ? R.drawable.ic_mtrl_circle_pause : R.drawable.ic_mtrl_circle_play);
            holder.binding.progPlaytime.setMax(bean.totalSoundDuration / 100);
            holder.binding.progPlaytime.setProgress(bean.curSoundPosition / 100);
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
            private AudioMetadata audioMetadata;

            public ViewHolder(@NonNull ManageSoundListItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;

                binding.chkSelect.setVisibility(View.GONE);

                binding.imgPlay.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                lastSelectedSound = pos;
                                if (!isSelecting) {
                                    soundPlayer.onPlayPressed(lastSelectedSound);
                                }
                            }
                        });

                binding.layoutItem.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int pos = getLayoutPosition();
                                if (pos == RecyclerView.NO_POSITION) return;
                                lastSelectedSound = pos;
                            }
                            if (isSelecting) {
                                binding.chkSelect.setChecked(!binding.chkSelect.isChecked());
                                sounds.get(lastSelectedSound).isSelected =
                                        binding.chkSelect.isChecked();
                                notifyItemChanged(lastSelectedSound);
                            } else {
                                stopPlayback();
                                editSound();
                            }
                        });

                binding.layoutItem.setOnLongClickListener(
                        v -> {
                            int pos = getLayoutPosition();
                            if (pos == RecyclerView.NO_POSITION) return true;
                            setSelecting(true);
                            lastSelectedSound = pos;
                            binding.chkSelect.setChecked(!binding.chkSelect.isChecked());
                            sounds.get(lastSelectedSound).isSelected =
                                    binding.chkSelect.isChecked();
                            return true;
                        });
            }

            @Override
            protected TextView getCurrentPosition() {
                return binding.tvCurrenttime;
            }

            @Override
            protected ProgressBar getPlaybackProgress() {
                return binding.progPlaytime;
            }
        }
    }
}
