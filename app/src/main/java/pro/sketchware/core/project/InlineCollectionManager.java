package pro.sketchware.core.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.core.exception.CompileException;

/** Widgets and blocks store their contents directly in the collection list. */
public abstract class InlineCollectionManager extends BaseCollectionManager {
    protected static final Gson CONTENT_GSON =
            new GsonBuilder().excludeFieldsWithoutExposeAnnotation().create();
    protected long revision;

    protected final void initializePaths(String folder) {
        collectionFilePath =
                new File(SketchwarePaths.getCollectionPath(), folder + "/list").getPath();
    }

    @Override
    protected boolean isValidEntry(CollectionBean entry) {
        // Older versions allowed clearing a name when renaming a favorite.
        return entry.name != null && entry.data != null;
    }

    @Override
    public synchronized void loadCollections() {
        super.loadCollections();
        revision++;
    }

    @Override
    public synchronized void clearCollections() {
        super.clearCollections();
        revision++;
    }

    protected final CollectionBean findEntry(String name) {
        if (collections == null) initialize();
        for (var entry : collections) {
            if (entry.name.equals(name)) return entry;
        }
        return null;
    }

    protected final synchronized ArrayList<String> names() {
        if (collections == null) initialize();
        var names = new ArrayList<String>(collections.size());
        for (var entry : collections) names.add(entry.name);
        return names;
    }

    protected final synchronized void addEntry(
            String name, String spec, List<?> items, boolean save) throws CompileException {
        if (name == null || name.isEmpty()) throw new CompileException("save_failed");
        if (findEntry(name) != null) throw new CompileException("duplicate_name");
        var data = new StringBuilder();
        for (var item : items) data.append(CONTENT_GSON.toJson(item)).append('\n');
        var updated = new ArrayList<>(collections);
        updated.add(new CollectionBean(name, data.toString(), spec));
        if (!applyChanges(updated, save)) throw new CompileException("save_failed");
    }

    protected final synchronized boolean renameEntry(String oldName, String newName, boolean save) {
        var entry = findEntry(oldName);
        if (entry == null || newName == null || newName.isEmpty()) return false;
        if (!oldName.equals(newName) && findEntry(newName) != null) return false;
        var updated = new ArrayList<>(collections);
        updated.set(
                collections.indexOf(entry),
                new CollectionBean(newName, entry.data, entry.reserved1));
        return applyChanges(updated, save);
    }

    protected final boolean removeEntry(String name, boolean save) {
        return removeEntries(Set.of(name), save);
    }

    public final synchronized boolean removeEntries(Set<String> names, boolean save) {
        if (names.isEmpty()) return true;
        if (collections == null) initialize();
        var updated = new ArrayList<>(collections);
        updated.removeIf(entry -> names.contains(entry.name));
        return collections.size() - updated.size() == names.size() && applyChanges(updated, save);
    }

    private boolean applyChanges(ArrayList<CollectionBean> updated, boolean save) {
        if (save && !writeCollections(updated)) return false;
        collections = updated;
        revision++;
        return true;
    }
}
