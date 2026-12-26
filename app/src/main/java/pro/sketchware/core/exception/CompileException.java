package pro.sketchware.core.exception;

import android.content.Context;
import java.util.List;
import pro.sketchware.R;

public class CompileException extends Exception {
    private final List<String> errorDetails;

    public CompileException(String message) {
        this(message, List.of());
    }

    public CompileException(String message, List<String> errorDetails) {
        super(message);
        this.errorDetails = errorDetails;
    }

    public String getDisplayMessage(Context context) {
        int label =
                switch (getMessage()) {
                    case "duplicate_name" -> R.string.collection_duplicated_name;
                    case "file_no_exist" -> R.string.collection_no_exist_file;
                    case "save_failed" -> R.string.common_message_save_failed;
                    default -> R.string.collection_failed_to_copy;
                };
        String message = context.getString(label);
        if (errorDetails.isEmpty()) return message;
        return message + " [" + String.join(", ", errorDetails) + "]";
    }
}
