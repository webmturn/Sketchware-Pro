package pro.sketchware.core.project;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.ViewBeans;
import pro.sketchware.core.build.ViewBindingBuilder;

public final class ViewReferences {
    private ViewReferences() {}

    public static String name(String id, boolean drawer, boolean viewBinding) {
        if (viewBinding) {
            return (drawer ? "binding.drawer." : "binding.")
                    + ViewBindingBuilder.generateParameterFromId(id);
        }
        return drawer ? ProjectFileBean.getDrawerName(id) : id;
    }

    // Only drawer fields need a qualifier in the view picker.
    public static String selectorValue(String id, boolean drawer, boolean viewBinding) {
        if (drawer) return name(id, true, viewBinding);
        return viewBinding ? ViewBindingBuilder.generateParameterFromId(id) : id;
    }

    public static boolean isDrawer(String reference) {
        return reference.startsWith("binding.drawer.") || reference.startsWith("_drawer_");
    }

    public static ViewBean find(List<ViewBean> views, String reference, boolean drawer) {
        if (drawer != isDrawer(reference)) return null;
        // The picker used bare binding names. Prefer a real ID if the two spellings collide.
        boolean qualified = reference.startsWith("binding.");
        if (!qualified) {
            for (ViewBean view : views) {
                if (reference.equals(name(view.id, drawer, false))) return view;
            }
            if (drawer) return null;
        }
        for (ViewBean view : views) {
            String field =
                    qualified ? name(view.id, drawer, true) : selectorValue(view.id, false, true);
            if (reference.equals(field)) return view;
        }
        return null;
    }

    public static String customViewOpcode(int type) {
        return switch (type) {
            case ViewBean.VIEW_TYPE_WIDGET_LISTVIEW -> "listSetCustomViewData";
            case ViewBean.VIEW_TYPE_WIDGET_SPINNER -> "spnSetCustomViewData";
            case ViewBeans.VIEW_TYPE_WIDGET_GRIDVIEW -> "gridSetCustomViewData";
            case ViewBeans.VIEW_TYPE_LAYOUT_VIEWPAGER -> "pagerSetCustomViewData";
            case ViewBeans.VIEW_TYPE_WIDGET_RECYCLERVIEW -> "recyclerSetCustomViewData";
            default -> null;
        };
    }

    public static boolean hasCustomView(ViewBean view) {
        return customViewOpcode(view.type) != null
                && view.customView != null
                && !view.customView.isEmpty()
                && !view.customView.equals("none");
    }

    // The palette stores full field names. The view picker stores the unqualified binding name.
    static Map<String, String> replacements(
            ProjectDataStore data, ProjectFileBean layout, String oldId, String newId) {
        boolean drawer = layout.fileType == ProjectFileBean.PROJECT_FILE_TYPE_DRAWER;
        var names = new HashMap<String, String>();
        String plain = name(oldId, drawer, false);
        names.put(plain, newId == null ? "" : name(newId, drawer, false));
        names.put(name(oldId, drawer, true), newId == null ? "" : name(newId, drawer, true));
        if (drawer) return names;

        String slot = selectorValue(oldId, false, true);
        // Exact IDs take precedence over aliases, just as in find().
        if (!slot.equals(oldId) && data.getViewBean(layout.getXmlName(), slot) == null) {
            names.put(slot, newId == null ? "" : selectorValue(newId, false, true));
        }
        return names;
    }
}
