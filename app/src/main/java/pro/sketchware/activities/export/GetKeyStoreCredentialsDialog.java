package pro.sketchware.activities.export;

import android.app.Activity;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.widget.ArrayAdapter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.util.LinkedList;
import pro.sketchware.R;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.DialogKeystoreCredentialsBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class GetKeyStoreCredentialsDialog {

    private final MaterialAlertDialogBuilder dialog;
    private final DialogKeystoreCredentialsBinding binding;
    private CredentialsReceiver receiver;
    private SigningMode mode;

    public GetKeyStoreCredentialsDialog(
            Activity activity, int iconResourceId, String title, String noticeText) {
        dialog = new MaterialAlertDialogBuilder(activity);
        dialog.setIcon(iconResourceId);
        dialog.setTitle(title);
        dialog.setMessage(noticeText);
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_next),
                (dialog1, which) -> onNextButtonClick(dialog1));

        binding = DialogKeystoreCredentialsBinding.inflate(LayoutInflater.from(activity));
        dialog.setView(binding.getRoot());

        setupSpinner(activity);
    }

    private void setupSpinner(Activity activity) {
        String[] dropdownItems = getDropdownItems();
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        activity, android.R.layout.simple_spinner_dropdown_item, dropdownItems);
        binding.actSigningMode.setAdapter(adapter);
        binding.actSigningMode.setOnItemClickListener(
                (parent, view, position, id) -> {
                    mode = SigningMode.values()[position];
                    updateInputFieldsState();
                });
    }

    private String[] getDropdownItems() {
        LinkedList<String> labels = new LinkedList<>();
        for (SigningMode mode : SigningMode.values()) {
            labels.add(Helper.getResString(mode.labelRes));
        }
        return labels.toArray(new String[0]);
    }

    private void updateInputFieldsState() {
        boolean signingWithKeyStore = mode == SigningMode.OWN_KEY_STORE;
        binding.tilAlias.setEnabled(signingWithKeyStore);
        binding.tilPassword.setEnabled(signingWithKeyStore);
        binding.tilSigningAlgorithm.setEnabled(signingWithKeyStore);
    }

    private void onNextButtonClick(DialogInterface dialogInterface) {
        if (mode == SigningMode.OWN_KEY_STORE) {
            if (new File(SketchwarePaths.getKeystoreFilePath()).exists()) {
                if (validateInputs()) {
                    dialogInterface.dismiss();
                    receiver.gotCredentials(
                            new Credentials(
                                    Helper.getText(binding.etSigningAlgorithm),
                                    Helper.getText(binding.etPassword),
                                    Helper.getText(binding.etAlias),
                                    Helper.getText(binding.etPassword)));
                }
            } else {
                SketchwareUtil.toastError(Helper.getResString(R.string.error_keystore_not_found));
            }
        } else if (mode == SigningMode.TESTKEY) {
            dialogInterface.dismiss();
            receiver.gotCredentials(new Credentials(Helper.getText(binding.etSigningAlgorithm)));
        } else if (mode == SigningMode.DONT_SIGN) {
            dialogInterface.dismiss();
            receiver.gotCredentials(null);
        }
    }

    private boolean validateInputs() {
        boolean isValid = true;

        if (TextUtils.isEmpty(binding.etAlias.getText())) {
            binding.tilAlias.setError(Helper.getResString(R.string.error_alias_empty));
            isValid = false;
        } else {
            binding.tilAlias.setError(null);
        }

        if (TextUtils.isEmpty(binding.etPassword.getText())) {
            binding.tilPassword.setError(Helper.getResString(R.string.error_password_empty));
            isValid = false;
        } else {
            binding.tilPassword.setError(null);
        }

        if (TextUtils.isEmpty(binding.etSigningAlgorithm.getText())) {
            binding.tilSigningAlgorithm.setError(
                    Helper.getResString(R.string.error_algorithm_empty));
            isValid = false;
        } else {
            binding.tilSigningAlgorithm.setError(null);
        }

        return isValid;
    }

    public void show() {
        binding.etAlias.requestFocus();
        dialog.show();
    }

    public void setListener(CredentialsReceiver receiver) {
        this.receiver = receiver;
    }

    private enum SigningMode {
        OWN_KEY_STORE(R.string.signing_mode_own_key_store),
        TESTKEY(R.string.signing_mode_testkey),
        DONT_SIGN(R.string.signing_mode_dont_sign);

        private final int labelRes;

        SigningMode(int labelRes) {
            this.labelRes = labelRes;
        }
    }

    public interface CredentialsReceiver {
        /**
         * @param credentials The {@link Credentials} object made from user input. May be null. In
         *     that case, the user disabled signing the file.
         */
        void gotCredentials(Credentials credentials);
    }

    public static class Credentials {

        private final boolean signWithTestkey;
        private final String keyStorePassword;
        private final String keyAlias;
        private final String keyPassword;
        private final String signingAlgorithm;

        /**
         * Constructs a credentials holder configured to sign with testkey, meaning that no key
         * store, aliases, and passwords were entered.
         */
        public Credentials(String signingAlgorithm) {
            signWithTestkey = true;
            keyStorePassword = null;
            keyAlias = null;
            keyPassword = null;
            this.signingAlgorithm = signingAlgorithm;
        }

        /**
         * Constructs a credentials holder configured to sign with a private key taken from a key
         * store.
         */
        public Credentials(
                String signingAlgorithm,
                String keyPassword,
                String keyAlias,
                String keyStorePassword) {
            signWithTestkey = false;
            this.keyStorePassword = keyStorePassword;
            this.keyAlias = keyAlias;
            this.keyPassword = keyPassword;
            this.signingAlgorithm = signingAlgorithm;
        }

        /**
         * @return False if this credentials holder contains credentials for signing, true if not.
         */
        public boolean isForSigningWithTestkey() {
            return signWithTestkey;
        }

        /**
         * @return {@link #keyStorePassword}
         */
        public String getKeyStorePassword() {
            return keyStorePassword;
        }

        /**
         * @return {@link #keyAlias}
         */
        public String getKeyAlias() {
            return keyAlias;
        }

        /**
         * @return {@link #keyPassword}
         */
        public String getKeyPassword() {
            return keyPassword;
        }

        /**
         * @return {@link #signingAlgorithm}
         */
        public String getSigningAlgorithm() {
            return signingAlgorithm;
        }
    }
}
