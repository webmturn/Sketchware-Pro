package pro.sketchware.activities.design.fragments;

import android.animation.ObjectAnimator;
import android.content.Intent;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.MenuHost;
import androidx.core.view.MenuProvider;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.ViewModelProvider;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.xmlpull.v1.XmlPullParserException;
import pro.sketchware.R;
import pro.sketchware.activities.design.DesignActivity;
import pro.sketchware.activities.design.DesignEditorViewModel;
import pro.sketchware.activities.editor.LogicEditorActivity;
import pro.sketchware.activities.editor.PropertyActivity;
import pro.sketchware.activities.editor.view.DraggingListener;
import pro.sketchware.activities.editor.view.ViewEditor;
import pro.sketchware.activities.editor.view.ViewProperty;
import pro.sketchware.activities.editor.view.palette.PaletteWidget;
import pro.sketchware.activities.editor.view.palette.WidgetsCreatorManager;
import pro.sketchware.beans.HistoryViewBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.callback.BuildCallback;
import pro.sketchware.core.callback.ViewEditorCallback;
import pro.sketchware.core.layout.XmlLayoutParser;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ViewHistoryManager;
import pro.sketchware.core.project.WidgetCollectionManager;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.ViewUtil;

public class ViewEditorFragment extends DesignProjectFragment implements MenuProvider {

    private ActivityResultLauncher<Intent> propertyLauncher;
    public ViewEditor viewEditor;
    private ProjectFileBean projectFileBean;
    private boolean isFabEnabled = false;
    private ViewProperty viewProperty;
    private ObjectAnimator showPropertyViewAnimator;
    private ObjectAnimator hidePropertyViewAnimator;
    private boolean isPropertyViewVisible;
    private boolean isDragging = false;
    private String sc_id;
    private Runnable propertyPanelWarmUpRunnable;
    private boolean propertyContentPrepared;
    private boolean propertyViewsDirty = true;

    private WidgetsCreatorManager widgetsCreatorManager;

    public ViewEditorFragment() {}

    public static ViewEditorFragment newInstance(String projectId) {
        ViewEditorFragment fragment = new ViewEditorFragment();
        fragment.setArguments(projectArguments(projectId));
        return fragment;
    }

    private void initialize(ViewGroup viewGroup) {
        MenuHost menuHost = requireActivity();
        menuHost.addMenuProvider(this, getViewLifecycleOwner(), Lifecycle.State.RESUMED);
        viewEditor = viewGroup.findViewById(R.id.view_editor);
        viewEditor.setScreenType(getResources().getConfiguration().orientation);
        widgetsCreatorManager = new WidgetsCreatorManager(this);
        viewEditor.widgetsCreatorManager = widgetsCreatorManager;
        viewProperty = requireActivity().findViewById(R.id.view_property);
        viewProperty.setOnPropertyListener(
                new ViewEditorCallback() {
                    @Override
                    public void onFavoritesChanged() {
                        viewEditor.setFavoriteData(
                                WidgetCollectionManager.getInstance().getWidgets());
                    }

                    @Override
                    public void onPropertyRequested(String xmlName, ViewBean viewBean) {
                        openPropertyActivity(viewBean);
                    }
                });
        viewProperty.setOnPropertyValueChangedListener(
                viewBean -> {
                    refreshView(viewBean.id);
                    invalidateOptionsMenu();
                });
        viewProperty.setOnPropertyDeleted(
                viewBean -> {
                    viewEditor.deleteWidget(viewBean);
                    if (requireActivity() instanceof DesignActivity designActivity) {
                        designActivity.hideViewPropertyView();
                    }
                    SketchwareUtil.toast(Helper.getResString(R.string.common_word_deleted));
                });
        viewProperty.setOnEventClickListener(
                eventBean -> toLogicEditorActivity(eventBean.targetId, eventBean.eventName));
        viewProperty.setOnPropertyTargetChangeListener(viewEditor::updateSelection);
        viewEditor.setOnWidgetSelectedListener(
                new BuildCallback() {
                    @Override
                    public void onSelectionChanged() {
                        updatePropertyViews();
                        viewProperty.refreshPropertyGroups();
                    }

                    @Override
                    public void onViewSelected(String viewId) {
                        selectPropertyWidget(viewId);
                    }

                    @Override
                    public void onViewSelectedWithProperty(boolean showProperty, String viewId) {
                        if (!viewId.isEmpty()) {
                            selectPropertyWidget(viewId);
                        }

                        ViewEditorFragment.this.togglePropertyView(showProperty);
                    }
                });
        viewEditor.setOnDraggingListener(
                new DraggingListener() {
                    @Override
                    public boolean isAdmobEnabled() {
                        return projectLibraries().getAdmob().isEnabled();
                    }

                    @Override
                    public void onDragStarted() {
                        isDragging = true;
                        ((DesignActivity) requireActivity()).setTouchEventEnabled(false);
                    }

                    @Override
                    public boolean isGoogleMapEnabled() {
                        return projectLibraries().getGoogleMap().isEnabled();
                    }

                    @Override
                    public void onDragEnded() {
                        isDragging = false;
                        ((DesignActivity) requireActivity()).setTouchEventEnabled(true);
                    }
                });
        viewEditor.setOnHistoryChangeListener(this::onViewHistoryChanged);
        viewEditor.setFavoriteData(WidgetCollectionManager.getInstance().getWidgets());
    }

