package pro.sketchware.activities.editor.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;

public class LogicEditorScrollView extends FrameLayout {
    private float offsetX = 0;
    private float offsetY = 0;
    private int scaledTouchSlop = 0;
    private boolean isDragged = false;
    private boolean scrollEnabled = true;
    private float lastPosX = -1;
    private float lastPosY = -1;

    public LogicEditorScrollView(Context context) {
        this(context, null);
    }

    public LogicEditorScrollView(Context context, AttributeSet attrs) {
        this(context, attrs, 0);
    }

    public LogicEditorScrollView(Context context, AttributeSet attrs, int defStyleAttr) {
        this(context, attrs, defStyleAttr, 0);
    }

    public LogicEditorScrollView(
            Context context, AttributeSet attrs, int defStyleAttr, int defStyleRes) {
        super(context, attrs, defStyleAttr, defStyleRes);
        scaledTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    @Override
    public void addView(View child) {
        if (getChildCount() > 1) {
            throw new IllegalStateException(
                    "BothDirectionScrollView should have child View only one");
        }
        super.addView(child);
    }

    public boolean getScrollEnabled() {
        return scrollEnabled;
    }

    public void setScrollEnabled(boolean enabled) {
        scrollEnabled = enabled;
    }

    @Override
    protected void onLayout(boolean changed, int left, int top, int right, int bottom) {
        super.onLayout(changed, left, top, right, bottom);
        if (getScrollX() != 0 || getScrollY() != 0) scrollTo(getScrollX(), getScrollY());
    }

    @Override
    public boolean onInterceptTouchEvent(MotionEvent ev) {
        if (!isPossibleScroll()) {
            return false;
        }
        int action = ev.getAction();
        if (action == MotionEvent.ACTION_MOVE && isDragged) {
            return true;
        }
        float x = ev.getX();
        float y = ev.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            offsetX = x;
            offsetY = y;
            isDragged = false;
        } else if (action == MotionEvent.ACTION_UP) {
            isDragged = false;
        } else if (action == MotionEvent.ACTION_MOVE) {
            int abs = (int) Math.abs(offsetX - x);
            int abs2 = (int) Math.abs(offsetY - y);
            if (abs > scaledTouchSlop || abs2 > scaledTouchSlop) {
                isDragged = true;
            }
        }
        return isDragged;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isPossibleScroll()) {
            return false;
        }
        int action = event.getAction();
        float x = event.getX();
        float y = event.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            lastPosX = x;
            lastPosY = y;
        } else if (action == MotionEvent.ACTION_UP) {
            lastPosX = -1.0f;
            lastPosY = -1.0f;
        } else if (action == MotionEvent.ACTION_MOVE) {
            if (lastPosX < 0.0f) {
                lastPosX = x;
            }
            if (lastPosY < 0.0f) {
                lastPosY = y;
            }
            int deltaX = (int) (lastPosX - x);
            int deltaY = (int) (lastPosY - y);
            lastPosX = x;
            lastPosY = y;
            scrollTo(getScrollX() + deltaX, getScrollY() + deltaY);
        }
        return true;
    }

    private boolean isPossibleScroll() {
        return scrollEnabled && getChildCount() > 0 && (maxScrollX() > 0 || maxScrollY() > 0);
    }

    @Override
    public void scrollTo(int x, int y) {
        if (getChildCount() == 0) return;
        super.scrollTo(
                Math.max(0, Math.min(x, maxScrollX())), Math.max(0, Math.min(y, maxScrollY())));
    }

    private int maxScrollX() {
        return getChildAt(0).getWidth() + getPaddingLeft() + getPaddingRight() - getWidth();
    }

    private int maxScrollY() {
        return getChildAt(0).getHeight() + getPaddingTop() + getPaddingBottom() - getHeight();
    }
}
