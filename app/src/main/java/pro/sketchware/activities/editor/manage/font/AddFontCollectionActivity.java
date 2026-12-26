package pro.sketchware.activities.editor.manage.font;

import static pro.sketchware.util.Helper.addBasicTextChangedListener;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import java.io.File;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.FontCollectionManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.validation.FontNameValidator;
import pro.sketchware.databinding.ManageFontAddBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;

public class AddFontCollectionActivity extends BaseDialogActivity implements View.OnClickListener {
    public int requestCode;
    private ArrayList<ProjectResourceBean> projectResourceBeanArrayList;
    private ProjectResourceBean projectResourceBean;
    private FontNameValidator fontValidator;
    private ManageFontAddBinding binding;

    @Override
    public void onCreate(Bundle bundle) {
        super.onCreate(bundle);
        binding = ManageFontAddBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setDialogTitle(Helper.getResString(R.string.design_manager_font_title_edit_font_name));
        setOkButtonText(Helper.getResString(R.string.common_word_save));
        setCancelButtonText(Helper.getResString(R.string.common_word_cancel));

        Intent intent = getIntent();
        projectResourceBeanArrayList = intent.getParcelableArrayListExtra("fonts");
        requestCode = intent.getIntExtra("request_code", -1);
        projectResourceBean = intent.getParcelableExtra("edit_target");
        if (projectResourceBeanArrayList == null || projectResourceBean == null) {
            Log.w("AddFontCollection", "Missing fonts or edit_target; canceling font rename");
            finish();
            return;
        }

        binding.addToCollectionCheckbox.setVisibility(View.GONE);
        binding.buttonsHolder.setVisibility(View.GONE);
        binding.fontPreviewView.setVisibility(View.VISIBLE);
        dialogOkButton.setOnClickListener(this);
        dialogCancelButton.setOnClickListener(this);
        fontValidator =
                new FontNameValidator(
                        this,
                        binding.tiInput,
                        BlockConstants.RESERVED_KEYWORDS,
                        getExistingFontNames(),
                        projectResourceBean.resName);
        binding.edInput.setText(projectResourceBean.resName);
        FontPreview.bind(
                binding.fontPreviewTxt,
                getFontFilePath(projectResourceBean),
                R.string.font_preview_sample);
        addBasicTextChangedListener(
                binding.edInput,
                str -> {
                    binding.clearInput.setVisibility(str.isEmpty() ? View.GONE : View.VISIBLE);
                    binding.buttonsHolder.animate().translationY(str.isEmpty() ? 0 : 50);
                });
    }

    public final ArrayList<String> getExistingFontNames() {
        ArrayList<String> fontNames = new ArrayList<>();
        fontNames.add("app_icon");
        for (ProjectResourceBean projectResourceBean : projectResourceBeanArrayList) {
            fontNames.add(projectResourceBean.resName);
        }
        return fontNames;
    }

    @Override
    public void onClick(View view) {
        int id = view.getId();
        if (id == R.id.common_dialog_cancel_button) {
            finish();
        } else if (id == R.id.common_dialog_ok_button) {
            saveFont();
        }
    }

    public final void saveFont() {
        if (fontValidator.isValid()) {
            if (!FontCollectionManager.getInstance()
                    .renameResource(projectResourceBean, Helper.getText(binding.edInput), true)) {
                SketchToast.warning(this, R.string.common_message_save_failed, 1).show();
                return;
            }
            SketchToast.toast(
                            this,
                            Helper.getResString(R.string.design_manager_message_edit_complete),
                            1)
                    .show();
            finish();
        }
    }

    public final String getFontFilePath(ProjectResourceBean projectResourceBean) {
        return SketchwarePaths.getCollectionPath()
                + File.separator
                + "font"
                + File.separator
                + "data"
                + File.separator
                + projectResourceBean.resFullName;
    }
}
