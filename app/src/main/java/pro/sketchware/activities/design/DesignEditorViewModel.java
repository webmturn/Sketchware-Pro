package pro.sketchware.activities.design;

import androidx.annotation.Nullable;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.core.project.ProjectFileManager;

/** Activity-scoped state shared by the design editor tabs. */
public final class DesignEditorViewModel extends ViewModel {

    private final MutableLiveData<ProjectFileBean> activeProjectFile = new MutableLiveData<>();
    private final MutableLiveData<ProjectFileBean> activeActivity = new MutableLiveData<>();

    public LiveData<ProjectFileBean> activeProjectFile() {
        return activeProjectFile;
    }

    @Nullable
    public ProjectFileBean getActiveProjectFile() {
        return activeProjectFile.getValue();
    }

    public LiveData<ProjectFileBean> activeActivity() {
        return activeActivity;
    }

    void selectProjectFile(ProjectFileManager files, @Nullable ProjectFileBean selected) {
        var layout = selected == null ? null : files.getFileByXmlName(selected.getXmlName());
        if (layout == null) layout = files.getFileByXmlName(ProjectFileBean.DEFAULT_XML_NAME);

        var owner = files.getActivityForLayout(layout);
        // A shared row layout has no events of its own. Keep the last open activity.
        if (owner == null && activeActivity.getValue() != null) {
            owner = files.getActivityByJavaName(activeActivity.getValue().getJavaName());
        }
        if (owner == null) owner = files.getActivityByJavaName(ProjectFileBean.DEFAULT_JAVA_NAME);
        activeProjectFile.setValue(layout);
        activeActivity.setValue(owner);
    }
}
