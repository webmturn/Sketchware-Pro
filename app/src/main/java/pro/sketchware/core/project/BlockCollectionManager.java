package pro.sketchware.core.project;

import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.BlockCollectionBean;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.core.exception.CompileException;

public class BlockCollectionManager extends InlineCollectionManager {
    private static volatile BlockCollectionManager instance;
    private Gson blockGson = CONTENT_GSON;

    public record BlocksSnapshot(long revision, List<BlockCollectionBean> blocks) {
        public BlocksSnapshot {
            blocks = List.copyOf(blocks);
        }
    }

    public static BlockCollectionManager getInstance() {
        if (instance == null) {
            synchronized (BlockCollectionManager.class) {
                if (instance == null) {
                    instance = new BlockCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("block");
    }

    public synchronized BlockCollectionBean getBlockByName(String name) {
        var entry = findEntry(name);
        if (entry == null) return null;
        return new BlockCollectionBean(
                entry.name, ProjectDataParser.parseBlockBeans(blockGson, entry.data));
    }

    public ArrayList<String> getBlockNames() {
        return names();
    }

    public void addBlock(String name, ArrayList<BlockBean> blocks, boolean save)
            throws CompileException {
        addEntry(name, null, blocks, save);
    }

    public boolean renameBlock(String oldName, String newName, boolean save) {
        return renameEntry(oldName, newName, save);
    }

    public boolean removeBlock(String name, boolean save) {
        return removeEntry(name, save);
    }

    public ArrayList<BlockCollectionBean> getBlocks() {
        return new ArrayList<>(getBlocksSnapshot().blocks());
    }

    /** Copy immutable names/data under the lock; expensive block parsing must run outside it. */
    public BlocksSnapshot getBlocksSnapshot() {
        ArrayList<CollectionBean> sources = new ArrayList<>();
        Gson parser;
        long capturedRevision;
        synchronized (this) {
            if (collections == null) initialize();
            for (CollectionBean collection : collections) {
                if (collection != null)
                    sources.add(new CollectionBean(collection.name, collection.data));
            }
            parser = blockGson;
            capturedRevision = revision;
        }
        ArrayList<BlockCollectionBean> result = new ArrayList<>();
        for (CollectionBean collection : sources) {
            ArrayList<BlockBean> blocks =
                    ProjectDataParser.parseBlockBeans(
                            parser, collection.data != null ? collection.data : "");
            blocks.removeIf(block -> block == null);
            result.add(new BlockCollectionBean(collection.name, blocks));
        }
        return new BlocksSnapshot(capturedRevision, result);
    }

    public synchronized boolean isCurrent(BlocksSnapshot snapshot) {
        return snapshot.revision() == revision;
    }
}
