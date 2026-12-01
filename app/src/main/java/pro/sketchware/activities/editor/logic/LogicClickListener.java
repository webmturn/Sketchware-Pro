package pro.sketchware.activities.editor.logic;

import static android.text.TextUtils.isEmpty;
import static pro.sketchware.SketchApplication.getContext;
import static pro.sketchware.util.SketchwareUtil.dpToPx;

import android.content.Context;
import android.util.Pair;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewGroup.LayoutParams;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.LinkedList;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.BlockVariable;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.validation.IdentifierValidator;
import pro.sketchware.core.validation.VariableModifierValidator;
import pro.sketchware.core.validation.VariableTypeValidator;
import pro.sketchware.databinding.AddCustomListBinding;
import pro.sketchware.databinding.AddCustomVariableBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class LogicClickListener implements View.OnClickListener {

    private final ProjectDataStore projectDataManager;
    private final LogicEditorActivity logicEditor;
    private final ProjectFileBean projectFile;

    public LogicClickListener(LogicEditorActivity logicEditor) {
        this.logicEditor = logicEditor;
        projectDataManager = ProjectDataManager.getProjectDataManager(logicEditor.scId);
        projectFile = logicEditor.projectFile;
    }

    private ArrayList<String> getUsedVariable(int type) {
        return projectDataManager.getVariableNamesByType(projectFile.getJavaName(), type);
    }

    private ArrayList<String> getUsedList(int type) {
        return projectDataManager.getListNamesByType(projectFile.getJavaName(), type);
    }

    @Override
    public void onClick(View v) {
        String tag = (String) v.getTag();
        if (!isEmpty(tag)) {
            switch (tag) {
                case "listAddCustom":
                    addCustomList();
                    break;

                case "variableAddNew":
                    addCustomVariable();
                    break;

                case "variableManage":
                    manageVariables();
                    break;

                case "listManage":
                    manageList();
                    break;

                case "variableFindRefs":
                    findVariableReferences(false);
                    break;

                case "listFindRefs":
                    findVariableReferences(true);
                    break;
            }
        }
    }

    private void addCustomVariable() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(logicEditor);
        builder.setTitle(R.string.logic_add_custom_variable);

        AddCustomVariableBinding binding =
                AddCustomVariableBinding.inflate(logicEditor.getLayoutInflater());

        binding.modifierLayout.setHelperText(
                Helper.getResString(R.string.logic_editor_helper_modifier));

        VariableModifierValidator modifiersValidator =
                new VariableModifierValidator(getContext(), binding.modifierLayout);
        binding.modifier.addTextChangedListener(modifiersValidator);

        VariableTypeValidator varTypeValidator =
                new VariableTypeValidator(getContext(), binding.typeLayout);
        binding.type.addTextChangedListener(varTypeValidator);

        IdentifierValidator validator =
                new IdentifierValidator(
                        getContext(),
                        binding.nameLayout,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        projectDataManager.getAllIdentifiers(projectFile));

        builder.setView(binding.getRoot());
        builder.setPositiveButton(Helper.getResString(R.string.common_word_add), null);
        builder.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String variableModifier = Helper.getText(binding.modifier).trim();
                            String variableType = Helper.getText(binding.type).trim();
                            String variableName = Helper.getText(binding.name).trim();
                            String variableInitializer = Helper.getText(binding.initializer).trim();

                            boolean isValidModifier =
                                    modifiersValidator.isValid() || variableModifier.isEmpty();
                            boolean isValidType = varTypeValidator.isValid();
                            boolean isValidName = validator.isValid();

                            if (!isValidModifier) {
                                binding.modifierLayout.requestFocus();
                                return;
                            }

                            if (isValidType) {
                                binding.typeLayout.setError(null);
                                binding.typeLayout.setErrorEnabled(false);
                            } else {
                                binding.typeLayout.requestFocus();
                                if (variableType.isEmpty()) {
                                    binding.typeLayout.setError(
                                            Helper.getResString(R.string.error_type_empty));
                                    binding.typeLayout.setErrorEnabled(true);
                                }
                                return;
                            }

                            if (isValidName) {
                                binding.nameLayout.setError(null);
                                binding.nameLayout.setErrorEnabled(false);
                            } else {
                                binding.nameLayout.requestFocus();
                                if (variableName.isEmpty()) {
                                    binding.nameLayout.setError(
                                            Helper.getResString(R.string.error_name_empty));
                                    binding.nameLayout.setErrorEnabled(true);
                                }
                                return;
                            }

                            String variable =
                                    !variableModifier.isEmpty() ? variableModifier + " " : "";
                            variable += variableType + " " + variableName;
                            if (!variableInitializer.isEmpty()) {
                                variable += " = " + variableInitializer;
                            }
                            logicEditor.addVariable(
                                    ExtraMenuBean.VARIABLE_TYPE_CUSTOM_DECLARATION,
                                    variable.trim());
                            dialog.dismiss();
                        });

        // dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        binding.modifierLayout.requestFocus();
    }

    private void manageVariables() {
        int horizontalPadding = dpToPx(20);
        RecyclerView recyclerView = new RecyclerView(logicEditor);
        recyclerView.setPadding(horizontalPadding, dpToPx(8), horizontalPadding, 0);
        recyclerView.setLayoutManager(new LinearLayoutManager(logicEditor));

        List<Item> data = new LinkedList<>();
        List<Pair<List<Integer>, String>> variableTypes =
                List.of(
                        new Pair<>(
                                List.of(ExtraMenuBean.VARIABLE_TYPE_BOOLEAN),
                                Helper.getResString(R.string.logic_group_boolean)),
                        new Pair<>(
                                List.of(ExtraMenuBean.VARIABLE_TYPE_NUMBER),
                                Helper.getResString(R.string.logic_group_number)),
                        new Pair<>(
                                List.of(ExtraMenuBean.VARIABLE_TYPE_STRING),
                                Helper.getResString(R.string.logic_group_string)),
                        new Pair<>(
                                List.of(ExtraMenuBean.VARIABLE_TYPE_MAP),
                                Helper.getResString(R.string.logic_group_map)),
                        new Pair<>(
                                List.of(5, 6), Helper.getResString(R.string.logic_group_custom)));
        for (Pair<List<Integer>, String> variableType : variableTypes) {
            List<String> instances = new LinkedList<>();
            for (Integer type : variableType.first) {
                instances.addAll(getUsedVariable(type));
            }
            for (int i = 0, size = instances.size(); i < size; i++) {
                if (i == 0) data.add(new Item(String.format(variableType.second, size)));
                data.add(new Item(instances.get(i), true));
            }
        }
        if (data.isEmpty()) {
            SketchwareUtil.toastError(
                    Helper.getResString(R.string.logic_editor_message_no_variables));
            return;
        }

        RenameAdapter adapter = new RenameAdapter(logicEditor, data);
        recyclerView.setAdapter(adapter);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(logicEditor);
        builder.setTitle(R.string.logic_editor_title_manage_variable);
        builder.setView(recyclerView);
        builder.setNegativeButton(R.string.common_word_cancel, null);
        androidx.appcompat.app.AlertDialog dialog = builder.show();
        adapter.setOnItemClickListener(
                name -> {
                    dialog.dismiss();
                    showManageActionDialog(name, false);
                });
    }

    private void addCustomList() {
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(logicEditor);
        builder.setTitle(R.string.logic_add_custom_list);

        AddCustomListBinding listBinding =
                AddCustomListBinding.inflate(logicEditor.getLayoutInflater());

        IdentifierValidator validator =
                new IdentifierValidator(
                        getContext(),
                        listBinding.nameLayout,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        projectDataManager.getAllIdentifiers(projectFile));

        builder.setView(listBinding.getRoot());
        builder.setPositiveButton(Helper.getResString(R.string.common_word_add), null);
        builder.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        AlertDialog dialog = builder.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String variableType = Helper.getText(listBinding.type);
                            String variableName = Helper.getText(listBinding.name);

                            boolean validType = !isEmpty(variableType);
                            boolean validName = !isEmpty(variableName);

                            if (validType) {
                                listBinding.typeLayout.setError(null);
                                listBinding.typeLayout.setErrorEnabled(false);
                            } else {
                                if (validName) listBinding.typeLayout.requestFocus();
                                listBinding.typeLayout.setError(
                                        Helper.getResString(R.string.error_type_empty));
                                listBinding.typeLayout.setErrorEnabled(true);
                            }

                            CharSequence nameError = listBinding.nameLayout.getError();
                            if (nameError == null
                                    || Helper.getResString(R.string.error_name_empty)
                                            .contentEquals(nameError)) {
                                if (validName) {
                                    listBinding.nameLayout.setError(null);
                                    listBinding.nameLayout.setErrorEnabled(false);
                                } else {
                                    listBinding.nameLayout.requestFocus();
                                    listBinding.nameLayout.setError(
                                            Helper.getResString(R.string.error_name_empty));
                                    listBinding.nameLayout.setErrorEnabled(true);
                                }
                            }

                            if (validType && validName && validator.isValid()) {
                                logicEditor.addListVariable(
                                        4,
                                        variableType + " " + variableName + " = new ArrayList<>()");
                                dialog.dismiss();
                            }
                        });

        // dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
        listBinding.typeLayout.requestFocus();
    }

    private void manageList() {
        int horizontalPadding = dpToPx(20);
        RecyclerView recyclerView = new RecyclerView(logicEditor);
        recyclerView.setPadding(horizontalPadding, dpToPx(8), horizontalPadding, 0);
        recyclerView.setLayoutManager(new LinearLayoutManager(logicEditor));

        List<Item> data = new LinkedList<>();
        List<Pair<Integer, String>> listTypes =
                List.of(
                        new Pair<>(
                                ExtraMenuBean.LIST_TYPE_NUMBER,
                                Helper.getResString(R.string.logic_group_list_integer)),
                        new Pair<>(
                                ExtraMenuBean.LIST_TYPE_STRING,
                                Helper.getResString(R.string.logic_group_list_string)),
                        new Pair<>(
                                ExtraMenuBean.LIST_TYPE_MAP,
                                Helper.getResString(R.string.logic_group_list_map)),
                        new Pair<>(4, Helper.getResString(R.string.logic_group_list_custom)));
        for (Pair<Integer, String> listType : listTypes) {
            ArrayList<String> lists = getUsedList(listType.first);
            for (int i = 0, size = lists.size(); i < size; i++) {
                if (i == 0) data.add(new Item(String.format(listType.second, size)));
                data.add(new Item(lists.get(i), true));
            }
        }
        if (data.isEmpty()) {
            SketchwareUtil.toastError(Helper.getResString(R.string.logic_editor_message_no_lists));
            return;
        }

        RenameAdapter adapter = new RenameAdapter(logicEditor, data);
        recyclerView.setAdapter(adapter);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(logicEditor);
        builder.setTitle(R.string.logic_editor_title_manage_list);
        builder.setView(recyclerView);
        builder.setNegativeButton(R.string.common_word_cancel, null);
        androidx.appcompat.app.AlertDialog dialog = builder.show();
        adapter.setOnItemClickListener(
                name -> {
                    dialog.dismiss();
                    showManageActionDialog(name, true);
                });
    }

    private void showManageActionDialog(String declaration, boolean isList) {
        var variable = CustomVariableUtil.blockVariable(declaration, isList);
        new MaterialAlertDialogBuilder(logicEditor)
                .setTitle(declaration)
                .setItems(
                        new CharSequence[] {
                            Helper.getResString(R.string.common_word_rename),
                            Helper.getResString(R.string.common_word_remove)
                        },
                        (d, which) -> {
                            if (which == 0) {
                                showRenameInputDialog(
                                        variable,
                                        isList ? this::manageList : this::manageVariables);
                            } else {
                                if (!logicEditor.findVariableReferences(variable).isEmpty()) {
                                    SketchwareUtil.toastError(
                                            Helper.getResString(
                                                    isList
                                                            ? R.string
                                                                    .logic_editor_message_currently_used_list
                                                            : R.string
                                                                    .logic_editor_message_currently_used_variable));
                                } else {
                                    confirmRemoveItem(declaration, isList);
                                }
                            }
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private void confirmRemoveItem(String name, boolean isList) {
        new MaterialAlertDialogBuilder(logicEditor)
                .setTitle(name)
                .setMessage(R.string.common_word_delete_confirm)
                .setPositiveButton(
                        R.string.common_word_remove,
                        (dialog, which) -> {
                            if (isList) {
                                logicEditor.removeListVariable(name);
                            } else {
                                logicEditor.removeVariable(name);
                            }
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private static String variableName(String declaration) {
        String name = CustomVariableUtil.getVariableName(declaration);
        return name == null ? declaration : name;
    }

    private void showRenameInputDialog(BlockVariable variable, Runnable onCancel) {
        String oldName = variable.name();
        TextInputLayout inputLayout =
                new TextInputLayout(
                        logicEditor,
                        null,
                        com.google.android.material.R.attr.textInputOutlinedStyle);
        inputLayout.setPadding(dpToPx(20), dpToPx(8), dpToPx(20), 0);
        inputLayout.setHint(Helper.getResString(R.string.logic_editor_hint_new_name));
        TextInputEditText editText = new TextInputEditText(inputLayout.getContext());
        editText.setText(oldName);
        editText.selectAll();
        inputLayout.addView(editText);

        ArrayList<String> existingIds = projectDataManager.getAllIdentifiers(projectFile);
        existingIds.replaceAll(LogicClickListener::variableName);
        existingIds.remove(oldName);
        IdentifierValidator validator =
                new IdentifierValidator(
                        getContext(),
                        inputLayout,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        existingIds);
        editText.addTextChangedListener(validator);

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(logicEditor);
        builder.setTitle(
                String.format(
                        Helper.getResString(R.string.logic_editor_title_enter_new_name), oldName));
        builder.setView(inputLayout);
        builder.setPositiveButton(R.string.common_word_save, null);
        builder.setNegativeButton(R.string.common_word_cancel, (d, w) -> onCancel.run());
        androidx.appcompat.app.AlertDialog dialog = builder.show();
        dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE)
                .setOnClickListener(
                        v -> {
                            String newName =
                                    editText.getText() != null
                                            ? editText.getText().toString().trim()
                                            : "";
                            if (newName.isEmpty() || newName.equals(oldName)) {
                                dialog.dismiss();
                                return;
                            }
                            if (!validator.isValid()) return;
                            if (logicEditor.findVariableReferences(variable).stream()
                                    .anyMatch(reference -> reference.sourceLine != null)) {
                                inputLayout.setError(
                                        logicEditor.getString(
                                                R.string.logic_editor_rename_source_reference));
                                return;
                            }
                            logicEditor.renameVariable(variable, newName);
                            SketchwareUtil.toast(
                                    logicEditor.getString(
                                            variable.isList()
                                                    ? R.string.logic_editor_message_list_renamed
                                                    : R.string
                                                            .logic_editor_message_variable_renamed,
                                            oldName,
                                            newName));
                            dialog.dismiss();
                        });
    }

    private void findVariableReferences(boolean isList) {
        new VariableReferencesSheet(logicEditor, projectDataManager, isList).show();
    }

    private static class RenameAdapter extends RecyclerView.Adapter<RecyclerView.ViewHolder> {
        private final Context context;
        private final List<Item> data;
        private java.util.function.Consumer<String> onItemClickListener;

        private RenameAdapter(Context context, List<Item> data) {
            this.context = context;
            this.data = data;
        }

        public void setOnItemClickListener(java.util.function.Consumer<String> listener) {
            this.onItemClickListener = listener;
        }

        @Override
        public int getItemCount() {
            return data.size();
        }

        @Override
        @NonNull
        public RecyclerView.ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            if (viewType == Item.TYPE_TITLE) {
                TextView textView = new TextView(context);
                textView.setLayoutParams(
                        new LinearLayout.LayoutParams(
                                LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT));
                textView.setPadding(dpToPx(4), dpToPx(12), dpToPx(4), dpToPx(4));
                textView.setTextSize(12);
                textView.setAlpha(0.7f);
                return new TitleHolder(textView);
            } else {
                TextView textView = new TextView(context);
                textView.setLayoutParams(
                        new LinearLayout.LayoutParams(
                                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
                textView.setPadding(dpToPx(8), dpToPx(12), dpToPx(8), dpToPx(12));
                textView.setTextSize(16);
                android.util.TypedValue outValue = new android.util.TypedValue();
                context.getTheme()
                        .resolveAttribute(android.R.attr.selectableItemBackground, outValue, true);
                textView.setBackgroundResource(outValue.resourceId);
                textView.setClickable(true);
                textView.setFocusable(true);
                return new ItemHolder(textView);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            Item item = data.get(position);
            if (holder instanceof TitleHolder titleHolder) {
                titleHolder.title.setText(item.text);
            } else if (holder instanceof ItemHolder itemHolder) {
                itemHolder.textView.setText(item.text);
                itemHolder.textView.setOnClickListener(
                        v -> {
                            if (onItemClickListener != null) {
                                onItemClickListener.accept(item.text);
                            }
                        });
            }
        }

        @Override
        public int getItemViewType(int position) {
            return data.get(position).type;
        }

        private static class TitleHolder extends RecyclerView.ViewHolder {
            public final TextView title;

            public TitleHolder(View itemView) {
                super(itemView);
                title = (TextView) itemView;
            }
        }

        private static class ItemHolder extends RecyclerView.ViewHolder {
            public final TextView textView;

            public ItemHolder(View itemView) {
                super(itemView);
                textView = (TextView) itemView;
            }
        }
    }

    private static class Item {
        public static final int TYPE_TITLE = 0;
        public static final int TYPE_ITEM = 1;

        private final int type;
        private final String text;

        public Item(String title) {
            type = TYPE_TITLE;
            text = title;
        }

        public Item(String itemName, boolean ignored) {
            type = TYPE_ITEM;
            text = itemName;
        }

        public int getType() {
            return type;
        }

        public String getText() {
            return text;
        }
    }
}