    private void initialize(ProjectFileBean projectFileBean) {
        this.projectFileBean = projectFileBean;
        isFabEnabled = projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB);
        viewEditor.initialize(sc_id, projectFileBean);
        viewEditor.refreshResourceManager();
        viewProperty.initialize(sc_id, this.projectFileBean);
        propertyContentPrepared = false;
        setupPalette();
        refreshAllViews();
        schedulePropertyPanelWarmUp();
        invalidateOptionsMenu();
    }

    private void updateFab(ViewBean viewBean) {
        viewEditor.removeFab();
        if (isFabEnabled) viewEditor.addFab(viewBean);
    }

    private void refreshView(String viewId) {
        ViewBean viewBean;
        if (viewId.equals("_fab")) {
            viewBean = projectData().getFabView(projectFileBean.getXmlName());
        } else {
            viewBean = projectData().getViewBean(projectFileBean.getXmlName(), viewId);
        }
        updateViewDisplay(viewBean);
        viewProperty.refreshPropertyGroups();
    }

    private void toLogicEditorActivity(String eventId, String eventName) {
        Intent intent = new Intent(requireContext(), LogicEditorActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("id", eventId);
        intent.putExtra("event", eventName);
        intent.putExtra("project_file", projectFileBean);
        requireContext().startActivity(intent);
    }

    public void loadViews(ArrayList<ViewBean> viewBeans) {
        viewEditor.refreshResourceManager();
        viewEditor.loadViews(ProjectDataStore.getSortedRootViews(viewBeans));
    }

    public void togglePropertyView(boolean showProperty) {
        startAnimation();
        if (isPropertyViewVisible == showProperty) return;
        cancelAnimations();
        isPropertyViewVisible = showProperty;
        ObjectAnimator animator =
                showProperty ? showPropertyViewAnimator : hidePropertyViewAnimator;
        animator.setFloatValues(
                viewProperty.getTranslationY(),
                showProperty ? 0.0f : getPropertyPanelHiddenTranslationY());
        animator.start();
    }

    public void openPropertyActivity(ViewBean viewBean) {
        Intent intent = new Intent(requireContext(), PropertyActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("sc_id", sc_id);
        intent.putExtra("bean", viewBean);
        intent.putExtra("project_file", projectFileBean);
        propertyLauncher.launch(intent);
    }

    private void clearAndLoadViews(ArrayList<ViewBean> viewBeans) {
        clearViewEditor();
        loadViews(viewBeans);
    }

    private void cancelAnimations() {
        if (showPropertyViewAnimator != null && showPropertyViewAnimator.isRunning())
            showPropertyViewAnimator.cancel();
        if (hidePropertyViewAnimator != null && hidePropertyViewAnimator.isRunning())
            hidePropertyViewAnimator.cancel();
    }

    private void selectPropertyWidget(String viewId) {
        cancelPropertyPanelWarmUp();
        if (propertyViewsDirty) {
            updatePropertyViews();
        }
        boolean selected = viewProperty.selectWidgetById(viewId);
        if (!selected) {
            updatePropertyViews();
            selected = viewProperty.selectWidgetById(viewId);
        }
        propertyContentPrepared = selected;
    }

    private void schedulePropertyPanelWarmUp() {
        cancelPropertyPanelWarmUp();
        if (!isAdded()
                || !isResumed()
                || !getUserVisibleHint()
                || viewProperty == null
                || projectFileBean == null
                || propertyContentPrepared
                || isPropertyViewVisible) return;
        propertyPanelWarmUpRunnable =
                () -> {
                    propertyPanelWarmUpRunnable = null;
                    if (!isAdded()
                            || !isResumed()
                            || !getUserVisibleHint()
                            || getView() == null
                            || projectFileBean == null
                            || propertyContentPrepared
                            || isPropertyViewVisible) {
                        return;
                    }
                    if (propertyViewsDirty) {
                        updatePropertyViews();
                    }
                    startAnimation();
                    viewProperty.warmUpPropertyContent();
                    propertyContentPrepared = true;
                };
        viewProperty.postDelayed(propertyPanelWarmUpRunnable, 250L);
    }

    private void cancelPropertyPanelWarmUp() {
        if (propertyPanelWarmUpRunnable != null && viewProperty != null) {
            viewProperty.removeCallbacks(propertyPanelWarmUpRunnable);
            propertyPanelWarmUpRunnable = null;
        }
    }

    @Override
    public void setUserVisibleHint(boolean visible) {
        super.setUserVisibleHint(visible);
        // This editor's pager uses visible hints for its retained tabs.
        if (visible) schedulePropertyPanelWarmUp();
        else cancelPropertyPanelWarmUp();
    }

    @Override
    public void onResume() {
        super.onResume();
        schedulePropertyPanelWarmUp();
    }

    @Override
    public void onDestroyView() {
        cancelPropertyPanelWarmUp();
        cancelAnimations();
        super.onDestroyView();
    }

    private void onViewHistoryChanged() {
        propertyViewsDirty = true;
        invalidateOptionsMenu();
    }

    public void updateViewDisplay(ViewBean viewBean) {
        viewEditor.selectView(viewBean);
    }

    public void showHidePropertyView(boolean shouldShow) {
        viewProperty.setVisibility(shouldShow ? View.VISIBLE : View.GONE);
    }

    public ProjectFileBean getProjectFileBean() {
        return projectFileBean;
    }

    public void setupPalette() {
        viewEditor.removeWidgetsAndLayouts();
        viewEditor.setPaletteLayoutVisible(View.VISIBLE);
        viewEditor.addWidgetLayout(PaletteWidget.LayoutType.a, "");
        viewEditor.addWidgetLayout(PaletteWidget.LayoutType.b, "");
        viewEditor.addWidget(PaletteWidget.WidgetType.b, "", "TextView", "TextView");
        viewEditor.addWidgetLayout(PaletteWidget.LayoutType.c, "");
        viewEditor.addWidgetLayout(PaletteWidget.LayoutType.d, "");
        viewEditor.extraWidgetLayout("", "RadioGroup");
        viewEditor.extraWidgetLayout("", "RelativeLayout");
        widgetsCreatorManager.addWidgetsByTitle("Layouts");

        viewEditor.paletteWidget.extraTitle(
                Helper.getResString(R.string.logic_editor_category_androidx_components), 0);
        viewEditor.extraWidgetLayout("", "TabLayout");
        viewEditor.extraWidgetLayout("", "BottomNavigationView");
        viewEditor.extraWidgetLayout("", "CollapsingToolbarLayout");
        viewEditor.extraWidgetLayout("", "CardView");
        viewEditor.extraWidgetLayout("", "TextInputLayout");
        viewEditor.extraWidgetLayout("", "SwipeRefreshLayout");
        widgetsCreatorManager.addWidgetsByTitle("AndroidX");

        viewEditor.addWidget(PaletteWidget.WidgetType.c, "", "EditText", "Edit Text");
        viewEditor.extraWidget("", "AutoCompleteTextView", "AutoCompleteTextView");
        viewEditor.extraWidget("", "MultiAutoCompleteTextView", "MultiAutoCompleteTextView");
        viewEditor.addWidget(PaletteWidget.WidgetType.a, "", "Button", "Button");
        viewEditor.extraWidget("", "MaterialButton", "MaterialButton");
        viewEditor.addWidget(PaletteWidget.WidgetType.d, "", "ImageView", "default_image");
        viewEditor.extraWidget("", "CircleImageView", "default_image");
        viewEditor.addWidget(PaletteWidget.WidgetType.g, "", "CheckBox", "CheckBox");
        viewEditor.extraWidget("", "RadioButton", "RadioButton");
        viewEditor.addWidget(PaletteWidget.WidgetType.i, "", "Switch", "Switch");
        viewEditor.addWidget(PaletteWidget.WidgetType.j, "", "SeekBar", "SeekBar");
        viewEditor.addWidget(PaletteWidget.WidgetType.m, "", "ProgressBar", "ProgressBar");
        viewEditor.extraWidget("", "RatingBar", "RatingBar");
        viewEditor.extraWidget("", "SearchView", "SearchView");
        viewEditor.extraWidget("", "VideoView", "VideoView");
        viewEditor.addWidget(PaletteWidget.WidgetType.h, "", "WebView", "WebView");
        widgetsCreatorManager.addWidgetsByTitle("Widgets");

        viewEditor.paletteWidget.extraTitle(
                Helper.getResString(R.string.logic_editor_category_list), 1);
        viewEditor.addWidget(PaletteWidget.WidgetType.e, "", "ListView", "ListView");
        viewEditor.extraWidget("", "GridView", "GridView");
        viewEditor.extraWidget("", "RecyclerView", "RecyclerView");
        viewEditor.addWidget(PaletteWidget.WidgetType.f, "", "Spinner", "Spinner");
        viewEditor.extraWidget("", "ViewPager", "ViewPager");
        widgetsCreatorManager.addWidgetsByTitle("List");

        viewEditor.paletteWidget.extraTitle(
                Helper.getResString(R.string.logic_editor_category_library), 1);
        viewEditor.extraWidget("", "WaveSideBar", "WaveSideBar");
        viewEditor.extraWidget("", "PatternLockView", "PatternLockView");
        viewEditor.extraWidget("", "CodeView", "CodeView");
        viewEditor.extraWidget("", "LottieAnimation", "LottieAnimation");
        viewEditor.extraWidget("", "OTPView", "OTPView");
        widgetsCreatorManager.addWidgetsByTitle("Library");

        viewEditor.paletteWidget.extraTitle(
                Helper.getResString(R.string.logic_editor_category_google), 1);
        viewEditor.addWidget(PaletteWidget.WidgetType.l, "", "AdView", "AdView");
        viewEditor.addWidget(PaletteWidget.WidgetType.n, "", "MapView", "MapView");
        viewEditor.extraWidget("", "SignInButton", "SignInButton");
        viewEditor.extraWidget("", "YoutubePlayer", "YoutubePlayer");
        widgetsCreatorManager.addWidgetsByTitle("Google");

        viewEditor.paletteWidget.extraTitle(
                Helper.getResString(R.string.logic_editor_category_date_time), 1);
        viewEditor.extraWidget("", "AnalogClock", "AnalogClock");
        viewEditor.extraWidget("", "DigitalClock", "DigitalClock");
        viewEditor.extraWidget("", "TimePicker", "TimePicker");
        viewEditor.extraWidget("", "DatePicker", "DatePicker");
        viewEditor.addWidget(PaletteWidget.WidgetType.k, "", "CalendarView", "CalendarView");
        widgetsCreatorManager.addWidgetsByTitle("Date & Time");
        widgetsCreatorManager.addExtraClasses();
    }

    private void startAnimation() {
        if (showPropertyViewAnimator == null) {
            showPropertyViewAnimator =
                    ObjectAnimator.ofFloat(viewProperty, View.TRANSLATION_Y, 0.0F);
            showPropertyViewAnimator.setDuration(700L);
            showPropertyViewAnimator.setInterpolator(new DecelerateInterpolator());
        }

        if (hidePropertyViewAnimator == null) {
            if (getActivity() == null) return;
            hidePropertyViewAnimator =
                    ObjectAnimator.ofFloat(
                            viewProperty, View.TRANSLATION_Y, getPropertyPanelHiddenTranslationY());
            hidePropertyViewAnimator.setDuration(300L);
            hidePropertyViewAnimator.setInterpolator(new DecelerateInterpolator());
        }
    }

    private float getPropertyPanelHiddenTranslationY() {
        int height = viewProperty.getHeight();
        if (height > 0) {
            return height;
        }
        ViewGroup.LayoutParams layoutParams = viewProperty.getLayoutParams();
        if (layoutParams != null && layoutParams.height > 0) {
            return layoutParams.height;
        }
        return ViewUtil.dpToPx(requireActivity(), 170.0f);
    }

    public boolean isPropertyViewVisible() {
        return isPropertyViewVisible;
    }

    private void onRedo() {
        if (!isDragging) {
            HistoryViewBean historyViewBean =
                    ViewHistoryManager.getInstance(sc_id).redo(projectFileBean.getXmlName());
            if (historyViewBean != null) {
                propertyViewsDirty = true;
                int actionType = historyViewBean.getActionType();
                if (actionType == HistoryViewBean.ACTION_TYPE_ADD) {
                    for (ViewBean viewBean : historyViewBean.getAddedData()) {
                        projectData().addView(projectFileBean.getXmlName(), viewBean);
                    }
                    viewEditor.setSelectedItem(
                            viewEditor.addViews(historyViewBean.getAddedData(), false), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_UPDATE) {
                    ViewBean prevUpdateData = historyViewBean.getPrevUpdateData();
                    ViewBean currentUpdateData = historyViewBean.getCurrentUpdateData();
                    if (!prevUpdateData.id.equals(currentUpdateData.id)) {
                        currentUpdateData.preId = prevUpdateData.id;
                    }

                    if (currentUpdateData.id.equals("_fab")) {
                        projectData()
                                .getFabView(projectFileBean.getXmlName())
                                .copy(currentUpdateData);
                    } else {
                        projectData()
                                .getViewBean(projectFileBean.getXmlName(), prevUpdateData.id)
                                .copy(currentUpdateData);
                    }

                    viewEditor.setSelectedItem(viewEditor.selectView(currentUpdateData), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_REMOVE) {
                    projectData()
                            .removeViews(
                                    projectFileBean,
                                    historyViewBean.getRemovedData(),
                                    historyViewBean.getRemovedLogic());
                    viewEditor.removeViews(historyViewBean.getRemovedData());
                    viewEditor.clearSelection();
                } else if (actionType == HistoryViewBean.ACTION_TYPE_MOVE) {
                    ViewBean movedData = historyViewBean.getMovedData();
                    ViewBean viewBean =
                            projectData().getViewBean(projectFileBean.getXmlName(), movedData.id);
                    viewBean.copy(movedData);
                    viewEditor.setSelectedItem(viewEditor.moveView(viewBean, false), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_OVERRIDE) {
                    projectData()
                            .viewMap
                            .put(projectFileBean.getXmlName(), historyViewBean.getAddedData());
                    refreshAllViews();
                }
            }
            invalidateOptionsMenu();
        }
    }

    public void refreshAllViews() {
        invalidateOptionsMenu();
        viewEditor.invalidateXmlStringCache();
        if (projectFileBean != null) {
            clearAndLoadViews(projectData().getViews(projectFileBean.getXmlName()));
            updateFab(projectData().getFabView(projectFileBean.getXmlName()));
            updatePropertyViews();
        }
    }

    public void refreshFavorites() {
        viewEditor.setFavoriteData(WidgetCollectionManager.getInstance().getWidgets());
    }

    private void invalidateOptionsMenu() {
        if (getActivity() != null) {
            getActivity().invalidateOptionsMenu();
        }
    }

    public void clearViewEditor() {
        viewEditor.resetViewPane();
    }

    private void onUndo() {
        if (!isDragging) {
            HistoryViewBean historyViewBean =
                    ViewHistoryManager.getInstance(sc_id).undo(projectFileBean.getXmlName());
            if (historyViewBean != null) {
                propertyViewsDirty = true;
                int actionType = historyViewBean.getActionType();
                if (actionType == HistoryViewBean.ACTION_TYPE_ADD) {
                    for (ViewBean view : historyViewBean.getAddedData()) {
                        projectData().removeView(projectFileBean, view);
                    }
                    viewEditor.removeViews(historyViewBean.getAddedData());
                    viewEditor.clearSelection();
                } else if (actionType == HistoryViewBean.ACTION_TYPE_UPDATE) {
                    ViewBean prevUpdateData = historyViewBean.getPrevUpdateData();
                    ViewBean currentUpdateData = historyViewBean.getCurrentUpdateData();
                    if (!prevUpdateData.id.equals(currentUpdateData.id)) {
                        prevUpdateData.preId = currentUpdateData.id;
                    }
                    if (currentUpdateData.id.equals("_fab")) {
                        projectData().getFabView(projectFileBean.getXmlName()).copy(prevUpdateData);
                    } else {
                        projectData()
                                .getViewBean(projectFileBean.getXmlName(), currentUpdateData.id)
                                .copy(prevUpdateData);
                    }
                    viewEditor.setSelectedItem(viewEditor.selectView(prevUpdateData), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_REMOVE) {
                    for (ViewBean view : historyViewBean.getRemovedData()) {
                        projectData().addView(projectFileBean.getXmlName(), view);
                    }
                    historyViewBean.getRemovedLogic().restore(projectData());
                    viewEditor.setSelectedItem(
                            viewEditor.addViews(historyViewBean.getRemovedData(), false), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_MOVE) {
                    ViewBean movedData = historyViewBean.getMovedData();
                    ViewBean viewBean =
                            projectData().getViewBean(projectFileBean.getXmlName(), movedData.id);
                    viewBean.preIndex = movedData.index;
                    viewBean.index = movedData.preIndex;
                    viewBean.parent = movedData.preParent;
                    viewBean.preParent = movedData.parent;
                    viewBean.parentType = movedData.preParentType;
                    viewBean.preParentType = movedData.parentType;
                    viewEditor.setSelectedItem(viewEditor.moveView(viewBean, false), false);
                } else if (actionType == HistoryViewBean.ACTION_TYPE_OVERRIDE) {
                    projectData()
                            .viewMap
                            .put(projectFileBean.getXmlName(), historyViewBean.getRemovedData());
                    refreshAllViews();
                }
            }
            invalidateOptionsMenu();
        }
    }

    public void updatePropertyViews() {
        ArrayList<ViewBean> viewBeanArrayList =
                ProjectDataStore.getSortedRootViews(
                        projectData().getViews(projectFileBean.getXmlName()));
        ViewBean viewBean;
        if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB)) {
            viewBean = projectData().getFabView(projectFileBean.getXmlName());
        } else {
            viewBean = null;
        }
        viewProperty.addActivityViews(viewBeanArrayList, viewBean);
        propertyViewsDirty = false;
    }

    @Override
    public void onCreateMenu(@NonNull Menu menu, @NonNull MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.design_view_menu, menu);
        menu.findItem(R.id.menu_view_redo).setEnabled(false);
        menu.findItem(R.id.menu_view_undo).setEnabled(false);
        if (projectFileBean != null) {
            menu.findItem(R.id.menu_view_redo)
                    .setEnabled(
                            ViewHistoryManager.getInstance(sc_id)
                                    .canRedo(projectFileBean.getXmlName()));
            menu.findItem(R.id.menu_view_undo)
                    .setEnabled(
                            ViewHistoryManager.getInstance(sc_id)
                                    .canUndo(projectFileBean.getXmlName()));
        }
    }

    @Override
    public boolean onMenuItemSelected(@NonNull MenuItem item) {
        int itemId = item.getItemId();
        if (itemId == R.id.menu_view_redo) {
            onRedo();
            return true;
        } else if (itemId == R.id.menu_view_undo) {
            onUndo();
            return true;
        }
        return false;
    }

    public void showImportXmlDialog() {
        if (projectFileBean == null || sc_id == null) return;

        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, 0);

        TextView layoutLabel = new TextView(requireContext());
        layoutLabel.setText(Helper.getResString(R.string.layout_xml_label));
        layoutLabel.setTextSize(12);
        container.addView(layoutLabel);

        EditText layoutInput = new EditText(requireContext());
        layoutInput.setHint(Helper.getResString(R.string.menu_import_xml_layout_hint));
        layoutInput.setMinLines(5);
        layoutInput.setMaxLines(12);
        layoutInput.setGravity(android.view.Gravity.TOP);
        layoutInput.setHorizontallyScrolling(true);
        layoutInput.setTextSize(12);
        container.addView(layoutInput);

        TextView dimensLabel = new TextView(requireContext());
        dimensLabel.setText("dimens.xml");
        dimensLabel.setTextSize(12);
        dimensLabel.setPadding(0, pad / 2, 0, 0);
        container.addView(dimensLabel);

        EditText dimensInput = new EditText(requireContext());
        dimensInput.setHint(Helper.getResString(R.string.menu_import_xml_dimens_hint));
        dimensInput.setMinLines(3);
        dimensInput.setMaxLines(8);
        dimensInput.setGravity(android.view.Gravity.TOP);
        dimensInput.setHorizontallyScrolling(true);
        dimensInput.setTextSize(12);
        container.addView(dimensInput);

        ScrollView scrollView = new ScrollView(requireContext());
        scrollView.addView(container);

        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(Helper.getResString(R.string.menu_import_xml_title))
                .setView(scrollView)
                .setPositiveButton(
                        R.string.common_word_import,
                        (dialog, which) -> {
                            String layoutXml = layoutInput.getText().toString().trim();
                            String dimensXml = dimensInput.getText().toString().trim();
                            if (layoutXml.isEmpty()) return;
                            performImport(layoutXml, dimensXml.isEmpty() ? null : dimensXml);
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private void performImport(String layoutXml, String dimensXml) {
        try {
            XmlLayoutParser.ParseResult result = XmlLayoutParser.parse(layoutXml, dimensXml);
            List<ViewBean> parsed = result.viewBeans;

            if (parsed.isEmpty()) {
                SketchwareUtil.toast(Helper.getResString(R.string.menu_import_xml_empty));
                return;
            }

            String fileName = projectFileBean.getXmlName();
            ArrayList<ViewBean> existingViews = projectData().getViews(fileName);
            Set<String> existingIds = new HashSet<>();
            if (existingViews != null) {
                for (ViewBean v : existingViews) {
                    existingIds.add(v.id);
                }
            }

            ArrayList<ViewBean> importedViews = new ArrayList<>();
            for (ViewBean bean : parsed) {
                if (existingIds.contains(bean.id)) {
                    String originalId = bean.id;
                    int suffix = 2;
                    while (existingIds.contains(originalId + "_" + suffix)) {
                        suffix++;
                    }
                    String newId = originalId + "_" + suffix;
                    for (ViewBean other : parsed) {
                        if (originalId.equals(other.parent)) {
                            other.parent = newId;
                        }
                    }
                    bean.id = newId;
                    bean.name = newId;
                }
                existingIds.add(bean.id);
                importedViews.add(bean);
            }

            for (ViewBean bean : importedViews) {
                projectData().addView(fileName, bean);
            }

            viewEditor.addViews(importedViews, true);
            invalidateOptionsMenu();

            String msg =
                    String.format(
                            Helper.getResString(R.string.menu_import_xml_success),
                            importedViews.size());
            if (!result.warnings.isEmpty()) {
                msg += "\n" + result.warnings.size() + " warning(s)";
            }
            SketchwareUtil.toast(msg);

        } catch (XmlPullParserException | IOException e) {
            String msg =
                    String.format(
                            Helper.getResString(R.string.menu_import_xml_error), e.getMessage());
            SketchwareUtil.toast(msg);
        }
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        new ViewModelProvider(requireActivity())
                .get(DesignEditorViewModel.class)
                .activeProjectFile()
                .observe(
                        getViewLifecycleOwner(),
                        projectFile -> {
                            if (projectFile != null) {
                                initialize(projectFile);
                            }
                        });
        invalidateOptionsMenu();
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfiguration) {
        super.onConfigurationChanged(newConfiguration);
        cancelAnimations();
        viewProperty.setTranslationY(
                isPropertyViewVisible ? 0.0f : getPropertyPanelHiddenTranslationY());
        viewEditor.setScreenType(newConfiguration.orientation);
        viewEditor.isLayoutChanged = true;
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        propertyLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == -1 && result.getData() != null) {
                                updateViewDisplay(result.getData().getParcelableExtra("bean"));
                            }
                            Intent data = result.getData();
                            if (data != null && data.getBooleanExtra("is_edit_image", false)) {
                                for (ViewBean viewBean :
                                        projectData().getViews(projectFileBean.getXmlName())) {
                                    updateViewDisplay(viewBean);
                                }
                                if (isFabEnabled) {
                                    updateViewDisplay(
                                            projectData().getFabView(projectFileBean.getXmlName()));
                                }
                            }
                            invalidateOptionsMenu();
                        });
    }

    @Override
    public View onCreateView(LayoutInflater layoutInflater, ViewGroup parent, Bundle bundle) {
        sc_id = requireProjectId();
        ViewGroup viewGroup =
                (ViewGroup) layoutInflater.inflate(R.layout.fr_graphic_editor, parent, false);
        initialize(viewGroup);
        return viewGroup;
    }

    @Override
    public void onStop() {
        super.onStop();
        cancelPropertyPanelWarmUp();
        if (viewProperty != null) {
            viewProperty.saveProperties();
        }
    }
}
