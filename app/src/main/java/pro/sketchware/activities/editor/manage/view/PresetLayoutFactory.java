package pro.sketchware.activities.editor.manage.view;

import java.util.ArrayList;
import java.util.HashSet;
import pro.sketchware.R;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.LayoutBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.layout.ViewTypeNames;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ViewHistoryManager;

public class PresetLayoutFactory {
    public static int getListItemPresetIcon(String presetName) {
        return "Basic List Item".equals(presetName) ? R.drawable.activity_preset_1 : -1;
    }

    public static ViewBean createDefaultTextView() {
        ViewBean viewBean = new ViewBean("textview1", ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW);
        viewBean.parent = "root";
        viewBean.index = 0;
        viewBean.preParentType = ViewBean.VIEW_TYPE_LAYOUT_LINEAR;
        viewBean.name = "textview1";
        viewBean.text.text = "TextView";
        LayoutBean layoutBean = viewBean.layout;
        layoutBean.paddingTop = 8;
        layoutBean.paddingBottom = 8;
        layoutBean.paddingLeft = 8;
        layoutBean.paddingRight = 8;
        return viewBean;
    }

    public static ArrayList<ProjectFileBean> getListItemPresets() {
        ArrayList<ProjectFileBean> presets = new ArrayList<>();
        presets.add(createBasicListItemFile());
        return presets;
    }

    public static ArrayList<ViewBean> getListItemPresetViews(String presetName) {
        return "Basic List Item".equals(presetName)
                ? defaultTextViews()
                : new ArrayList<ViewBean>();
    }

    public static int getDrawerPresetIcon(String presetName) {
        return "Basic Drawer".equals(presetName) ? R.drawable.activity_preset_1 : -1;
    }

    public static ArrayList<ProjectFileBean> getDrawerPresets() {
        ArrayList<ProjectFileBean> presets = new ArrayList<>();
        presets.add(createBasicDrawerFile());
        return presets;
    }

    public static ArrayList<ProjectFileBean> getActivityPresets() {
        ArrayList<ProjectFileBean> presets = new ArrayList<>();
        presets.add(createEmptyActivityFile());
        presets.add(createBasicActivityFile());
        presets.add(createTextActivityFile());
        return presets;
    }

    public static ArrayList<ViewBean> getDrawerPresetViews(String presetName) {
        return "Basic Drawer".equals(presetName) ? defaultTextViews() : new ArrayList<ViewBean>();
    }

    public static int getActivityPresetIcon(String presetName) {
        switch (presetName) {
            case "Empty Activity":
                return R.drawable.activity_preset_4;
            case "Basic Activity":
            case "Text Activity":
                return R.drawable.activity_preset_1;
            default:
                return -1;
        }
    }

    public static ProjectFileBean createBasicActivityFile() {
        return new ProjectFileBean(
                ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY,
                null,
                "Basic Activity",
                ProjectFileBean.ORIENTATION_PORTRAIT,
                ProjectFileBean.KEYBOARD_STATE_UNSPECIFIED,
                true,
                false,
                false,
                false);
    }

    public static ArrayList<ViewBean> createBasicActivityViews() {
        return new ArrayList<ViewBean>();
    }

    public static ArrayList<ViewBean> getActivityPresetViews(String presetName) {
        switch (presetName) {
            case "Empty Activity":
                return createEmptyActivityViews();
            case "Basic Activity":
                return createBasicActivityViews();
            case "Text Activity":
                return defaultTextViews();
            default:
                return new ArrayList<ViewBean>();
        }
    }

    public static ProjectFileBean createBasicDrawerFile() {
        return new ProjectFileBean(ProjectFileBean.PROJECT_FILE_TYPE_DRAWER, null, "Basic Drawer");
    }

    public static ProjectFileBean createBasicListItemFile() {
        return new ProjectFileBean(
                ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW, null, "Basic List Item");
    }

    public static ProjectFileBean createEmptyActivityFile() {
        return new ProjectFileBean(
                ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY,
                null,
                "Empty Activity",
                ProjectFileBean.ORIENTATION_PORTRAIT,
                ProjectFileBean.KEYBOARD_STATE_UNSPECIFIED,
                false,
                true,
                false,
                false);
    }

    public static ArrayList<ViewBean> createEmptyActivityViews() {
        return new ArrayList<ViewBean>();
    }

    public static ProjectFileBean createTextActivityFile() {
        return new ProjectFileBean(
                ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY,
                null,
                "Text Activity",
                ProjectFileBean.ORIENTATION_PORTRAIT,
                ProjectFileBean.KEYBOARD_STATE_UNSPECIFIED,
                true,
                false,
                false,
                false);
    }

    private static ArrayList<ViewBean> defaultTextViews() {
        ArrayList<ViewBean> views = new ArrayList<>();
        for (int i = 0; i < 7; i++) views.add(createDefaultTextView());
        return views;
    }

    private final int[] widgetCounts = new int[ViewBean.VIEW_TYPE_COUNT];

    public void replaceViews(String projectId, ProjectFileBean file, String presetName) {
        ArrayList<ViewBean> views =
                switch (file.fileType) {
                    case ProjectFileBean.PROJECT_FILE_TYPE_CUSTOM_VIEW ->
                            getListItemPresetViews(presetName);
                    case ProjectFileBean.PROJECT_FILE_TYPE_DRAWER ->
                            getDrawerPresetViews(presetName);
                    default -> getActivityPresetViews(presetName);
                };
        ProjectDataStore project = ProjectDataManager.getProjectDataManager(projectId);
        ViewHistoryManager.discardHistory(projectId, file.getXmlName());
        ArrayList<ViewBean> previous = project.getViews(file.getXmlName());
        for (int i = previous.size() - 1; i >= 0; i--) {
            project.removeView(file, previous.get(i));
        }
        addViews(projectId, file, views);
    }

    public void addViews(String projectId, ProjectFileBean file, ArrayList<ViewBean> views) {
        if (views == null || views.isEmpty()) return;
        ProjectDataStore project = ProjectDataManager.getProjectDataManager(projectId);
        String xml = file.getXmlName();
        HashSet<String> ids = new HashSet<>();
        for (ViewBean current : project.getViews(xml)) ids.add(current.id);
        for (ViewBean view : ProjectDataStore.getSortedRootViews(views)) {
            String prefix = ViewTypeNames.getIdPrefix(view.type);
            do {
                view.id = prefix + ++widgetCounts[view.type];
            } while (!ids.add(view.id));
            project.addView(xml, view);
            if (view.type == ViewBean.VIEW_TYPE_WIDGET_BUTTON
                    && file.fileType == ProjectFileBean.PROJECT_FILE_TYPE_ACTIVITY) {
                project.addEvent(
                        file.getJavaName(),
                        EventBean.EVENT_TYPE_VIEW,
                        view.type,
                        view.id,
                        "onClick");
            }
        }
    }
}
