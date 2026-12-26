package pro.sketchware.activities.editor;

import android.content.Intent;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AccelerateInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.widget.Toolbar;
import androidx.core.view.ViewCompat;
import androidx.core.view.ViewPropertyAnimatorCompat;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.Map;
import pro.sketchware.R;
import pro.sketchware.activities.base.BaseAppCompatActivity;
import pro.sketchware.activities.editor.manage.image.ManageImageActivity;
import pro.sketchware.activities.editor.property.PropertyResourceItem;
import pro.sketchware.activities.editor.property.UserExperienceLevel;
import pro.sketchware.activities.editor.property.ViewPropertyItems;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.callback.PropertyChangedCallback;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectSettings;
import pro.sketchware.core.project.ViewHistoryManager;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.widgets.CustomScrollView;

public class PropertyActivity extends BaseAppCompatActivity implements PropertyChangedCallback {

    private ActivityResultLauncher<Intent> imageManagerLauncher;
    private final ArrayList<Integer> propertyGroups = new ArrayList<>();
    private ProjectFileBean projectFileBean;
    private ViewBean viewBean;
    private ViewPropertyItems propertyItems;
    private boolean isImageEdited;
    private String sc_id;
    private int layoutPosition;

    private LinearLayout content;

    @Override
    public void onPropertyChanged(String key, Object value) {}

    public void setupPropertyItems() {
        propertyItems.setProjectFileBean(projectFileBean);
        propertyItems.initializeProperties(sc_id, viewBean);
        content.addView(propertyItems);
    }

    private void validateImageResources() {
        ArrayList<String> imageNames = ProjectDataManager.getResourceManager(sc_id).getImageNames();
        PropertyResourceItem resourceProperty;
        if (!imageNames.contains(viewBean.layout.backgroundResource)) {
            viewBean.layout.backgroundResource = null;
            resourceProperty = content.findViewWithTag("property_background_resource");
            if (resourceProperty != null) {
                resourceProperty.setValue(viewBean.layout.backgroundResource);
            }
        }

        if (viewBean.type == ViewBean.VIEW_TYPE_WIDGET_IMAGEVIEW
                && !imageNames.contains(viewBean.image.resName)) {
            viewBean.image.resName = "default_image";
            resourceProperty = content.findViewWithTag("property_image");
            if (resourceProperty != null) {
                resourceProperty.setValue(viewBean.image.resName);
            }
        }

        for (String fileName : ProjectDataManager.getFileManager(sc_id).getXmlNames()) {
            for (ViewBean bean :
                    ProjectDataManager.getProjectDataManager(sc_id).getViews(fileName)) {
                if (bean.type == ViewBean.VIEW_TYPE_WIDGET_IMAGEVIEW
                        && !imageNames.contains(bean.image.resName)) {
                    bean.image.resName = "default_image";
                    isImageEdited = true;
                }

                if (!imageNames.contains(bean.layout.backgroundResource)) {
                    bean.layout.backgroundResource = null;
                    isImageEdited = true;
                }
            }
        }

        for (String fileName : ProjectDataManager.getFileManager(sc_id).getJavaNames()) {
            for (Map.Entry<String, ArrayList<BlockBean>> entry :
                    ProjectDataManager.getProjectDataManager(sc_id)
                            .getBlockMap(fileName)
                            .entrySet()) {
                for (BlockBean bean : entry.getValue()) {
                    if ("setImage".equals(bean.opCode)) {
                        if (!imageNames.contains(bean.parameters.get(1))) {
                            bean.parameters.set(1, "default_image");
                        }
                    } else if ("setBgResource".equals(bean.opCode)
                            && !imageNames.contains(bean.parameters.get(1))) {
                        bean.parameters.set(1, "NONE");
                    }
                }
            }
        }
    }

