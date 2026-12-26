package pro.sketchware.activities.editor.manage.view;

import android.content.Intent;
import android.os.Bundle;
import android.transition.AutoTransition;
import android.transition.TransitionManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButtonToggleGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.Set;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.validation.ActivityNameValidator;
import pro.sketchware.databinding.ManageScreenActivityAddTempBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.ViewUtil;

public class AddViewActivity extends BaseAppCompatActivity {

    public static final int REQUEST_CODE_EDIT = 265;
    public static final int REQUEST_CODE_ADD = 264;
    public static final int REQUEST_CODE_PRESET_SELECTION = ViewPresetRequestCodes.ACTIVITY;
    public static final int VIEW_TYPE_ACTIVITY = 0;
    public static final int VIEW_TYPE_FRAGMENT = 1;
    public static final int VIEW_TYPE_DIALOG_FRAGMENT = 2;
    public static final int VIEW_TYPE_BOTTOM_DIALOG_FRAGMENT = 3;
    private static final int FEATURE_TYPE_STATUS_BAR = 0;
    private static final int FEATURE_TYPE_TOOLBAR = 1;
    private static final int FEATURE_TYPE_DRAWER = 2;
    private static final int FEATURE_TYPE_FAB = 3;
    private ActivityNameValidator nameValidator;
    private boolean featureStatusBar, featureToolbar, featureFab, featureDrawer;
    private int requestCode;
    private ProjectFileBean projectFileBean;
    private String presetName;
    private ArrayList<FeatureItem> featureItems;
    private FeaturesAdapter featuresAdapter;
    private Set<String> existingBindings;
    private ManageScreenActivityAddTempBinding binding;

    private void handleFeatureAnimation(FeatureItem featureItem) {
        int type = featureItem.type;
        switch (type) {
            case FEATURE_TYPE_STATUS_BAR -> {
                if (featureItem.isEnabled) {
                    resetTranslationY(binding.previewStatusbar);
                    if (featureToolbar) {
                        resetTranslationY(binding.previewToolbar);
                    }
                } else {
                    slideInVertically(binding.previewStatusbar);
                    if (featureToolbar) {
                        binding.previewToolbar
                                .animate()
                                .translationY((float) -binding.previewStatusbar.getMeasuredHeight())
                                .start();
                    } else {
                        slideOutPreviewToolbar();
                    }
                }
            }
            case FEATURE_TYPE_TOOLBAR -> {
                if (featureItem.isEnabled) {
                    if (!featureStatusBar) {
                        binding.previewToolbar
                                .animate()
                                .translationY((float) -binding.previewStatusbar.getMeasuredHeight())
                                .start();
                    } else {
                        resetTranslationY(binding.previewToolbar);
                    }
                } else if (!featureStatusBar) {
                    slideOutPreviewToolbar();
                } else {
                    slideInVertically(binding.previewToolbar);
                }
            }
            case FEATURE_TYPE_DRAWER -> {
                if (featureItem.isEnabled) {
                    resetTranslationX(binding.previewDrawer);
                } else {
                    slideOutHorizontally(binding.previewDrawer, "left");
                }
            }
            case FEATURE_TYPE_FAB -> {
                if (featureItem.isEnabled) {
                    resetTranslationX(binding.previewFab);
                } else {
                    slideOutHorizontally(binding.previewFab, "right");
                }
            }
        }
    }

    private boolean revalidateName() {
        if (requestCode == REQUEST_CODE_EDIT) {
            String error = drawerNameError(projectFileBean.fileName);
            binding.tiName.setError(error);
            return error == null;
        }
        if (nameValidator == null) return false;
        CharSequence input = binding.edName.getText();
        nameValidator.onTextChanged(input, 0, 0, input.length());
        return nameValidator.isValid();
    }

    private String drawerNameError(String fileName) {
        if (!featureDrawer
                || (projectFileBean != null
                        && projectFileBean.hasActivityOption(
                                ProjectFileBean.OPTION_ACTIVITY_DRAWER))) {
            return null;
        }
        String drawerName = ProjectFileBean.getDrawerName(fileName).substring(1);
        return ActivityNameValidator.isNameTaken(existingBindings, drawerName)
                ? Helper.getResString(R.string.create_view_drawer_name_taken, drawerName)
                : null;
    }

    private void slideOutHorizontally(View view, String direction) {
        if ("left".equals(direction)) {
            view.animate().translationX((float) -view.getMeasuredWidth()).start();
        } else {
            view.animate().translationX((float) view.getMeasuredWidth()).start();
        }
    }

    private void slideOutVertically(View view) {
        view.animate().translationY((float) view.getMeasuredHeight()).start();
    }

