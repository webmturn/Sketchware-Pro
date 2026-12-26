package pro.sketchware.activities.editor.manage.view;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageView;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.util.Helper;
import pro.sketchware.util.locale.LocalizedDisplayNames;

public class PresetSettingActivity extends BaseDialogActivity implements View.OnClickListener {

    private boolean inEditMode = false;
    private ImageView activity;
    private TextView activityName;
    private int requestCode;
    private int index = 0;
    private ArrayList<ProjectFileBean> presets;

    public static Intent editIntent(Context context, ProjectFileBean target) {
        int code =
                switch (target.fileType) {
                    case ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW ->
                            ViewPresetRequestCodes.LIST_ITEM;
                    case ProjectFileBean.PROJECT_FILE_TYPE_DRAWER -> ViewPresetRequestCodes.DRAWER;
                    default -> ViewPresetRequestCodes.ACTIVITY;
                };
        return new Intent(context, PresetSettingActivity.class)
                .putExtra("request_code", code)
                .putExtra("edit_mode", true)
                .putExtra(
                        "has_drawer",
                        target.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY
                                && target.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER))
                .putExtra("file_name", target.fileName);
    }

    private void applyPresetData(String presetName) {
        int resDrawable =
                switch (requestCode) {
                    case ViewPresetRequestCodes.ACTIVITY ->
                            PresetLayoutFactory.getActivityPresetIcon(presetName);
                    case ViewPresetRequestCodes.LIST_ITEM ->
                            PresetLayoutFactory.getListItemPresetIcon(presetName);
                    case ViewPresetRequestCodes.DRAWER ->
                            PresetLayoutFactory.getDrawerPresetIcon(presetName);
                    default -> -1;
                };

        activity.setImageResource(resDrawable);
        activityName.setText(LocalizedDisplayNames.get(presetName));
    }

    private void close() {
        Intent intent = new Intent();
        ProjectFileBean preset = presets.get(index);
        preset.fileName = getIntent().getStringExtra("file_name");
        intent.putExtra("preset_data", preset);
        setResult(RESULT_OK, intent);
        finish();
    }

    private void confirmBeforeClose() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(Helper.getResString(R.string.preset_setting_title));
        dialog.setIcon(R.drawable.ic_detail_setting_48dp);
        dialog.setCancelable(false);
        String warning = getString(R.string.preset_setting_edit_warning);
        if (getIntent().getBooleanExtra("has_drawer", false)
                && !presets.get(index).hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            warning += "\n\n" + getString(R.string.create_view_remove_drawer_warning);
        }
        dialog.setMessage(warning);
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_ok), (v, which) -> close());
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.btn_left) {
            if (index == 0) {
                index = presets.size() - 1;
            } else {
                index = index - 1;
            }

            applyPresetData(presets.get(index).presetName);
        } else if (id == R.id.btn_right) {
            if (index == presets.size() - 1) {
                index = 0;
            } else {
                ++index;
            }

            applyPresetData(presets.get(index).presetName);
        } else if (id == R.id.common_dialog_cancel_button) {
            setResult(RESULT_CANCELED);
            finish();
        } else if (id == R.id.common_dialog_ok_button) {
            if (!inEditMode) {
                close();
            } else {
                confirmBeforeClose();
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.manage_screen_activity_add_view_preset_setting);
        setDialogTitle(Helper.getResString(R.string.preset_setting_title));
        requestCode = getIntent().getIntExtra("request_code", -1);
        if (getIntent().hasExtra("edit_mode")) {
            inEditMode = true;
        }

        ImageView left = findViewById(R.id.btn_left);
        left.setOnClickListener(this);
        ImageView right = findViewById(R.id.btn_right);
        right.setOnClickListener(this);
        activity = findViewById(R.id.img_activity);
        activityName = findViewById(R.id.tv_activity_name);
        if (requestCode == ViewPresetRequestCodes.ACTIVITY) {
            presets = PresetLayoutFactory.getActivityPresets();
        } else if (requestCode == ViewPresetRequestCodes.LIST_ITEM) {
            presets = PresetLayoutFactory.getListItemPresets();
        } else {
            presets = PresetLayoutFactory.getDrawerPresets();
        }

        setOkButtonText(Helper.getResString(R.string.common_word_import));
        setCancelButtonText(Helper.getResString(R.string.common_word_cancel));
        dialogOkButton.setOnClickListener(this);
        dialogCancelButton.setOnClickListener(this);
        applyPresetData(presets.get(index).presetName);
    }
}
