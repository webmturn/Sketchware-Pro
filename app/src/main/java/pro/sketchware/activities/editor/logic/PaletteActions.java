package pro.sketchware.activities.editor.logic;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import androidx.annotation.StringRes;
import androidx.appcompat.widget.PopupMenu;
import com.google.android.material.button.MaterialButton;
import pro.sketchware.R;

public class PaletteActions extends LinearLayout {
    private View overflow;
    private boolean hiddenForScroll;
    private final Runnable restoreAfterScroll =
            () -> {
                hiddenForScroll = false;
                animate().cancel();
                setVisibility(VISIBLE);
                animate().alpha(1f).setDuration(180);
            };

    public PaletteActions(Context context, AttributeSet attrs) {
        super(context, attrs);
        setClipToOutline(true);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        overflow = findViewById(R.id.palette_overflow);
        overflow.setOnClickListener(this::showOverflow);
    }

    public void clear() {
        setAvailable(false);
        removeViews(0, indexOfChild(overflow));
    }

    public boolean hasActions() {
        return indexOfChild(overflow) > 0;
    }

    public void setAvailable(boolean available) {
        if (available && hasActions()) {
            if (!hiddenForScroll) setVisibility(VISIBLE);
            return;
        }
        removeCallbacks(restoreAfterScroll);
        hiddenForScroll = false;
        animate().cancel();
        setAlpha(1f);
        setVisibility(GONE);
    }

    public void onCanvasScrolled() {
        if (getVisibility() == GONE) return;
        removeCallbacks(restoreAfterScroll);
        postDelayed(restoreAfterScroll, 600);
        if (hiddenForScroll) return;
        hiddenForScroll = true;
        animate().cancel();
        animate().alpha(0f).setDuration(120).withEndAction(() -> setVisibility(INVISIBLE));
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(restoreAfterScroll);
        super.onDetachedFromWindow();
    }

    public void addVariableActions(boolean list, OnClickListener add, OnClickListener manage) {
        addWithPlus(
                list
                        ? R.string.logic_editor_panel_button_add_list
                        : R.string.logic_editor_panel_button_add_variable,
                list ? R.string.block_category_list : R.string.block_category_var,
                list ? "listAdd" : "variableAdd",
                add);
        addWithPlus(
                list
                        ? R.string.logic_editor_panel_button_add_custom_list
                        : R.string.logic_editor_panel_button_add_custom_variable,
                R.string.common_word_custom,
                list ? "listAddCustom" : "variableAddNew",
                manage);
        addAction(
                list
                        ? R.string.logic_editor_panel_button_manage_list
                        : R.string.logic_editor_panel_button_manage_variable,
                R.string.logic_palette_manage,
                list ? "listManage" : "variableManage",
                manage);
        addAction(
                list
                        ? R.string.logic_editor_panel_button_find_refs_list
                        : R.string.logic_editor_panel_button_find_refs_variable,
                R.string.logic_palette_references,
                list ? "listFindRefs" : "variableFindRefs",
                manage);
    }

    public void addAction(@StringRes int title, String tag, OnClickListener listener) {
        addAction(title, title, tag, listener);
    }

    private void addWithPlus(
            @StringRes int title, @StringRes int label, String tag, OnClickListener listener) {
        MaterialButton button = addAction(title, label, tag, listener);
        button.setIconResource(R.drawable.ic_mtrl_add);
        button.setTextColor(button.getIconTint());
    }

    private MaterialButton addAction(
            @StringRes int title, @StringRes int label, String tag, OnClickListener listener) {
        MaterialButton button =
                (MaterialButton)
                        LayoutInflater.from(getContext())
                                .inflate(R.layout.palette_action, this, false);
        button.setText(label);
        button.setContentDescription(getContext().getString(title));
        button.setTag(tag);
        button.setOnClickListener(listener);
        addView(button, indexOfChild(overflow));
        return button;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int mode = MeasureSpec.getMode(widthSpec);
        int available =
                mode == MeasureSpec.UNSPECIFIED
                        ? Integer.MAX_VALUE
                        : MeasureSpec.getSize(widthSpec);
        int padding = getPaddingLeft() + getPaddingRight();
        int width = padding;
        int count = indexOfChild(overflow);
        for (int i = 0; i < count; i++) {
            View button = getChildAt(i);
            button.measure(MeasureSpec.UNSPECIFIED, heightSpec);
            width += button.getMeasuredWidth();
        }

        boolean needsMenu = count > 0 && width > available;
        overflow.setVisibility(needsMenu ? VISIBLE : GONE);
        int menuWidth = overflow.getLayoutParams().width;
        if (needsMenu) width += menuWidth;

        // Keep the first action next to the menu whenever both fit.
        boolean menuOnly =
                needsMenu && padding + getChildAt(0).getMeasuredWidth() + menuWidth > available;
        int visible = count;
        for (int i = 0; i < count; i++) {
            View button = getChildAt(i);
            boolean hide = menuOnly || (i > 0 && width > available);
            button.setVisibility(hide ? GONE : VISIBLE);
            if (hide) {
                width -= button.getMeasuredWidth();
                visible--;
            }
        }
        if (mode == MeasureSpec.AT_MOST) {
            int spacing = Math.round(12 * getResources().getDisplayMetrics().density);
            widthSpec =
                    MeasureSpec.makeMeasureSpec(
                            Math.min(available, width + visible * spacing), MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private void showOverflow(View anchor) {
        PopupMenu popup = new PopupMenu(getContext(), anchor);
        for (int i = 0; i < indexOfChild(overflow); i++) {
            View button = getChildAt(i);
            if (button.getVisibility() == GONE) {
                popup.getMenu()
                        .add(button.getContentDescription())
                        .setOnMenuItemClickListener(item -> button.performClick());
            }
        }
        popup.show();
    }
}
