package pro.sketchware.activities.editor.manage;

import android.widget.CompoundButton;
import com.google.android.material.textfield.TextInputLayout;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.validation.ResourceNameValidator;
import pro.sketchware.util.SketchToast;

public final class CollectionImportNames {
    private final List<ProjectResourceBean> items;
    private final ResourceNameValidator validator;
    private final CompoundButton numbered;
    private ProjectResourceBean current;

    public CollectionImportNames(
            TextInputLayout input,
            CompoundButton numbered,
            List<ProjectResourceBean> project,
            List<ProjectResourceBean> items) {
        this.items = items;
        this.numbered = numbered;
        var names = new HashSet<String>();
        names.add("app_icon");
        for (var resource : project) names.add(resource.resName);
        validator =
                new ResourceNameValidator(
                        input.getContext(), input, BlockConstants.RESERVED_KEYWORDS, names);
        for (var item : items) {
            item.resName = item.resName == null ? "" : item.resName.trim();
        }
        checkNames();
        items.sort(Comparator.comparing(item -> !item.isDuplicateCollection));
        numbered.setOnCheckedChangeListener(
                (button, checked) -> validator.setNumberedCount(checked ? items.size() : 0));
        select(0);
    }

    private void checkNames() {
        var seen = new HashMap<String, ProjectResourceBean>();
        for (var item : items) {
            var previous = seen.put(item.resName, item);
            item.isDuplicateCollection = previous != null || !validator.isAvailable(item.resName);
            if (previous != null) previous.isDuplicateCollection = true;
        }
    }

    public void select(int position) {
        current = items.get(position);
        updateOtherNames();
        validator.setText(current.resName);
    }

    private void updateOtherNames() {
        var others = new HashSet<String>();
        for (var item : items) {
            if (item != current) others.add(item.resName);
        }
        validator.setSelectedNames(others);
    }

    public boolean rename() {
        if (!validator.isValid()) {
            validator.setText(current.resName);
            return false;
        }
        String name = validator.getText();
        if (numbered.isChecked()) {
            for (int i = 0; i < items.size(); i++) {
                var item = items.get(i);
                item.resName = name + "_" + (i + 1);
            }
            updateOtherNames();
        } else {
            current.resName = name;
        }
        checkNames();
        return true;
    }

    public void showInitialStatus() {
        var context = numbered.getContext();
        if (items.get(0).isDuplicateCollection) {
            SketchToast.warning(
                            context,
                            context.getString(
                                    R.string.design_manager_message_collection_name_conflict),
                            SketchToast.TOAST_WARNING)
                    .show();
        } else {
            SketchToast.toast(
                            context,
                            context.getString(
                                    R.string.design_manager_message_collection_name_no_conflict),
                            SketchToast.TOAST_NORMAL)
                    .show();
        }
    }

    public boolean hasConflicts() {
        var conflicts = new ArrayList<String>();
        for (var item : items) {
            if (item.isDuplicateCollection) conflicts.add(item.resName);
        }
        if (conflicts.isEmpty()) return false;
        var context = numbered.getContext();
        SketchToast.toast(
                        context,
                        context.getString(R.string.common_message_name_unavailable)
                                + "\n["
                                + String.join(", ", conflicts)
                                + "]",
                        SketchToast.TOAST_WARNING)
                .show();
        return true;
    }
}
