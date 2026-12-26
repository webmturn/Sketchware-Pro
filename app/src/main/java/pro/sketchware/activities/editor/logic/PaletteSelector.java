package pro.sketchware.activities.editor.logic;

import android.content.Context;
import android.text.Editable;
import android.util.AttributeSet;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.List;
import java.util.function.IntConsumer;
import pro.sketchware.R;
import pro.sketchware.core.block.DynamicPaletteProvider;
import pro.sketchware.util.Helper;

public class PaletteSelector extends RecyclerView {
    public static final int VARIABLES = 0;
    public static final int LISTS = 1;
    public static final int MORE_BLOCKS = 8;

    public record Category(int index, String text, int color) {}

    private final List<Category> categories = new ArrayList<>();
    private PaletteSelectorAdapter paletteAdapter;

    public PaletteSelector(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    public void initialize(int initialId, IntConsumer listener) {
        paletteAdapter = new PaletteSelectorAdapter(categories, listener);
        setAdapter(paletteAdapter);
        post(() -> initializePalettes(initialId));
    }

    private void initializePalettes(int initialId) {
        categories.add(
                new Category(
                        VARIABLES, Helper.getResString(R.string.block_category_var), 0xffee7d16));
        categories.add(
                new Category(LISTS, Helper.getResString(R.string.block_category_list), 0xffcc5b22));
        categories.add(
                new Category(2, Helper.getResString(R.string.block_category_control), 0xffe1a92a));
        categories.add(
                new Category(3, Helper.getResString(R.string.block_category_operator), 0xff5cb722));
        categories.add(
                new Category(4, Helper.getResString(R.string.block_category_math), 0xff23b9a9));
        categories.add(
                new Category(5, Helper.getResString(R.string.block_category_file), 0xffa1887f));
        categories.add(
                new Category(
                        6, Helper.getResString(R.string.block_category_view_func), 0xff4a6cd4));
        categories.add(
                new Category(
                        7,
                        Helper.getResString(R.string.block_category_component_func),
                        0xff2ca5e2));
        categories.add(new Category(-1, Helper.getResString(R.string.xml_strings), 0xff7c83db));
        categories.add(
                new Category(
                        MORE_BLOCKS,
                        Helper.getResString(R.string.block_category_moreblock),
                        0xff8a55d7));
        for (var palette : new DynamicPaletteProvider().getPaletteSelector()) {
            categories.add(
                    new Category(
                            (int) palette.get("index"),
                            (String) palette.get("text"),
                            (int) palette.get("color")));
        }
        paletteAdapter.notifyItemRangeInserted(0, categories.size());
        if (!paletteAdapter.selectPaletteById(initialId)) paletteAdapter.selectPosition(0);
    }

    public void performClickPalette(int id) {
        if (categories.isEmpty()) {
            // A restored component dialog can return a result before the first layout.
            post(() -> paletteAdapter.selectPaletteById(id));
        } else {
            paletteAdapter.selectPaletteById(id);
        }
    }

    List<Category> getAllPalettes() {
        return categories;
    }

    public record SimpleTextWatcher(java.util.function.Consumer<CharSequence> onTextChanged)
            implements android.text.TextWatcher {

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

        @Override
        public void afterTextChanged(Editable s) {}

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
            if (onTextChanged != null) {
                onTextChanged.accept(s);
            }
        }
    }
}
