package pro.sketchware.activities.editor.event;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.makeblock.MoreBlockBuilderView;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.codegen.EventRegistry;
import pro.sketchware.core.codegen.LayoutGenerator;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ViewReferences;
import pro.sketchware.databinding.LogicPopupAddEventBinding;
import pro.sketchware.graphics.AnimationUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UI;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

public class AddEventActivity extends BaseAppCompatActivity implements View.OnClickListener {
    public static final String EXTRA_CATEGORY_INDEX = "category_index";

    private static final String PENDING_EVENTS = "pending_events";
    private static final int BACKGROUND_FADE_MS = 500;
    private static final int PREVIEW_DURATION_MS = 300;
    private static final float INACTIVE_ICON_SCALE = 0.8f;
    private static final float INACTIVE_ICON_ALPHA = 0.6f;
    private static final int INACTIVE_TAB_OFFSET_DP = 12;

    private final Map<EventCategory, List<EventBean>> categories =
            new EnumMap<>(EventCategory.class);
    private final ArrayList<EventBean> eventsToAdd = new ArrayList<>();
    private boolean isPreviewCollapsed;
    private EventCategory selectedCategory = EventCategory.ACTIVITY;
    private MoreBlockBuilderView moreBlockView;
    private String sc_id;
    private ProjectFileBean projectFile;
    private CategoryAdapter categoryAdapter;
    private EventAdapter eventAdapter;
    private EventsToAddAdapter eventsToAddAdapter;

