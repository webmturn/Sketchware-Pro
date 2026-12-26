package pro.sketchware.activities.editor.property;

import android.content.Context;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.core.content.FileProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.bumptech.glide.Glide;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import pro.sketchware.R;
import pro.sketchware.beans.ProjectResourceBean;
import pro.sketchware.core.callback.PropertyChangedCallback;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ResourceManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.databinding.ImagePickerItemBinding;
import pro.sketchware.databinding.SearchWithRecyclerViewBinding;
import pro.sketchware.graphics.SvgUtils;
import pro.sketchware.graphics.VectorDrawableLoader;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

public class PropertyResourceItem extends RelativeLayout implements View.OnClickListener {

    private final SvgUtils svgUtils;
    private final Map<String, View> imageCache = new HashMap<>();

    public String scId;
    public String key;
    public String value;
    public boolean useDefaultImage;
    public TextView nameTextView;
    public TextView valueTextView;
    public ImageView imagePreview;
    public ImageView iconView;
    public RadioGroup radioGroup;
    public LinearLayout containerLayout;
    public View propertyMenuItemView;
    public int iconResId;
    public PropertyChangedCallback propertyChangedCallback;

    public PropertyResourceItem(
            Context context, boolean useAttrs, String projectId, boolean useDefault) {
        super(context);
        useDefaultImage = false;
        scId = projectId;
        svgUtils = new SvgUtils(context);
        svgUtils.initImageLoader();
        initializeLayout(context, useAttrs, useDefault);
    }

    public String getKey() {
        return key;
    }

    public void setKey(String propertyKey) {
        key = propertyKey;
        int identifier =
                getResources().getIdentifier(propertyKey, "string", getContext().getPackageName());
        if (identifier > 0) {
            nameTextView.setText(getResources().getString(identifier));
            if ("property_image".equals(key)) {
                iconResId = R.drawable.ic_mtrl_image;
            } else if ("property_background_resource".equals(key)) {
                iconResId = R.drawable.ic_mtrl_background_dots;
            }
            if (propertyMenuItemView.getVisibility() == VISIBLE) {
                ((ImageView) findViewById(R.id.img_icon)).setImageResource(iconResId);
                ((TextView) findViewById(R.id.tv_title))
                        .setText(getContext().getString(identifier));
            } else {
                iconView.setImageResource(iconResId);
            }
        }
    }

    public String getValue() {
        return value;
    }

    public void setValue(String resName) {
        Uri fromFile;
        if (resName != null && !resName.equalsIgnoreCase("NONE")) {
            value = resName;
            valueTextView.setText(resName);
            if (ProjectDataManager.getResourceManager(scId).getImageResType(resName)
                    == ProjectResourceBean.PROJECT_RES_TYPE_RESOURCE) {
                int resId =
                        getContext()
                                .getResources()
                                .getIdentifier(resName, "drawable", getContext().getPackageName());
                if (resId != 0) imagePreview.setImageResource(resId);
                return;
            } else if (resName.equals("default_image")) {
                imagePreview.setImageResource(R.drawable.default_image);
                return;
            } else {
                File file =
                        new File(ProjectDataManager.getResourceManager(scId).getImagePath(resName));
                if (file.exists()) {
                    Context context = getContext();
                    fromFile =
                            FileProvider.getUriForFile(
                                    context, getContext().getPackageName() + ".provider", file);
                    if (file.getAbsolutePath().endsWith(".xml")) {
                        svgUtils.loadImage(
                                imagePreview,
                                SketchwarePaths.getProjectConvertedVectorFilePath(scId, resName));
                        return;
                    }
                    Glide.with(getContext())
                            .load(fromFile)
                            .signature(ResourceManager.getCacheSignature())
                            .error(R.drawable.ic_remove_grey600_24dp)
                            .into(imagePreview);
                    return;
                }
                int fallbackResId =
                        getContext()
                                .getResources()
                                .getIdentifier(resName, "drawable", getContext().getPackageName());
                if (fallbackResId != 0) imagePreview.setImageResource(fallbackResId);
                return;
            }
        }
        value = resName;
        valueTextView.setText(Helper.getResString(R.string.color_none));
        imagePreview.setImageDrawable(null);
        imagePreview.setBackgroundColor(Color.WHITE);
    }

    @Override
    public void onClick(View view) {
        if (UIHelper.isClickThrottled()) {
            return;
        }
        showImagePicker();
    }

    public void setOnPropertyValueChangeListener(PropertyChangedCallback callback) {
        propertyChangedCallback = callback;
    }

    public final void initializeLayout(Context context, boolean useAttrs, boolean useDefault) {
        ViewUtil.inflateLayoutInto(context, this, R.layout.property_resource_item);
        nameTextView = findViewById(R.id.tv_name);
        valueTextView = findViewById(R.id.tv_value);
        imagePreview = findViewById(R.id.view_image);
        iconView = findViewById(R.id.img_left_icon);
        propertyMenuItemView = findViewById(R.id.property_menu_item);
        useDefaultImage = useDefault;
    }

