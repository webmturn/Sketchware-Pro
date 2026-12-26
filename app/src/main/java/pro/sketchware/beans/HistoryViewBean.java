package pro.sketchware.beans;

import androidx.annotation.NonNull;
import java.util.ArrayList;
import java.util.function.Predicate;
import pro.sketchware.core.project.RemovedViewLogic;
import pro.sketchware.util.format.ReflectiveToString;

public class HistoryViewBean extends ReflectiveToString {
    public static final int ACTION_TYPE_ADD = 0;
    public static final int ACTION_TYPE_MOVE = 3;
    public static final int ACTION_TYPE_REMOVE = 2;
    public static final int ACTION_TYPE_UPDATE = 1;
    public static final int ACTION_TYPE_OVERRIDE = 4;
    public int actionType;
    public ArrayList<ViewBean> addedData;
    public ViewBean currentUpdateData;
    public ViewBean moveData;
    public ViewBean prevUpdateData;
    public ArrayList<ViewBean> removedData;
    private RemovedViewLogic removedLogic;

    private static ArrayList<ViewBean> copyViews(ArrayList<ViewBean> views) {
        var copy = new ArrayList<ViewBean>(views.size());
        for (ViewBean view : views) copy.add(view.clone());
        return copy;
    }

    public void actionAdd(ArrayList<ViewBean> views) {
        actionType = ACTION_TYPE_ADD;
        addedData = copyViews(views);
        removedLogic = new RemovedViewLogic();
    }

    public void actionMove(ViewBean viewBean) {
        actionType = ACTION_TYPE_MOVE;
        moveData = viewBean.clone();
    }

    public void actionRemove(ArrayList<ViewBean> views, RemovedViewLogic removedLogic) {
        actionType = ACTION_TYPE_REMOVE;
        this.removedLogic = removedLogic;
        removedData = copyViews(views);
    }

    public void actionUpdate(
            ViewBean prevViewBean, ViewBean currentViewBean, RemovedViewLogic rowLogic) {
        actionType = ACTION_TYPE_UPDATE;
        prevUpdateData = prevViewBean.clone();
        currentUpdateData = currentViewBean.clone();
        removedLogic = rowLogic;
    }

    public void actionOverride(ArrayList<ViewBean> addedBeans, ArrayList<ViewBean> removedBeans) {
        actionType = ACTION_TYPE_OVERRIDE;
        addedData = copyViews(addedBeans);
        removedData = copyViews(removedBeans);
        removedLogic = null;
    }

    public void copy(HistoryViewBean historyViewBean) {
        actionType = historyViewBean.actionType;
        // Undo and redo use separate clones but share the logic captured at removal time.
        removedLogic = historyViewBean.removedLogic;
        if (historyViewBean.prevUpdateData != null) {
            prevUpdateData = historyViewBean.prevUpdateData.clone();
        }
        if (historyViewBean.currentUpdateData != null) {
            currentUpdateData = historyViewBean.currentUpdateData.clone();
        }
        if (historyViewBean.moveData != null) {
            moveData = historyViewBean.moveData.clone();
        }
        if (historyViewBean.addedData != null) {
            addedData = copyViews(historyViewBean.addedData);
        }
        if (historyViewBean.removedData != null) {
            removedData = copyViews(historyViewBean.removedData);
        }
    }

    public int getActionType() {
        return actionType;
    }

    public ArrayList<ViewBean> getAddedData() {
        return addedData;
    }

    public ViewBean getCurrentUpdateData() {
        return currentUpdateData;
    }

    public ViewBean getMovedData() {
        return moveData;
    }

    public ViewBean getPrevUpdateData() {
        return prevUpdateData;
    }

    public ArrayList<ViewBean> getRemovedData() {
        return removedData;
    }

    public RemovedViewLogic getRemovedLogic() {
        return removedLogic;
    }

    public boolean containsView(Predicate<ViewBean> matches) {
        return (prevUpdateData != null && matches.test(prevUpdateData))
                || (currentUpdateData != null && matches.test(currentUpdateData))
                || (moveData != null && matches.test(moveData))
                || (addedData != null && addedData.stream().anyMatch(matches))
                || (removedData != null && removedData.stream().anyMatch(matches));
    }

    @Override
    @NonNull
    public HistoryViewBean clone() {
        HistoryViewBean historyViewBean = new HistoryViewBean();
        historyViewBean.copy(this);
        return historyViewBean;
    }
}
