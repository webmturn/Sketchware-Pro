package pro.sketchware.activities.editor.event;

import android.content.Context;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.AttributeSet;
import androidx.annotation.NonNull;
import com.google.android.material.color.MaterialColors;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.util.Helper;
import pro.sketchware.widgets.CollapsibleButton;
import pro.sketchware.widgets.base.CollapsibleLayout;

public class CollapsibleEventLayout extends CollapsibleLayout<CollapsibleButton> {
    public static final int RESET = 0;
    public static final int DELETE = 1;
    public static final int ADD_TO_COLLECTION = 2;

    private CollapsibleButton delete;
    private CollapsibleButton addToCollection;

    public CollapsibleEventLayout(Context context) {
        super(context);
    }

    public CollapsibleEventLayout(Context context, AttributeSet attributeSet) {
        super(context, attributeSet);
    }

    @Override
    protected List<CollapsibleButton> initializeButtons(@NonNull Context context) {
        CollapsibleButton reset =
                CollapsibleButton.create(
                        context, RESET, R.drawable.ic_mtrl_reset, R.string.common_word_reset);

        delete =
                CollapsibleButton.create(
                        context, DELETE, R.drawable.ic_mtrl_delete, R.string.common_word_delete);
        var colorError = MaterialColors.getColor(delete, R.attr.colorError);
        var iconFilter = new PorterDuffColorFilter(colorError, PorterDuff.Mode.SRC_ATOP);
        delete.getLabel().setTextColor(colorError);
        delete.getIcon().setColorFilter(iconFilter);

        addToCollection =
                CollapsibleButton.create(
                        context,
                        ADD_TO_COLLECTION,
                        R.drawable.ic_mtrl_bookmark,
                        R.string.logic_list_menu_add_to_collection);
        addToCollection.setVisibility(GONE);
        return List.of(reset, delete, addToCollection);
    }

    @Override
    protected CharSequence getWarningMessage() {
        return Helper.getResString(this, R.string.common_message_confirm);
    }

    @Override
    protected CharSequence getYesLabel() {
        return Helper.getResString(this, R.string.common_word_continue);
    }

    @Override
    protected CharSequence getNoLabel() {
        return Helper.getResString(this, R.string.common_word_cancel);
    }

    public void hideDelete() {
        delete.setVisibility(GONE);
    }

    public void hideAddToCollection() {
        addToCollection.setVisibility(GONE);
    }

    public void showDelete() {
        delete.setVisibility(VISIBLE);
    }

    public void showAddToCollection() {
        addToCollection.setVisibility(VISIBLE);
    }
}
