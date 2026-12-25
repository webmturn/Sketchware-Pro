package pro.sketchware.core.validation;

import android.content.Context;
import com.google.android.material.textfield.TextInputLayout;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import pro.sketchware.R;
import pro.sketchware.core.build.ViewBindingBuilder;
import pro.sketchware.util.Helper;

public class ActivityNameValidator extends BaseValidator {

    private static final Pattern namePattern = Pattern.compile("^[a-z][a-z0-9_]*");
    private final String[] reservedNames;
    private final Set<String> existingBindings;

    public ActivityNameValidator(
            Context context,
            TextInputLayout textInputLayout,
            String[] reservedNames,
            Set<String> existingBindings) {
        super(context, textInputLayout);
        this.reservedNames = reservedNames;
        this.existingBindings = existingBindings;
    }

    public static Set<String> bindingNames(List<String> layouts) {
        Set<String> names = new HashSet<>();
        if (layouts != null) {
            for (String layout : layouts) {
                names.add(ViewBindingBuilder.generateFileNameForLayout(layout));
            }
        }
        return names;
    }

    public static boolean isNameTaken(Set<String> existingBindings, String name) {
        return existingBindings.contains(ViewBindingBuilder.generateFileNameForLayout(name));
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
        return isNameTaken(existingBindings, fileName)
                ? Helper.getResString(R.string.common_message_name_unavailable)
                : null;
    }
}
