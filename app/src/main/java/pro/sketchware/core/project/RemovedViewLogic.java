package pro.sketchware.core.project;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;

public final class RemovedViewLogic {
    private final List<Consumer<ProjectDataStore>> restoreActions = new ArrayList<>();
    private final List<RowHandler> rows = new ArrayList<>();

    private record RowHandler(String layout, String file, String key, List<BlockBean> blocks) {}

    void clear() {
        restoreActions.clear();
        rows.clear();
    }

    public void replaceWith(RemovedViewLogic next) {
        clear();
        restoreActions.addAll(next.restoreActions);
        rows.addAll(next.rows);
    }

    void rememberEvent(String file, int index, EventBean event) {
        EventBean saved =
                new EventBean(event.eventType, event.targetType, event.targetId, event.eventName);
        saved.isCollapsed = event.isCollapsed;
        restoreActions.add(
                data -> {
                    var events = data.eventMap.computeIfAbsent(file, ignored -> new ArrayList<>());
                    if (events.stream()
                            .noneMatch(
                                    existing ->
                                            existing.eventType == saved.eventType
                                                    && existing.getEventKey()
                                                            .equals(saved.getEventKey()))) {
                        events.add(Math.min(index, events.size()), saved);
                    }
                });
    }

    void rememberEventBlocks(String file, String key, ArrayList<BlockBean> blocks, String row) {
        var saved = new ArrayList<BlockBean>(blocks.size());
        for (BlockBean block : blocks) saved.add(block.clone());
        if (row != null) rows.add(new RowHandler(row, file, key, saved));
        restoreActions.add(
                data ->
                        data.blockMap
                                .computeIfAbsent(file, ignored -> new HashMap<>())
                                .putIfAbsent(key, saved));
    }

    void renameRowViews(String layout, Map<String, String> names) {
        for (var row : rows) {
            if (layout.equals(row.layout)) {
                ProjectDataStore.updateReferencesInStack(
                        row.file, row.key, row.blocks, names, null, null);
            }
        }
    }

    void rememberBlock(String file, String key, int index, BlockBean block) {
        BlockBean saved = block.clone();
        restoreActions.add(
                data -> {
                    var blocks = data.getBlockMap(file).get(key);
                    if (blocks != null && findBlock(blocks, saved.id) == null) {
                        blocks.add(Math.min(index, blocks.size()), saved);
                    }
                });
    }

    void rememberReference(
            String file, String key, BlockBean block, int parameter, BlockBean child) {
        String id = block.id;
        String opcode = block.opCode;
        String spec = block.spec;
        String target = block.parameters.get(parameter);
        BlockBean field = child == null ? null : child.clone();
        restoreActions.add(
                data -> {
                    var blocks = data.getBlockMap(file).get(key);
                    BlockBean current = blocks == null ? null : findBlock(blocks, id);
                    if (current != null
                            && Objects.equals(current.opCode, opcode)
                            && Objects.equals(current.spec, spec)
                            && current.parameters != null
                            && parameter < current.parameters.size()
                            && "".equals(current.parameters.get(parameter))) {
                        current.parameters.set(
                                parameter, field == null ? target : restoreField(blocks, field));
                    }
                });
    }

    private static String restoreField(List<BlockBean> blocks, BlockBean field) {
        if (findBlock(blocks, field.id) != null) {
            // Saving the canvas drops disconnected fields. A later edit can reuse the old ID.
            var used = new HashSet<String>();
            for (var block : blocks) used.add(block.id);
            int next = 10;
            while (used.contains(Integer.toString(next))) next++;
            field.id = Integer.toString(next);
        }
        blocks.add(field);
        return "@" + field.id;
    }

    public void restore(ProjectDataStore data) {
        // Reinsert each item in the reverse order it was removed.
        for (int i = restoreActions.size() - 1; i >= 0; i--) restoreActions.get(i).accept(data);
        clear();
    }

    static BlockBean findBlock(List<BlockBean> blocks, String id) {
        for (BlockBean block : blocks) {
            if (Objects.equals(block.id, id)) return block;
        }
        return null;
    }
}
