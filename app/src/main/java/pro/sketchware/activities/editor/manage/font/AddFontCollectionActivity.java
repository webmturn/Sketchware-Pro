package pro.sketchware.activities.editor.manage.font;

import static pro.sketchware.util.Helper.addBasicTextChangedListener;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.FontCollectionManager;
import pro.sketchware.core.validation.FontNameValidator;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.databinding.ManageFontAddBinding;
import pro.sketchware.util.FontPreview;
import pro.sketchware.util.Helper;

public class AddFontCollectionActivity extends BaseDialogActivity implements View.OnClickListener {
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
        ArrayList<ProjectResourceBean> fonts = intent.getParcelableArrayListExtra("fonts");
        projectResourceBean = intent.getParcelableExtra("edit_target");
        if (fonts == null || projectResourceBean == null) {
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
                        ResourceNameValidator.namesInUse(fonts),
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
                });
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
        if (!fontValidator.isValid()) return;
        CollectionDialogs.renameResource(
                this,
                FontCollectionManager.getInstance(),
                projectResourceBean,
                Helper.getText(binding.edInput));
    }

    public final String getFontFilePath(ProjectResourceBean projectResourceBean) {
        return FontCollectionManager.getInstance().getResourceFile(projectResourceBean).getPath();
    }
}
