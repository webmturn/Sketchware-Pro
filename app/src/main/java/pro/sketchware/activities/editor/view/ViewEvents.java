package pro.sketchware.activities.editor.view;

import android.content.Context;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.color.MaterialColors;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.HashSet;
import pro.sketchware.R;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.callback.EventSelectedCallback;
import pro.sketchware.core.codegen.EventRegistry;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ViewReferences;
import pro.sketchware.databinding.EventGridItemBinding;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.ViewUtil;

public class ViewEvents extends LinearLayout {
    private final ArrayList<EventBean> events = new ArrayList<>();
    private final EventAdapter eventAdapter = new EventAdapter();

    private String sc_id;
    private String javaName;
    private int eventType;
    private EventSelectedCallback onEventClickListener;

    public ViewEvents(Context context) {
        this(context, null);
    }

    public ViewEvents(Context context, AttributeSet attrs) {
        super(context, attrs);
        initialize(context);
    }

    private void initialize(Context context) {
        ViewUtil.inflateLayoutInto(context, this, R.layout.view_events);
        RecyclerView eventsList = findViewById(R.id.list_events);
        eventsList.setHasFixedSize(true);
        eventsList.setAdapter(eventAdapter);
        eventsList.setItemAnimator(new DefaultItemAnimator());
    }

    public void setOnEventClickListener(EventSelectedCallback listener) {
        onEventClickListener = listener;
    }

    boolean bindLayout(String sc_id, ProjectFileBean layout) {
        this.sc_id = sc_id;
        var owner = ProjectDataManager.getFileManager(sc_id).getActivityForLayout(layout);
        javaName = owner == null ? null : owner.getJavaName();
        eventType = layout.getViewEventType();
        events.clear();
        eventAdapter.notifyDataSetChanged();
        return owner != null;
    }

    void setData(ViewBean viewBean) {
        if (javaName == null) return;
        events.clear();
        var selected = new HashSet<String>();
        for (EventBean event :
                ProjectDataManager.getProjectDataManager(sc_id).getEvents(javaName)) {
            if (event.eventType == eventType && viewBean.id.equals(event.targetId)) {
                selected.add(event.eventName);
            }
        }
        for (String name : EventRegistry.getEventsForClass(viewBean.getClassInfo())) {
            if ("onBindCustomView".equals(name) && !ViewReferences.hasCustomView(viewBean))
                continue;
            var event = new EventBean(eventType, viewBean.type, viewBean.id, name);
            event.isSelected = selected.contains(name);
            events.add(event);
        }
        eventAdapter.notifyDataSetChanged();
    }

    private void createEvent(int position) {
        EventBean event = events.get(position);
        if (!event.isSelected) {
            event.isSelected = true;
            ProjectDataManager.getProjectDataManager(sc_id).addEventBean(javaName, event);
            eventAdapter.notifyItemChanged(position);
            SketchToast.toast(
                            getContext(),
                            R.string.event_message_new_event,
                            SketchToast.TOAST_NORMAL)
                    .show();
        }
        if (onEventClickListener != null) onEventClickListener.onEventSelected(event);
    }

    private void confirmDelete(EventBean event) {
        String file = javaName;
        new MaterialAlertDialogBuilder(getContext())
                .setIcon(R.drawable.delete_96)
                .setTitle(R.string.dialog_title_confirm_delete)
                .setMessage(R.string.dialog_msg_delete_event_confirm)
                .setPositiveButton(
                        R.string.common_word_delete,
                        (dialog, which) -> {
                            ProjectDataManager.getProjectDataManager(sc_id)
                                    .removeEvent(file, event);
                            event.isSelected = false;
                            int position = events.indexOf(event);
                            if (position >= 0) eventAdapter.notifyItemChanged(position);
                            SketchToast.toast(
                                            getContext(),
                                            R.string.common_message_complete_delete,
                                            SketchToast.TOAST_NORMAL)
                                    .show();
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private class EventAdapter extends RecyclerView.Adapter<EventAdapter.ViewHolder> {
        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            EventBean eventBean = events.get(position);
            holder.bind(eventBean);
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            LayoutInflater inflater = LayoutInflater.from(parent.getContext());
            EventGridItemBinding binding = EventGridItemBinding.inflate(inflater, parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public int getItemCount() {
            return events.size();
        }

        private class ViewHolder extends RecyclerView.ViewHolder {
            public final EventGridItemBinding binding;

            public ViewHolder(EventGridItemBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }

            public void bind(EventBean event) {
                binding.container.setOnClickListener(
                        v -> {
                            int pos = getBindingAdapterPosition();
                            if (pos != RecyclerView.NO_POSITION) createEvent(pos);
                        });
                binding.container.setOnLongClickListener(
                        v -> {
                            if (!event.isSelected
                                    || getBindingAdapterPosition() == RecyclerView.NO_POSITION)
                                return false;
                            confirmDelete(event);
                            return true;
                        });
                binding.imgIcon.setImageResource(
                        EventRegistry.getEventIconResource(event.eventName));
                binding.tvTitle.setText(EventRegistry.getEventName(event.eventName));
                int color =
                        MaterialColors.getColor(
                                binding.tvTitle,
                                event.isSelected
                                        ? com.google.android.material.R.attr.colorOnSurface
                                        : com.google.android.material.R.attr.colorOutline);
                binding.tvTitle.setTextColor(color);
                binding.imgIcon.setColorFilter(color);
                binding.imgUsedEvent.setVisibility(event.isSelected ? View.GONE : View.VISIBLE);
            }
        }
    }
}
