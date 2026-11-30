package pro.sketchware.activities.editor.manage.font;

import static pro.sketchware.util.Helper.addBasicTextChangedListener;

import android.content.Intent;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseDialogActivity;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.exception.CompileException;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.FontCollectionManager;
import pro.sketchware.core.validation.FontNameValidator;
import pro.sketchware.databinding.ManageFontAddBinding;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UIHelper;

public class AddFontActivity extends BaseDialogActivity implements View.OnClickListener {

    private ActivityResultLauncher<Intent> fontPickerLauncher;

    private Uri fontUri = null;
    private boolean validFontPicked;
    private boolean fromCollectionPage;
    private String sc_id;
    private FontNameValidator fontNameValidator;

    private ManageFontAddBinding binding;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        fontPickerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                                Uri intentData = result.getData().getData();

                                String filenameExtension =
                                        FileUtil.getFileExtension(
                                                SketchwareUtil.getSafDocumentDisplayName(intentData)
                                                        .orElse(".ttf"));
                                SketchwareUtil.copySafDocumentToTempFile(
                                        intentData,
                                        this,
                                        filenameExtension,
                                        tempFontFile -> {
                                            fontUri = Uri.fromFile(tempFontFile);
                                            try {
                                                Typeface typeface =
                                                        Typeface.createFromFile(tempFontFile);
                                                if (typeface.equals(Typeface.DEFAULT)) {
                                                    SketchwareUtil.toastError(
                                                            Helper.getResString(
                                                                    R.string.error_font_invalid));
                                                    return;
                                                }
                                                validFontPicked = true;
                                                String extractedFontName =
                                                        SketchwareUtil.getSafDocumentDisplayName(
                                                                        intentData)
                                                                .orElse("invalid.tff")
                                                                .toLowerCase();
                                                extractedFontName =
                                                        extractedFontName
                                                                .replaceAll("^[a-z0-9]", "")
                                                                .replace("ttf", "");

                                                binding.edInput.requestFocus();
                                                binding.fontPreviewView.setVisibility(View.VISIBLE);
                                                binding.fontPreviewTxt.setTypeface(typeface);
                                                binding.edInput.setText(extractedFontName);
                                            } catch (Exception e) {
                                                Log.e("AddFontActivity", e.getMessage(), e);
                                                validFontPicked = false;
                                                binding.fontPreviewView.setVisibility(View.GONE);
                                                SketchwareUtil.toast(
                                                        String.format(
                                                                Helper.getResString(
                                                                        R.string.error_load_font),
                                                                e.getMessage()));
                                                LogUtil.e(
                                                        "AddFontActivity",
                                                        "Failed to load font",
                                                        e);
                                            }
                                        },
                                        e -> {
                                            SketchwareUtil.toastError(
                                                    String.format(
                                                            Helper.getResString(
                                                                    R.string.error_load_font_file),
                                                            e.getMessage()));
                                            Log.e("AddFontActivity", e.getMessage(), e);
                                            LogUtil.e("AddFontActivity", "Failed to load font", e);
                                        });
                            }
                        });
        binding = ManageFontAddBinding.inflate(getLayoutInflater());
        setDialogTitle(Helper.getResString(R.string.design_manager_font_title_add_font));
        setOkButtonText(Helper.getResString(R.string.common_word_save));
        setCancelButtonText(Helper.getResString(R.string.common_word_cancel));
        setContentView(binding.getRoot());

        Intent intent = getIntent();
        sc_id = intent.getStringExtra("sc_id");
        if (intent.getBooleanExtra("add_to_collection", false)) {
            fromCollectionPage = true;
            binding.addToCollectionCheckbox.setChecked(true);
            binding.addToCollectionCheckbox.setEnabled(false);
        }
        binding.selectFile.setOnClickListener(this);
        binding.clearInput.setOnClickListener(v -> binding.edInput.setText(""));
        dialogOkButton.setOnClickListener(this);
        dialogCancelButton.setOnClickListener(this);

        fontNameValidator =
                new FontNameValidator(
                        this,
                        binding.tiInput,
                        BlockConstants.RESERVED_KEYWORDS,
                        intent.getStringArrayListExtra("font_names"));
        if (intent.getIntExtra("request_code", -1) == 272) {
            setDialogTitle(Helper.getResString(R.string.design_manager_font_title_edit_font));
            ProjectResourceBean resourceBean = intent.getParcelableExtra("resource_bean");
            if (resourceBean != null) {
                binding.edInput.setText(resourceBean.resName);
            }
            binding.addToCollectionCheckbox.setEnabled(false);
        }
        addBasicTextChangedListener(
                binding.edInput,
                str -> {
                    binding.buttonsHolder
                            .animate()
                            .translationY(binding.tiInput.getError() != null ? 40 : 0);
                    binding.clearInput.setVisibility(str.isEmpty() ? View.GONE : View.VISIBLE);
                });
        binding.selectFile.setOnClickListener(
                view -> {
                    if (!UIHelper.isClickThrottled()) {
                        Intent fontPickerIntent = new Intent(Intent.ACTION_GET_CONTENT);
                        fontPickerIntent.setType("*/*");
                        fontPickerLauncher.launch(
                                Intent.createChooser(
                                        fontPickerIntent,
                                        Helper.getResString(R.string.common_word_choose)));
                    }
                });
    }

    private void saveFont() {
        if (isFontValid(fontNameValidator)) {
            String fontName = Helper.getText(binding.edInput);
            String pickedFontFilePath = fontUri.getPath();
            ProjectResourceBean resourceBean =
                    new ProjectResourceBean(
                            ProjectResourceBean.PROJECT_RES_TYPE_FILE,
                            fontName,
                            pickedFontFilePath);
            resourceBean.savedPos = 1;
            resourceBean.isNew = true;

            if (binding.addToCollectionCheckbox.isChecked()) {
                try {
                    FontCollectionManager.getInstance().addResource(sc_id, resourceBean);
                } catch (Exception e) {
                    Log.e("AddFontActivity", "Failed to add font to collection", e);
                    // Well, (parts of) the bytecode's lying, CompileException can be thrown.
                    //noinspection ConstantConditions
                    if (e instanceof CompileException) {
                        switch (e.getMessage()) {
                            case "duplicate_name" ->
                                    SketchToast.warning(
                                                    this,
                                                    Helper.getResString(
                                                            R.string.collection_duplicated_name),
                                                    Toast.LENGTH_LONG)
                                            .show();
                            case "file_no_exist" ->
                                    SketchToast.warning(
                                                    this,
                                                    Helper.getResString(
                                                            R.string.collection_no_exist_file),
                                                    Toast.LENGTH_LONG)
                                            .show();
                            case "fail_to_copy" ->
                                    SketchToast.warning(
                                                    this,
                                                    Helper.getResString(
                                                            R.string.collection_failed_to_copy),
                                                    Toast.LENGTH_LONG)
                                            .show();
                            default -> {}
                        }
                    } else {
                        throw new RuntimeException(e);
                    }
                }
            }
            if (!fromCollectionPage) {
                Intent intent = new Intent();
                intent.putExtra("resource_bean", resourceBean);
                setResult(RESULT_OK, intent);
            }
            finish();
        } else {
            SketchToast.warning(
                            this,
                            Helper.getResString(R.string.design_manager_message_no_font_selected),
                            Toast.LENGTH_LONG)
                    .show();
        }
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.common_dialog_cancel_button) {
            finish();
        } else if (id == R.id.common_dialog_ok_button) {
            saveFont();
        }
    }

    private boolean isFontValid(FontNameValidator wb) {
        if (wb != null && !wb.isValid()) {
            return false;
        }
        return validFontPicked && fontUri != null;
    }
}
