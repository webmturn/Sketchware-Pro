package pro.sketchware.activities.editor.logic;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RelativeLayout;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.core.block.view.BaseBlockView;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.block.view.BlockViewContainer;
import pro.sketchware.core.block.view.FieldBlockView;
import pro.sketchware.core.codegen.ComponentTypeMapper;
import pro.sketchware.core.project.BlockVariable;
import pro.sketchware.core.project.ClassInfo;
import pro.sketchware.util.ViewUtil;

public class BlockPane extends RelativeLayout implements BlockViewContainer {
    private static final int SNAP_AFTER = 0;
    private static final int SNAP_ABOVE = 1;
    private static final int SNAP_FIRST_BRANCH = 2;
    private static final int SNAP_SECOND_BRANCH = 3;
    private static final int SNAP_WRAP = 4;

    public Context context;

    public int[] locationBuffer = new int[2];

    public BaseBlockView activeBlock;

    public BlockView dragBlock;

    public final ArrayList<Object[]> blockSnapPoints = new ArrayList<>();

    public Object[] currentSnapPoint = null;

    public int nextBlockId = 10;

    public float densityScale = ViewUtil.dpToPx(getContext(), 1.0F);

    private final HashMap<Integer, BlockView> blockIndex = new HashMap<>();
    private int bottomSpace = 150;

    @Override
    public BlockView getBlockByTag(int id) {
        return blockIndex.get(id);
    }

    @Override
    public void addView(View child, int index) {
        super.addView(child, index);
        if (child instanceof BlockView block) indexBlock(block);
    }

    private void indexBlock(BlockView block) {
        if (block.getTag() instanceof Integer id) {
            blockIndex.put(id, block);
            nextBlockId = Math.max(nextBlockId, id + 1);
        }
    }

    @Override
    public void removeView(View view) {
        if (view instanceof BlockView) {
            Object tag = view.getTag();
            if (tag instanceof Integer) blockIndex.remove((Integer) tag);
        }
        super.removeView(view);
    }

    public BlockPane(Context context) {
        super(context);
        init(context);
    }

    public BlockView findBlockById(int position) {
        return blockIndex.get(position);
    }

    public BlockView addBlock(BlockView blockView, int start, int end) {
        getLocationOnScreen(this.locationBuffer);
        BlockView rs = blockView;
        if (blockView.getBlockType() == 1) {
            Context context = getContext();
            int blockId = this.nextBlockId;
            this.nextBlockId = blockId + 1;
            rs =
                    new BlockView(
                            context,
                            blockId,
                            blockView.spec,
                            ((BaseBlockView) blockView).blockType,
                            ((BaseBlockView) blockView).componentType,
                            blockView.opCode);
        }
        rs.blockPane = this;
        addView((View) rs);
        rs.setX((start - this.locationBuffer[0] - getPaddingLeft()));
        rs.setY((end - this.locationBuffer[1] - getPaddingTop()));
        return rs;
    }

    /** The caller requests layout once per batch. */
    public void addBlockNoLayout(BlockView blockView) {
        blockView.blockPane = this;
        ViewGroup.LayoutParams lp = blockView.getLayoutParams();
        if (lp == null) lp = generateDefaultLayoutParams();
        addViewInLayout(blockView, -1, lp, true);
        indexBlock(blockView);
        blockView.setX(0);
        blockView.setY(0);
    }

    public BlockView dropBlock(BlockView block, int x, int y, boolean moving) {
        if (moving) {
            block.setX(x - locationBuffer[0] - getPaddingLeft());
            block.setY(y - locationBuffer[1] - getPaddingTop());
        } else {
            block = addBlock(block, x, y);
        }
        if (currentSnapPoint != null) {
            BaseBlockView target = (BaseBlockView) currentSnapPoint[1];
            if (block.isParameter) {
                target.parentBlock.replaceParameter(target, block);
            } else {
                BlockView stack = (BlockView) target;
                switch ((int) currentSnapPoint[2]) {
                    case SNAP_AFTER -> stack.setNextBlock(block);
                    case SNAP_ABOVE -> stack.positionAbove(block);
                    case SNAP_FIRST_BRANCH -> stack.setSubstack1Block(block);
                    case SNAP_SECOND_BRANCH -> stack.setSubstack2Block(block);
                    case SNAP_WRAP -> stack.positionInSubstack1(block);
                }
            }
        }
        block.getRootBlock().layoutChain();
        updatePaneSize();
        return block;
    }