    public void saveAndFinish() {
        ViewBean viewBean;
        if (this.viewBean.id.equals("_fab")) {
            viewBean =
                    ProjectDataManager.getProjectDataManager(sc_id)
                            .getFabView(projectFileBean.getXmlName());
        } else {
            viewBean =
                    ProjectDataManager.getProjectDataManager(sc_id)
                            .getViewBean(projectFileBean.getXmlName(), this.viewBean.preId);
        }

        ViewHistoryManager.getInstance(sc_id)
                .recordUpdate(projectFileBean.getXmlName(), viewBean.clone(), this.viewBean);
        viewBean.copy(this.viewBean);
        Intent resultIntent = new Intent();
        resultIntent.putExtra("view_id", this.viewBean.id);
        resultIntent.putExtra("is_edit_image", isImageEdited);
        resultIntent.putExtra("bean", viewBean);
        setResult(RESULT_OK, resultIntent);
        finish();
    }

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getOnBackPressedDispatcher()
                .addCallback(
                        this,
                        new OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                propertyItems.applyPropertyValues(viewBean);
                                saveAndFinish();
                            }
                        });
        imageManagerLauncher =
                registerForActivityResult(
                        new ActivityResultContracts.StartActivityForResult(),
                        result -> {
                            if (result.getResultCode() == RESULT_OK
                                    && sc_id != null
                                    && !sc_id.isEmpty()) {
                                validateImageResources();
                            }
                        });
        setContentView(R.layout.property);

        content = findViewById(R.id.content);
        CustomScrollView scrollView = findViewById(R.id.scroll_view);
        RecyclerView propertyGroupList = findViewById(R.id.property_group_list);

        if (!isStoragePermissionGranted()) {
            finish();
        }

        UserExperienceLevel w = new UserExperienceLevel(getApplicationContext());

        Toolbar toolbar = findViewById(R.id.toolbar);
        setSupportActionBar(toolbar);
        findViewById(R.id.layout_main_logo).setVisibility(View.GONE);
        getSupportActionBar().setTitle(Helper.getResString(R.string.edit_view_properties_title));
        getSupportActionBar().setDisplayHomeAsUpEnabled(true);
        getSupportActionBar().setDisplayShowTitleEnabled(true);
        toolbar.setNavigationOnClickListener(v -> getOnBackPressedDispatcher().onBackPressed());

        propertyGroups.add(1);
        propertyGroups.add(2);
        propertyGroups.add(3);
        propertyGroups.add(4);

        propertyGroupList.setLayoutManager(
                new LinearLayoutManager(getApplicationContext(), RecyclerView.VERTICAL, false));
        propertyGroupList.setAdapter(new ItemAdapter());

        if (savedInstanceState != null) {
            sc_id = savedInstanceState.getString("sc_id");
            projectFileBean = savedInstanceState.getParcelable("project_file");
            viewBean = savedInstanceState.getParcelable("bean");
        } else {
            sc_id = getIntent().getStringExtra("sc_id");
            projectFileBean = getIntent().getParcelableExtra("project_file");
            viewBean = getIntent().getParcelableExtra("bean");
        }

        if (sc_id == null || sc_id.isEmpty()) {
            finish();
            return;
        }

        String viewId;
        if (viewBean.id.charAt(0) == '_') {
            viewId = viewBean.id.substring(1);
        } else {
            viewId = viewBean.id;
        }

        toolbar.setSubtitle(viewId);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        getMenuInflater().inflate(R.menu.property_menu, menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(@NonNull MenuItem menuItem) {
        if (menuItem.getItemId() == R.id.menu_add_image_res) {
            openImageManager();
        }
        return super.onOptionsItemSelected(menuItem);
    }

    @Override
    public void onPostCreate(Bundle savedInstanceState) {
        super.onPostCreate(savedInstanceState);
        propertyItems = new ViewPropertyItems(this);
        propertyItems.setProjectSettings(new ProjectSettings(sc_id));
        propertyItems.setOrientation(LinearLayout.VERTICAL);
        setupPropertyItems();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (!isStoragePermissionGranted()) {
            finish();
        }
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        outState.putString("sc_id", sc_id);
        outState.putParcelable("project_file", projectFileBean);
        outState.putParcelable("bean", viewBean);
        super.onSaveInstanceState(outState);
    }

    public void openImageManager() {
        Intent intent = new Intent(getApplicationContext(), ManageImageActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        intent.putExtra("sc_id", sc_id);
        imageManagerLauncher.launch(intent);
    }

    public class ItemAdapter extends RecyclerView.Adapter<ItemAdapter.ViewHolder> {

        @Override
        public int getItemCount() {
            return propertyGroups.size();
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            ViewPropertyAnimatorCompat propertyAnimator;
            ColorMatrix colorMatrix;
            ColorMatrixColorFilter colorFilter;
            if (layoutPosition == position) {
                propertyAnimator = ViewCompat.animate(holder.imgIcon);
                propertyAnimator.scaleX(1.1F);
                propertyAnimator.scaleY(1.1F);
                propertyAnimator.setDuration(300L);
                propertyAnimator.setInterpolator(new AccelerateInterpolator());
                propertyAnimator.start();
                propertyAnimator = ViewCompat.animate(holder.imgIcon);
                propertyAnimator.scaleX(1.1F);
                propertyAnimator.scaleY(1.1F);
                propertyAnimator.setDuration(300L);
                propertyAnimator.setInterpolator(new AccelerateInterpolator());
                propertyAnimator.start();
                holder.pointerLeft.setVisibility(View.VISIBLE);
                colorMatrix = new ColorMatrix();
                colorMatrix.setSaturation(1.0F);
                colorFilter = new ColorMatrixColorFilter(colorMatrix);
            } else {
                propertyAnimator = ViewCompat.animate(holder.imgIcon);
                propertyAnimator.scaleX(1.0F);
                propertyAnimator.scaleY(1.0F);
                propertyAnimator.setDuration(300L);
                propertyAnimator.setInterpolator(new DecelerateInterpolator());
                propertyAnimator.start();
                propertyAnimator = ViewCompat.animate(holder.imgIcon);
                propertyAnimator.scaleX(1.0F);
                propertyAnimator.scaleY(1.0F);
                propertyAnimator.setDuration(300L);
                propertyAnimator.setInterpolator(new DecelerateInterpolator());
                propertyAnimator.start();
                holder.pointerLeft.setVisibility(View.GONE);
                colorMatrix = new ColorMatrix();
                colorMatrix.setSaturation(0.0F);
                colorFilter = new ColorMatrixColorFilter(colorMatrix);
            }

            holder.imgIcon.setColorFilter(colorFilter);
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            return new ViewHolder(
                    LayoutInflater.from(parent.getContext())
                            .inflate(R.layout.common_category_triangle_item, parent, false));
        }

        public class ViewHolder extends RecyclerView.ViewHolder implements View.OnClickListener {
            public ImageView imgIcon;
            public TextView tvName;
            public View pointerLeft;

            public ViewHolder(View itemView) {
                super(itemView);
                imgIcon = itemView.findViewById(R.id.img_icon);
                tvName = itemView.findViewById(R.id.tv_name);
                pointerLeft = itemView.findViewById(R.id.pointer_left);
                pointerLeft.setBackgroundResource(R.drawable.triangle_point_left_primary);
                itemView.setOnClickListener(this);
            }

            @Override
            public void onClick(View view) {
                if (!UIHelper.isClickThrottled()) {
                    int pos = getLayoutPosition();
                    if (pos != RecyclerView.NO_POSITION) {
                        if (pos != layoutPosition) {
                            notifyItemChanged(layoutPosition);
                            layoutPosition = pos;
                            notifyItemChanged(layoutPosition);
                            switch (propertyGroups.get(layoutPosition)) {
                                case 1 -> propertyItems.addLayoutProperties(viewBean);
                                case 2 -> propertyItems.addTextProperties(viewBean);
                                case 3 -> propertyItems.addImageAndTransformProperties(viewBean);
                                case 4 -> propertyItems.addInjectProperties(viewBean);
                            }
                        }
                    }
                }
            }
        }
    }
}
