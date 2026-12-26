package pro.sketchware.activities.editor.manifest;

import static pro.sketchware.util.GsonUtils.getGson;

import android.annotation.SuppressLint;
import android.content.Intent;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.widget.Toolbar;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.gson.JsonParseException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.code.SrcCodeEditor;
import pro.sketchware.activities.editor.manage.library.LibraryCategoryView;
import pro.sketchware.activities.editor.manage.library.LibraryItemView;
import pro.sketchware.activities.editor.view.CodeViewerActivity;
import pro.sketchware.core.async.BackgroundTasks;
import pro.sketchware.core.async.TaskHost;
import pro.sketchware.core.build.ProjectFilePaths;
import pro.sketchware.core.codegen.AndroidManifestInjector;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.AndroidManifestInjectionBinding;
import pro.sketchware.util.DefinitionFiles;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.ViewUtil;

@SuppressLint("SetTextI18n")
public class AndroidManifestInjection extends BaseAppCompatActivity {

    private final ArrayList<String> activityNames = new ArrayList<>();
    private final ListAdapter adapter = new ListAdapter();
    private File attributesFile;
    private AndroidManifestInjectionBinding binding;
    private String sc_id;
    private String currentActivityName;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = AndroidManifestInjectionBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (getIntent().hasExtra("sc_id") && getIntent().hasExtra("file_name")) {
            sc_id = getIntent().getStringExtra("sc_id");
            currentActivityName = getIntent().getStringExtra("file_name").replace(".java", "");
        } else {
            finish();
            return;
        }

        attributesFile = AndroidManifestInjector.getPathAndroidManifestAttributeInjection(sc_id);
        setupCustomToolbar();
        setupOptions();
        binding.activitiesListView.setAdapter(adapter);