    public BlockView findBlockByString(String blockId) {
        try {
            return blockIndex.get(Integer.valueOf(blockId));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public final void initActiveBlock() {
        if (this.activeBlock == null) this.activeBlock = new BaseBlockView(this.context, " ", true);
        this.activeBlock.setBlockSize(10.0F, 10.0F, false);
        addView((View) this.activeBlock);
        hideActiveBlock();
    }

    public void computeSnapPoints(BlockView blockView) {
        boolean hasEmptySubstack;
        boolean hasEndCap = (blockView.getLastInChain()).hasEndCap;
        if (blockView.hasSubstack() && -1 == blockView.subStack1) {
            hasEmptySubstack = true;
        } else {
            hasEmptySubstack = false;
        }
        boolean isParameter = blockView.isParameter;
        buildSnapPoints(
                blockView.getTag().toString(),
                hasEndCap,
                hasEmptySubstack,
                isParameter,
                blockView.getHeight(),
                blockView.getBlockHeight());
        this.currentSnapPoint = null;
    }

    public boolean expandParentsOf(BlockView block) {
        if (block.getVisibility() == View.VISIBLE) return false;
        ArrayList<BlockView> path = new ArrayList<>();
        for (BlockView child = block; child.parentBlock != null; child = child.parentBlock) {
            if (path.contains(child)) return false;
            path.add(child);
        }
        boolean expanded = false;
        for (int i = path.size() - 1; i >= 0; i--) {
            BlockView child = path.get(i);
            BlockView parent = child.parentBlock;
            int id = (Integer) child.getTag();
            if (parent.subStack1 == id && parent.collapsed) {
                parent.setCollapsed(false);
                expanded = true;
            } else if (parent.subStack2 == id && parent.collapsed2) {
                parent.setCollapsed2(false);
                expanded = true;
            }
        }
        if (expanded) updatePaneSize();
        return expanded;
    }

    public void setBlockTreeVisibility(BlockView blockView, int position) {
        var visited = new HashSet<Integer>();
        while (blockView != null) {
            Integer tag = (Integer) blockView.getTag();
            if (!visited.add(tag)) break;
            blockView.setVisibility(position);
            for (View view : blockView.childViews) {
                if (view instanceof BlockView) setBlockTreeVisibility((BlockView) view, position);
            }
            if (blockView.hasSubstack()) {
                int subStackId = blockView.subStack1;
                if (subStackId != -1
                        && !visited.contains(subStackId)
                        && !(position == View.VISIBLE && blockView.collapsed)) {
                    BlockView sub = blockIndex.get(subStackId);
                    if (sub != null) setBlockTreeVisibility(sub, position);
                }
            }
            if (blockView.hasDoubleSubstack()) {
                int subStackId = blockView.subStack2;
                if (subStackId != -1
                        && !visited.contains(subStackId)
                        && !(position == View.VISIBLE && blockView.collapsed2)) {
                    BlockView sub = blockIndex.get(subStackId);
                    if (sub != null) setBlockTreeVisibility(sub, position);
                }
            }
            int nextBlockId = blockView.nextBlock;
            if (nextBlockId != -1) {
                blockView = blockIndex.get(nextBlockId);
            } else {
                blockView = null;
            }
        }
    }

    public final void collectParameterSnapPoints(BlockView blockView, String excludeBlockId) {
        var visited = new HashSet<Integer>();
        while (blockView != null) {
            Integer tag = (Integer) blockView.getTag();
            if (!visited.add(tag)) break;
            if (!blockView.isDefinitionBlock)
                for (int b = 0; b < blockView.childViews.size(); b++) {
                    View view = blockView.childViews.get(b);
                    boolean isBlockView = view instanceof BlockView;
                    if ((isBlockView || view instanceof FieldBlockView)
                            && (!isBlockView || !view.getTag().toString().equals(excludeBlockId))) {
                        int[] intValues = new int[2];
                        view.getLocationOnScreen(intValues);
                        addSnapPoint(intValues, view, 0);
                        if (isBlockView)
                            collectParameterSnapPoints((BlockView) view, excludeBlockId);
                    }
                }
            int traverseId = blockView.subStack1;
            if (traverseId != -1 && !visited.contains(traverseId)) {
                BlockView sub = blockIndex.get(traverseId);
                if (sub != null) collectParameterSnapPoints(sub, excludeBlockId);
            }
            traverseId = blockView.subStack2;
            if (traverseId != -1 && !visited.contains(traverseId)) {
                BlockView sub = blockIndex.get(traverseId);
                if (sub != null) collectParameterSnapPoints(sub, excludeBlockId);
            }
            traverseId = blockView.nextBlock;
            if (traverseId != -1) {
                blockView = blockIndex.get(traverseId);
            } else {
                blockView = null;
            }
        }
    }

    public void computeSnapPointsForBlocks(BlockView blockView, ArrayList<BlockBean> list) {
        if (list.size() <= 0) {
            computeSnapPoints(blockView);
            return;
        }
        BlockBean first = list.get(0);
        BlockBean last = list.get(list.size() - 1);
        String firstType = first.type;
        boolean isArgType =
                "b".equals(firstType)
                        || "s".equals(firstType)
                        || "d".equals(firstType)
                        || "v".equals(firstType)
                        || "p".equals(firstType)
                        || "l".equals(firstType)
                        || "a".equals(firstType);
        boolean endsWithF = "f".equals(last.type);
        boolean hasEmptySubStack =
                ("c".equals(first.type) || "e".equals(first.type)) && first.subStack1 <= 0;
        buildSnapPoints(
                first.id,
                endsWithF,
                hasEmptySubStack,
                isArgType,
                blockView.getHeight(),
                blockView.getBlockHeight());
        this.currentSnapPoint = null;
    }

    public final void collectSnapPoints(BlockView blockView, boolean enabled) {
        var visited = new HashSet<Integer>();
        while (blockView != null && blockView.getVisibility() != View.GONE) {
            Integer tag = (Integer) blockView.getTag();
            if (!visited.add(tag)) break;
            if (!blockView.hasEndCap && (!enabled || -1 == blockView.nextBlock)) {
                int[] intValues = new int[2];
                blockView.getLocationOnScreen(intValues);
                intValues[1] = intValues[1] + blockView.getContentBottom();
                addSnapPoint(intValues, blockView, SNAP_AFTER);
            }
            if (blockView.hasSubstack()
                    && !blockView.collapsed
                    && (!enabled || blockView.subStack1 == -1)) {
                int[] intValues = new int[2];
                blockView.getLocationOnScreen(intValues);
                intValues[0] = intValues[0] + ((BaseBlockView) blockView).cornerRadius;
                intValues[1] = intValues[1] + blockView.getBlockHeight();
                addSnapPoint(intValues, blockView, SNAP_FIRST_BRANCH);
            }
            if (blockView.hasDoubleSubstack()
                    && !blockView.collapsed2
                    && (!enabled || blockView.subStack2 == -1)) {
                int[] intValues = new int[2];
                blockView.getLocationOnScreen(intValues);
                intValues[0] = intValues[0] + ((BaseBlockView) blockView).cornerRadius;
                intValues[1] = intValues[1] + blockView.getSubstackBottom();
                addSnapPoint(intValues, blockView, SNAP_SECOND_BRANCH);
            }
            int traverseId = blockView.subStack1;
            if (traverseId != -1 && !blockView.collapsed && !visited.contains(traverseId)) {
                BlockView sub = blockIndex.get(traverseId);
                if (sub != null) collectSnapPoints(sub, enabled);
            }
            traverseId = blockView.subStack2;
            if (traverseId != -1 && !blockView.collapsed2 && !visited.contains(traverseId)) {
                BlockView sub = blockIndex.get(traverseId);
                if (sub != null) collectSnapPoints(sub, enabled);
            }
            traverseId = blockView.nextBlock;
            if (traverseId != -1) {
                blockView = blockIndex.get(traverseId);
                continue;
            }
            break;
        }
    }

    public final void init(Context context) {
        this.context = context;
        initActiveBlock();
    }

    public void removeBlocks(List<BlockBean> blocks) {
        var removed = new LinkedHashSet<BlockView>();
        for (BlockBean bean : blocks) {
            BlockView block = findBlockByString(bean.id);
            if (block != null && block != dragBlock) removed.add(block);
        }
        for (BlockView block : removed) {
            if (!removed.contains(block.parentBlock)) detachFromParent(block);
            removeView(block);
        }
        // Undoing a wrapper or an insertion above a loose stack leaves that stack on the canvas.
        for (BlockView block : blockIndex.values()) {
            if (removed.contains(block.parentBlock)) block.parentBlock = null;
        }
    }

    public void createHeaderBlock(String headerSpec, String opCode) {
        this.dragBlock = new BlockView(getContext(), 0, headerSpec, "h", opCode);
        BlockView rs = this.dragBlock;
        rs.blockPane = this;
        addView((View) rs);
        float padding = ViewUtil.dpToPx(getContext(), 1.0F);
        rs = this.dragBlock;
        padding *= 8.0F;
        rs.setX(padding);
        this.dragBlock.setY(padding);
        this.dragBlock.post(
                () -> {
                    this.dragBlock.layoutChain();
                    updatePaneSize();
                });
    }

    public void buildSnapPoints(
            String excludeBlockId,
            boolean endsWithF,
            boolean hasEmptySubStack,
            boolean isArgType,
            int height,
            int headerHeight) {
        blockSnapPoints.clear();
        int gap = (int) (densityScale * 3.0F);
        for (int i = 0; i < getChildCount(); i++) {
            if (!(getChildAt(i) instanceof BlockView block)
                    || block.getVisibility() == View.GONE
                    || block.parentBlock != null) continue;
            if (isArgType) {
                collectParameterSnapPoints(block, excludeBlockId);
                continue;
            }
            if (block.isParameter) continue;
            if (!block.isDefinitionBlock && !endsWithF) {
                int[] point = new int[2];
                block.getLocationOnScreen(point);
                point[1] -= height + gap;
                addSnapPoint(point, block, SNAP_ABOVE);
            }
            if (!block.isDefinitionBlock && hasEmptySubStack) {
                int[] point = new int[2];
                block.getLocationOnScreen(point);
                point[0] -= block.cornerRadius;
                point[1] -= headerHeight + gap;
                addSnapPoint(point, block, SNAP_WRAP);
            }
            collectSnapPoints(block, endsWithF && !hasEmptySubStack);
        }
    }

    public final void addSnapPoint(int[] values, View view, int position) {
        this.blockSnapPoints.add(new Object[] {values, view, Integer.valueOf(position)});
    }

    public final boolean isCompatibleBlock(BlockView blockView, View view) {
        if (!blockView.isParameter) return true;
        if (view instanceof BaseBlockView) {
            if (((BaseBlockView) view).componentType.equals("!")) return true;
            ClassInfo gx1 = blockView.getClassInfo();
            if (gx1 == null) return false;
            ClassInfo gx2 = ((BaseBlockView) view).getClassInfo();
            if (gx2 == null) return false;
            if (gx1.isAssignableFrom(gx2)) return true;
            if (view instanceof BlockView
                    && gx1.matchesType(
                            ComponentTypeMapper.getInternalTypeName(
                                    ((BlockView) view).componentTypeStr))) return true;
        }
        return false;
    }

    public void ensureBottomSpace(int height) {
        if (height <= bottomSpace) return;
        bottomSpace = height;
        updatePaneSize();
    }

    public void updatePaneSize() {
        ViewGroup.LayoutParams lp = getLayoutParams();
        int maxWidth = lp.width;
        int maxHeight = lp.height;
        for (int i = 0; i < getChildCount(); i++) {
            if (!(getChildAt(i) instanceof BlockView block) || block.parentBlock != null) continue;
            maxWidth = Math.max(maxWidth, (int) (block.getX() + block.getWidthSum()) + 150);
            maxHeight =
                    Math.max(maxHeight, (int) (block.getY() + block.getHeightSum()) + bottomSpace);
        }
        if (lp.width != maxWidth || lp.height != maxHeight) {
            lp.width = maxWidth;
            lp.height = maxHeight;
            requestLayout();
        }
    }

    public void removeBlockTree(BlockView blockView) {
        detachFromParent(blockView);
        for (BlockView child : blockView.getAllChildren()) removeView(child);
    }

    public Object[] findNearestSnapPoint(BlockView block, int x, int y) {
        int limit = block.isParameter ? 40 : 60;
        Object[] nearest = null;
        for (Object[] snap : blockSnapPoints) {
            int[] point = (int[]) snap[0];
            int distance = Math.abs((x - point[0]) / 2) + Math.abs(y - point[1]);
            if (distance < limit && isCompatibleBlock(block, (View) snap[1])) {
                nearest = snap;
                limit = distance;
            }
        }
        return nearest;
    }

    public void clearSnapState() {
        hideActiveBlock();
        blockSnapPoints.clear();
        currentSnapPoint = null;
    }

    public void detachFromParent(BlockView blockView) {
        BlockView parent = blockView.parentBlock;
        if (parent == null) return;
        parent.detachBlock(blockView);
        blockView.parentBlock = null;
    }

    public void updateDragPreview(BlockView block, int x, int y) {
        getLocationOnScreen(locationBuffer);
        currentSnapPoint = findNearestSnapPoint(block, x, y);
        if (currentSnapPoint == null) {
            hideActiveBlock();
            return;
        }
        int[] point = (int[]) currentSnapPoint[0];
        BaseBlockView target = (BaseBlockView) currentSnapPoint[1];
        activeBlock.setX(point[0] - locationBuffer[0]);
        activeBlock.setY(point[1] - locationBuffer[1]);
        activeBlock.bringToFront();
        activeBlock.setVisibility(View.VISIBLE);
        if (block.isParameter) {
            activeBlock.copyBlockDimensions(target, true, false, 0);
        } else {
            int edge = (int) currentSnapPoint[2];
            int height = edge == SNAP_WRAP ? ((BlockView) target).getHeightSum() : 0;
            activeBlock.copyBlockDimensions(
                    block, false, edge != SNAP_ABOVE && edge != SNAP_WRAP, height);
        }
    }

    public void hideActiveBlock() {
        this.activeBlock.setVisibility(View.GONE);
    }

    public int getAddTargetId() {
        if (currentSnapPoint == null) return -1;
        int edge = (int) currentSnapPoint[2];
        if (edge == SNAP_ABOVE || edge == SNAP_WRAP) return -1;
        BaseBlockView target = (BaseBlockView) currentSnapPoint[1];
        BlockView parent =
                target instanceof BlockView block && !block.isParameter
                        ? block
                        : target.parentBlock;
        return parent == null ? -1 : (int) parent.getTag();
    }

    public static ArrayList<BlockBean> snapshot(List<BlockView> views) {
        var blocks = new ArrayList<BlockBean>(views.size());
        for (BlockView block : views) blocks.add(block.getBean());
        return blocks;
    }

    public ArrayList<BlockBean> getBlocks() {
        BlockView first = blockIndex.get(dragBlock.nextBlock);
        return first == null ? new ArrayList<>() : snapshot(first.getAllChildren());
    }

    public ArrayList<BlockBean> getCanvasBlocks() {
        return snapshot(canvasBlocks());
    }

    private ArrayList<BlockView> canvasBlocks() {
        var blocks = new ArrayList<BlockView>();
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof BlockView block && block != dragBlock) {
                blocks.add(block);
            }
        }
        return blocks;
    }

