package pro.sketchware.activities.tools;

import android.content.Intent;
import android.os.Bundle;
import android.util.Log;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.appcompat.widget.Toolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputLayout;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.build.KeyStoreManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.validation.LengthRangeValidator;
import pro.sketchware.core.validation.LowercaseNameValidator;
import pro.sketchware.core.validation.VariableNameValidator;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;

public class NewKeyStoreActivity extends BaseAppCompatActivity implements OnClickListener {
    private static final int DEFAULT_VALIDITY_YEARS = 25;
    private final OnBackPressedCallback blockBackWhileSaving =
            new OnBackPressedCallback(false) {
                @Override
                public void handleOnBackPressed() {}
            };
    private LowercaseNameValidator organizationValidator;
    private LowercaseNameValidator localityValidator;
    private LowercaseNameValidator stateValidator;
    private LowercaseNameValidator countryValidator;
    private LowercaseNameValidator commonNameValidator;
    private LowercaseNameValidator organizationalUnitValidator;
    private EditText alias;
    private EditText password;
    private EditText passwordConfirm;
    private EditText commonName;
    private EditText organizationalUnit;
    private EditText organization;
    private EditText locality;
    private EditText state;
    private EditText country;
    private VariableNameValidator aliasValidator;
    private LengthRangeValidator passwordValidator, passwordConfirmValidator;

