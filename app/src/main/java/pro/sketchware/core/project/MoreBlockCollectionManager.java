package pro.sketchware.core.project;

import java.util.ArrayList;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.beans.MoreBlockCollectionBean;
import pro.sketchware.core.exception.CompileException;

public class MoreBlockCollectionManager extends InlineCollectionManager {
    private static volatile MoreBlockCollectionManager instance;

    public static MoreBlockCollectionManager getInstance() {
        if (instance == null) {
            synchronized (MoreBlockCollectionManager.class) {
                if (instance == null) {
                    instance = new MoreBlockCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("more_block");
    }

    public synchronized MoreBlockCollectionBean getMoreBlockByName(String name) {
        var entry = findEntry(name);
        return entry == null ? null : parse(entry);
    }

    public synchronized ArrayList<MoreBlockCollectionBean> getMoreBlocks() {
        if (collections == null) initialize();
        var result = new ArrayList<MoreBlockCollectionBean>(collections.size());
        for (var entry : collections) result.add(parse(entry));
        return result;
    }

    private static MoreBlockCollectionBean parse(CollectionBean entry) {
        return new MoreBlockCollectionBean(
                entry.name,
                entry.reserved1,
                ProjectDataParser.parseBlockBeans(CONTENT_GSON, entry.data));
    }

    public ArrayList<String> getMoreBlockNames() {
        return names();
    }

    public void addMoreBlock(String name, String spec, ArrayList<BlockBean> blocks, boolean save)
            throws CompileException {
        addEntry(name, spec, blocks, save);
    }

    /** Returns whether any resources were added alongside the MoreBlock. */
    public boolean addFromProject(
            ResourceManager project, String name, String spec, ArrayList<BlockBean> blocks)
            throws CompileException {
        return CollectionResources.fromBlocks(blocks)
                .saveWith(project, () -> addMoreBlock(name, spec, blocks, true));
    }

    public boolean renameMoreBlock(String oldName, String newName, boolean save) {
        return renameEntry(oldName, newName, save);
    }

    public boolean removeMoreBlock(String name, boolean save) {
        return removeEntry(name, save);
    }
}