    public final void showImagePicker() {
        SearchWithRecyclerViewBinding binding =
                SearchWithRecyclerViewBinding.inflate(LayoutInflater.from(getContext()));

        ArrayList<String> images = ProjectDataManager.getResourceManager(scId).getImageNames();
        images.addAll(new VectorDrawableLoader().getVectorDrawables(scId));
        images.add(0, useDefaultImage ? "default_image" : "NONE");

        ImagePickerAdapter adapter = new ImagePickerAdapter(images, value);
        binding.recyclerView.setLayoutManager(new LinearLayoutManager(getContext()));
        binding.recyclerView.setAdapter(adapter);

        binding.searchInput.addTextChangedListener(
                new android.text.TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        adapter.filter(s.toString().toLowerCase());
                    }
                });

        new MaterialAlertDialogBuilder(getContext())
                .setTitle(Helper.getText(nameTextView))
                .setIcon(iconResId)
                .setView(binding.getRoot())
                .setPositiveButton(
                        R.string.common_word_select,
                        (v, which) -> {
                            String selected = adapter.getSelected();
                            if (!selected.isEmpty()) {
                                setValue(selected);
                                if (propertyChangedCallback != null) {
                                    propertyChangedCallback.onPropertyChanged(key, selected);
                                }
                            }
                        })
                .setNegativeButton(R.string.common_word_cancel, null)
                .show();
    }

    private class ImagePickerAdapter extends RecyclerView.Adapter<ImagePickerAdapter.ViewHolder> {

        private final ArrayList<String> allImages;
        private final ArrayList<String> filteredImages = new ArrayList<>();
        private String selectedImage;

        ImagePickerAdapter(ArrayList<String> images, String selectedImage) {
            this.allImages = images;
            this.selectedImage = selectedImage;
            this.filteredImages.addAll(images);
        }

        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            ImagePickerItemBinding binding =
                    ImagePickerItemBinding.inflate(
                            LayoutInflater.from(parent.getContext()), parent, false);
            return new ViewHolder(binding);
        }

        @Override
        public void onBindViewHolder(ViewHolder holder, int position) {
            String image = filteredImages.get(position);
            holder.binding.textView.setText(
                    "NONE".equals(image) ? Helper.getResString(R.string.color_none) : image);
            holder.binding.radioButton.setChecked(image.equals(selectedImage));

            View imageView = imageCache.get(image);
            if (imageView == null) {
                imageView = setImageViewContent(image);
                imageCache.put(image, imageView);
            }

            if (imageView.getParent() != null) {
                ((ViewGroup) imageView.getParent()).removeView(imageView);
            }

            holder.binding.layoutImg.removeAllViews();
            holder.binding.layoutImg.addView(imageView);

            holder.binding.transparentOverlay.setOnClickListener(
                    v -> {
                        selectedImage = image;
                        notifyDataSetChanged();
                    });
        }

        @Override
        public int getItemCount() {
            return filteredImages.size();
        }

        public void filter(String query) {
            filteredImages.clear();
            for (String s : allImages) {
                if (s.toLowerCase().contains(query)) {
                    filteredImages.add(s);
                }
            }
            notifyDataSetChanged();
        }

        public String getSelected() {
            return selectedImage;
        }

        static class ViewHolder extends RecyclerView.ViewHolder {
            ImagePickerItemBinding binding;

            ViewHolder(ImagePickerItemBinding b) {
                super(b.getRoot());
                this.binding = b;
            }
        }
    }

    private View setImageViewContent(String image) {
        ImageView imageView = new ImageView(getContext());
        int size = (int) (48 * ViewUtil.dpToPx(getContext(), 1f));
        imageView.setLayoutParams(new LinearLayout.LayoutParams(size, size));
        imageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
        imageView.setBackgroundResource(R.drawable.bg_outline);

        try {
            if ("default_image".equals(image)) {
                imageView.setImageResource(R.drawable.default_image);
            } else {
                File file =
                        new File(ProjectDataManager.getResourceManager(scId).getImagePath(image));
                if (file.exists()) {
                    Uri uri =
                            FileProvider.getUriForFile(
                                    getContext(),
                                    getContext().getPackageName() + ".provider",
                                    file);
                    if (file.getAbsolutePath().endsWith(".xml")) {
                        svgUtils.loadImage(
                                imageView,
                                SketchwarePaths.getProjectConvertedVectorFilePath(scId, image));
                    } else {
                        Glide.with(getContext())
                                .load(uri)
                                .signature(ResourceManager.getCacheSignature())
                                .error(R.drawable.ic_remove_grey600_24dp)
                                .into(imageView);
                    }
                } else {
                    VectorDrawableLoader vectorDrawableLoader = new VectorDrawableLoader();
                    vectorDrawableLoader.setImageVectorFromFile(
                            imageView, vectorDrawableLoader.getVectorFullPath(scId, image), scId);
                }
            }
        } catch (Exception e) {
            imageView.setImageResource(R.drawable.ic_remove_grey600_24dp);
        }

        return imageView;
    }
}
