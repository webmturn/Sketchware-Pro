package pro.sketchware.core.validation;

import android.content.Context;
import com.google.android.material.textfield.TextInputLayout;
import pro.sketchware.R;
import pro.sketchware.util.Helper;

public class AppNameValidator extends BaseValidator {

    public AppNameValidator(Context context, TextInputLayout textInputLayout) {
        super(context, textInputLayout);
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        int length = s.toString().trim().length();
        if (length == 0) {
            textInputLayout.setErrorEnabled(true);
            textInputLayout.setError(Helper.getResString(R.string.invalid_value_min_lenth, 1));
            valid = false;
        } else if (length > 50) {
            textInputLayout.setErrorEnabled(true);
            textInputLayout.setError(Helper.getResString(R.string.invalid_value_max_lenth, 50));
            valid = false;
        } else {
            textInputLayout.setErrorEnabled(false);
            valid = true;
        }
    }
}
