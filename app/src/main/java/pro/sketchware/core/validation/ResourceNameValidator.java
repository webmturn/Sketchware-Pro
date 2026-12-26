package pro.sketchware.core.validation;

import android.content.Context;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import pro.sketchware.R;

public class ResourceNameValidator extends BaseValidator {
    private static final Pattern NAME = Pattern.compile("[a-z][a-z0-9_]*");

    private final List<String> reservedNames;
    private final Set<String> existingNames = new HashSet<>();
    private Collection<String> selectedNames = List.of();
    private final String currentName;
    private int numberedCount;

    public ResourceNameValidator(
            Context context,
            TextInputLayout input,
            String[] reservedNames,
            Collection<String> existingNames) {
        this(context, input, reservedNames, existingNames, null);
    }

    public ResourceNameValidator(
            Context context,
            TextInputLayout input,
            String[] reservedNames,
            Collection<String> existingNames,
            String currentName) {
        super(context, input);
        this.reservedNames = Arrays.asList(reservedNames);
        if (existingNames != null) {
            for (var name : existingNames) {
                if (name != null) this.existingNames.add(name.trim());
            }
        }
        this.currentName = currentName == null ? null : currentName.trim();
    }

    public void setSelectedNames(Collection<String> names) {
        selectedNames = names;
    }

    public void setNumberedCount(int count) {
        numberedCount = count;
        validate(getText());
    }

    @Override
    public String getText() {
        return super.getText().trim();
    }

    public boolean isAvailable(String name) {
        return nameError(name, 0, List.of()) == null;
    }

    @Override
    public void onTextChanged(CharSequence s, int start, int before, int count) {
        validate(s.toString().trim());
    }

    private void validate(String name) {
        String error = name.isEmpty() ? null : nameError(name, numberedCount, selectedNames);
        valid = !name.isEmpty() && error == null;
        textInputLayout.setError(error);
        textInputLayout.setErrorEnabled(error != null);
    }

    private String nameError(String name, int numberedCount, Collection<String> selectedNames) {
        if (name.length() < 3) return context.getString(R.string.invalid_value_min_lenth, 3);
        int limit = numberedCount > 0 ? 70 - ("_" + numberedCount).length() : 70;
        if (name.length() > limit)
            return context.getString(R.string.invalid_value_max_lenth, limit);
        if ("default_image".equals(name) || "none".equalsIgnoreCase(name)) {
            return context.getString(R.string.common_message_name_unavailable);
        }
        if (numberedCount == 0) {
            if (!name.equals(currentName)
                    && (existingNames.contains(name) || selectedNames.contains(name))) {
                return context.getString(R.string.common_message_name_unavailable);
            }
        } else {
            // The whole selection is being renamed. Only names outside it can conflict.
            var conflicts = new ArrayList<String>();
            for (int i = 1; i <= numberedCount; i++) {
                String candidate = name + "_" + i;
                if (existingNames.contains(candidate)) conflicts.add(candidate);
            }
            if (!conflicts.isEmpty()) {
                return context.getString(R.string.common_message_name_unavailable)
                        + "\n["
                        + String.join(", ", conflicts)
                        + "]";
            }
        }
        if (reservedNames.contains(name))
            return context.getString(R.string.logic_editor_message_reserved_keywords);
        if (!Character.isLetter(name.charAt(0)))
            return context.getString(R.string.logic_editor_message_variable_name_must_start_letter);
        if (!NAME.matcher(name).matches()) return context.getString(R.string.invalid_value_rule_4);
        return null;
    }
}
