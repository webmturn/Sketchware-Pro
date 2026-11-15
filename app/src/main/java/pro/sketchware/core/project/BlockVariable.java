package pro.sketchware.core.project;

import pro.sketchware.beans.BlockBean;
import pro.sketchware.core.block.BlockSpecParser;

public record BlockVariable(
        String name, boolean isList, String customType, String declaration, int nameStart) {
    public BlockVariable(String name, boolean isList, String customType) {
        this(name, isList, customType, name, 0);
    }

    String declarationWithName(String newName) {
        return declaration.substring(0, nameStart)
                + newName
                + declaration.substring(nameStart + name.length());
    }

    private boolean matchesRead(BlockBean block) {
        if (!"getVar".equals(block.opCode) || !name.equals(block.spec)) return false;
        if (isList) return "l".equals(block.type);
        return switch (block.type) {
            case "b", "d", "n", "s", "a" -> true;
            case "v" -> matchesCustomType(block.typeName);
            default -> false;
        };
    }

    private boolean matchesCustomType(String storedType) {
        if (customType == null) return false;
        if (customType.equals(storedType)) return true;
        // BlockView stores the part before the first dot as its component type.
        int dot = customType.indexOf('.');
        return dot > 0 && customType.substring(0, dot).equals(storedType);
    }

    private boolean matchesSelector(String field, String value) {
        if (!field.startsWith("%m.") || !name.equals(value)) return false;
        String selector = field.substring(3);
        int suffix = selector.indexOf('.');
        String menu = suffix < 0 ? selector : selector.substring(0, suffix);
        return switch (menu) {
            case "list", "listInt", "listStr", "listMap" -> isList;
            case "varBool", "varInt", "varStr", "varMap" -> !isList;
            default ->
                    !isList
                            && customType != null
                            && (selector.equals(customType)
                                    || selector.startsWith(customType + "."));
        };
    }

    public boolean isUsedBy(BlockBean block) {
        if (matchesRead(block)) return true;
        if (block.parameters.isEmpty()) return false;
        var fields = BlockSpecParser.parseParameters(block.spec);
        for (int i = 0; i < fields.size() && i < block.parameters.size(); i++) {
            if (matchesSelector(fields.get(i), block.parameters.get(i))) return true;
        }
        return false;
    }

    public boolean renameIn(BlockBean block, String newName) {
        if (matchesRead(block)) {
            block.spec = newName;
            return true;
        }
        if (block.parameters.isEmpty()) return false;
        var fields = BlockSpecParser.parseParameters(block.spec);
        boolean changed = false;
        for (int i = 0; i < fields.size() && i < block.parameters.size(); i++) {
            if (matchesSelector(fields.get(i), block.parameters.get(i))) {
                block.parameters.set(i, newName);
                changed = true;
            }
        }
        return changed;
    }
}
