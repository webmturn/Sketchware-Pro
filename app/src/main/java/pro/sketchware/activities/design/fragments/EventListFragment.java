package pro.sketchware.activities.design.fragments;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupMenu;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.floatingactionbutton.FloatingActionButton;
import com.google.android.material.navigationrail.NavigationRailView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import pro.sketchware.R;
import pro.sketchware.activities.design.DesignEditorViewModel;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.event.AddEventActivity;
import pro.sketchware.activities.editor.event.CollapsibleEventLayout;
import pro.sketchware.activities.editor.event.EventCategory;
import pro.sketchware.activities.editor.makeblock.MoreblockImporter;
import pro.sketchware.activities.editor.makeblock.MoreblockImporterDialog;
import pro.sketchware.activities.editor.manage.CollectionDialogs;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.EventBean;
import pro.sketchware.beans.MoreBlockCollectionBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.block.MoreblockSpecUtils;
import pro.sketchware.core.codegen.EventRegistry;
import pro.sketchware.core.project.MoreBlockCollectionManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.util.BaseTextWatcher;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;
import pro.sketchware.widgets.CollapsibleButton;
import pro.sketchware.widgets.base.CollapsibleViewHolder;

public class EventListFragment extends DesignProjectFragment
        implements View.OnClickListener, MoreblockImporterDialog.CallBack {

    private ProjectFileBean currentActivity;
    private NavigationRailView paletteView;
    private EventAdapter eventAdapter;
    private FloatingActionButton fab;
    private final Map<Integer, List<EventBean>> events = new HashMap<>();
    private TextView noEvents;
    private MaterialButton importMoreBlockFromCollection;
    private String sc_id;
    private EditText searchInput;
    private View searchContainer;

    public static EventListFragment newInstance(String projectId) {
        EventListFragment fragment = new EventListFragment();
        fragment.setArguments(projectArguments(projectId));
        return fragment;
    }

    private final ActivityResultLauncher<Intent> eventEditor =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (isAdded()) refreshEvents();
                    });

    private EventCategory selectedCategory() {
        return EventCategory.forMenuItem(paletteView.getSelectedItemId());
    }

    private void showCategory(EventCategory category) {
        importMoreBlockFromCollection.setVisibility(
                category == EventCategory.MORE_BLOCK ? View.VISIBLE : View.GONE);
        eventAdapter.setEvents(events.get(category.type));
    }

    @Override
    public void onClick(View v) {
        if (currentActivity != null && !UIHelper.isClickThrottled() && v.getId() == R.id.fab) {
            Intent intent =
                    new Intent(requireActivity().getApplicationContext(), AddEventActivity.class);
            intent.putExtra("sc_id", sc_id);
            intent.putExtra("project_file", currentActivity);
            intent.putExtra(AddEventActivity.EXTRA_CATEGORY_INDEX, selectedCategory().index());
            eventEditor.launch(intent);
        }
    }

    @Override
    public View onCreateView(
            LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        sc_id = requireProjectId();
        ViewGroup view = (ViewGroup) inflater.inflate(R.layout.fr_logic_list, container, false);
        initialize(view);
        return view;
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        new ViewModelProvider(requireActivity())
                .get(DesignEditorViewModel.class)
                .activeActivity()
                .observe(
                        getViewLifecycleOwner(),
                        projectFile -> {
                            currentActivity = projectFile;
                            refreshEvents();
                        });
    }

    public void refreshEvents() {
        if (currentActivity == null || eventAdapter == null) return;

        events.values().forEach(List::clear);
        String javaName = currentActivity.getJavaName();
        var data = projectData();
        for (var block : data.getMoreBlocks(javaName)) {
            events.get(EventBean.EVENT_TYPE_ETC)
                    .add(new EventBean(EventBean.EVENT_TYPE_ETC, -1, block.first, "moreBlock"));
        }
        events.get(EventBean.EVENT_TYPE_ACTIVITY)
                .add(
                        new EventBean(
                                EventBean.EVENT_TYPE_ACTIVITY, -1, "onCreate", "initializeLogic"));
        for (EventBean event : data.getEvents(javaName)) {
            if (event.eventType == EventBean.EVENT_TYPE_ETC
                    || (event.eventType == EventBean.EVENT_TYPE_ACTIVITY
                            && "initializeLogic".equals(event.eventName))) continue;
            var category = events.get(event.eventType);
            if (category != null) {
                event.initValue();
                category.add(event);
            }
        }
        showCategory(selectedCategory());
    }

    private void deleteMoreBlock(EventBean moreBlock) {
        if (currentActivity == null) {
            return;
        }
        if (projectData().isMoreBlockUsed(currentActivity.getJavaName(), moreBlock.targetId)) {
            SketchToast.warning(
                            requireContext(),
                            Helper.getResString(R.string.logic_editor_message_currently_used_block),
                            0)
                    .show();
        } else {
            projectData().removeMoreBlock(currentActivity.getJavaName(), moreBlock.targetId);
            SketchToast.toast(
                            requireContext(),
                            Helper.getResString(R.string.common_message_complete_delete),
                            0)
                    .show();
            eventAdapter.removeEvent(moreBlock);
        }
    }

    public void resetEventValues() {
        if (currentActivity != null) {
            for (var category : events.values()) {
                category.forEach(EventBean::initValue);
            }
            eventAdapter.notifyDataSetChanged();
        }
    }

    private void initialize(ViewGroup parent) {
        noEvents = parent.findViewById(R.id.tv_no_events);
        RecyclerView eventList = parent.findViewById(R.id.event_list);
        searchInput = parent.findViewById(R.id.search_events);
        searchContainer = parent.findViewById(R.id.search_container);
        paletteView = parent.findViewById(R.id.palette);
        for (var category : EventCategory.values()) {
            events.put(category.type, new ArrayList<>());
        }
        paletteView.setOnItemSelectedListener(
                item -> {
                    var category = EventCategory.forMenuItem(item.getItemId());
                    events.get(category.type).forEach(EventBean::initValue);
                    showCategory(category);
                    return true;
                });
        fab = parent.findViewById(R.id.fab);
        noEvents.setVisibility(View.GONE);
        noEvents.setText(R.string.event_message_no_events);
        eventList.setLayoutManager(
                new LinearLayoutManager(parent.getContext(), RecyclerView.VERTICAL, false));
        eventAdapter = new EventAdapter();
        eventList.setAdapter(eventAdapter);
        fab.setOnClickListener(this);
        importMoreBlockFromCollection = parent.findViewById(R.id.tv_import);
        importMoreBlockFromCollection.setText(R.string.logic_button_import_more_block);
        importMoreBlockFromCollection.setOnClickListener(
                v -> showImportMoreBlockFromCollectionsDialog());
        setupSearchAndSort(parent);
    }

    private void setupSearchAndSort(ViewGroup parent) {
        searchInput.addTextChangedListener(
                new BaseTextWatcher() {
                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {
                        // Android restores the input text but not its parent's visibility.
                        if (s.length() > 0) searchContainer.setVisibility(View.VISIBLE);
                        eventAdapter.applyFilterAndSort();
                    }
                });

        ImageView sortMenuIcon = parent.findViewById(R.id.sort_menu);
        sortMenuIcon.setOnClickListener(
                v -> {
                    PopupMenu popup = new PopupMenu(requireContext(), sortMenuIcon);
                    popup.getMenuInflater().inflate(R.menu.logic_sort_menu, popup.getMenu());
                    popup.setOnMenuItemClickListener(
                            item -> {
                                int id = item.getItemId();
                                if (id != R.id.sort_default && id != R.id.sort_alphabetical)
                                    return false;
                                eventAdapter.sortAlphabetically = id == R.id.sort_alphabetical;
                                eventAdapter.applyFilterAndSort();
                                return true;
                            });
                    popup.show();
                });
    }

    public void toggleSearchBar() {
        if (searchContainer == null) return;
        var imm = requireContext().getSystemService(InputMethodManager.class);

        if (searchContainer.getVisibility() == View.VISIBLE) {
            searchContainer.setVisibility(View.GONE);
            searchInput.setText("");
            searchInput.clearFocus();
            if (imm != null) {
                imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
            }
        } else {
            searchContainer.setVisibility(View.VISIBLE);
            searchInput.requestFocus();
            if (imm != null) {
                imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT);
            }
        }
    }

    private void showSaveMoreBlockToCollectionsDialog(EventBean moreBlock) {
        var favorites = MoreBlockCollectionManager.getInstance();
        CollectionDialogs.showSave(
                requireContext(),
                R.string.logic_more_block_favorites_save_title,
                R.string.logic_more_block_favorites_save_guide,
                favorites.getMoreBlockNames(),
                name -> {
                    var data = projectData();
                    String file = currentActivity.getJavaName();
                    String spec = data.getMoreBlockSpec(file, moreBlock.targetId);
                    var blocks = data.getBlocks(file, moreBlock.getEventKey());
                    boolean addedResources =
                            favorites.addFromProject(projectResources(), name, spec, blocks);
                    SketchToast.toast(
                                    requireContext(),
                                    addedResources
                                            ? R.string.logic_more_block_message_resource_added
                                            : R.string.common_message_complete_save,
                                    SketchToast.TOAST_NORMAL)
                            .show();
                });
    }

    private void resetEvent(EventBean event) {
        ProjectDataStore projectDataStore = projectData();
        String javaName = currentActivity.getJavaName();
        projectDataStore.putBlocks(javaName, event.getEventKey(), new ArrayList<>());
        SketchToast.toast(
                        requireContext(),
                        Helper.getResString(R.string.common_message_complete_reset),
                        0)
                .show();
    }

    @Override
    public void onSelected(MoreBlockCollectionBean bean) {
        new MoreblockImporter(requireActivity(), sc_id, currentActivity)
                .importMoreblock(bean, this::refreshEvents);
    }

    private void showImportMoreBlockFromCollectionsDialog() {
        ArrayList<MoreBlockCollectionBean> moreBlocksInCollections =
                MoreBlockCollectionManager.getInstance().getMoreBlocks();
        new MoreblockImporterDialog(requireActivity(), moreBlocksInCollections, this).show();
    }

    private void deleteEvent(EventBean event) {
        projectData().removeEvent(currentActivity.getJavaName(), event);
        SketchToast.toast(
                        requireContext(),
                        Helper.getResString(R.string.common_message_complete_delete),
                        0)
                .show();
        eventAdapter.removeEvent(event);
    }

    private void openEvent(EventBean event) {
        Intent intent =
                LogicEditorActivity.eventIntent(requireActivity(), sc_id, currentActivity, event);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        eventEditor.launch(intent);
    }

    private class EventAdapter extends RecyclerView.Adapter<EventAdapter.ViewHolder> {
        private List<EventBean> currentCategoryEvents = List.of();
        private final List<EventBean> visibleEvents = new ArrayList<>();
        private boolean sortAlphabetically;

        @Override
        public int getItemCount() {
            return visibleEvents.size();
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            holder.cancelCollapseAnimation();
            EventBean eventBean = visibleEvents.get(position);
            holder.targetType.setVisibility(View.VISIBLE);
            holder.targetId.setVisibility(View.VISIBLE);
            holder.previewContainer.setVisibility(View.VISIBLE);
            holder.description.setVisibility(
                    eventBean.eventType == EventBean.EVENT_TYPE_ETC ? View.VISIBLE : View.GONE);
            holder.preview.setVisibility(View.VISIBLE);
            holder.preview.setImageResource(
                    EventRegistry.getEventIconResource(eventBean.eventName));
            holder.optionsLayout.showDelete();
            if (eventBean.eventType == EventBean.EVENT_TYPE_ETC) {
                holder.optionsLayout.showAddToCollection();
            } else {
                holder.optionsLayout.hideAddToCollection();
            }
            if (eventBean.eventType == EventBean.EVENT_TYPE_ACTIVITY) {
                if (eventBean.eventName.equals("initializeLogic")) {
                    holder.optionsLayout.hideDelete();
                }
                holder.targetId.setText(eventBean.targetId);
                holder.type.setText(EventBean.getEventTypeName(eventBean.eventType));
                holder.type.setBackgroundResource(
                        EventRegistry.getEventIconResource(eventBean.eventName));
                holder.name.setText(EventRegistry.getEventName(eventBean.eventName));
                holder.icon.setImageResource(R.drawable.ic_mtrl_code);
                holder.preview.setVisibility(View.GONE);
                holder.targetType.setVisibility(View.GONE);
            } else {
                holder.icon.setImageResource(
                        EventBean.getEventIconResource(eventBean.eventType, eventBean.targetType));
                if (eventBean.eventType == EventBean.EVENT_TYPE_VIEW
                        || eventBean.eventType == EventBean.EVENT_TYPE_DRAWER_VIEW) {
                    holder.targetType.setText(ViewBean.getViewTypeName(eventBean.targetType));
                } else if (eventBean.eventType == EventBean.EVENT_TYPE_COMPONENT) {
                    holder.targetType.setText(
                            ComponentBean.getComponentName(requireContext(), eventBean.targetType));
                } else if (eventBean.eventType == EventBean.EVENT_TYPE_ETC) {
                    holder.icon.setImageResource(R.drawable.ic_mtrl_code);
                    holder.targetType.setVisibility(View.GONE);
                    holder.preview.setVisibility(View.GONE);
                }
                if (eventBean.targetId.equals("_fab")) {
                    holder.targetId.setText("fab");
                } else {
                    holder.targetId.setText(MoreblockSpecUtils.getMbName(eventBean.targetId));
                }
                holder.type.setText(EventBean.getEventTypeName(eventBean.eventType));
                holder.type.setBackgroundResource(EventBean.getEventTypeBgRes(eventBean.eventType));
                holder.name.setText(EventRegistry.getEventName(eventBean.eventName));
                if (eventBean.eventType == EventBean.EVENT_TYPE_ETC) {
                    holder.description.setText(
                            MoreblockSpecUtils.getMbTypeList(eventBean.targetId));
                }
            }
            if (eventBean.isCollapsed) {
                holder.optionContainer.setVisibility(View.GONE);
                holder.menu.setRotation(0);
            } else {
                holder.optionContainer.setVisibility(View.VISIBLE);
                holder.menu.setRotation(-180);
            }
            if (eventBean.isConfirmation) {
                if (holder.shouldAnimateNextTransformation()) {
                    holder.optionsLayout.showConfirmation();
                    holder.setAnimateNextTransformation(false);
                } else {
                    holder.optionsLayout.showConfirmationWithoutAnimation();
                }
            } else {
                if (holder.shouldAnimateNextTransformation()) {
                    holder.optionsLayout.hideConfirmation();
                } else {
                    holder.optionsLayout.hideConfirmationWithoutAnimation();
                }
            }
            holder.optionContainer.getLayoutParams().height = ViewGroup.LayoutParams.WRAP_CONTENT;
        }

        private void setEvents(List<EventBean> category) {
            currentCategoryEvents = category;
            applyFilterAndSort();
        }

        private void removeEvent(EventBean event) {
            currentCategoryEvents.remove(event);
            applyFilterAndSort();
        }

        private void applyFilterAndSort() {
            String searchQuery = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            visibleEvents.clear();
            for (EventBean event : currentCategoryEvents) {
                if (searchQuery.isEmpty()
                        || event.eventName.toLowerCase(Locale.ROOT).contains(searchQuery)
                        || event.targetId.toLowerCase(Locale.ROOT).contains(searchQuery)
                        || EventRegistry.getEventName(event.eventName)
                                .toLowerCase(Locale.ROOT)
                                .contains(searchQuery)) {
                    visibleEvents.add(event);
                }
            }
            if (sortAlphabetically) {
                visibleEvents.sort((a, b) -> a.eventName.compareToIgnoreCase(b.eventName));
            }
            noEvents.setVisibility(visibleEvents.isEmpty() ? View.VISIBLE : View.GONE);
            notifyDataSetChanged();
        }

        @Override
        @NonNull
        public ViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.fr_logic_list_item, parent, false));
        }

        private class ViewHolder extends CollapsibleViewHolder {
            public final MaterialCardView root;
            public final ImageView menu;
            public final ImageView preview;
            public final LinearLayout previewContainer;
            public final LinearLayout optionContainer;
            public final CollapsibleEventLayout optionsLayout;
            public final ImageView icon;
            public final TextView targetType;
            public final TextView targetId;
            public final TextView type;
            public final TextView name;
            public final TextView description;

            public ViewHolder(View itemView) {
                super(itemView, 200);
                root = (MaterialCardView) itemView;
                icon = itemView.findViewById(R.id.img_icon);
                targetType = itemView.findViewById(R.id.tv_target_type);
                targetId = itemView.findViewById(R.id.tv_target_id);
                type = itemView.findViewById(R.id.tv_event_type);
                name = itemView.findViewById(R.id.tv_event_name);
                description = itemView.findViewById(R.id.tv_event_text);
                menu = itemView.findViewById(R.id.img_menu);
                preview = itemView.findViewById(R.id.img_preview);
                previewContainer = itemView.findViewById(R.id.ll_preview);
                optionContainer = itemView.findViewById(R.id.event_option_layout);
                optionsLayout = itemView.findViewById(R.id.event_option);
                optionsLayout.setButtonOnClickListener(this::onOptionClick);
                onDoneInitializingViews();
                root.setOnClickListener(
                        v -> {
                            int position = eventPosition();
                            if (position == RecyclerView.NO_POSITION || UIHelper.isClickThrottled())
                                return;
                            EventBean event = visibleEvents.get(position);
                            openEvent(event);
                        });
            }

            private int eventPosition() {
                int position = getBindingAdapterPosition();
                return position >= 0 && position < getItemCount()
                        ? position
                        : RecyclerView.NO_POSITION;
            }

            private void onOptionClick(View view) {
                int position = eventPosition();
                if (position == RecyclerView.NO_POSITION || UIHelper.isClickThrottled()) return;
                EventBean event = visibleEvents.get(position);
                if (view instanceof CollapsibleButton button) {
                    setAnimateNextTransformation(true);
                    event.buttonPressed = button.getButtonId();
                    boolean addToCollection =
                            event.buttonPressed == CollapsibleEventLayout.ADD_TO_COLLECTION;
                    event.isConfirmation = !addToCollection;
                    if (addToCollection) {
                        event.isCollapsed = false;
                        showSaveMoreBlockToCollectionsDialog(event);
                    }
                    notifyItemChanged(position);
                } else if (view.getId() == R.id.confirm_no) {
                    event.isConfirmation = false;
                    setAnimateNextTransformation(true);
                    notifyItemChanged(position);
                } else if (view.getId() == R.id.confirm_yes) {
                    event.isConfirmation = false;
                    if (event.buttonPressed == CollapsibleEventLayout.RESET) {
                        event.isCollapsed = true;
                        setAnimateNextTransformation(true);
                        resetEvent(event);
                        notifyItemChanged(position);
                    } else if (event.buttonPressed == CollapsibleEventLayout.DELETE) {
                        if (event.eventType == EventBean.EVENT_TYPE_ETC) {
                            deleteMoreBlock(event);
                        } else {
                            deleteEvent(event);
                        }
                    }
                    fab.show();
                }
            }

            @Override
            protected boolean isCollapsed() {
                int position = eventPosition();
                return position != RecyclerView.NO_POSITION
                        && visibleEvents.get(position).isCollapsed;
            }

            @Override
            protected void setIsCollapsed(boolean isCollapsed) {
                int position = eventPosition();
                if (position != RecyclerView.NO_POSITION) {
                    visibleEvents.get(position).isCollapsed = isCollapsed;
                }
            }

            @NonNull
            @Override
            protected ViewGroup getOptionsLayout() {
                return optionContainer;
            }

            @NonNull
            @Override
            protected Set<? extends View> getOnClickCollapseTriggerViews() {
                return Set.of(menu);
            }

            @NonNull
            @Override
            protected Set<? extends View> getOnLongClickCollapseTriggerViews() {
                return Set.of(root);
            }
        }
    }
}
