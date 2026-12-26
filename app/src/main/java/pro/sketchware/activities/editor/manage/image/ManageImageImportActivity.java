package pro.sketchware.activities.editor.manage.image;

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
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.bumptech.glide.request.target.BitmapImageViewTarget;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.CollectionImportNames;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.widgets.EasyDeleteEditText;

public class ManageImageImportActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private ImageView img;
    private TextView tv_currentnum;
    private ItemAdapter adapter;
    private ArrayList<ProjectResourceBean> selectedCollections;
    private int selectedItem = 0;
    private CollectionImportNames names;

    @Override
    public void onClick(View v) {
        if (UIHelper.isClickThrottled()) return;
        int id = v.getId();
        if (id == R.id.btn_decide) {
            if (names.rename()) adapter.notifyDataSetChanged();
        } else if (id == R.id.img_backbtn) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (id == R.id.tv_sendbtn && !names.hasConflicts()) {
            Intent intent = new Intent();
            intent.putParcelableArrayListExtra("results", selectedCollections);
            setResult(RESULT_OK, intent);
            finish();
        }
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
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
        setContentView(R.layout.manage_image_import);
        ImageView img_backbtn = findViewById(R.id.img_backbtn);
        img_backbtn.setOnClickListener(this);
        tv_currentnum = findViewById(R.id.tv_currentnum);
        TextView tv_totalnum = findViewById(R.id.tv_totalnum);
        TextView tv_sendbtn = findViewById(R.id.tv_sendbtn);
        tv_sendbtn.setText(Helper.getResString(R.string.common_word_import).toUpperCase());
        tv_sendbtn.setOnClickListener(this);
        TextView tv_samename = findViewById(R.id.tv_samename);
        tv_samename.setText(
                Helper.getResString(R.string.design_manager_image_title_apply_same_naming));
        adapter = new ItemAdapter();
        RecyclerView recycler_list = findViewById(R.id.recycler_list);
        recycler_list.setAdapter(adapter);
        recycler_list.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.HORIZONTAL, false));
        ArrayList<ProjectResourceBean> projectImages =
                getIntent().getParcelableArrayListExtra("project_images");
        selectedCollections = getIntent().getParcelableArrayListExtra("selected_collections");
        int selectedCollectionsSize = selectedCollections.size();
        tv_currentnum.setText(String.valueOf(1));
        tv_totalnum.setText(String.valueOf(selectedCollectionsSize));
        EasyDeleteEditText ed_input = findViewById(R.id.ed_input);
        ed_input.getEditText().setPrivateImeOptions("defaultInputmode=english;");
        ed_input.setHint(Helper.getResString(R.string.design_manager_image_hint_enter_image_name));
        names =
                new CollectionImportNames(
                        ed_input.getTextInputLayout(),
                        findViewById(R.id.chk_samename),
                        projectImages,
                        selectedCollections);
        Button btn_decide = findViewById(R.id.btn_decide);
        btn_decide.setText(R.string.design_manager_change_name_button);
        btn_decide.setOnClickListener(this);
        img = findViewById(R.id.img);
    }

    @Override
    public void onPostCreate(@Nullable Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        names.showInitialStatus();
        showPreview(0);
        adapter.notifyDataSetChanged();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    private void showPreview(int index) {
        Glide.with(getApplicationContext())
                .asBitmap()
                .load(selectedCollections.get(index).resFullName)
                .centerCrop()
                .error(R.drawable.ic_remove_grey600_24dp)
                .into(new BitmapImageViewTarget(img).getView());
    }

    private class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.ViewHolder> {
        public ItemAdapter() {}

        @Override
        public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
            ProjectResourceBean projectResourceBean = selectedCollections.get(position);
            if (projectResourceBean.isDuplicateCollection) {
                viewHolder.img_conflict.setImageResource(R.drawable.ic_cancel_48dp);
            } else {
                viewHolder.img_conflict.setImageResource(R.drawable.ic_ok_48dp);
            }
            if (position == selectedItem) {
                viewHolder.img.setBackgroundResource(R.drawable.bg_outline_dark_yellow);
            } else {
                viewHolder.img.setBackgroundColor(Color.parseColor("#ffffff"));
            }
            Glide.with(getApplicationContext())
                    .load(projectResourceBean.resFullName)
                    // .asBitmap()
                    .centerCrop()
                    .error(R.drawable.ic_remove_grey600_24dp)
                    .into(new BitmapImageViewTarget(viewHolder.img).getView());
            viewHolder.tv_name.setText(selectedCollections.get(position).resName);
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

        private class ViewHolder extends RecyclerView.ViewHolder {
            public final LinearLayout layout_item;
            public final ImageView img_conflict;
            public final ImageView img;
            public final TextView tv_name;

            public ViewHolder(View itemView) {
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
                                selectedItem = index;
                                showPreview(selectedItem);
                                tv_currentnum.setText(String.valueOf(selectedItem + 1));
                                names.select(selectedItem);
                                adapter.notifyDataSetChanged();
                            }
                        });
            }
        }
    }
}
