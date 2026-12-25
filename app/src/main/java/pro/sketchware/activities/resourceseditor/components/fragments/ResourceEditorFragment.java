package pro.sketchware.activities.resourceseditor.components.fragments;

import androidx.fragment.app.Fragment;
import java.io.IOException;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import pro.sketchware.activities.resourceseditor.ResourceEditorDraftState;
import pro.sketchware.activities.resourceseditor.ResourceEditorSaveResult;
import pro.sketchware.activities.resourceseditor.ResourceXmlWriter;
import pro.sketchware.activities.resourceseditor.ResourcesEditorActivity;
import pro.sketchware.util.LogUtil;

/** Tracks edits separately from whether the latest draft has already been protected. */
public abstract class ResourceEditorFragment extends Fragment
        implements ResourceEditorDraftState.Owner {
    public boolean hasUnsavedChanges;
    private long revision;

    public final void markDraftChanged() {
        invalidateDraftSnapshot(null);
        advanceDraftRevision();
    }

    /** All mutations in this edit belong to this model; notes are always captured separately. */
    public final void markDraftChanged(Object changedModel) {
        invalidateDraftSnapshot(changedModel);
        advanceDraftRevision();
    }

    protected void invalidateDraftSnapshot(Object changedModel) {}

    private void advanceDraftRevision() {
        hasUnsavedChanges = true;
        revision++;
        onDraftChanged(revision);
        notifyDraftChanged();
    }

    protected void onDraftChanged(long revision) {}

    protected final void markDraftClean() {
        if (!hasUnsavedChanges) return;
        hasUnsavedChanges = false;
        revision++;
        notifyDraftChanged();
    }

    private void notifyDraftChanged() {
        if (getActivity() instanceof ResourcesEditorActivity activity)
            activity.onResourceDraftChanged();
    }

    @Override
    public final long draftRevision() {
        return revision;
    }

    @Override
    public final boolean hasDraftChanges() {
        return hasUnsavedChanges;
    }

    public final void restoreDraftRevision(long revision) {
        this.revision = revision;
    }

    // Equal rows can have different XML comments. A merge retains the actual row objects.
    static <T> HashMap<Integer, String> rebuildNotesMap(
            List<T> existingItems,
            Map<Integer, String> existingNotes,
            List<T> importedItems,
            Map<Integer, String> importedNotes,
            List<T> finalItems) {
        var existingIndexes = indexByIdentity(existingItems);
        var importedIndexes = indexByIdentity(importedItems);
        HashMap<Integer, String> notes = new HashMap<>();
        for (int i = 0; i < finalItems.size(); i++) {
            T item = finalItems.get(i);
            Integer imported = importedIndexes.get(item);
            if (imported != null && importedNotes.containsKey(imported)) {
                notes.put(i, importedNotes.get(imported));
                continue;
            }
            Integer existing = existingIndexes.get(item);
            if (existing != null && existingNotes.containsKey(existing)) {
                notes.put(i, existingNotes.get(existing));
            }
        }
        return notes;
    }

    private static <T> IdentityHashMap<T, Integer> indexByIdentity(List<T> items) {
        IdentityHashMap<T, Integer> indices = new IdentityHashMap<>(items.size());
        for (int i = 0; i < items.size(); i++) {
            indices.put(items.get(i), i);
        }
        return indices;
    }

    /** Exact XML bytes for this page; the XML-only path hashes these before writing. */
    public abstract String renderXml();

    /** Destination used by this page's save path. */
    public abstract String resourcePath();

    public final ResourceEditorSaveResult.XmlWrite writePreparedXml(String path, String xml) {
        return writeResourceXml(path, xml);
    }

    protected final ResourceEditorSaveResult.XmlWrite writeResourceXml(String path, String xml) {
        try {
            ResourcesEditorActivity activity =
                    getActivity() instanceof ResourcesEditorActivity editor ? editor : null;
            String legacyToken =
                    activity == null ? null : activity.prepareResourceXmlWrite(this, xml);
            ResourceXmlWriter.write(path, xml);
            if (activity != null) activity.confirmResourceXmlWrite(this, legacyToken);
            markDraftClean();
            return ResourceEditorSaveResult.XmlWrite.SAVED;
        } catch (IOException | RuntimeException failure) {
            LogUtil.e("ResourceEditor", "Unable to save resource XML: " + path, failure);
            return ResourceEditorSaveResult.XmlWrite.FAILED;
        }
    }
}