    private void slideOutPreviewToolbar() {
        binding.previewToolbar
                .animate()
                .translationY(
                        (float)
                                -(binding.previewStatusbar.getMeasuredHeight()
                                        + binding.previewToolbar.getMeasuredHeight()))
                .start();
    }

    private void slideInVertically(View view) {
        view.animate().translationY((float) -view.getMeasuredHeight()).start();
    }

    private void updateFeatureTip() {
        int visibility = featureFab || featureDrawer ? View.VISIBLE : View.GONE;
        if (binding.fabDrawerTipView.getVisibility() != visibility) {
            makeTransitionAnimation(binding.parentLayout);
            binding.fabDrawerTipView.setVisibility(visibility);
        }
        binding.featureTipMessage.setText(
                featureDrawer && !featureToolbar
                        ? R.string.create_view_drawer_without_toolbar
                        : R.string.design_manager_view_message_slow_down);
    }

    private void resetTranslationX(View view) {
        view.animate().translationX(0.0F).start();
    }

    private void resetTranslationY(View view) {
        view.animate().translationY(0.0F).start();
    }

    private ArrayList<ViewBean> getPresetData(String presetName) {
        return PresetLayoutFactory.getActivityPresetViews(presetName);
    }

    private void initItem(int featureOptions) {
        featureToolbar =
                (featureOptions & ProjectFileBean.OPTION_ACTIVITY_TOOLBAR)
                        == ProjectFileBean.OPTION_ACTIVITY_TOOLBAR;
        featureStatusBar =
                (featureOptions & ProjectFileBean.OPTION_ACTIVITY_FULLSCREEN)
                        != ProjectFileBean.OPTION_ACTIVITY_FULLSCREEN;
        featureFab =
                (featureOptions & ProjectFileBean.OPTION_ACTIVITY_FAB)
                        == ProjectFileBean.OPTION_ACTIVITY_FAB;
        featureDrawer =
                (featureOptions & ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                        == ProjectFileBean.OPTION_ACTIVITY_DRAWER;
    }

    private void initializeItems() {
        featureItems = new ArrayList<>();
        featureItems.add(
                new FeatureItem(
                        FEATURE_TYPE_STATUS_BAR,
                        R.drawable.ic_statusbar_color_48dp,
                        Helper.getResString(R.string.editor_preview_statusbar),
                        featureStatusBar));
        featureItems.add(
                new FeatureItem(
                        FEATURE_TYPE_TOOLBAR,
                        R.drawable.ic_toolbar_color_48dp,
                        Helper.getResString(R.string.editor_preview_toolbar),
                        featureToolbar));
        featureItems.add(
                new FeatureItem(
                        FEATURE_TYPE_DRAWER,
                        R.drawable.ic_drawer_color_48dp,
                        Helper.getResString(R.string.editor_preview_drawer),
                        featureDrawer));
        featureItems.add(
                new FeatureItem(
                        FEATURE_TYPE_FAB,
                        R.drawable.fab_color,
                        Helper.getResString(R.string.editor_preview_fab),
                        featureFab));
        featuresAdapter.notifyDataSetChanged();
        updateFeatureTip();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_CODE_PRESET_SELECTION
                && resultCode == RESULT_OK
                && data != null) {
            ProjectFileBean presetData = data.getParcelableExtra("preset_data");
            if (presetData == null) return;
            presetName = presetData.presetName;
            initItem(presetData.options);
            initializeItems();
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ManageScreenActivityAddTempBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle(R.string.view_title_create_new);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        Intent intent = getIntent();
        existingBindings =
                ActivityNameValidator.bindingNames(intent.getStringArrayListExtra("screen_names"));
        requestCode = intent.getIntExtra("request_code", REQUEST_CODE_ADD);
        projectFileBean = intent.getParcelableExtra("project_file");
        if (projectFileBean != null) {
            binding.toolbar.setTitle(
                    String.format(
                            Helper.getResString(R.string.view_title_edit),
                            projectFileBean.fileName));
        }

        featuresAdapter = new FeaturesAdapter();
        binding.featureTypes.setAdapter(featuresAdapter);

        binding.keyboardSettingsSelector.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (isChecked) {
                        if (checkedId == R.id.select_visible
                                || checkedId == R.id.select_unspecified) {
                            resetTranslationY(binding.imgKeyboard);
                        } else {
                            slideOutVertically(binding.imgKeyboard);
                        }
                    }
                });

