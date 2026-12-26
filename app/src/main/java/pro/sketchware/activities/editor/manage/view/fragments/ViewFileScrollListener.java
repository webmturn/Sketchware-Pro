package pro.sketchware.activities.editor.manage.view.fragments;

import androidx.recyclerview.widget.RecyclerView;
import pro.sketchware.activities.editor.manage.view.ManageViewActivity;

final class ViewFileScrollListener extends RecyclerView.OnScrollListener {
    private final ManageViewActivity activity;

    ViewFileScrollListener(ManageViewActivity activity) {
        this.activity = activity;
    }

    @Override
    public void onScrolled(RecyclerView recyclerView, int dx, int dy) {
        if (!activity.fab.isEnabled()) return;
        if (dy > 2) activity.fab.hide();
        else if (dy < -2) activity.fab.show();
    }
}
