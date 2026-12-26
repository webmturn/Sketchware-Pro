package pro.sketchware.activities.editor.manage;

import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import androidx.annotation.NonNull;
import java.util.ArrayList;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.view.ItemView;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.WidgetCollectionBean;
import pro.sketchware.core.project.ImageCollectionManager;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.project.WidgetCollectionManager;
import pro.sketchware.core.validation.UniqueNameValidator;
import pro.sketchware.databinding.ManageCollectionShowWidgetBinding;
import pro.sketchware.util.DeviceUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UI;
import pro.sketchware.util.UIHelper;

public class ShowWidgetCollectionActivity extends BaseAppCompatActivity
        implements View.OnClickListener {
    private String widgetName;
    private EditText widgetNameInput;
    private UniqueNameValidator widgetNameValidator;
    private ManageCollectionShowWidgetBinding binding;

    private ItemView loadViews(ArrayList<ViewBean> views) {
        ItemView selectedItemView = null;
        for (ViewBean view : views) {
            if (views.indexOf(view) == 0) {
                view.parent = "root";
                view.parentType = ViewBean.VIEW_TYPE_LAYOUT_LINEAR;
                view.preParent = null;
                view.preParentType = -1;
                selectedItemView = loadView(view);
            } else {
                loadView(view);
            }
        }
        return selectedItemView;
    }

    private void setActionContainerHeight() {
        binding.layoutButton.measure(0, 0);
        binding.scrollView.setLayoutParams(
                new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        getResources().getDisplayMetrics().heightPixels
                                - DeviceUtil.getToolbarHeight(getApplicationContext())
                                - UI.getStatusBarHeight(getApplicationContext())
                                - binding.layoutButton.getMeasuredHeight()));
        binding.scrollView.requestLayout();
    }

    @Override
    public void onClick(View v) {
        int id = v.getId();
        if (id == R.id.img_back) {
            getOnBackPressedDispatcher().onBackPressed();
        } else if (id == R.id.save_button && widgetNameValidator.isValid()) {
            CollectionDialogs.finishRename(
                    this,
                    WidgetCollectionManager.getInstance()
                            .renameWidget(widgetName, Helper.getText(widgetNameInput), true));
        }
    }

    @Override
    public void onConfigurationChanged(@NonNull Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        setActionContainerHeight();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ManageCollectionShowWidgetBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        setSupportActionBar(binding.toolbar);
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowTitleEnabled(true);

        binding.toolbar.setNavigationOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        getOnBackPressedDispatcher().onBackPressed();
                    }
                });

        widgetName = getIntent().getStringExtra("widget_name");
        String sc_id = getIntent().getStringExtra("sc_id");
        binding.pane.initialize(sc_id, true);
        binding.pane.setVerticalScrollBarEnabled(true);
        ResourceManager resources =
                new ResourceManager(
                        "", SketchwarePaths.getCollectionPath() + "/image/data/", "", "");
        resources.images = ImageCollectionManager.getInstance().getResources();
        binding.pane.setResourceManager(resources);
        widgetNameInput = binding.edInput.getEditText();
        widgetNameInput.setPrivateImeOptions("defaultInputmode=english;");
        widgetNameInput.setText(widgetName);
        binding.edInput.setHint(
                Helper.getResString(R.string.design_manager_widget_hint_enter_widget_name));
        binding.saveButton.setOnClickListener(this);
        widgetNameValidator =
                new UniqueNameValidator(
                        this,
                        binding.edInput.getTextInputLayout(),
                        WidgetCollectionManager.getInstance().getWidgetNames());
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        WidgetCollectionBean widget =
                WidgetCollectionManager.getInstance().getWidgetByName(widgetName);
        if (widget != null) {
            loadViews(widget.widgets);
            setActionContainerHeight();
        } else {
            SketchwareUtil.toastError(Helper.getResString(R.string.error_corrupt_block));
            finish();
        }
    }

    private ItemView loadView(ViewBean view) {
        View v = binding.pane.createItemView(view);
        binding.pane.addViewAndUpdateIndex(v);
        return (ItemView) v;
    }
}