        binding.viewTypeSelector.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (isChecked) {
                        setManifestViewState(checkedId == R.id.select_activity);
                        revalidateName();
                    }
                });

        binding.btnSave.setOnClickListener(
                v -> {
                    if (!revalidateName()) return;
                    if (requestCode != REQUEST_CODE_EDIT) {
                        handleCreateFile();
                    } else if (!featureDrawer
                            && projectFileBean.hasActivityOption(
                                    ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                        new MaterialAlertDialogBuilder(this)
                                .setTitle(R.string.common_word_drawer)
                                .setMessage(R.string.create_view_remove_drawer_warning)
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .setPositiveButton(
                                        R.string.common_word_remove,
                                        (dialog, which) -> handleEditFile())
                                .show();
                    } else {
                        handleEditFile();
                    }
                });

        binding.btnCancel.setOnClickListener(
                v -> {
                    setResult(RESULT_CANCELED);
                    finish();
                });

        if (requestCode == REQUEST_CODE_EDIT) {
            handleEditModeInitialization();
        } else {
            handleCreateModeInitialization();
        }
        initializeItems();
    }

    private void handleEditFile() {
        int options = ProjectFileBean.OPTION_ACTIVITY_TOOLBAR;
        projectFileBean.orientation = getSelectedButtonIndex(binding.screenOrientationSelector);
        projectFileBean.keyboardSetting = getSelectedButtonIndex(binding.keyboardSettingsSelector);
        if (!featureToolbar) {
            options = 0;
        }
        if (!featureStatusBar) {
            options = options | ProjectFileBean.OPTION_ACTIVITY_FULLSCREEN;
        }
        if (featureFab) {
            options = options | ProjectFileBean.OPTION_ACTIVITY_FAB;
        }
        if (featureDrawer) {
            options = options | ProjectFileBean.OPTION_ACTIVITY_DRAWER;
        }
        projectFileBean.options = options;
        Intent intent = new Intent();
        intent.putExtra("project_file", projectFileBean);
        setResult(RESULT_OK, intent);
        SketchToast.toast(
                        getApplicationContext(),
                        Helper.getResString(
                                R.string.design_manager_message_edit_complete, new Object[0]),
                        SketchToast.TOAST_NORMAL)
                .show();
        finish();
    }

    private void handleCreateFile() {
        String fileName = getFileName(Helper.getText(binding.edName).trim());
        ProjectFileBean projectFileBean =
                new ProjectFileBean(
                        ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY,
                        fileName,
                        getSelectedButtonIndex(binding.screenOrientationSelector),
                        getSelectedButtonIndex(binding.keyboardSettingsSelector),
                        featureToolbar,
                        !featureStatusBar,
                        featureFab,
                        featureDrawer);
        Intent intent = new Intent();
        intent.putExtra("project_file", projectFileBean);
        if (presetName != null) {
            intent.putExtra("preset_views", getPresetData(presetName));
        }
        setResult(RESULT_OK, intent);
        SketchToast.toast(
                        getApplicationContext(),
                        Helper.getResString(
                                R.string.design_manager_message_add_complete, new Object[0]),
                        SketchToast.TOAST_NORMAL)
                .show();
        finish();
    }

    private void handleEditModeInitialization() {
        String displayName = projectFileBean.fileName;
        for (String suffix :
                new String[] {"_bottomdialog_fragment", "_dialog_fragment", "_fragment"}) {
            if (displayName.endsWith(suffix)) {
                displayName = displayName.substring(0, displayName.length() - suffix.length());
                break;
            }
        }
        binding.edName.setText(displayName);
        binding.edName.setEnabled(false);
        binding.edName.setBackgroundResource(R.color.transparent);
        initItem(projectFileBean.options);
        binding.addViewTypeSelectorLayout.setVisibility(View.GONE);
        if (projectFileBean.fileName.endsWith("_fragment")) {
            binding.viewOrientationSelectorLayout.setVisibility(View.GONE);
            binding.viewKeyboardSettingsSelectorLayout.setVisibility(View.GONE);
        }
        binding.screenOrientationSelector.check(
                binding.screenOrientationSelector.getChildAt(projectFileBean.orientation).getId());
        binding.keyboardSettingsSelector.check(
                binding.keyboardSettingsSelector
                        .getChildAt(projectFileBean.keyboardSetting)
                        .getId());

        binding.imgKeyboard.post(
                () -> {
                    if (binding.keyboardSettingsSelector.getCheckedButtonId()
                            == R.id.select_hidden) {
                        slideOutVertically(binding.imgKeyboard);
                    }
                });
    }

    private void handleCreateModeInitialization() {
        featureToolbar = true;
        featureStatusBar = true;
        // Validate identifiers first, then compare the actual filename including its type suffix.
        nameValidator =
                new ActivityNameValidator(
                        getApplicationContext(),
                        binding.tiName,
                        BlockConstants.RESERVED_KEYWORDS,
                        existingBindings) {
                    @Override
                    protected String layoutNameError(String name) {
                        String fileName = getFileName(name);
                        String error = super.layoutNameError(fileName);
                        return error != null ? error : drawerNameError(fileName);
                    }
                };
    }

    private String getFileName(String rawName) {
        String suffix = getSuffix(binding.viewTypeSelector);
        return rawName.endsWith(suffix) ? rawName : rawName + suffix;
    }

    private String getSuffix(MaterialButtonToggleGroup toggleGroup) {
        return switch (getSelectedButtonIndex(toggleGroup)) {
            case VIEW_TYPE_FRAGMENT -> "_fragment";
            case VIEW_TYPE_DIALOG_FRAGMENT -> "_dialog_fragment";
            case VIEW_TYPE_BOTTOM_DIALOG_FRAGMENT -> "_bottomdialog_fragment";
            default -> "";
        };
    }

    public int getSelectedButtonIndex(MaterialButtonToggleGroup toggleGroup) {
        for (int i = 0; i < toggleGroup.getChildCount(); i++) {
            var button = toggleGroup.getChildAt(i);
            if (toggleGroup.getCheckedButtonIds().contains(button.getId())) {
                return i;
            }
        }
        return -1; // Return -1 if no button is selected
    }

    public void makeTransitionAnimation(LinearLayout linearLayout) {
        AutoTransition autoTransition = new AutoTransition();
        autoTransition.setDuration(200);
        TransitionManager.beginDelayedTransition(linearLayout, autoTransition);
    }

    private void setManifestViewState(boolean vis) {
        if (vis) {
            resetTranslationX(binding.viewOrientationSelectorLayout);
            resetTranslationX(binding.viewKeyboardSettingsSelectorLayout);
        } else {
            slideOutHorizontally(binding.viewOrientationSelectorLayout, "left");
            slideOutHorizontally(binding.viewKeyboardSettingsSelectorLayout, "left");
        }
    }

    private static class FeatureItem {
        public int type;
        public int previewImg;
        public String name;
        public boolean isEnabled;

        public FeatureItem(int type, int previewImg, String name, boolean isEnabled) {
            this.type = type;
            this.previewImg = previewImg;
            this.name = name;
            this.isEnabled = isEnabled;
        }
    }

    public class FeaturesAdapter extends RecyclerView.Adapter<FeaturesAdapter.ViewHolder> {
        public boolean isUpdatingAdapter;

        public FeaturesAdapter() {}

        @Override
        public int getItemCount() {
            return featureItems.size();
        }

        @Override
        public void onBindViewHolder(ViewHolder viewHolder, int position) {
            isUpdatingAdapter = true;
            FeatureItem featureItem = featureItems.get(position);
            viewHolder.iconImageView.setImageResource(featureItem.previewImg);
            viewHolder.nameTextView.setText(featureItem.name);
            viewHolder.featureCheckBox.setChecked(featureItem.isEnabled);

            handleFeatureAnimation(featureItem);
            isUpdatingAdapter = false;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            View itemView =
                    ViewUtil.inflateLayout(
                            parent.getContext(), R.layout.manage_screen_activity_add_feature_item);
            itemView.setLayoutParams(
                    new ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.WRAP_CONTENT));
            return new ViewHolder(itemView);
        }

        public class ViewHolder extends RecyclerView.ViewHolder {

            public ImageView iconImageView;
            public TextView nameTextView;
            public CheckBox featureCheckBox;

            public ViewHolder(View itemView) {
                super(itemView);
                iconImageView = itemView.findViewById(R.id.img_icon);
                nameTextView = itemView.findViewById(R.id.tv_name);
                featureCheckBox = itemView.findViewById(R.id.checkbox);
                featureCheckBox.setOnCheckedChangeListener(
                        (buttonView, isChecked) -> {
                            if (!isUpdatingAdapter) {
                                int layoutPosition = getBindingAdapterPosition();
                                if (layoutPosition == RecyclerView.NO_POSITION) return;
                                FeatureItem item = featureItems.get(layoutPosition);
                                item.isEnabled = isChecked;
                                switch (item.type) {
                                    case FEATURE_TYPE_STATUS_BAR -> featureStatusBar = isChecked;
                                    case FEATURE_TYPE_TOOLBAR -> featureToolbar = isChecked;
                                    case FEATURE_TYPE_DRAWER -> {
                                        featureDrawer = isChecked;
                                        if (binding.edName.length() > 0) revalidateName();
                                    }
                                    case FEATURE_TYPE_FAB -> featureFab = isChecked;
                                }
                                updateFeatureTip();
                                handleFeatureAnimation(item);
                            }
                        });
            }
        }
    }
}
