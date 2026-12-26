package pro.sketchware.activities.editor;

import android.view.View;
import android.view.Window;
import androidx.annotation.NonNull;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsAnimationCompat;
import androidx.core.view.WindowInsetsCompat;
import java.util.List;

final class EditorInsets extends WindowInsetsAnimationCompat.Callback {
    private final View content;
    private WindowInsetsAnimationCompat keyboard;
    private WindowInsetsCompat target;

    static void install(Window window) {
        WindowCompat.setDecorFitsSystemWindows(window, false);
        View content = window.findViewById(android.R.id.content);
        EditorInsets callback = new EditorInsets(content);
        ViewCompat.setOnApplyWindowInsetsListener(
                content,
                (view, insets) -> {
                    // The final IME height arrives before the first animation frame.
                    callback.target = insets;
                    if (callback.keyboard == null) callback.apply(insets);
                    return insets;
                });
        ViewCompat.setWindowInsetsAnimationCallback(content, callback);
    }

    private EditorInsets(View content) {
        super(DISPATCH_MODE_CONTINUE_ON_SUBTREE);
        this.content = content;
    }

    @Override
    public void onPrepare(@NonNull WindowInsetsAnimationCompat animation) {
        if ((animation.getTypeMask() & WindowInsetsCompat.Type.ime()) != 0) keyboard = animation;
    }

    @Override
    @NonNull
    public WindowInsetsCompat onProgress(
            @NonNull WindowInsetsCompat insets,
            @NonNull List<WindowInsetsAnimationCompat> runningAnimations) {
        if (keyboard != null) apply(insets);
        return insets;
    }

    @Override
    public void onEnd(@NonNull WindowInsetsAnimationCompat animation) {
        if (animation != keyboard) return;
        keyboard = null;
        if (target != null) apply(target);
    }

    private void apply(WindowInsetsCompat insets) {
        Insets edges =
                insets.getInsets(
                        WindowInsetsCompat.Type.systemBars()
                                | WindowInsetsCompat.Type.displayCutout()
                                | WindowInsetsCompat.Type.ime());
        content.setPadding(edges.left, edges.top, edges.right, edges.bottom);
    }
}
