package pro.sketchware.core.project;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.EventBean;

public final class RemovedViewLogic {
    private final List<Consumer<ProjectDataStore>> restoreActions = new ArrayList<>();

    void clear() {
        restoreActions.clear();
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

    void rememberEventBlocks(String file, String key, ArrayList<BlockBean> blocks) {
        var saved = new ArrayList<BlockBean>(blocks.size());
        for (BlockBean block : blocks) saved.add(block.clone());
        restoreActions.add(
                data ->
                        data.blockMap
                                .computeIfAbsent(file, ignored -> new HashMap<>())
                                .putIfAbsent(key, saved));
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

    void rememberReference(String file, String key, BlockBean block, int parameter) {
        String id = block.id;
        String opcode = block.opCode;
        String spec = block.spec;
        String target = block.parameters.get(parameter);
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
                        current.parameters.set(parameter, target);
                    }
                });
    }

    public void restore(ProjectDataStore data) {
        // Reinsert each item in the reverse order it was removed.
        for (int i = restoreActions.size() - 1; i >= 0; i--) restoreActions.get(i).accept(data);
        clear();
    }

    private static BlockBean findBlock(List<BlockBean> blocks, String id) {
        for (BlockBean block : blocks) {
            if (Objects.equals(block.id, id)) return block;
        }
        return null;
    }
}
