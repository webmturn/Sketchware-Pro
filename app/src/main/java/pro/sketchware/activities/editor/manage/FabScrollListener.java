package pro.sketchware.activities.editor.manage;

import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import java.util.function.BooleanSupplier;

public final class FabScrollListener extends RecyclerView.OnScrollListener {
    private static final int MIN_SCROLL_PX = 3;
    private final BooleanSupplier enabled;
    private final Runnable show;
    private final Runnable hide;

    public FabScrollListener(FloatingActionButton fab) {
        this(fab::isEnabled, fab::show, fab::hide);
    }

    public FabScrollListener(BooleanSupplier enabled, Runnable show, Runnable hide) {
        this.enabled = enabled;
        this.show = show;
        this.hide = hide;
    }

    @Override
    public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
        if (!enabled.getAsBoolean()) return;
        if (dy >= MIN_SCROLL_PX) hide.run();
        else if (dy <= -MIN_SCROLL_PX) show.run();
    }
}
