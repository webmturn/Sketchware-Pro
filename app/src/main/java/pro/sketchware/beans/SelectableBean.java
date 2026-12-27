package pro.sketchware.beans;

import pro.sketchware.util.format.ReflectiveToString;

public class SelectableBean extends ReflectiveToString {
    public static final int SAVED_POS_NONE = -1;
    public static final int SAVED_POS_SKETCHWARE_DATA = 0;
    public static final int SAVED_POS_STORAGE = 1;
    public static final int SAVED_POS_ICON = 2;

    public boolean isNew;
    public boolean isSelected;
    public int savedPos;

    public SelectableBean() {
        this(SAVED_POS_NONE);
    }

    public SelectableBean(int position) {
        this(position, false);
    }

    public SelectableBean(int savedPosition, boolean isNew) {
        this.savedPos = savedPosition;
        this.isNew = isNew;
    }
}
