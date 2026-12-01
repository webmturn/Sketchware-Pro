package pro.sketchware.activities.editor.view.palette;

import static pro.sketchware.util.GsonUtils.getGson;
import static pro.sketchware.util.SketchwareUtil.dpToPx;

import android.app.Activity;
import android.content.Context;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.PopupMenu;
import androidx.appcompat.app.AlertDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.gson.reflect.TypeToken;
import dev.pranav.filepicker.FilePickerCallback;
import dev.pranav.filepicker.FilePickerDialogFragment;
import dev.pranav.filepicker.FilePickerOptions;
import java.io.File;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import org.jetbrains.annotations.NotNull;
import pro.sketchware.R;
import pro.sketchware.activities.design.fragments.ViewEditorFragment;
import pro.sketchware.activities.editor.code.highlight.SyntaxScheme;
import pro.sketchware.activities.editor.view.ViewEditor;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.DialogSelectorActionsBinding;
import pro.sketchware.databinding.WidgetsCreatorDialogBinding;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class WidgetsCreatorManager {
    // A recreated palette should see the latest edit even while it is waiting to be written.
    private static PendingWidgetSave pendingSave;

    private record PendingWidgetSave(String json) {}

    private final String widgetsJsonFilePath = SketchwarePaths.getWidgetsJsonFilePath();
    private final String widgetExportDirectoryPath =
            SketchwarePaths.getWidgetResourcesExportPath() + File.separator;
    private final ArrayList<String> allCategories = new ArrayList<>();
    private final ArrayList<String> mainCategories =
            new ArrayList<>(
                    Arrays.asList(
                            "Layouts",
                            "AndroidX",
                            "Widgets",
                            "List",
                            "Library",
                            "Google",
                            "Date & Time"));
    private final List<String> availableWidgetsNames =
            Arrays.asList(
                    "BottomNavigationView",
                    "Button",
                    "CardView",
                    "CheckBox",
                    "CodeView",
                    "EditText",
                    "GridView",
                    "HScrollView",
                    "ImageView",
                    "LinearLayout",
                    "ListView",
                    "MapView",
                    "MaterialButton",
                    "ProgressBar",
                    "RadioButton",
                    "RecyclerView",
                    "RelativeLayout",
                    "ScrollView",
                    "SeekBar",
                    "Spinner",
                    "Switch",
                    "SwipeRefreshLayout",
                    "TabLayout",
                    "TextInputLayout",
                    "TextView",
                    "VideoView",
                    "ViewPager",
                    "WebView");
    private final List<String> availableWidgetsTypes = new ArrayList<>();
    private final ViewEditor viewEditor;
    private final ViewEditorFragment viewEditorFragment;
    private final Context context;
    private ArrayList<HashMap<String, Object>> widgetConfigurationsList = new ArrayList<>();

    public WidgetsCreatorManager(ViewEditorFragment viewEditorFragment) {
        this.viewEditorFragment = viewEditorFragment;
        viewEditor = viewEditorFragment.viewEditor;
        context = viewEditorFragment.requireContext();
        initialize();
    }

    public static void clearErrorOnTextChanged(EditText editText, TextInputLayout textInputLayout) {
        editText.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        if (textInputLayout.getError() != null) {
                            textInputLayout.setError(null);
                        }
                    }

                    @Override
                    public void afterTextChanged(Editable s) {}
                });
    }

    public void initialize() {
        initializeAvailableWidgetTypesList();
        loadCustomWidgets();
        initializeCategoriesList();
    }

    private void loadCustomWidgets() {
        try {
            String json =
                    pendingSave == null
                            ? DefinitionFiles.read(new File(widgetsJsonFilePath))
                            : pendingSave.json();
            widgetConfigurationsList = getGson().fromJson(json, Helper.TYPE_MAP_LIST);
            if (widgetConfigurationsList == null) {
                widgetConfigurationsList = new ArrayList<>();
            }
            widgetConfigurationsList.removeIf(this::isInvalidWidget);
            reindexWidgets(widgetConfigurationsList);
        } catch (Exception e) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.error_loading_widgets), e.getMessage()));
            widgetConfigurationsList = new ArrayList<>();
        }
    }

    private boolean isInvalidWidget(HashMap<String, Object> widgetData) {
        if (widgetData == null) return true;
        List<String> requiredKeys =
                Arrays.asList("Class", "title", "name", "inject", "type", "position");

        if (!widgetData.keySet().containsAll(requiredKeys)) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.error_missing_widget_keys),
                            widgetData.get("title")));
            return true;
        }

        try {
            Object typeValue = widgetData.get("type");
            int typeId =
                    typeValue instanceof Number
                            ? ((Number) typeValue).intValue()
                            : Integer.parseInt(String.valueOf(typeValue));
            if (!availableWidgetsTypes.contains(String.valueOf(typeId))) {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.error_invalid_widget_type),
                                widgetData.get("title")));
                return true;
            }
        } catch (Exception e) {
            SketchwareUtil.toastError(
                    String.format(
                            Helper.getResString(R.string.error_invalid_type_format),
                            widgetData.get("title")));
            return true;
        }

        return false;
    }

    private void initializeAvailableWidgetTypesList() {
        for (String widgetName : availableWidgetsNames) {
            availableWidgetsTypes.add(String.valueOf(ViewBean.getViewTypeByTypeName(widgetName)));
        }
    }

    private void initializeCategoriesList() {
        allCategories.clear();
        Objects.requireNonNull(allCategories).addAll(mainCategories);
        for (HashMap<String, Object> map : widgetConfigurationsList) {
            String Class = String.valueOf(map.get("Class"));
            if (!allCategories.contains(Class)) {
                allCategories.add(Class);
            }
        }
    }

    static void reindexWidgets(List<HashMap<String, Object>> widgets) {
        for (int i = 0; i < widgets.size(); i++) {
            widgets.get(i).put("position", i);
        }
    }

    private void saveWidgets(Runnable onSaved) {
        reindexWidgets(widgetConfigurationsList);
        File file = new File(widgetsJsonFilePath);
        var save = new PendingWidgetSave(getGson().toJson(widgetConfigurationsList));
        pendingSave = save;
        BackgroundTasks.runSerial(
                TaskHost.of(viewEditorFragment),
                "WidgetsCreatorManager",
                () -> {
                    try {
                        DefinitionFiles.writeText(file, save.json());
                    } finally {
                        BackgroundTasks.postMain(
                                () -> {
                                    if (pendingSave == save) pendingSave = null;
                                });
                    }
                },
                onSaved,
                error ->
                        SketchwareUtil.toastError(
                                Helper.getResString(
                                        R.string.error_failed_prefix, error.getMessage())));
    }

    public void showWidgetsCreatorDialog(int position) {
        boolean isEditing = position != -1;
        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
        builder.setTitle(
                isEditing
                        ? Helper.getResString(R.string.widget_editor)
                        : Helper.getResString(R.string.create_new_widget));
        WidgetsCreatorDialogBinding binding =
                WidgetsCreatorDialogBinding.inflate(LayoutInflater.from(context));
        View inflate = binding.getRoot();

        clearErrorOnTextChanged(binding.widgetType, binding.inputType);
        clearErrorOnTextChanged(binding.widgetName, binding.inputName);
        clearErrorOnTextChanged(binding.widgetTitle, binding.inputTitle);
        clearErrorOnTextChanged(binding.addWidgetTo, binding.inputClass);

        SyntaxScheme.setXMLHighlighter(binding.injectCode);

        if (isEditing) {
            if (position < 0 || position >= widgetConfigurationsList.size()) {
                SketchwareUtil.toastError(
                        Helper.getResString(R.string.common_error_an_error_occurred));
                return;
            }
            HashMap<String, Object> map = widgetConfigurationsList.get(position);
            binding.widgetType.setText(String.valueOf(map.get("type")));
            binding.widgetName.setText(String.valueOf(map.get("name")));
            binding.widgetTitle.setText(String.valueOf(map.get("title")));
            binding.addWidgetTo.setText(String.valueOf(map.get("Class")));
            binding.injectCode.setText(String.valueOf(map.get("inject")));
        } else {
            builder.setNeutralButton(Helper.getResString(R.string.common_word_see_more), null);
        }

        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        binding.widgetName.getContext(),
                        android.R.layout.simple_dropdown_item_1line,
                        getSuggestions());

        binding.widgetName.setAdapter(adapter);

        binding.widgetType.setLongClickable(false);
        binding.addWidgetTo.setLongClickable(false);

        binding.widgetType.setOnClickListener(
                v ->
                        showTypeViewSelectorDialog(
                                availableWidgetsNames, availableWidgetsTypes, binding.widgetType));
        binding.addWidgetTo.setOnClickListener(
                v -> {
                    List<String> types = new ArrayList<>(allCategories);
                    showCategorySelectorDialog(types, binding.addWidgetTo);
                });

        builder.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) -> {
                    try {
                        String widgetTitle =
                                Objects.requireNonNull(binding.widgetTitle.getText())
                                        .toString()
                                        .trim();
                        String widgetName =
                                Objects.requireNonNull(binding.widgetName.getText())
                                        .toString()
                                        .trim();
                        String widgetType =
                                Objects.requireNonNull(binding.widgetType.getText())
                                        .toString()
                                        .trim();
                        String widgetInject =
                                Objects.requireNonNull(binding.injectCode.getText())
                                        .toString()
                                        .trim();
                        String widgetClass =
                                Objects.requireNonNull(binding.addWidgetTo.getText())
                                        .toString()
                                        .trim();

                        if (widgetTitle.isEmpty()) {
                            binding.inputTitle.setError(
                                    String.format(
                                            Helper.getResString(
                                                    R.string.var_is_required,
                                                    Helper.getResString(
                                                            R.string.widget_field_title))));
                            return;
                        }
                        if (widgetName.isEmpty()) {
                            binding.inputName.setError(
                                    String.format(
                                            Helper.getResString(R.string.var_is_required),
                                            Helper.getResString(R.string.widget_field_class_name)));
                            return;
                        }
                        if (widgetType.isEmpty()) {
                            binding.inputType.setError(
                                    String.format(
                                            Helper.getResString(R.string.var_is_required),
                                            Helper.getResString(R.string.widget_field_type)));
                            return;
                        }
                        if (widgetClass.isEmpty()) {
                            binding.inputClass.setError(
                                    String.format(
                                            Helper.getResString(R.string.var_is_required),
                                            Helper.getResString(R.string.widget_field_category)));
                            return;
                        }

                        HashMap<String, Object> map = new HashMap<>();
                        map.put("Class", widgetClass);
                        map.put("title", widgetTitle);
                        map.put("name", widgetName);
                        map.put("inject", widgetInject);
                        try {
                            map.put("type", Integer.parseInt(widgetType));
                        } catch (NumberFormatException e) {
                            binding.inputType.setError(
                                    Helper.getResString(R.string.error_invalid_value));
                            return;
                        }
                        if (isEditing) {
                            if (position < 0 || position >= widgetConfigurationsList.size()) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(
                                                R.string.common_error_an_error_occurred));
                                return;
                            }
                            map.put("position", position);
                            widgetConfigurationsList.set(position, map);
                        } else {
                            map.put("position", widgetConfigurationsList.size());
                            widgetConfigurationsList.add(map);
                        }
                        saveWidgets(null);
                        if (!allCategories.contains(widgetClass)) {
                            allCategories.add(widgetClass);
                        }
                        viewEditorFragment.setupPalette();
                        v.dismiss();
                    } catch (Exception e) {
                        SketchwareUtil.toastError(
                                String.format(
                                        Helper.getResString(R.string.error_failed_prefix),
                                        e.getMessage()));
                    }
                });

        builder.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);

        builder.setView(inflate);

        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(
                dialog1 -> {
                    if (!isEditing) {
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)
                                .setOnClickListener(v -> showMorePopUp(dialog, v));
                    }
                });

        dialog.show();
    }

    private void showMorePopUp(DialogInterface dialog, View anchorView) {
        PopupMenu popupMenu = new PopupMenu(context, anchorView);
        popupMenu.getMenuInflater().inflate(R.menu.widget_creator_menu_more, popupMenu.getMenu());

        popupMenu.setOnMenuItemClickListener(
                menuItem -> {
                    dialog.dismiss();
                    if (menuItem.getItemId() == R.id.import_widgets) {
                        FilePickerOptions options = new FilePickerOptions();
                        options.setMultipleSelection(true);
                        options.setExtensions(new String[] {"json"});
                        options.setTitle(Helper.getResString(R.string.widgets_select_json));

                        FilePickerCallback callback =
                                new FilePickerCallback() {
                                    @Override
                                    public void onFilesSelected(
                                            @NotNull List<? extends File> files) {
                                        importWidgets(
                                                files.stream()
                                                        .map(File::getAbsolutePath)
                                                        .toArray(String[]::new));
                                    }
                                };

                        new FilePickerDialogFragment(options, callback)
                                .show(viewEditorFragment.getChildFragmentManager(), "file_picker");
                    } else {
                        String exportFilePath = widgetExportDirectoryPath + "allWidgets.json";
                        FileUtil.writeFile(
                                exportFilePath, getGson().toJson(widgetConfigurationsList));
                        SketchwareUtil.toast(
                                String.format(
                                        Helper.getResString(R.string.toast_exported_in),
                                        exportFilePath));
                    }
                    return true;
                });

        popupMenu.show();
    }

    private void importWidgets(String[] paths) {
        int initialSize = widgetConfigurationsList.size();
        String ERROR_MESSAGE =
                Helper.getResString(R.string.error_imported_widgets_empty_or_invalid);
        for (int i = 0; i < paths.length; i++) {
            String path = paths[i];
            String value = FileUtil.readFile(path);

            try {
                Type listType = new TypeToken<ArrayList<HashMap<String, Object>>>() {}.getType();
                ArrayList<HashMap<String, Object>> importedWidgets =
                        getGson().fromJson(value, listType);

                if (importedWidgets == null || importedWidgets.isEmpty()) {
                    SketchwareUtil.toastError(String.format(ERROR_MESSAGE, i + 1));
                    continue;
                }

                for (HashMap<String, Object> widget : importedWidgets) {
                    if (isInvalidWidget(widget)) continue;
                    widget.put("position", widgetConfigurationsList.size());
                    widgetConfigurationsList.add(widget);
                    String widgetClass = String.valueOf(widget.get("Class"));
                    if (!allCategories.contains(widgetClass)) {
                        allCategories.add(widgetClass);
                    }
                }

            } catch (Exception e) {
                SketchwareUtil.toastError(String.format(ERROR_MESSAGE, i + 1));
            }
        }

        if (widgetConfigurationsList.size() > initialSize) {
            saveWidgets(() -> SketchwareUtil.toast(Helper.getResString(R.string.toast_imported)));
            viewEditorFragment.setupPalette();
        }
    }

    private void showTypeViewSelectorDialog(
            List<String> choices, List<String> types, TextInputEditText type) {
        AtomicInteger choice = new AtomicInteger();
        new MaterialAlertDialogBuilder(context)
                .setTitle(Helper.getResString(R.string.widget_type_title))
                .setSingleChoiceItems(
                        choices.toArray(new String[0]),
                        types.indexOf(Objects.requireNonNull(type.getText()).toString()),
                        (dialog2, which) -> choice.set(which))
                .setPositiveButton(
                        R.string.common_word_save,
                        (dialog2, which) -> type.setText(types.get(choice.get())))
                .setNegativeButton(R.string.common_word_cancel, null)
                .create()
                .show();
    }

    private void showCategorySelectorDialog(List<String> choices, TextInputEditText type) {
        AtomicInteger choice =
                new AtomicInteger(
                        choices.indexOf(Objects.requireNonNull(type.getText()).toString()));

        MaterialAlertDialogBuilder builder = new MaterialAlertDialogBuilder(context);
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setLayoutParams(
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.MATCH_PARENT));

        ListView listView = new ListView(context);
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        context, android.R.layout.simple_list_item_single_choice, choices);
        listView.setAdapter(adapter);
        listView.setChoiceMode(ListView.CHOICE_MODE_SINGLE);
        listView.setItemChecked(choice.get(), true);

        if (listView.getParent() != null) {
            ((ViewGroup) listView.getParent()).removeView(listView);
        }
        layout.addView(listView);

        TextInputLayout textInputLayout = new TextInputLayout(context);
        TextInputEditText newEditText = new TextInputEditText(textInputLayout.getContext());
        newEditText.setHint(Helper.getResString(R.string.new_class));
        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(dpToPx(20), 0, dpToPx(20), 0);
        textInputLayout.setLayoutParams(params);
        if (newEditText.getParent() != null) {
            ((ViewGroup) newEditText.getParent()).removeView(newEditText);
        }
        textInputLayout.addView(newEditText);

        listView.setOnItemClickListener(
                (parent, view, which, id1) -> {
                    choice.set(which);
                    newEditText.setText("");
                    newEditText.clearFocus();
                });
        layout.addView(textInputLayout);

        if (!(choice.get() >= 0
                && choice.get() < choices.size()
                && choices.get(choice.get()).equals(Helper.getText(type)))) {
            newEditText.setText(Helper.getText(type));
        }

        builder.setTitle(Helper.getResString(R.string.add_to))
                .setView(layout)
                .setPositiveButton(
                        R.string.common_word_save,
                        (dialog2, which) -> {
                            String newWidget =
                                    Objects.requireNonNull(newEditText.getText()).toString();
                            if (!newWidget.isEmpty()) {
                                choices.add(newWidget);
                                type.setText(newWidget);
                            } else {
                                if (choice.get() >= 0 && choice.get() < choices.size()) {
                                    type.setText(choices.get(choice.get()));
                                } else {
                                    type.setText("");
                                }
                            }
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .create()
                .show();

        newEditText.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        String newText = s.toString().trim();
                        if (!newText.isEmpty()) {
                            for (int i = 0; i < listView.getCount(); i++) {
                                listView.setItemChecked(i, false);
                            }
                        } else {
                            if (choice.get() >= 0 && choice.get() < listView.getCount()) {
                                listView.setItemChecked(choice.get(), true);
                            }
                        }
                    }
                });
    }

    public void addWidgetsByTitle(String title) {
        for (HashMap<String, Object> map : widgetConfigurationsList) {
            try {
                if (title.equals(String.valueOf(map.get("Class")))) {
                    Object typeObj = map.get("type");
                    if (typeObj instanceof Double) {
                        map.put("type", ((Double) typeObj).intValue());
                    }
                    viewEditor.createCustomWidget(map);
                }
            } catch (Exception e) {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.error_add_widget_failed),
                                e.getMessage()));
            }
        }
    }

    public void addExtraClasses() {
        ArrayList<String> myArrayListCopy = new ArrayList<>(allCategories);
        myArrayListCopy.removeAll(mainCategories);

        if (!myArrayListCopy.isEmpty()) {
            try {
                for (String item : myArrayListCopy) {
                    viewEditor.paletteWidget.extraTitle(item, 1);
                    addWidgetsByTitle(item);
                }
            } catch (Exception e) {
                SketchwareUtil.toastError(
                        String.format(
                                Helper.getResString(R.string.error_add_extra_widget_failed),
                                e.getMessage()));
            }
        }
    }

    public void showActionsDialog(int position) {
        Activity activity = viewEditorFragment.requireActivity();
        DialogSelectorActionsBinding dialogBinding =
                DialogSelectorActionsBinding.inflate(LayoutInflater.from(activity));
        MaterialAlertDialogBuilder dialogBuilder = new MaterialAlertDialogBuilder(activity);
        dialogBuilder.setTitle(R.string.common_word_actions);
        dialogBuilder.setView(dialogBinding.getRoot());

        AlertDialog dialog = dialogBuilder.create();

        if (position < 0 || position >= widgetConfigurationsList.size()) {
            return;
        }

        dialogBinding.edit.setOnClickListener(
                v -> {
                    if (position < 0 || position >= widgetConfigurationsList.size()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        dialog.dismiss();
                        return;
                    }
                    showWidgetsCreatorDialog(position);
                    dialog.dismiss();
                });
        dialogBinding.export.setOnClickListener(
                v -> {
                    if (position < 0 || position >= widgetConfigurationsList.size()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        dialog.dismiss();
                        return;
                    }
                    HashMap<String, Object> mapToExport = widgetConfigurationsList.get(position);
                    String exportFilePath =
                            widgetExportDirectoryPath + mapToExport.get("title") + ".json";
                    FileUtil.writeFile(exportFilePath, "[" + getGson().toJson(mapToExport) + "]");
                    SketchwareUtil.toast(
                            String.format(
                                    Helper.getResString(R.string.toast_exported_in),
                                    exportFilePath));
                    dialog.dismiss();
                });
        dialogBinding.delete.setOnClickListener(
                v -> {
                    if (position < 0 || position >= widgetConfigurationsList.size()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        dialog.dismiss();
                        return;
                    }
                    deleteWidgetMap(position);
                    dialog.dismiss();
                });

        if (!dialog.isShowing()) {
            dialog.show();
        }
    }

    private void deleteWidgetMap(int position) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(context);
        dialog.setTitle(R.string.view_widget_favorites_delete_title);
        dialog.setIcon(R.drawable.ic_mtrl_delete);
        dialog.setMessage(R.string.view_widget_favorites_delete_message);
        dialog.setPositiveButton(
                R.string.common_word_delete,
                (v, which) -> {
                    if (position < 0 || position >= widgetConfigurationsList.size()) {
                        SketchwareUtil.toastError(
                                Helper.getResString(R.string.common_error_an_error_occurred));
                        v.dismiss();
                        return;
                    }
                    String Class =
                            String.valueOf(widgetConfigurationsList.get(position).get("Class"));
                    widgetConfigurationsList.remove(position);
                    if (isClassEmpty(Class) && !mainCategories.contains(Class)) {
                        allCategories.remove(Class);
                    }
                    saveWidgets(null);
                    viewEditorFragment.setupPalette();
                    v.dismiss();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }

    private boolean isClassEmpty(String className) {
        if (!widgetConfigurationsList.isEmpty()) {
            for (HashMap<String, Object> map : widgetConfigurationsList) {
                if (map.containsKey("Class")) {
                    Object classNameValue = map.get("Class");
                    if (classNameValue != null
                            && className.equals(String.valueOf(classNameValue))) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    public String generateCustomWidgetId(String input) {
        int lastIndex = input.lastIndexOf('.');
        if (lastIndex != -1) {
            input = input.substring(lastIndex + 1);
        }
        if (input.isEmpty()) return "view";
        return input.substring(0, 1).toLowerCase() + input.substring(1);
    }

    private List<String> getSuggestions() {
        return Arrays.asList(
                context.getResources().getStringArray(R.array.property_convert_options));
    }
}
