package pro.sketchware.activities.editor.event;

import java.util.List;
import pro.sketchware.R;
import pro.sketchware.beans.EventBean;

public enum EventCategory {
    ACTIVITY(
            R.id.activity,
            EventBean.EVENT_TYPE_ACTIVITY,
            R.string.common_word_activity,
            R.drawable.ic_mtrl_lifecycle),
    VIEW(
            R.id.view,
            EventBean.EVENT_TYPE_VIEW,
            R.string.common_word_view,
            R.drawable.ic_mtrl_devices),
    COMPONENT(
            R.id.component,
            EventBean.EVENT_TYPE_COMPONENT,
            R.string.common_word_component,
            R.drawable.ic_mtrl_component),
    DRAWER(
            R.id.drawer,
            EventBean.EVENT_TYPE_DRAWER_VIEW,
            R.string.common_word_drawer,
            R.drawable.ic_drawer),
    MORE_BLOCK(
            R.id.moreblock,
            EventBean.EVENT_TYPE_ETC,
            R.string.common_word_moreblock,
            R.drawable.ic_mtrl_block);

    // Older intents and saved instances store the tab position, not the event type.
    static final List<EventCategory> TABS = List.of(ACTIVITY, VIEW, COMPONENT, DRAWER, MORE_BLOCK);

    public final int type;
    private final int menuId;
    final int title;
    final int icon;

    EventCategory(int menuId, int type, int title, int icon) {
        this.menuId = menuId;
        this.type = type;
        this.title = title;
        this.icon = icon;
    }

    public static EventCategory forMenuItem(int id) {
        for (var category : TABS) {
            if (category.menuId == id) return category;
        }
        return ACTIVITY;
    }

    static EventCategory at(int index) {
        return index >= 0 && index < TABS.size() ? TABS.get(index) : ACTIVITY;
    }

    public int index() {
        return TABS.indexOf(this);
    }
}
