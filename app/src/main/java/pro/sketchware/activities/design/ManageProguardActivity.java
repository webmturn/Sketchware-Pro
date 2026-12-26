package pro.sketchware.activities.design;

import android.content.Intent;
import android.os.Bundle;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.code.SrcCodeEditor;
import pro.sketchware.core.library.ManageLocalLibrary;
import pro.sketchware.core.project.ProguardHandler;
import pro.sketchware.core.project.StringfogHandler;
import pro.sketchware.databinding.ManageProguardBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;

public class ManageProguardActivity extends BaseAppCompatActivity {

    private ProguardHandler proguardHandler;

    private ManageProguardBinding binding;
    private boolean loadingConfig;

    private void editRules() {
        Intent intent = new Intent(this, SrcCodeEditor.class);
        intent.putExtra("title", "proguard-rules.pro");
        intent.putExtra("content", proguardHandler.getCustomProguardRules());
        startActivity(intent);
    }

    private void showShrinkerHelp() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.proguard_about)
                .setMessage(
                        getString(R.string.code_shrinker_obfuscate_def)
                                + "\n\n"
                                + getString(R.string.code_shrinker_warning))
                .setPositiveButton(R.string.common_word_ok, null)
                .show();
    }

    private void showLibraryPicker() {
        ManageLocalLibrary mll = new ManageLocalLibrary(getIntent().getStringExtra("sc_id"));

        if (mll.list.isEmpty()) {
            new MaterialAlertDialogBuilder(this)
                    .setTitle(R.string.proguard_select_local_libs)
                    .setMessage(R.string.proguard_no_libraries)
                    .setPositiveButton(R.string.common_word_ok, null)
                    .show();
            return;
        }

        String[] libraries = new String[mll.list.size()];
        boolean[] enabledLibraries = new boolean[mll.list.size()];
        var fullModeLibraries = proguardHandler.getFullModeLibraries();

        for (int i = 0; i < mll.list.size(); i++) {
            HashMap<String, Object> current = mll.list.get(i);

            Object name = current.get("name");
            if (name instanceof String) {
                libraries[i] = (String) name;
                enabledLibraries[i] = fullModeLibraries.contains(libraries[i]);
            } else {
                libraries[i] = Helper.getResString(R.string.library_broken_configuration);
                enabledLibraries[i] = false;
            }
        }

        MaterialAlertDialogBuilder bld = new MaterialAlertDialogBuilder(this);
        bld.setTitle(R.string.proguard_select_local_libs);
        bld.setMultiChoiceItems(
                libraries,
                enabledLibraries,
                (dialog, which, isChecked) -> enabledLibraries[which] = isChecked);
        bld.setPositiveButton(
                R.string.common_word_save,
                (dialog, which) -> {
                    ArrayList<String> finalList = new ArrayList<>();

                    for (int i = 0; i < libraries.length; i++) {
                        if (enabledLibraries[i]) {
                            finalList.add(libraries[i]);
                        }
                    }

                    if (!proguardHandler.setProguardFMLibs(finalList)) {
                        SketchwareUtil.toastError(getString(R.string.common_message_save_failed));
                    }
                });
        bld.setNegativeButton(R.string.common_word_cancel, null);
        bld.create().show();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ManageProguardBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        initToolbar();

        String projectId = getIntent().getStringExtra("sc_id");
        proguardHandler = new ProguardHandler(projectId);
        loadConfig();

        binding.swPgEnabled.setOnCheckedChangeListener(
                (button, enabled) -> {
                    if (!loadingConfig) onConfigSaved(proguardHandler.setProguardEnabled(enabled));
                });
        binding.shrinkerMasterRow.setOnClickListener(view -> binding.swPgEnabled.performClick());
        binding.shrinkerChoice.addOnButtonCheckedListener(
                (group, checkedId, isChecked) -> {
                    if (isChecked && !loadingConfig) {
                        onConfigSaved(proguardHandler.setR8Enabled(checkedId == R.id.engine_r8));
                    }
                });
        binding.swPgDebug.setOnCheckedChangeListener(
                (button, enabled) -> {
                    if (!loadingConfig) onConfigSaved(proguardHandler.setDebugEnabled(enabled));
                });
        binding.debugRow.setOnClickListener(
                view -> {
                    if (binding.swPgDebug.isEnabled()) binding.swPgDebug.performClick();
                });
        binding.lnPgRules.setOnClickListener(view -> editRules());
        binding.lnPgFm.setOnClickListener(view -> showLibraryPicker());

        var stringFog = new StringfogHandler(projectId);
        binding.swStringfog.setChecked(stringFog.isStringfogEnabled());
        binding.swStringfog.setOnCheckedChangeListener(
                (button, enabled) -> stringFog.setStringfogEnabled(enabled));
        binding.stringfogRow.setOnClickListener(view -> binding.swStringfog.performClick());
    }

    private void loadConfig() {
        loadingConfig = true;
        var config = proguardHandler.readConfig();
        binding.swPgEnabled.setChecked(config.enabled());
        binding.swPgDebug.setChecked(config.debug());
        binding.shrinkerChoice.check(config.r8() ? R.id.engine_r8 : R.id.engine_proguard);
        updateControls();
        loadingConfig = false;
    }

    private void onConfigSaved(boolean saved) {
        if (saved) {
            updateControls();
        } else {
            // The toggle group finishes updating its other buttons after the checked callback.
            binding.shrinkerChoice.post(this::loadConfig);
            SketchwareUtil.toastError(getString(R.string.common_message_save_failed));
        }
    }

    private void updateControls() {
        boolean enabled = binding.swPgEnabled.isChecked();
        boolean r8 = binding.shrinkerChoice.getCheckedButtonId() == R.id.engine_r8;
        int engineLabel = r8 ? R.string.proguard_engine_r8 : R.string.proguard_engine_proguard;
        boolean debugEnabled = enabled && !r8;
        binding.shrinkerMasterCard.setCardBackgroundColor(
                MaterialColors.getColor(
                        binding.getRoot(),
                        enabled ? R.attr.colorPrimaryContainer : R.attr.colorSurfaceContainerHigh));
        int titleColor =
                MaterialColors.getColor(
                        binding.getRoot(),
                        enabled ? R.attr.colorOnPrimaryContainer : R.attr.colorOnSurface);
        binding.shrinkerTitle.setTextColor(titleColor);
        binding.shrinkerStatus.setTextColor(
                enabled
                        ? titleColor
                        : MaterialColors.getColor(binding.getRoot(), R.attr.colorOnSurfaceVariant));
        binding.shrinkerStatus.setText(
                enabled
                        ? getString(R.string.proguard_enabled_summary, getString(engineLabel))
                        : getString(R.string.proguard_disabled_summary));
        binding.engineR8.setEnabled(enabled);
        binding.engineProguard.setEnabled(enabled);
        binding.swPgDebug.setEnabled(debugEnabled);
        binding.debugRow.setEnabled(debugEnabled);
        binding.debugTitle.setAlpha(debugEnabled ? 1f : 0.6f);
        binding.debugSummary.setText(
                r8 ? R.string.proguard_debug_r8_summary : R.string.proguard_debug_summary);
        binding.lnPgFm.setEnabled(enabled);
        binding.fullModeTitle.setAlpha(enabled ? 1f : 0.6f);
        binding.fullModeIcon.setAlpha(enabled ? 1f : 0.45f);
        binding.fullModeArrow.setAlpha(enabled ? 1f : 0.45f);
        binding.fullModeSummary.setText(
                enabled
                        ? R.string.proguard_libraries_summary
                        : R.string.proguard_libraries_disabled);
    }

    private void initToolbar() {
        binding.toolbar.setTitle(R.string.proguard_page_title);
        binding.toolbar.inflateMenu(R.menu.menu_proguard_manager);
        binding.toolbar.setOnMenuItemClickListener(
                item -> {
                    if (item.getItemId() == R.id.action_shrinker_help) {
                        showShrinkerHelp();
                        return true;
                    }
                    return false;
                });
        binding.toolbar.setNavigationOnClickListener(
                view -> getOnBackPressedDispatcher().onBackPressed());
    }
}