    private LogicPopupAddEventBinding binding;

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(R.anim.ani_fade_in, R.anim.ani_fade_out);
    }

    private void toggleEventsPreview() {
        if (eventsToAdd.isEmpty() && !isPreviewCollapsed) {
            isPreviewCollapsed = true;
            AnimationUtil.collapseView(
                    binding.eventsPreview,
                    PREVIEW_DURATION_MS,
                    new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (isPreviewCollapsed) binding.eventsPreview.setVisibility(View.GONE);
                        }
                    });
        } else if (!eventsToAdd.isEmpty() && isPreviewCollapsed) {
            isPreviewCollapsed = false;
            AnimationUtil.expandView(binding.eventsPreview, PREVIEW_DURATION_MS, null);
        }
    }

    private void loadEvents() {
        for (var category : EventCategory.TABS) {
            categories.put(category, new ArrayList<>());
        }
        var projectDataManager = ProjectDataManager.getProjectDataManager(sc_id);
        String javaName = projectFile.getJavaName();
        String xmlName = projectFile.getXmlName();
        Set<String> existingActivityEvents = new HashSet<>();
        Set<String> existingViewEvents = new HashSet<>();
        Set<String> existingComponentEvents = new HashSet<>();
        for (EventBean event : projectDataManager.getEvents(javaName)) {
            switch (event.eventType) {
                case EventBean.EVENT_TYPE_ACTIVITY -> existingActivityEvents.add(event.eventName);
                case EventBean.EVENT_TYPE_VIEW, EventBean.EVENT_TYPE_DRAWER_VIEW ->
                        existingViewEvents.add(event.getEventKey());
                case EventBean.EVENT_TYPE_COMPONENT ->
                        existingComponentEvents.add(event.getEventKey());
            }
        }

        for (var activityEvent : EventRegistry.getAllActivityEvents()) {
            if (!existingActivityEvents.contains(activityEvent)) {
                categories
                        .get(EventCategory.ACTIVITY)
                        .add(
                                new EventBean(
                                        EventBean.EVENT_TYPE_ACTIVITY,
                                        0,
                                        activityEvent,
                                        activityEvent));
            }
        }
        collectViewEvents(
                projectDataManager.getViews(xmlName), EventCategory.VIEW, existingViewEvents);
        ArrayList<ComponentBean> components = projectDataManager.getComponents(javaName);
        if (components != null) {
            for (ComponentBean component : components) {
                for (String componentEvent :
                        EventRegistry.getComponentEventsForClass(component.getClassInfo())) {
                    boolean exists =
                            existingComponentEvents.contains(
                                    EventBean.getEventKey(
                                            EventBean.EVENT_TYPE_COMPONENT,
                                            component.componentId,
                                            componentEvent));
                    if (!exists) {
                        categories
                                .get(EventCategory.COMPONENT)
                                .add(
                                        new EventBean(
                                                EventBean.EVENT_TYPE_COMPONENT,
                                                component.type,
                                                component.componentId,
                                                componentEvent));
                    }
                }
            }
        }
        if (projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB)) {
            ViewBean fab = projectDataManager.getFabView(xmlName);
            if (fab != null)
                collectViewEvents(List.of(fab), EventCategory.VIEW, existingViewEvents);
        }
        if (projectFile.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            collectViewEvents(
                    projectDataManager.getViews(projectFile.getDrawerXmlName()),
                    EventCategory.DRAWER,
                    existingViewEvents);
        }
    }

    private void collectViewEvents(
            List<ViewBean> views, EventCategory category, Set<String> existing) {
        var available = categories.get(category);
        int type = category.type;
        for (ViewBean view : views) {
            if (!LayoutGenerator.hasViewId(view)) continue;
            for (String event : EventRegistry.getEventsForClass(view.getClassInfo())) {
                if (event.equals("onBindCustomView") && !ViewReferences.hasCustomView(view))
                    continue;
                if (!existing.contains(EventBean.getEventKey(type, view.id, event))) {
                    available.add(new EventBean(type, view.type, view.id, event));
                }
            }
        }
    }

    private void selectCategory(EventCategory category) {
        selectedCategory = category;
        binding.tvCategory.setText(Helper.getResString(category.title));
        boolean moreBlock = category == EventCategory.MORE_BLOCK;
        var events = categories.get(category);
        binding.moreblockLayout.setVisibility(moreBlock ? View.VISIBLE : View.GONE);
        binding.eventList.setVisibility(moreBlock ? View.GONE : View.VISIBLE);
        binding.emptyMessage.setVisibility(
                !moreBlock && events.isEmpty() ? View.VISIBLE : View.GONE);
        eventAdapter.events = events;
        eventAdapter.notifyDataSetChanged();
        categoryAdapter.notifyDataSetChanged();
    }

    @Override
    public void onClick(View v) {
        if (UIHelper.isClickThrottled()) return;
        if (v == binding.cancelButton) {
            setResult(RESULT_CANCELED);
            finish();
            return;
        }
        if (v != binding.addButton || (eventsToAdd.isEmpty() && moreBlockView.isEmpty())) return;
        var store = ProjectDataManager.getProjectDataManager(sc_id);
        String javaName = projectFile.getJavaName();
        if (!moreBlockView.isEmpty()) {
            if (!moreBlockView.isValid()) {
                selectCategory(EventCategory.MORE_BLOCK);
                return;
            }
            var block = moreBlockView.getBlockInformation();
            store.addMoreBlock(javaName, block.first, block.second);
        }
        for (var event : eventsToAdd) store.addEventBean(javaName, event);
        if (!eventsToAdd.isEmpty()) {
            int message =
                    eventsToAdd.size() == 1
                            ? R.string.event_message_new_event
                            : R.string.event_message_new_events;
            SketchToast.toast(getApplicationContext(), getString(message), SketchToast.TOAST_NORMAL)
                    .show();
        }
        CompletableFuture.runAsync(
                () -> {
                    synchronized (store) {
                        store.saveAllBackup();
                    }
                });
        setResult(RESULT_OK);
        finish();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        enableEdgeToEdgeNoContrast();
        super.onCreate(savedInstanceState);
        binding = LogicPopupAddEventBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        UI.addWindowInsetToMargin(
                binding.contentRoot, WindowInsetsCompat.Type.ime(), false, false, false, true);

        Intent intent = getIntent();
        if (savedInstanceState == null) {
            sc_id = intent.getStringExtra("sc_id");
            projectFile = intent.getParcelableExtra("project_file");
            selectedCategory =
                    EventCategory.at(
                            intent.getIntExtra(
                                    EXTRA_CATEGORY_INDEX, EventCategory.ACTIVITY.index()));
        } else {
            sc_id = savedInstanceState.getString("sc_id");
            projectFile = savedInstanceState.getParcelable("project_file");
            selectedCategory = EventCategory.at(savedInstanceState.getInt(EXTRA_CATEGORY_INDEX));
        }
        if (sc_id == null || sc_id.isEmpty()) {
            finish();
            return;
        }
        projectFile = ProjectDataManager.getFileManager(sc_id).getActivityForLayout(projectFile);
        if (projectFile == null) {
            finish();
            return;
        }
        moreBlockView = new MoreBlockBuilderView(this);
        binding.moreblockLayout.addView(moreBlockView);
        binding.moreblockLayout.setVisibility(View.GONE);
        binding.addButton.setOnClickListener(this);
        binding.cancelButton.setOnClickListener(this);
        binding.eventList.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.VERTICAL, false));
        eventAdapter = new EventAdapter();
        binding.eventList.setAdapter(eventAdapter);
        categoryAdapter = new CategoryAdapter();
        binding.categoryList.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.HORIZONTAL, false));
        binding.categoryList.setAdapter(categoryAdapter);
        ((SimpleItemAnimator) binding.categoryList.getItemAnimator())
                .setSupportsChangeAnimations(false);
        eventsToAddAdapter = new EventsToAddAdapter();
        binding.eventsPreview.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.HORIZONTAL, false));
        binding.eventsPreview.setItemAnimator(null);
        binding.eventsPreview.setAdapter(eventsToAddAdapter);
        loadEvents();
        if (savedInstanceState != null)
            restoreSelection(savedInstanceState.getStringArrayList(PENDING_EVENTS));
        isPreviewCollapsed = eventsToAdd.isEmpty();
        binding.eventsPreview.setVisibility(isPreviewCollapsed ? View.GONE : View.VISIBLE);
        selectCategory(selectedCategory);
        binding.eventList.bringToFront();
        overridePendingTransition(R.anim.ani_fade_in, R.anim.ani_fade_out);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        if (projectFile == null) return;
        moreBlockView.setFuncNameValidator(
                ProjectDataManager.getProjectDataManager(sc_id).getAllIdentifiers(projectFile));
    }

    @Override
    public void onResume() {
        super.onResume();
        AnimationUtil.fadeInBackground(binding.container, BACKGROUND_FADE_MS);
    }

    private static String selectionKey(EventBean event) {
        return event.eventType + ":" + event.getEventKey();
    }

    private void restoreSelection(ArrayList<String> selected) {
        if (selected == null || selected.isEmpty()) return;
        Map<String, EventBean> available = new HashMap<>();
        for (var events : categories.values()) {
            for (var event : events) available.put(selectionKey(event), event);
        }
        for (String key : selected) {
            var event = available.remove(key);
            if (event == null) continue;
            event.isSelected = true;
            eventsToAdd.add(event);
        }
    }

    @Override
    public void onSaveInstanceState(Bundle newState) {
        newState.putString("sc_id", sc_id);
        newState.putParcelable("project_file", projectFile);
        newState.putInt(EXTRA_CATEGORY_INDEX, selectedCategory.index());
        var selected = new ArrayList<String>(eventsToAdd.size());
        for (var event : eventsToAdd) selected.add(selectionKey(event));
        newState.putStringArrayList(PENDING_EVENTS, selected);
        super.onSaveInstanceState(newState);
    }

    private class EventAdapter extends RecyclerView.Adapter<EventAdapter.ViewHolder> {
        private List<EventBean> events = List.of();

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            EventBean event = events.get(position);
            holder.eventIcon.setVisibility(View.VISIBLE);
            holder.eventIcon.setImageResource(EventRegistry.getEventIconResource(event.eventName));
            holder.img_icon.setImageResource(
                    EventBean.getEventIconResource(event.eventType, event.targetType));
            int eventType = event.eventType;
            if (eventType == EventBean.EVENT_TYPE_ACTIVITY) {
                holder.tv_target_type.setText(Helper.getResString(R.string.event_type_activity));
                holder.eventIcon.setVisibility(View.GONE);
            } else if (eventType == EventBean.EVENT_TYPE_VIEW
                    || eventType == EventBean.EVENT_TYPE_DRAWER_VIEW) {
                holder.tv_target_type.setText(ViewBean.getViewTypeName(event.targetType));
            } else if (eventType == EventBean.EVENT_TYPE_COMPONENT) {
                holder.tv_target_type.setText(
                        ComponentBean.getComponentName(getApplicationContext(), event.targetType));
            } else if (eventType == EventBean.EVENT_TYPE_ETC) {
                holder.eventIcon.setVisibility(View.GONE);
            }
            if (event.targetId.equals("_fab")) {
                holder.tv_target_id.setText("fab");
            } else {
                holder.tv_target_id.setText(event.targetId);
            }
            holder.tv_event_name.setText(EventRegistry.getEventName(event.eventName));
            holder.checkbox.setChecked(event.isSelected);
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.fr_logic_list_item_addevent, parent, false));
        }

        @Override
        public int getItemCount() {
            return events.size();
        }

        private class ViewHolder extends RecyclerView.ViewHolder {
            private final ImageView eventIcon;
            public final ImageView img_icon;
            public final TextView tv_target_type;
            public final TextView tv_target_id;
            public final TextView tv_event_name;
            public final CheckBox checkbox;

            public ViewHolder(@NonNull View itemView) {
                super(itemView);
                eventIcon = itemView.findViewById(R.id.img_event);
                img_icon = itemView.findViewById(R.id.img_icon);
                tv_target_type = itemView.findViewById(R.id.tv_target_type);
                tv_target_id = itemView.findViewById(R.id.tv_target_id);
                tv_event_name = itemView.findViewById(R.id.tv_event_name);
                checkbox = itemView.findViewById(R.id.checkbox);
                itemView.setOnClickListener(
                        v -> {
                            if (!UIHelper.isClickThrottled()) toggleEvent();
                        });
                checkbox.setOnClickListener(v -> toggleEvent());
            }

            private void toggleEvent() {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                EventBean event = events.get(position);
                event.isSelected = !event.isSelected;
                checkbox.setChecked(event.isSelected);
                if (event.isSelected) {
                    eventsToAdd.add(event);
                    eventsToAddAdapter.notifyItemInserted(eventsToAdd.size() - 1);
                } else {
                    int index = eventsToAdd.indexOf(event);
                    if (index >= 0) {
                        eventsToAdd.remove(index);
                        eventsToAddAdapter.notifyItemRemoved(index);
                    }
                }
                toggleEventsPreview();
            }
        }
    }

    private class CategoryAdapter extends RecyclerView.Adapter<CategoryAdapter.ViewHolder> {
        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            var category = EventCategory.TABS.get(position);
            holder.icon.setImageResource(category.icon);
            holder.itemView.setContentDescription(getString(category.title));
            boolean active = category == selectedCategory;
            holder.itemView.setBackgroundResource(
                    active
                            ? R.drawable.border_top_corner_white_no_stroke
                            : R.drawable.border_top_corner_grey_no_stroke);
            float scale = active ? 1f : INACTIVE_ICON_SCALE;
            holder.icon
                    .animate()
                    .scaleX(scale)
                    .scaleY(scale)
                    .alpha(active ? 1f : INACTIVE_ICON_ALPHA)
                    .start();
            holder.itemView.animate().translationY(active ? 0f : holder.inactiveOffset).start();
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View inflate =
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.fr_logic_list_category_icon_item, parent, false);
            inflate.getLayoutParams().width = parent.getMeasuredWidth() / getItemCount();
            return new ViewHolder(inflate);
        }

        @Override
        public int getItemCount() {
            return EventCategory.TABS.size();
        }

        private class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {
            final ImageView icon;
            final float inactiveOffset;

            ViewHolder(@NonNull View itemView) {
                super(itemView);
                icon = itemView.findViewById(R.id.img_icon);
                inactiveOffset = ViewUtil.dpToPx(itemView.getContext(), INACTIVE_TAB_OFFSET_DP);
                itemView.setTranslationY(inactiveOffset);
                icon.setAlpha(INACTIVE_ICON_ALPHA);
                icon.setScaleX(INACTIVE_ICON_SCALE);
                icon.setScaleY(INACTIVE_ICON_SCALE);
                itemView.setOnClickListener(this);
            }

            @Override
            public void onClick(View v) {
                int position = getBindingAdapterPosition();
                if (position == RecyclerView.NO_POSITION) return;
                var category = EventCategory.TABS.get(position);
                if (category != selectedCategory) selectCategory(category);
            }
        }
    }

    private class EventsToAddAdapter extends RecyclerView.Adapter<EventsToAddAdapter.ViewHolder> {
        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            EventBean event = eventsToAdd.get(position);
            boolean showTarget =
                    event.eventType != EventBean.EVENT_TYPE_ACTIVITY
                            && event.eventType != EventBean.EVENT_TYPE_ETC;
            holder.ll_img_event.setVisibility(showTarget ? View.VISIBLE : View.GONE);
            holder.img_icon.setImageResource(
                    EventBean.getEventIconResource(event.eventType, event.targetType));
            holder.img_event.setImageResource(EventRegistry.getEventIconResource(event.eventName));
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(
                                    R.layout.fr_logic_list_preview_with_event_item, parent, false));
        }

        @Override
        public int getItemCount() {
            return eventsToAdd.size();
        }

        private static class ViewHolder extends RecyclerView.ViewHolder {
            public LinearLayout ll_img_event;
            public ImageView img_icon;
            public ImageView img_event;

            public ViewHolder(@NonNull View itemView) {
                super(itemView);
                img_icon = itemView.findViewById(R.id.img_icon);
                img_event = itemView.findViewById(R.id.img_event);
                ll_img_event = itemView.findViewById(R.id.ll_img_event);
            }
        }
    }
}
