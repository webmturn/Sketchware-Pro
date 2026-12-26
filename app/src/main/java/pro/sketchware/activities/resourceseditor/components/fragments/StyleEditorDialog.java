package pro.sketchware.activities.resourceseditor.components.fragments;

import android.content.DialogInterface;
import androidx.annotation.Nullable;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.List;
import java.util.Map;
import pro.sketchware.R;
import pro.sketchware.activities.resourceseditor.components.models.StyleModel;
import pro.sketchware.databinding.StyleEditorAddBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

final class StyleEditorDialog {
    private final ResourceEditorFragment editor;
    private final List<StyleModel> styles;
    private final Map<Integer, String> notes;
    private final Runnable refresh;

    StyleEditorDialog(
            ResourceEditorFragment editor,
            List<StyleModel> styles,
            Map<Integer, String> notes,
            Runnable refresh) {
        this.editor = editor;
        this.styles = styles;
        this.notes = notes;
        this.refresh = refresh;
    }

    void show(@Nullable StyleModel style) {
        boolean theme = editor instanceof ThemesEditor;
        var binding = StyleEditorAddBinding.inflate(editor.getLayoutInflater());
        var builder =
                new MaterialAlertDialogBuilder(editor.requireContext())
                        .setView(binding.getRoot())
                        .setNegativeButton(R.string.common_word_cancel, null);
        if (style == null) {
            builder.setTitle(theme ? R.string.theme_title_create : R.string.style_title_create)
                    .setPositiveButton(R.string.common_word_create, null);
        } else {
            int index = styles.indexOf(style);
            if (index < 0) {
                SketchwareUtil.toastError(
                        Helper.getResString(R.string.common_error_an_error_occurred));
                return;
            }
            binding.styleName.setText(style.getStyleName());
            binding.styleParent.setText(style.getParent());
            binding.styleHeaderInput.setText(notes.get(index));
            builder.setTitle(theme ? R.string.theme_title_edit : R.string.style_title_edit)
                    .setPositiveButton(R.string.common_word_edit, null)
                    .setNeutralButton(
                            R.string.common_word_delete, (d, which) -> confirmDelete(style));
        }

        var dialog = builder.show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String name = binding.styleName.getText().toString().trim();
                            if (name.isEmpty()) {
                                binding.styleName.setError(
                                        Helper.getResString(
                                                theme
                                                        ? R.string.error_theme_name_empty
                                                        : R.string.error_style_name_empty));
                                return;
                            }
                            for (StyleModel other : styles) {
                                if (other != style && name.equals(other.getStyleName())) {
                                    binding.styleName.setError(
                                            Helper.getResString(
                                                    R.string.error_item_already_exists));
                                    return;
                                }
                            }
                            String parent = binding.styleParent.getText().toString();
                            String header = binding.styleHeaderInput.getText().toString();
                            if (style == null) {
                                var added = new StyleModel(name, parent);
                                styles.add(added);
                                if (!header.isEmpty()) notes.put(styles.size() - 1, header);
                                editor.markDraftChanged(added);
                            } else {
                                int index = styles.indexOf(style);
                                if (index < 0) {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    R.string.common_error_an_error_occurred));
                                    return;
                                }
                                style.setStyleName(name);
                                style.setParent(parent);
                                if (header.isEmpty()) notes.remove(index);
                                else notes.put(index, header);
                                editor.markDraftChanged(style);
                            }
                            refresh.run();
                            dialog.dismiss();
                        });
    }

    private void confirmDelete(StyleModel style) {
        new MaterialAlertDialogBuilder(editor.requireContext())
                .setTitle(R.string.common_word_warning)
                .setMessage(
                        String.format(
                                Helper.getResString(R.string.dialog_msg_delete_confirm),
                                style.getStyleName()))
                .setNegativeButton(R.string.common_word_cancel, null)
                .setPositiveButton(
                        R.string.common_word_yes,
                        (d, which) -> {
                            int index = styles.indexOf(style);
                            if (index < 0) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(
                                                R.string.common_error_an_error_occurred));
                                return;
                            }
                            styles.remove(index);
                            notes.remove(index);
                            // The last entry can be a comment after the final style.
                            for (int i = index; i <= styles.size(); i++) {
                                String next = notes.remove(i + 1);
                                if (next != null) notes.put(i, next);
                            }
                            editor.markDraftChanged(style);
                            refresh.run();
                        })
                .show();
    }
}