    public void renameVariable(BlockVariable variable, String newName) {
        var roots = new LinkedHashSet<BlockView>();
        // Laying out a block can reorder the pane's children.
        for (BlockView block : canvasBlocks()) {
            BlockBean bean = block.getBean();
            if (!variable.renameIn(bean, newName)) continue;
            if (!bean.spec.equals(block.spec)) {
                block.setSpec(bean.spec);
            } else {
                for (int j = 0; j < bean.parameters.size(); j++) {
                    if (block.childViews.get(j) instanceof FieldBlockView field
                            && !bean.parameters.get(j).equals(field.getArgValue().toString())) {
                        field.setArgValue(bean.parameters.get(j));
                    }
                }
            }
            block.recalculateToRoot();
            roots.add(block.getRootBlock());
        }
        if (roots.isEmpty()) return;
        for (BlockView root : roots) root.layoutChain();
        updatePaneSize();
    }

    public BlockView getRoot() {
        return this.dragBlock;
    }

    public ArrayList<BlockView> searchBlocks(String query) {
        ArrayList<BlockView> matches = new ArrayList<>();
        if (query == null || query.isEmpty()) return matches;
        String lowerQuery = query.toLowerCase(Locale.ROOT);
        for (BlockView blockView : blockIndex.values()) {
            if (blockView.isDefinitionBlock) continue;
            if (blockView.matchesSearchQuery(lowerQuery)) {
                matches.add(blockView);
            }
        }
        return matches;
    }

    public void highlightSearchResults(List<BlockView> matches) {
        var found = new HashSet<>(matches);
        for (BlockView block : blockIndex.values()) {
            if (!block.isDefinitionBlock) block.setAlpha(found.contains(block) ? 1f : 0.25f);
        }
    }

    public void clearSearchHighlight() {
        for (BlockView blockView : blockIndex.values()) {
            blockView.setAlpha(1.0f);
        }
    }
}
