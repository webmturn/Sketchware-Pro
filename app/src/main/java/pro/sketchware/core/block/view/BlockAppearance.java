package pro.sketchware.core.block.view;

import android.content.Context;
import pro.sketchware.core.codegen.BlockLoader;
import pro.sketchware.core.codegen.StringResource;
import pro.sketchware.util.locale.LocalizedDisplayNames;

/** The palette index resolves the same block definition as the canvas without inflating a view. */
public record BlockAppearance(String spec, String spec2, int color) {
    public static BlockAppearance resolve(
            Context context, String projectId, String spec, String blockType, String opCode) {
        int color = BlockColorMapper.getBlockColor(opCode, blockType);
        boolean usesOwnSpec =
                switch (opCode) {
                    case "definedFunc", "getVar", "getResStr", "getArg" -> true;
                    default -> false;
                };
        String secondary = "";
        if (color == BlockColorMapper.CUSTOM_BLOCK_FALLBACK_COLOR) {
            var info = BlockLoader.getBlockInfo(opCode);
            if (info.isMissing && projectId != null && !projectId.isEmpty()) {
                info = BlockLoader.getBlockFromProject(projectId, opCode);
            }
            if (spec == null || spec.isEmpty()) spec = info.getSpec();
            if ("e".equals(blockType) && info.getSpec2() != null) secondary = info.getSpec2();
            if (!usesOwnSpec) {
                if (info.getColor() != 0) color = info.getColor();
                else if (info.getPaletteColor() != 0) color = info.getPaletteColor();
            }
        } else if (!usesOwnSpec && !"h".equals(blockType)) {
            var strings = StringResource.getInstance();
            spec = strings.getEventTranslation(context, opCode);
            if ("e".equals(blockType) && "ifElse".equals(opCode)) {
                secondary = strings.getEventTranslation(context, "else");
            }
        }
        return new BlockAppearance(
                spec == null || spec.isEmpty() ? opCode : spec, secondary, color);
    }

    public static String label(
            Context context, String text, String blockType, String componentType, String opCode) {
        if (componentType == null
                || componentType.isEmpty()
                || !("getVar".equals(opCode) || "getArg".equals(opCode))) return text;
        return componentTypeName(context, blockType, componentType) + " : " + text;
    }

    static String componentTypeName(Context context, String blockType, String componentType) {
        // User-defined class names can coincide with translated names such as Map or List.
        boolean builtin =
                "a".equals(blockType) && "Map".equals(componentType)
                        || "l".equals(blockType)
                                && ("List".equals(componentType)
                                        || "List Number".equals(componentType)
                                        || "List String".equals(componentType)
                                        || "List Map".equals(componentType)
                                        || "List Boolean".equals(componentType));
        return builtin ? LocalizedDisplayNames.get(context, componentType) : componentType;
    }
}