        binding.addActivity.setOnClickListener(v -> showAddActivityDialog());
    }

    @Override
    public void onResume() {
        super.onResume();
        var attributes = readEntries(attributesFile);
        if (attributes == null) return;
        if (attributesFile.exists() && !hasApplicationTheme(attributes)) {
            attributes.add(attribute("_application_attrs", "android:theme=\"@style/AppTheme\""));
            writeEntries(attributesFile, attributes);
        }
        showActivities(attributes);
    }

    private static boolean hasApplicationTheme(List<HashMap<String, Object>> attributes) {
        for (var item : attributes) {
            if (item != null
                    && "_application_attrs".equals(item.get("name"))
                    && item.get("value") instanceof String value
                    && value.contains("android:theme")) {
                return true;
            }
        }
        return false;
    }

    private ArrayList<HashMap<String, Object>> readEntries(File file) {
        try {
            String json = DefinitionFiles.read(file);
            if (json == null) return new ArrayList<>();
            ArrayList<HashMap<String, Object>> entries =
                    getGson().fromJson(json, Helper.TYPE_MAP_LIST);
            if (entries != null) return entries;
            // The source editor treats blank or JSON-null component files as empty.
            if (!file.equals(attributesFile)) return new ArrayList<>();
            throw new JsonParseException("Expected a list of manifest attributes");
        } catch (JsonParseException | IOException e) {
            SketchwareUtil.toastError(getString(R.string.manifest_attributes_read_error));
            return null;
        }
    }

    private boolean writeEntries(File file, List<HashMap<String, Object>> entries) {
        try {
            DefinitionFiles.write(file, entries);
            return true;
        } catch (IOException e) {
            SketchwareUtil.toastError(getString(R.string.common_error_failed_to_save));
            return false;
        }
    }

    private void setupOptions() {
        List<LibraryCategoryView> options = new ArrayList<>();

        LibraryCategoryView basicCategoryView = new LibraryCategoryView(this);
        basicCategoryView.setTitle(null);
        options.add(basicCategoryView);

        basicCategoryView.addLibraryItem(
                createOption(
                        Helper.getResString(R.string.manifest_option_application),
                        Helper.getResString(R.string.manifest_option_application_desc),
                        R.drawable.ic_mtrl_settings_applications,
                        v -> {
                            Intent intent = new Intent();
                            intent.setClass(
                                    getApplicationContext(), AndroidManifestInjectionDetails.class);
                            intent.putExtra("sc_id", sc_id);
                            intent.putExtra("file_name", currentActivityName);
                            intent.putExtra("type", "application");
                            startActivity(intent);
                        }),
                true);
        basicCategoryView.addLibraryItem(
                createOption(
                        Helper.getResString(R.string.manifest_option_permissions),
                        Helper.getResString(R.string.manifest_option_permissions_desc),
                        R.drawable.ic_mtrl_shield_check,
                        v -> {
                            Intent intent = new Intent();
                            intent.setClass(
                                    getApplicationContext(), AndroidManifestInjectionDetails.class);
                            intent.putExtra("sc_id", sc_id);
                            intent.putExtra("file_name", currentActivityName);
                            intent.putExtra("type", "permission");
                            startActivity(intent);
                        }),
                true);
        basicCategoryView.addLibraryItem(
                createOption(
                        Helper.getResString(R.string.manifest_option_launcher_activity),
                        Helper.getResString(R.string.manifest_option_launcher_activity_desc),
                        R.drawable.ic_mtrl_login,
                        v ->
                                showLauncherActDialog(
                                        AndroidManifestInjector.getLauncherActivity(sc_id))),
                true);
        basicCategoryView.addLibraryItem(
                createOption(
                        Helper.getResString(R.string.manifest_option_all_activities),
                        Helper.getResString(R.string.manifest_option_all_activities_desc),
                        R.drawable.ic_mtrl_frame_source,
                        v -> {
                            Intent intent = new Intent();
                            intent.setClass(
                                    getApplicationContext(), AndroidManifestInjectionDetails.class);
                            intent.putExtra("sc_id", sc_id);
                            intent.putExtra("file_name", currentActivityName);
                            intent.putExtra("type", "all");
                            startActivity(intent);
                        }),
                true);
        basicCategoryView.addLibraryItem(
                createOption(
                        Helper.getResString(R.string.manifest_option_app_components),
                        Helper.getResString(R.string.manifest_option_app_components_desc),
                        R.drawable.ic_mtrl_component,
                        v -> showAppComponentDialog()),
                false);

        options.forEach(binding.cards::addView);
    }

    private LibraryItemView createOption(
            String title, String description, int icon, View.OnClickListener onClick) {
        var card = new LibraryItemView(this);
        makeup(card, icon, title, description);
        card.setOnClickListener(onClick);
        return card;
    }

    private void showAppComponentDialog() {
        Intent intent = new Intent();
        intent.setClass(getApplicationContext(), SrcCodeEditor.class);

        String path = SketchwarePaths.getAndroidManifestAppComponentsPath(sc_id);
        if (!FileUtil.isExistFile(path)) FileUtil.writeFile(path, "");
        intent.putExtra("content", path);
        intent.putExtra("xml", "");
        intent.putExtra("disableHeader", "");
        intent.putExtra("title", Helper.getResString(R.string.manifest_option_app_components));
        startActivity(intent);
    }

    private void showLauncherActDialog(String activityName) {
        showActivityNameDialog(true, activityName);
    }

    public void showAddActivityDialog() {
        showActivityNameDialog(false, currentActivityName);
    }

    private void showActivityNameDialog(boolean launcher, String initialName) {
        View view = ViewUtil.inflateLayout(this, R.layout.dialog_add_custom_activity);
        TextInputEditText input = view.findViewById(R.id.activity_name_input);
        input.setText(initialName);
        AlertDialog dialog =
                new MaterialAlertDialogBuilder(this)
                        .setIcon(launcher ? R.drawable.ic_mtrl_lifecycle : R.drawable.ic_mtrl_add)
                        .setTitle(
                                launcher
                                        ? R.string.change_launcher_activity_dialog_title
                                        : R.string.common_word_add_activtiy)
                        .setView(view)
                        .setPositiveButton(R.string.common_word_save, null)
                        .setNegativeButton(R.string.common_word_cancel, null)
                        .create();
        dialog.setOnShowListener(
                ignored ->
                        dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                                .setOnClickListener(
                                        v -> {
                                            String name = Helper.getText(input).trim();
                                            if (name.isEmpty()) {
                                                input.setError(
                                                        getString(
                                                                R.string
                                                                        .error_enter_activity_name));
                                                return;
                                            }
                                            if (launcher) {
                                                AndroidManifestInjector.setLauncherActivity(
                                                        sc_id, name);
                                            } else {
                                                if (activityNames.contains(name)) {
                                                    input.setError(
                                                            getString(
                                                                    R.string
                                                                            .manifest_activity_exists));
                                                    return;
                                                }
                                                if (!addNewActivity(name)) return;
                                            }
                                            SketchwareUtil.toast(
                                                    getString(
                                                            launcher
                                                                    ? R.string.common_word_saved
                                                                    : R.string
                                                                            .toast_new_activity_added));
                                            dialog.dismiss();
                                        }));
        dialog.show();
    }

    private static HashMap<String, Object> attribute(String name, String value) {
        var item = new HashMap<String, Object>();
        item.put("name", name);
        item.put("value", value);
        return item;
    }

    private boolean addNewActivity(String name) {
        var attributes = readEntries(attributesFile);
        if (attributes == null) return false;
        attributes.add(
                attribute(
                        name,
                        "android:configChanges=\"orientation|screenSize|keyboardHidden|smallestScreenSize|screenLayout\""));
        attributes.add(attribute(name, "android:hardwareAccelerated=\"true\""));
        attributes.add(attribute(name, "android:supportsPictureInPicture=\"true\""));
        attributes.add(attribute(name, "android:screenOrientation=\"portrait\""));
        attributes.add(attribute(name, "android:theme=\"@style/AppTheme\""));
        attributes.add(attribute(name, "android:windowSoftInputMode=\"stateHidden\""));
        if (!writeEntries(attributesFile, attributes)) return false;
        showActivities(attributes);
        return true;
    }

    private void showActivities(List<HashMap<String, Object>> attributes) {
        var names = new LinkedHashSet<String>();
        for (var item : attributes) {
            if (item == null || !(item.get("name") instanceof String name)) continue;
            if (!"_application_attrs".equals(name)
                    && !"_apply_for_all_activities".equals(name)
                    && !"_application_permissions".equals(name)) {
                names.add(name);
            }
        }
        activityNames.clear();
        activityNames.addAll(names);
        adapter.notifyDataSetChanged();
    }

    private void deleteActivity(String name) {
        var attributes = readEntries(attributesFile);
        if (attributes == null) return;
        File componentsFile =
                AndroidManifestInjector.getPathAndroidManifestActivitiesComponents(sc_id);
        var components = readEntries(componentsFile);
        if (components == null) return;

        var remaining = new ArrayList<>(attributes);
        if (!remaining.removeIf(item -> item != null && name.equals(item.get("name")))) return;
        if (!writeEntries(attributesFile, remaining)) return;
        if (components.removeIf(item -> item != null && name.equals(item.get("name")))
                && !writeEntries(componentsFile, components)) {
            // Keep the activity available for retry if its components could not be removed.
            if (!writeEntries(attributesFile, attributes)) showActivities(remaining);
            return;
        }
        showActivities(remaining);
        SketchwareUtil.toast(getString(R.string.toast_activity_removed));
    }

    private void setupCustomToolbar() {
        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setTitle(R.string.manifest_title);
        toolbar.setNavigationOnClickListener(view -> getOnBackPressedDispatcher().onBackPressed());
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        menu.add(Menu.NONE, 1, Menu.NONE, Helper.getResString(R.string.manifest_show_source))
                .setIcon(getDrawable(R.drawable.ic_mtrl_code))
                .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == 1) {
            showQuickManifestSourceDialog();
        } else {
            return false;
        }
        return super.onOptionsItemSelected(menuItem);
    }

    private void showQuickManifestSourceDialog() {
        showLoadingDialog();
        BackgroundTasks.callIoIfAlive(
                TaskHost.of(this),
                "AndroidManifestInjection",
                () ->
                        new ProjectFilePaths(getApplicationContext(), sc_id)
                                .getFileSrc(
                                        "AndroidManifest.xml",
                                        ProjectDataManager.getFileManager(sc_id),
                                        ProjectDataManager.getProjectDataManager(sc_id),
                                        ProjectDataManager.getLibraryManager(sc_id)),
                source -> {
                    dismissLoadingDialog();
                    var intent = new Intent(this, CodeViewerActivity.class);
                    intent.putExtra(
                            "code",
                            !source.isEmpty()
                                    ? source
                                    : Helper.getResString(
                                            R.string.manifest_source_generation_failed));
                    intent.putExtra("sc_id", sc_id);
                    intent.putExtra("scheme", CodeViewerActivity.SCHEME_XML);
                    startActivity(intent);
                },
                error -> dismissLoadingDialog());
    }

    private void makeup(LibraryItemView parent, int icon, String title, String description) {
        parent.enabled.setVisibility(View.GONE);
        parent.icon.setImageResource(icon);
        parent.title.setText(title);
        parent.description.setText(description);
    }

    private class ListAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return activityNames.size();
        }

        @Override
        public String getItem(int position) {
            return activityNames.get(position);
        }

        @Override
        public long getItemId(int position) {
            return position;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            String name = getItem(position);
            CustomAttributeView view = new CustomAttributeView(parent.getContext());
            view.getImageView().setVisibility(View.GONE);
            view.getTextView().setText(name);
            view.setOnClickListener(
                    v -> {
                        Intent intent =
                                new Intent(
                                        AndroidManifestInjection.this,
                                        AndroidManifestInjectionDetails.class);
                        intent.putExtra("sc_id", sc_id);
                        intent.putExtra("file_name", name);
                        intent.putExtra("type", "activity");
                        startActivity(intent);
                    });
            view.setOnLongClickListener(
                    v -> {
                        new MaterialAlertDialogBuilder(AndroidManifestInjection.this)
                                .setIcon(R.drawable.icon_delete)
                                .setTitle(R.string.delete_custom_activity_dialog_title)
                                .setMessage(
                                        getString(
                                                R.string.delete_custom_activity_dialog_message,
                                                name))
                                .setPositiveButton(
                                        R.string.common_word_delete,
                                        (dialog, which) -> deleteActivity(name))
                                .setNegativeButton(R.string.common_word_cancel, null)
                                .show();
                        return true;
                    });
            return view;
        }
    }
}