    private void showDoneDialog(boolean success, String password) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(this);
        dialog.setTitle(
                Helper.getResString(
                        R.string.myprojects_sign_apk_new_certificate_title_certificate));
        if (success) {
            dialog.setIcon(R.drawable.certificate_96_blue);
            dialog.setMessage(
                    Helper.getResString(
                            R.string.myprojects_sign_apk_dialog_complete_create_certificate));
        } else {
            dialog.setIcon(R.drawable.error_96_yellow);
            dialog.setMessage(
                    Helper.getResString(
                            R.string.myprojects_sign_apk_error_failed_create_new_certificate));
        }

        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_close),
                (v, which) -> {
                    if (!UIHelper.isClickThrottled()) {
                        v.dismiss();
                        if (success) {
                            Intent intent = new Intent();
                            intent.putExtra("pwd", password);
                            setResult(RESULT_OK, intent);
                            finish();
                        } else {
                            finish();
                        }
                    }
                });
        dialog.show();
    }

    private void save() {
        if (passwordValidator.isValid() && passwordConfirmValidator.isValid()) {
            String text = Helper.getText(password);
            if (!text.equals(Helper.getText(passwordConfirm))) {
                SketchToast.warning(
                                getApplicationContext(),
                                Helper.getResString(
                                        R.string.myprojects_sign_apk_incorrect_password),
                                0)
                        .show();
                password.setText("");
                passwordConfirm.setText("");
                return;
            }

            if (!aliasValidator.isValid()) return;

            if (!commonNameValidator.isValid()) return;

            if (!organizationalUnitValidator.isValid()) return;

            if (!organizationValidator.isValid()) return;

            if (!localityValidator.isValid()) return;

            if (!stateValidator.isValid()) return;

            if (!countryValidator.isValid()) return;

            EditText validity = findViewById(R.id.et_valid_year);
            int years;
            try {
                years = Integer.parseInt(Helper.getText(validity).trim());
            } catch (NumberFormatException e) {
                validity.setError(getString(R.string.error_invalid_value));
                return;
            }
            if (years < 1
                    || years
                            > 9999
                                    - java.util.Calendar.getInstance()
                                            .get(java.util.Calendar.YEAR)) {
                validity.setError(getString(R.string.error_invalid_value));
                return;
            }
            String distinguishedName =
                    String.join(
                            ",",
                            "CN=" + Helper.getText(commonName),
                            "OU=" + Helper.getText(organizationalUnit),
                            "O=" + Helper.getText(organization),
                            "L=" + Helper.getText(locality),
                            "ST=" + Helper.getText(state),
                            "C=" + Helper.getText(country));
            String keyAlias = Helper.getText(alias);
            String keyStorePath = SketchwarePaths.getKeystoreFilePath();
            setSaving(true);
            BackgroundTasks.runSerialIfAlive(
                    TaskHost.of(this),
                    "NewKeyStoreActivity",
                    () ->
                            new KeyStoreManager()
                                    .generateAndSaveKeyStore(
                                            keyStorePath, distinguishedName, years, keyAlias, text),
                    () -> {
                        setSaving(false);
                        showDoneDialog(true, text);
                    },
                    error -> {
                        Log.e("NewKeyStoreActivity", "Failed to create keystore", error);
                        setSaving(false);
                        showDoneDialog(false, null);
                    });
        }
    }

    private void setSaving(boolean saving) {
        blockBackWhileSaving.setEnabled(saving);
        Button saveButton = findViewById(R.id.btn_keystore_save);
        saveButton.setEnabled(!saving);
        saveButton.setText(
                saving
                        ? R.string.common_word_please_wait
                        : R.string.myprojects_sign_apk_new_certificate_button_create);
        findViewById(R.id.btn_keystore_cancel).setEnabled(!saving);
    }

    @Override
    public void onClick(View v) {
        if (!blockBackWhileSaving.isEnabled() && !UIHelper.isClickThrottled()) {
            int id = v.getId();
            if (id == R.id.btn_keystore_cancel) {
                finish();
            } else if (id == R.id.btn_keystore_save) {
                save();
            }
        }
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!super.isStoragePermissionGranted()) {
            finish();
            return;
        }

        setContentView(R.layout.keystore_new);
        getOnBackPressedDispatcher().addCallback(this, blockBackWhileSaving);
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        findViewById(R.id.layout_main_logo).setVisibility(View.GONE);
        getSupportActionBar()
                .setTitle(
                        Helper.getResString(
                                R.string
                                        .myprojects_sign_apk_new_certificate_title_new_certificate));
        getSupportActionBar()
                .setSubtitle(
                        String.format(
                                Helper.getResString(R.string.keystore_export_path_format),
                                SketchwarePaths.getKeystoreFilePath()));
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        toolbar.setNavigationOnClickListener(Helper.getBackPressedClickListener(this));

        Button button = findViewById(R.id.btn_keystore_save);
        button.setOnClickListener(this);
        button = findViewById(R.id.btn_keystore_cancel);
        button.setOnClickListener(this);
        alias = findViewById(R.id.et_keystore_alias);
        TextInputLayout tilAlias = findViewById(R.id.ti_keystore_alias);
        password = findViewById(R.id.et_keystore_passwd);
        TextInputLayout tilPassword = findViewById(R.id.ti_keystore_passwd);
        passwordConfirm = findViewById(R.id.et_keystore_passwd1);
        TextInputLayout tilPasswordConfirm = findViewById(R.id.ti_keystore_passwd1);
        EditText validity = findViewById(R.id.et_valid_year);
        validity.setText(String.valueOf(DEFAULT_VALIDITY_YEARS));
        ((TextView) findViewById(R.id.tv_cert_title))
                .setText(
                        Helper.getResString(
                                R.string.myprojects_sign_apk_new_certificate_title_certificate));
        commonName = findViewById(R.id.et_dn_cn);
        TextInputLayout tilCommonName = findViewById(R.id.ti_dn_cn);
        organizationalUnit = findViewById(R.id.et_dn_ou);
        TextInputLayout tilOrganizationalUnit = findViewById(R.id.ti_dn_ou);
        organization = findViewById(R.id.et_dn_o);
        TextInputLayout tilOrganization = findViewById(R.id.ti_dn_o);
        locality = findViewById(R.id.et_dn_l);
        TextInputLayout tilLocality = findViewById(R.id.ti_dn_l);
        state = findViewById(R.id.et_dn_st);
        TextInputLayout tilState = findViewById(R.id.ti_dn_st);
        country = findViewById(R.id.et_dn_c);
        TextInputLayout tilCountry = findViewById(R.id.ti_dn_c);

        aliasValidator = new VariableNameValidator(getApplicationContext(), tilAlias);
        passwordValidator = new LengthRangeValidator(getApplicationContext(), tilPassword, 4, 32);
        passwordConfirmValidator =
                new LengthRangeValidator(getApplicationContext(), tilPasswordConfirm, 4, 32);
        commonNameValidator = new LowercaseNameValidator(getApplicationContext(), tilCommonName);
        organizationalUnitValidator =
                new LowercaseNameValidator(getApplicationContext(), tilOrganizationalUnit);
        organizationValidator =
                new LowercaseNameValidator(getApplicationContext(), tilOrganization);
        localityValidator = new LowercaseNameValidator(getApplicationContext(), tilLocality);
        stateValidator = new LowercaseNameValidator(getApplicationContext(), tilState);
        countryValidator = new LowercaseNameValidator(getApplicationContext(), tilCountry);

        alias.setPrivateImeOptions("defaultInputmode=english;");
        commonName.setPrivateImeOptions("defaultInputmode=english;");
        organizationalUnit.setPrivateImeOptions("defaultInputmode=english;");
        organization.setPrivateImeOptions("defaultInputmode=english;");
        locality.setPrivateImeOptions("defaultInputmode=english;");
        state.setPrivateImeOptions("defaultInputmode=english;");
        country.setPrivateImeOptions("defaultInputmode=english;");
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!super.isStoragePermissionGranted()) {
            finish();
        }
    }
}
