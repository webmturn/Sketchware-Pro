package pro.sketchware.core.project;

import java.util.ArrayList;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.WidgetCollectionBean;
import pro.sketchware.core.exception.CompileException;

public class WidgetCollectionManager extends InlineCollectionManager {
    private static volatile WidgetCollectionManager instance;

    public static WidgetCollectionManager getInstance() {
        if (instance == null) {
            synchronized (WidgetCollectionManager.class) {
                if (instance == null) {
                    instance = new WidgetCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("widget");
    }

    public synchronized WidgetCollectionBean getWidgetByName(String name) {
        var entry = findEntry(name);
        return entry == null ? null : parse(entry);
    }

    public synchronized ArrayList<WidgetCollectionBean> getWidgets() {
        if (collections == null) initialize();
        var result = new ArrayList<WidgetCollectionBean>(collections.size());
        for (var entry : collections) result.add(parse(entry));
        return result;
    }

    private static WidgetCollectionBean parse(CollectionBean entry) {
        return new WidgetCollectionBean(
                entry.name, ProjectDataParser.parseViewBeans(CONTENT_GSON, entry.data));
    }

    public ArrayList<String> getWidgetNames() {
        return names();
    }

    public void addWidget(String name, ArrayList<ViewBean> widgets, boolean save)
            throws CompileException {
        addEntry(name, null, widgets, save);
    }

    public void addFromProject(ResourceManager project, String name, ArrayList<ViewBean> widgets)
            throws CompileException {
        var resources = CollectionResources.fromWidgets(widgets);
        // Non-vector XML backgrounds belong to the project's custom resources.
        resources
                .images()
                .removeIf(image -> ImageCollectionManager.projectImage(project, image) == null);
        resources.saveWith(project, () -> addWidget(name, widgets, true));
    }

    public boolean renameWidget(String oldName, String newName, boolean save) {
        return renameEntry(oldName, newName, save);
    }

    public boolean removeWidget(String name, boolean save) {
        return removeEntry(name, save);
    }
}
