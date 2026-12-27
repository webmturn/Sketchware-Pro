package pro.sketchware.core.validation;

import android.content.Context;
import com.google.android.material.textfield.TextInputLayout;
import java.util.Collection;

public final class FontNameValidator extends ResourceNameValidator {
    public FontNameValidator(
            Context context, TextInputLayout input, String[] reserved, Collection<String> names) {
        this(context, input, reserved, names, null);
    }

    public FontNameValidator(
            Context context,
            TextInputLayout input,
            String[] reserved,
            Collection<String> names,
            String currentName) {
        super(context, input, reserved, names, currentName);
    }

    @Override
    public void onTextChanged(CharSequence input, int start, int before, int count) {
        // Font names require the original input to be free of surrounding whitespace.
        validate(input.toString());
    }
}
