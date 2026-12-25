package pro.sketchware.activities.editor.makeblock;

import android.util.Pair;
import com.google.android.material.chip.ChipGroup;
import java.util.Iterator;
import pro.sketchware.R;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.core.block.MoreblockSpecUtils;

public class ReturnMoreblockManager {

    public static String getLogicEditorTitle(String spec) {
        return spec.replaceAll(
                "\\[.*]", " (returns " + MoreblockSpecUtils.getMbTypeList(spec) + ")");
    }

    public static String getMbTypeFromChipGroup(ChipGroup chipGroup) {
        String type;
        int checkedChipId = chipGroup.getCheckedChipId();
        if (checkedChipId == R.id.radio_mb_type_string) {
            type = "s";
        } else if (checkedChipId == R.id.radio_mb_type_number) {
            type = "d";
        } else if (checkedChipId == R.id.radio_mb_type_boolean) {
            type = "b";
        } else if (checkedChipId == R.id.radio_mb_type_map) {
            type = "a|Map";
        } else if (checkedChipId == R.id.radio_mb_type_liststring) {
            type = "l|List String";
        } else if (checkedChipId == R.id.radio_mb_type_listmap) {
            type = "l|List Map";
        } else if (checkedChipId == R.id.radio_mb_type_view) {
            type = "v|View";
        } else {
            type = " ";
        }
        return type;
    }

    public static void listMoreblocks(
            Iterator<Pair<String, String>> blocks, LogicEditorActivity editor) {
        while (blocks.hasNext()) {
            String spec = blocks.next().second;
            String name = MoreblockSpecUtils.getMbName(spec);
            String type = MoreblockSpecUtils.getMoreblockChar(spec);
            String[] parts = type.split("\\|");
            if (parts.length > 1) {
                editor.createPaletteBlockWithComponent(name, parts[0], parts[1], "definedFunc")
                        .setTag(name);
            } else {
                editor.createPaletteBlockWithSpec(name, type, "definedFunc").setTag(name);
            }
        }
    }
}
