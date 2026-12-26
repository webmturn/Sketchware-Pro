package pro.sketchware.activities.resourceseditor.components.fragments;

import android.content.Context;
import android.content.DialogInterface;
import android.text.InputType;
import android.view.LayoutInflater;
import android.widget.EditText;
import androidx.annotation.Nullable;
import androidx.recyclerview.widget.DividerItemDecoration;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import pro.sketchware.R;
import pro.sketchware.activities.editor.property.PropertyInputItem.AttributesAdapter;
import pro.sketchware.activities.resourceseditor.components.models.ArrayModel;
import pro.sketchware.activities.resourceseditor.components.models.StyleModel;
import pro.sketchware.databinding.ArraysEditorAddAttrBinding;
import pro.sketchware.databinding.PropertyPopupParentAttrBinding;
import pro.sketchware.databinding.StyleEditorAddAttrBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

final class ResourceAttributesDialog implements AttributesAdapter.ItemClickListener {
    private final Context context;
    private final LinkedHashMap<String, String> attributes;
    private final AttributesAdapter adapter = new AttributesAdapter();
    private final Runnable changed;
    @Nullable private final ArraysEditor.ARRAYS_TYPES arrayType;

    ResourceAttributesDialog(ResourceEditorFragment editor, StyleModel style) {
        context = editor.requireContext();
        attributes = style.getAttributes();
        changed = () -> editor.markDraftChanged(style);
        arrayType = null;
    }

    ResourceAttributesDialog(ArraysEditor editor, ArrayModel array) {
        context = editor.requireContext();
        attributes = array.getAttributes();
        changed = () -> editor.markDraftChanged(array);
        arrayType = array.getArrayType();
    }

    void show(String name) {
        var binding = PropertyPopupParentAttrBinding.inflate(LayoutInflater.from(context));
        binding.title.setText(
                String.format(
                        Helper.getResString(R.string.resource_editor_attributes_title), name));
        adapter.setAttributes(attributes);
        adapter.setOnItemClickListener(this);
        adapter.submitList(new ArrayList<>(attributes.keySet()));
        binding.recyclerView.setAdapter(adapter);
        binding.recyclerView.addItemDecoration(
                new DividerItemDecoration(context, DividerItemDecoration.VERTICAL));
        binding.add.setOnClickListener(v -> edit(null));
        var dialog = new BottomSheetDialog(context);
        dialog.setContentView(binding.getRoot());
        dialog.show();
    }

    @Override
    public void onItemClick(LinkedHashMap<String, String> attributes, String key) {
        edit(key);
    }

    @Override
    public void onItemLongClick(LinkedHashMap<String, String> attributes, String key) {
        new MaterialAlertDialogBuilder(context)
                .setTitle(R.string.common_word_warning)
                .setMessage(
                        String.format(Helper.getResString(R.string.dialog_msg_delete_confirm), key))
                .setNegativeButton(R.string.common_word_cancel, null)
                .setPositiveButton(
                        R.string.common_word_yes,
                        (d, which) -> {
                            attributes.remove(key);
                            adapter.submitList(new ArrayList<>(attributes.keySet()));
                            changed.run();
                        })
                .show();
    }

    private void edit(@Nullable String key) {
        LayoutInflater inflater = LayoutInflater.from(context);
        var builder = new MaterialAlertDialogBuilder(context);
        EditText name;
        EditText value;
        if (arrayType == null) {
            var binding = StyleEditorAddAttrBinding.inflate(inflater);
            builder.setTitle(key == null ? R.string.attr_title_create : R.string.attr_title_edit);
            builder.setView(binding.getRoot());
            name = binding.attrName;
            value = binding.attrValue;
        } else {
            var binding = ArraysEditorAddAttrBinding.inflate(inflater);
            builder.setTitle(
                    key == null
                            ? R.string.array_item_title_create
                            : R.string.array_item_title_edit);
            builder.setView(binding.getRoot());
            name = binding.itemName;
            value = binding.itemValue;
            value.setInputType(
                    arrayType == ArraysEditor.ARRAYS_TYPES.INTEGER
                            ? InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED
                            : InputType.TYPE_CLASS_TEXT);
            if (key == null) {
                int next = attributes.size() + 1;
                while (attributes.containsKey("item" + next)) next++;
                name.setText("item" + next);
                value.requestFocus();
            }
        }

        if (key != null) {
            name.setText(key);
            value.setText(attributes.get(key));
        }
        var dialog =
                builder.setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.common_word_save, null)
                        .show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String newKey = name.getText().toString().trim();
                            String text = value.getText().toString();
                            if (newKey.isEmpty() || text.isEmpty()) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(R.string.error_fill_all_fields));
                                return;
                            }
                            if (newKey.equals(key)) {
                                attributes.put(key, text);
                                adapter.notifyItemChanged(adapter.getCurrentList().indexOf(key));
                            } else {
                                if (attributes.containsKey(newKey)) {
                                    name.setError(Helper.getResString(R.string.attr_already_exist));
                                    return;
                                }
                                if (key != null) attributes.remove(key);
                                attributes.put(newKey, text);
                                adapter.submitList(new ArrayList<>(attributes.keySet()));
                            }
                            changed.run();
                            dialog.dismiss();
                        });
    }
}
