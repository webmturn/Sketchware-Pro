package pro.sketchware.core.validation;

import android.content.Context;
import com.google.android.material.textfield.TextInputLayout;
import java.util.List;
import java.util.regex.Pattern;
import pro.sketchware.R;
import pro.sketchware.util.Helper;

public class ActivityNameValidator extends BaseValidator {

    private static final Pattern namePattern = Pattern.compile("^[a-z][a-z0-9_]*");
    private final String[] reservedNames;
    private final List<String> existingNames;

    public ActivityNameValidator(
            Context context,
            TextInputLayout textInputLayout,
            String[] reservedNames,
            List<String> existingNames) {
        super(context, textInputLayout);
        this.reservedNames = reservedNames;
        this.existingNames = existingNames;
    }

    public static boolean isNameTaken(List<String> names, String name) {
        // The selector displays _drawer_main as drawer_main. Both generate DrawerMainBinding.
        return names != null
                && (names.contains(name)
                        || (name.startsWith("drawer_") && names.contains("_" + name)));
    }

    @Override
    public void onTextChanged(CharSequence input, int start, int before, int count) {
        String error = nameError(input.toString());
        valid = error == null;
        textInputLayout.setErrorEnabled(!valid);
        if (!valid) textInputLayout.setError(error);
    }

    private String nameError(String name) {
        if (name.trim().length() < 3) {
            return Helper.getResString(R.string.invalid_value_min_lenth, 3);
        }
        for (String reservedName : reservedNames) {
            if (name.equals(reservedName)) {
                return Helper.getResString(R.string.logic_editor_message_reserved_keywords);
            }
        }
        if ("main".equals(name)) {
            return Helper.getResString(R.string.common_message_name_unavailable);
        }
        if (!Character.isLetter(name.charAt(0))) {
            return Helper.getResString(
                    R.string.logic_editor_message_variable_name_must_start_letter);
        }
        if (!namePattern.matcher(name).matches()) {
            return Helper.getResString(R.string.invalid_value_rule_4);
        }
        return layoutNameError(name);
    }

    protected String layoutNameError(String fileName) {
        if (fileName.length() > 100) {
            return Helper.getResString(R.string.invalid_value_max_lenth, 100);
        }
        return isNameTaken(existingNames, fileName)
                ? Helper.getResString(R.string.common_message_name_unavailable)
                : null;
    }
}
