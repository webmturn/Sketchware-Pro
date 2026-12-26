package pro.sketchware.activities.editor.manage.font;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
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
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.validation.XmlNameValidator;
import pro.sketchware.databinding.ManageFontImportBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;

@SuppressLint("NotifyDataSetChanged")
public class ManageFontImportActivity extends BaseAppCompatActivity
        implements View.OnClickListener {

    private EditText nameInput;
    private ItemAdapter itemAdapter;
    private ArrayList<ProjectResourceBean> projectFonts;
    private ArrayList<ProjectResourceBean> selectedCollection;
    private int selectedItem;
    private XmlNameValidator nameValidator;
    private ManageFontImportBinding binding;

    private boolean isNameInUseByProjectFont(String name) {
        for (ProjectResourceBean font : projectFonts) {
            if (font.resName.equals(name)) {
                return true;
            }
        }
        return false;
    }

    private void showPreview(int position) {
        String fontFilePath = selectedCollection.get(position).resFullName;
        FontPreview.bind(
                binding.textFont,
                fontFilePath,
                R.string.design_manager_font_description_example_sentence);
    }

    private ArrayList<String> getReservedSelectedCollectionNames() {
        ArrayList<String> names = new ArrayList<>();
        names.add("app_icon");
        for (ProjectResourceBean projectResourceBean : selectedCollection) {
            names.add(projectResourceBean.resName);
        }
        return names;
    }

    private ArrayList<String> getReservedProjectImageNames() {
        ArrayList<String> names = new ArrayList<>();
        names.add("app_icon");
        for (ProjectResourceBean projectResourceBean : projectFonts) {
            names.add(projectResourceBean.resName);
        }
        return names;
    }

    private boolean hasDuplicateNames() {
        ArrayList<String> duplicateNames = new ArrayList<>();
        for (ProjectResourceBean font : selectedCollection) {
            if (font.isDuplicateCollection) {
                duplicateNames.add(font.resName);
            }
        }

        if (!duplicateNames.isEmpty()) {
            String names = "";
            for (String name : duplicateNames) {
                if (!name.isEmpty()) {
                    names += ", ";
                }
                names += name;
            }

            SketchToast.toast(
                            getApplicationContext(),
                            Helper.getResString(R.string.common_message_name_unavailable)
                                    + "\n["
                                    + names
                                    + "]",
                            SketchToast.TOAST_WARNING)
                    .show();
            return true;
        } else {
            return false;
        }
    }

    private boolean isNameValid() {
        return nameValidator.isValid();
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == binding.btnDecide.getId()) {
            String resName = Helper.getText(nameInput);
            if (!isNameValid()) {
                ProjectResourceBean font = selectedCollection.get(selectedItem);
                nameInput.setText(font.resName);
            } else {
                if (!binding.chkSamename.isChecked()) {
                    ProjectResourceBean resourceBean = selectedCollection.get(selectedItem);
                    resourceBean.resName = resName;
                    resourceBean.isDuplicateCollection = false;
                } else {
                    int nameIdx = 0;
                    while (nameIdx < selectedCollection.size()) {
                        ProjectResourceBean font = selectedCollection.get(nameIdx);
                        font.resName = resName + "_" + ++nameIdx;
                        font.isDuplicateCollection = false;
                    }
                }
                nameValidator.setJavaNames(getReservedSelectedCollectionNames());
                itemAdapter.notifyDataSetChanged();
            }

        } else if (id == binding.imgBackbtn.getId()) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (id == binding.tvSendbtn.getId() && !hasDuplicateNames()) {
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
        projectFonts = getIntent().getParcelableArrayListExtra("project_fonts");
        selectedCollection = getIntent().getParcelableArrayListExtra("selected_collections");
        binding.tvCurrentnum.setText(String.valueOf(1));
        binding.tvTotalnum.setText(String.valueOf(selectedCollection.size()));
        nameInput = binding.edInput.getEditText();
        nameInput.setText(selectedCollection.get(0).resName);
        nameInput.setPrivateImeOptions("defaultInputmode=english;");
        binding.edInput.setHint(
                Helper.getResString(R.string.design_manager_font_hint_enter_font_name));
        nameValidator =
                new XmlNameValidator(
                        getApplicationContext(),
                        binding.edInput.getTextInputLayout(),
                        BlockConstants.RESERVED_KEYWORDS,
                        getReservedProjectImageNames(),
                        getReservedSelectedCollectionNames());
        binding.chkSamename.setOnCheckedChangeListener(
                (buttonView, isChecked) -> {
                    if (isChecked) {
                        nameValidator.setCurrentName(null);
                        nameValidator.setBatchCount(selectedCollection.size());
                    } else {
                        nameValidator.setCurrentName(selectedCollection.get(selectedItem).resName);
                        nameValidator.setBatchCount(1);
                    }
                });
        Button btnDecide = findViewById(R.id.btn_decide);
        btnDecide.setText(R.string.design_manager_change_name_button);
        btnDecide.setOnClickListener(this);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        initializeLogic();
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

    private void initializeLogic() {
        ArrayList<ProjectResourceBean> duplicateCollections = new ArrayList<>();
        ArrayList<ProjectResourceBean> notDuplicateCollections = new ArrayList<>();
        for (ProjectResourceBean collectionFont : selectedCollection) {
            if (isNameInUseByProjectFont(collectionFont.resName)) {
                collectionFont.isDuplicateCollection = true;
                duplicateCollections.add(collectionFont);
            } else {
                collectionFont.isDuplicateCollection = false;
                notDuplicateCollections.add(collectionFont);
            }
        }

        if (!duplicateCollections.isEmpty()) {
            SketchToast.warning(
                            getApplicationContext(),
                            Helper.getResString(
                                    R.string.design_manager_message_collection_name_conflict),
                            1)
                    .show();
        } else {
            SketchToast.toast(
                            getApplicationContext(),
                            Helper.getResString(
                                    R.string.design_manager_message_collection_name_no_conflict),
                            0)
                    .show();
        }

        selectedCollection = new ArrayList<>();
        selectedCollection.addAll(duplicateCollections);
        selectedCollection.addAll(notDuplicateCollections);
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
                                selectedItem = getLayoutPosition();
                                if (selectedItem == RecyclerView.NO_POSITION) return;
                                showPreview(selectedItem);
                                binding.tvCurrentnum.setText(String.valueOf(selectedItem + 1));
                                nameInput.setText(selectedCollection.get(selectedItem).resName);
                                if (binding.chkSamename.isChecked()) {
                                    nameValidator.setCurrentName(null);
                                    nameValidator.setBatchCount(selectedCollection.size());
                                } else {
                                    nameValidator.setCurrentName(
                                            selectedCollection.get(selectedItem).resName);
                                    nameValidator.setBatchCount(1);
                                }

                                itemAdapter.notifyDataSetChanged();
                            }
                        });
            }
        }
    }
}
