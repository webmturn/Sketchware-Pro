package pro.sketchware.activities.editor.manage.sound;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.CollectionImportNames;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.util.AudioMetadata;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.widgets.EasyDeleteEditText;

public class ManageSoundImportActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private CollectionImportNames names;
    private ImageView img_album;
    private ImageView img_play;
    private TextView tv_currentnum;
    private ItemAdapter adapter;
    private ArrayList<ProjectResourceBean> selectedCollections;
    private int selectedItem = 0;

    @Override
    public void onClick(View v) {
        if (UIHelper.isClickThrottled()) return;
        int id = v.getId();
        if (id == R.id.btn_decide) {
            if (names.rename()) adapter.notifyDataSetChanged();
        } else if (id == R.id.img_backbtn) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (id == R.id.img_play) {
            adapter.soundPlayer.onPlayPressed(selectedItem);
        } else if (id == R.id.tv_sendbtn && !names.hasConflicts()) {
            Intent intent = new Intent();
            intent.putParcelableArrayListExtra("results", selectedCollections);
            setResult(RESULT_OK, intent);
            finish();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                setResult(RESULT_OK);
                                finish();
                            }
                        });
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
        setContentView(R.layout.manage_sound_import);
        ImageView img_backbtn = findViewById(R.id.img_backbtn);
        img_backbtn.setOnClickListener(this);
        tv_currentnum = findViewById(R.id.tv_currentnum);
        TextView tv_totalnum = findViewById(R.id.tv_totalnum);
        TextView tv_sendbtn = findViewById(R.id.tv_sendbtn);
        tv_sendbtn.setText(Helper.getResString(R.string.common_word_import).toUpperCase());
        tv_sendbtn.setOnClickListener(this);
        TextView tv_samename = findViewById(R.id.tv_samename);
        tv_samename.setText(R.string.design_manager_sound_title_apply_same_naming);
        adapter = new ItemAdapter();
        RecyclerView recycler_list = findViewById(R.id.recycler_list);
        recycler_list.setAdapter(adapter);
        recycler_list.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.HORIZONTAL, false));
        ArrayList<ProjectResourceBean> projectSounds =
                getIntent().getParcelableArrayListExtra("project_sounds");
        selectedCollections = getIntent().getParcelableArrayListExtra("selected_collections");
        tv_currentnum.setText(String.valueOf(1));
        tv_totalnum.setText(String.valueOf(selectedCollections.size()));
        EasyDeleteEditText ed_input = findViewById(R.id.ed_input);
        ed_input.getEditText().setPrivateImeOptions("defaultInputmode=english;");
        ed_input.setHint(Helper.getResString(R.string.design_manager_sound_hint_enter_sound_name));
        names =
                new CollectionImportNames(
                        ed_input.getTextInputLayout(),
                        findViewById(R.id.chk_samename),
                        projectSounds,
                        selectedCollections);
        Button btn_decide = findViewById(R.id.btn_decide);
        btn_decide.setText(Helper.getResString(R.string.design_manager_change_name_button));
        btn_decide.setOnClickListener(this);
        img_album = findViewById(R.id.img_album);
        img_play = findViewById(R.id.img_play);
        img_play.setOnClickListener(this);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        names.showInitialStatus();
        img_play.setImageResource(R.drawable.ic_play_circle_outline_black_36dp);
        loadCover(img_album, 0);
        adapter.notifyDataSetChanged();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    private void loadCover(ImageView target, int position) {
        Path audio = adapter.getAudio(position);
        target.setTag(R.id.img_album, audio);
        Glide.with(this).clear(target);
        target.setImageResource(R.drawable.default_album_art_200dp);
        AudioMetadata.fromPathAsync(
                audio,
                metadata -> {
                    if (isDestroyed() || !audio.equals(target.getTag(R.id.img_album))) return;
                    if (metadata.hasEmbeddedPicture()) {
                        Glide.with(this)
                                .load(metadata.getEmbeddedPicture())
                                .centerCrop()
                                .into(target);
                    } else if (target != img_album && selectedItem != position) {
                        target.setBackgroundResource(R.drawable.bg_outline_album);
                    }
                });
    }

    private class ItemAdapter extends SoundPlayingAdapter<ItemAdapter.ViewHolder> {
        ItemAdapter() {
            super(ManageSoundImportActivity.this);
        }

        @Override
        protected ProjectResourceBean getData(int position) {
            return selectedCollections.get(position);
        }

        @Override
        protected Path getAudio(int position) {
            return Paths.get(getData(position).resFullName);
        }

        @Override
        protected void onPlaybackChanged(int position) {
            img_play.setImageResource(
                    soundPlayer.isPlaying()
                            ? R.drawable.ic_pause_circle_outline_black_36dp
                            : R.drawable.ic_play_circle_outline_black_36dp);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
            ProjectResourceBean sound = selectedCollections.get(position);
            if (sound.isDuplicateCollection) {
                viewHolder.img_conflict.setImageResource(R.drawable.ic_cancel_48dp);
            } else {
                viewHolder.img_conflict.setImageResource(R.drawable.ic_ok_48dp);
            }
            if (position == selectedItem) {
                viewHolder.img.setBackgroundResource(R.drawable.bg_outline_dark_yellow);
            } else {
                viewHolder.img.setBackgroundColor(Color.WHITE);
            }
            loadCover(viewHolder.img, position);
            viewHolder.tv_name.setText(sound.resName);
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.manage_import_list_item, parent, false));
        }

        @Override
        public int getItemCount() {
            return selectedCollections.size();
        }

        private class ViewHolder extends SoundPlayingAdapter.ViewHolder {
            public LinearLayout layout_item;
            public ImageView img_conflict;
            public ImageView img;
            public TextView tv_name;

            public ViewHolder(@NonNull View itemView) {
                super(itemView);
                layout_item = itemView.findViewById(R.id.layout_item);
                img_conflict = itemView.findViewById(R.id.img_conflict);
                img = itemView.findViewById(R.id.img);
                tv_name = itemView.findViewById(R.id.tv_name);
                img.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) {
                                int index = getBindingAdapterPosition();
                                if (index == RecyclerView.NO_POSITION) return;
                                stopPlayback();
                                selectedItem = index;
                                loadCover(img_album, selectedItem);
                                tv_currentnum.setText(String.valueOf(selectedItem + 1));
                                names.select(selectedItem);
                                adapter.notifyDataSetChanged();
                            }
                        });
            }
        }
    }
}
