package pro.sketchware.activities.editor.manage.font;

import android.annotation.SuppressLint;
import android.content.Intent;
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
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.CollectionImportNames;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.databinding.ManageFontImportBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;

@SuppressLint("NotifyDataSetChanged")
public class ManageFontImportActivity extends BaseAppCompatActivity
        implements View.OnClickListener {

    private ItemAdapter itemAdapter;
    private ArrayList<ProjectResourceBean> selectedCollection;
    private int selectedItem;
    private CollectionImportNames names;
    private ManageFontImportBinding binding;

    private void showPreview(int position) {
        String fontFilePath = selectedCollection.get(position).resFullName;
        FontPreview.bind(
                binding.textFont,
                fontFilePath,
                R.string.design_manager_font_description_example_sentence);
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == binding.btnDecide.getId()) {
            if (names.rename()) itemAdapter.notifyDataSetChanged();
        } else if (id == binding.imgBackbtn.getId()) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (id == binding.tvSendbtn.getId() && !names.hasConflicts()) {
            Intent intent = new Intent();
            intent.putParcelableArrayListExtra("results", selectedCollection);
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
        binding = ManageFontImportBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        binding.imgBackbtn.setOnClickListener(this);
        binding.tvSendbtn.setText(Helper.getResString(R.string.common_word_import).toUpperCase());
        binding.tvSendbtn.setOnClickListener(this);
        binding.tvSamename.setText(
                Helper.getResString(R.string.design_manager_font_title_apply_same_naming));
        itemAdapter = new ItemAdapter();
        binding.recyclerList.setHasFixedSize(true);
        binding.recyclerList.setAdapter(itemAdapter);
        binding.recyclerList.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.HORIZONTAL, false));
        ArrayList<ProjectResourceBean> projectFonts =
                getIntent().getParcelableArrayListExtra("project_fonts");
        selectedCollection = getIntent().getParcelableArrayListExtra("selected_collections");
        binding.tvCurrentnum.setText(String.valueOf(1));
        binding.tvTotalnum.setText(String.valueOf(selectedCollection.size()));
        binding.edInput.getEditText().setPrivateImeOptions("defaultInputmode=english;");
        binding.edInput.setHint(
                Helper.getResString(R.string.design_manager_font_hint_enter_font_name));
        names =
                new CollectionImportNames(
                        binding.edInput.getTextInputLayout(),
                        binding.chkSamename,
                        projectFonts,
                        selectedCollection);
        Button btnDecide = findViewById(R.id.btn_decide);
        btnDecide.setText(R.string.design_manager_change_name_button);
        btnDecide.setOnClickListener(this);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        names.showInitialStatus();
        showPreview(0);
        itemAdapter.notifyDataSetChanged();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }

    public class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.ViewHolder> {

        public ItemAdapter() {}

        @Override
        public int getItemCount() {
            return selectedCollection.size();
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder viewHolder, int position) {
            if (selectedCollection.get(position).isDuplicateCollection) {
                viewHolder.imgConflict.setImageResource(R.drawable.ic_cancel_48dp);
            } else {
                viewHolder.imgConflict.setImageResource(R.drawable.ic_ok_48dp);
            }

            if (position == selectedItem) {
                viewHolder.img.setBackgroundResource(R.drawable.bg_outline_dark_yellow);
            } else {
                viewHolder.img.setBackgroundResource(R.drawable.bg_outline);
            }
            viewHolder.img.setImageResource(R.drawable.ic_mtrl_font);
            viewHolder.tvName.setText(selectedCollection.get(position).resName);
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.manage_import_list_item, parent, false));
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            public LinearLayout layoutItem;
            public ImageView imgConflict;
            public ImageView img;
            public TextView tvName;

            public ViewHolder(View itemView) {
                super(itemView);
                layoutItem = itemView.findViewById(R.id.layout_item);
                imgConflict = itemView.findViewById(R.id.img_conflict);
                img = itemView.findViewById(R.id.img);
                tvName = itemView.findViewById(R.id.tv_name);
                img.setOnClickListener(
                        view -> {
                            if (!UIHelper.isClickThrottled()) {
                                int index = getBindingAdapterPosition();
                                if (index == RecyclerView.NO_POSITION) return;
                                selectedItem = index;
                                showPreview(selectedItem);
                                binding.tvCurrentnum.setText(String.valueOf(selectedItem + 1));
                                names.select(selectedItem);
                                itemAdapter.notifyDataSetChanged();
                            }
                        });
            }
        }
    }
}
