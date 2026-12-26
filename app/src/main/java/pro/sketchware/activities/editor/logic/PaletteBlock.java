package pro.sketchware.activities.editor.logic;

import static pro.sketchware.util.ThemeUtils.getColor;

import android.content.Context;
import android.graphics.Typeface;
import android.os.Build;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.AttrRes;
import androidx.annotation.StringRes;
import androidx.core.view.ViewCompat;
import pro.sketchware.R;
import pro.sketchware.core.block.view.BaseBlockView;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.databinding.PaletteBlockBinding;
import pro.sketchware.util.ViewUtil;

public class PaletteBlock extends LinearLayout {

    public float density = 0.0F;
    private PaletteBlockBinding binding;
    private Context context;

    public PaletteBlock(Context context) {
        super(context);
        initialize(context);
    }

    public PaletteBlock(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize(context);
    }

    private void initialize(Context context) {
        this.context = context;
        binding = PaletteBlockBinding.inflate(LayoutInflater.from(context), this, true);
        density = ViewUtil.dpToPx(context, 1.0F);
    }

    public BaseBlockView addBlock(String spec, String blockType, String opCode) {
        return addBlock(new BlockView(context, -1, spec, blockType, opCode), opCode);
    }

    public BaseBlockView addBlock(
            String spec, String blockType, String componentType, String opCode) {
        return addBlock(new BlockView(context, -1, spec, blockType, componentType, opCode), opCode);
    }

    private BlockView addBlock(BlockView block, String opCode) {
        block.setContentDescription(generateContentDescription(opCode));
        block.setBlockType(1);
        addRow(block, 8);
        return block;
    }

    private void addRow(View row, int gap) {
        LayoutParams params =
                new LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT);
        if (binding.blockBuilder.getChildCount() > 0) {
            params.topMargin = Math.round(density * gap);
        }
        binding.blockBuilder.addView(row, params);
    }

    public void clearAll() {
        binding.blockBuilder.removeAllViews();
        // scrollTo alone lets the previous fling move the new rows on the next frame.
        binding.scroll.scrollTo(0, 0);
        binding.scroll.fling(0);
        boolean searching = binding.searchHeader.hasFocus();
        binding.scrollHorizontal.scrollTo(0, 0);
        binding.scrollHorizontal.fling(0);
        if (searching) binding.searchHeader.requestFocus();
        binding.emptyPalette.setVisibility(GONE);
        binding.scroll.setVisibility(VISIBLE);
    }

    void showMessageIfEmpty(@StringRes int message) {
        if (binding.blockBuilder.getChildCount() != 0) return;
        binding.scroll.setVisibility(GONE);
        binding.emptyPalette.setText(message);
        binding.emptyPalette.setVisibility(VISIBLE);
    }

    public void runBulkUpdate(Runnable action) {
        boolean canSuppressLayout = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q;
        if (canSuppressLayout) {
            suppressLayout(true);
        }
        try {
            action.run();
        } finally {
            if (canSuppressLayout) {
                suppressLayout(false);
            }
            requestLayout();
            invalidate();
        }
    }

    public void addCategoryHeader(String title, @AttrRes int textColor) {
        TextView header = new TextView(context);
        header.setText(title);
        header.setTextColor(getColor(context, textColor));
        header.setTextSize(12);
        header.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ViewCompat.setAccessibilityHeading(header, true);
        addRow(header, 14);
    }

    public void addDeprecatedBlock(String message, String type, String opCode) {
        if (message != null && !message.isEmpty()) {
            addCategoryHeader(message, R.attr.colorOnSurfaceVariant);
        }
        BaseBlockView blockView = addBlock("", type, opCode);
        blockView.blockColor = 0xFFBDBDBD;
        blockView.setTag(opCode);
    }

    public static String generateContentDescription(String name) {
        if (name == null || name.isEmpty()) {
            return "";
        }
        StringBuilder result = new StringBuilder();
        result.append(name.charAt(0));
        for (int i = 1; i < name.length(); i++) {
            char currentChar = name.charAt(i);
            if (Character.isUpperCase(currentChar)) {
                if (i + 1 < name.length() && Character.isLowerCase(name.charAt(i + 1))
                        || Character.isLowerCase(name.charAt(i - 1))) {
                    result.append(' ');
                }
            }
            result.append(currentChar);
        }
        return result.toString();
    }

    public void setDragEnabled(boolean dragEnabled) {
        if (dragEnabled) {
            binding.scroll.enableScroll();
            binding.scrollHorizontal.enableScroll();
        } else {
            binding.scroll.disableScroll();
            binding.scrollHorizontal.disableScroll();
        }
    }
}
