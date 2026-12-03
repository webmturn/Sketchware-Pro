package pro.sketchware.activities.editor;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentFactory;
import pro.sketchware.activities.design.BuildSettingsBottomSheet;
import pro.sketchware.activities.editor.component.InnerAddComponentBottomSheet;

/**
 * Handles saved state for editor sheets that moved or were replaced.
 *
 * <p>Remove these aliases and the old-name test fixtures when restoring state from releases before
 * the move is no longer supported. Keep the component input tag stable because newer releases also
 * save it.
 */
public final class EditorFragmentFactory extends FragmentFactory {
    @NonNull
    @Override
    public Fragment instantiate(@NonNull ClassLoader classLoader, @NonNull String className) {
        return switch (className) {
            case "pro.sketchware.dialogs.BuildSettingsBottomSheet" ->
                    new BuildSettingsBottomSheet();
            case "pro.sketchware.dialogs.InnerAddComponentBottomSheet" ->
                    new InnerAddComponentBottomSheet();
            // Skip the old sheet when restoring the editor after an upgrade.
            case "pro.sketchware.activities.design.ManageStringFogFragment" -> new Fragment();
            default -> super.instantiate(classLoader, className);
        };
    }
}
