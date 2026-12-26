package pro.sketchware.activities.editor;

import android.view.animation.OvershootInterpolator;
import pro.sketchware.databinding.ManageFileBinding;

final class FileOptionsMenu {
    private FileOptionsMenu() {}

    static void bind(ManageFileBinding binding, Runnable create, Runnable importFiles) {
        binding.closeButton.setOnClickListener(v -> setExpanded(binding, false));
        binding.createNewButton.setOnClickListener(
                v -> {
                    create.run();
                    setExpanded(binding, false);
                });
        binding.importNewButton.setOnClickListener(
                v -> {
                    importFiles.run();
                    setExpanded(binding, false);
                });
    }

    static void setExpanded(ManageFileBinding binding, boolean expanded) {
        binding.optionsLayout
                .animate()
                .translationY(expanded ? 0 : 300)
                .alpha(expanded ? 1 : 0)
                .setInterpolator(new OvershootInterpolator());
        binding.showOptionsButton
                .animate()
                .translationY(expanded ? 300 : 0)
                .alpha(expanded ? 0 : 1)
                .setInterpolator(new OvershootInterpolator());
    }
}
