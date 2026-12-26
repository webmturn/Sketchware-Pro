package pro.sketchware.core.project;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Predicate;
import pro.sketchware.beans.HistoryViewBean;
import pro.sketchware.beans.ViewBean;

public class ViewHistoryManager {
    public static volatile ViewHistoryManager instance;

    /** Maximum number of undo/redo steps retained per layout file. */
    public static int MAX_HISTORY_STEPS = 50;

    public Map<String, Integer> positionMap;

    public Map<String, ArrayList<HistoryViewBean>> historyMap;

    public String scId;

    public ViewHistoryManager(String scId) {
        this.scId = scId;
        historyMap = new HashMap<>();
        positionMap = new HashMap<>();
    }

    public static synchronized void clearInstance() {
        instance = null;
    }

    static ViewHistoryManager forProject(String scId) {
        var current = instance;
        return current != null && current.scId.equals(scId) ? current : null;
    }

    public static synchronized ViewHistoryManager getInstance(String scId) {
        if (forProject(scId) == null) instance = new ViewHistoryManager(scId);
        return instance;
    }

    public static void discardHistory(String scId, String layoutFileName) {
        var current = forProject(scId);
        if (current == null) return;
        current.historyMap.remove(layoutFileName);
        current.positionMap.remove(layoutFileName);
    }

    public final void trimFutureHistory(String layoutFileName) {
        if (!positionMap.containsKey(layoutFileName)) return;
        ArrayList historyEntries = historyMap.get(layoutFileName);
        int position = positionMap.getOrDefault(layoutFileName, 0);
        if (historyEntries == null) return;
        for (int j = historyEntries.size(); j > position; j--) historyEntries.remove(j - 1);
    }

    public final void addHistoryEntry(String layoutFileName, HistoryViewBean historyViewBean) {
        if (!historyMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        ArrayList<HistoryViewBean> entries = historyMap.get(layoutFileName);
        if (entries == null) return;
        entries.add(historyViewBean);
        if (entries.size() > MAX_HISTORY_STEPS) {
            entries.remove(0);
        } else {
            incrementPosition(layoutFileName);
        }
    }

    public void recordAdd(String layoutFileName, ViewBean viewBean) {
        ArrayList<ViewBean> views = new ArrayList<>();
        views.add(viewBean);
        recordAddMultiple(layoutFileName, views);
    }

    public void recordUpdate(
            String layoutFileName,
            ViewBean prevViewData,
            ViewBean currentViewData,
            RemovedViewLogic rowLogic) {
        if (prevViewData.isEqual(currentViewData)) return;
        HistoryViewBean historyViewBean = new HistoryViewBean();
        historyViewBean.actionUpdate(prevViewData, currentViewData, rowLogic);
        if (!historyMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        trimFutureHistory(layoutFileName);
        addHistoryEntry(layoutFileName, historyViewBean);
    }

    public void recordAddMultiple(String layoutFileName, ArrayList<ViewBean> viewBeans) {
        HistoryViewBean historyViewBean = new HistoryViewBean();
        historyViewBean.actionAdd(viewBeans);
        if (!historyMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        trimFutureHistory(layoutFileName);
        addHistoryEntry(layoutFileName, historyViewBean);
    }

    public final void decrementPosition(String layoutFileName) {
        if (!positionMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        int position = positionMap.getOrDefault(layoutFileName, 0);
        if (position == 0) return;
        positionMap.put(layoutFileName, Integer.valueOf(position - 1));
    }

    public void recordMove(String layoutFileName, ViewBean viewBean) {
        HistoryViewBean historyViewBean = new HistoryViewBean();
        historyViewBean.actionMove(viewBean);
        if (!historyMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        trimFutureHistory(layoutFileName);
        addHistoryEntry(layoutFileName, historyViewBean);
    }

    public void recordRemove(
            String layoutFileName, ArrayList<ViewBean> viewBeans, RemovedViewLogic removedLogic) {
        HistoryViewBean historyViewBean = new HistoryViewBean();
        historyViewBean.actionRemove(viewBeans, removedLogic);
        if (!historyMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        trimFutureHistory(layoutFileName);
        addHistoryEntry(layoutFileName, historyViewBean);
    }

    public final void incrementPosition(String layoutFileName) {
        if (!positionMap.containsKey(layoutFileName)) initHistory(layoutFileName);
        int position = positionMap.getOrDefault(layoutFileName, 0);
        positionMap.put(layoutFileName, Integer.valueOf(position + 1));
    }

    public void initHistory(String layoutFileName) {
        historyMap.put(layoutFileName, new ArrayList<>());
        positionMap.put(layoutFileName, Integer.valueOf(0));
    }

    public boolean canRedo(String layoutFileName) {
        if (!positionMap.containsKey(layoutFileName)) return false;
        ArrayList<HistoryViewBean> entries = historyMap.get(layoutFileName);
        return entries != null && positionMap.getOrDefault(layoutFileName, 0) < entries.size();
    }

    public boolean canUndo(String layoutFileName) {
        return positionMap.getOrDefault(layoutFileName, 0) > 0;
    }

    public HistoryViewBean redo(String layoutFileName) {
        if (!canRedo(layoutFileName)) return null;
        int position = positionMap.getOrDefault(layoutFileName, 0);
        incrementPosition(layoutFileName);
        ArrayList<HistoryViewBean> entries = historyMap.get(layoutFileName);
        if (entries == null || position >= entries.size()) return null;
        return entries.get(position).clone();
    }

    public HistoryViewBean undo(String layoutFileName) {
        if (!canUndo(layoutFileName)) return null;
        int position = positionMap.getOrDefault(layoutFileName, 0);
        decrementPosition(layoutFileName);
        ArrayList<HistoryViewBean> entries = historyMap.get(layoutFileName);
        if (entries == null || position - 1 < 0) return null;
        return entries.get(position - 1).clone();
    }

    // A list may use a different row now, but undo can bring back its previous handler.
    void renameRowViews(String layout, Map<String, String> names) {
        for (var entries : historyMap.values()) {
            for (var entry : entries) {
                var logic = entry.getRemovedLogic();
                if (logic != null) logic.renameRowViews(layout, names);
            }
        }
    }

    void discardInvalidRows(ProjectFileManager files) {
        Predicate<ViewBean> missingRow =
                view -> ViewReferences.hasCustomView(view) && !files.hasRowLayout(view.customView);
        var layouts = historyMap.entrySet().iterator();
        while (layouts.hasNext()) {
            var layout = layouts.next();
            if (layout.getValue().stream().anyMatch(step -> step.containsView(missingRow))) {
                // One step can change both the row and the list ID. Older steps depend on that ID.
                positionMap.remove(layout.getKey());
                layouts.remove();
            }
        }
    }
}
