package pro.sketchware.activities.editor.property;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import pro.sketchware.R;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.callback.PropertyChangedCallback;
import pro.sketchware.core.layout.relativelayout.RelativeLayoutAttributes;
import pro.sketchware.core.layout.relativelayout.RelativeLayoutRelationValidator;
import pro.sketchware.databinding.PropertyInputItemBinding;
import pro.sketchware.databinding.PropertyPopupParentAttrBinding;
import pro.sketchware.databinding.PropertySwitchItemSinglelineBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchwareUtil;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

@SuppressLint("ViewConstructor")
public class PropertyAttributesItem extends LinearLayout implements View.OnClickListener {
    private static final String[] PARENT_RELATIVE = {
        "android:layout_centerInParent",
        "android:layout_centerVertical",
        "android:layout_centerHorizontal",
        "android:layout_toStartOf",
        "android:layout_toEndOf",
        "android:layout_toLeftOf",
        "android:layout_toRightOf",
        "android:layout_above",
        "android:layout_below",
        "android:layout_alignStart",
        "android:layout_alignEnd",
        "android:layout_alignLeft",
        "android:layout_alignRight",
        "android:layout_alignTop",
        "android:layout_alignBottom",
        "android:layout_alignParentStart",
        "android:layout_alignParentEnd",
        "android:layout_alignParentLeft",
        "android:layout_alignParentRight",
        "android:layout_alignParentTop",
        "android:layout_alignParentBottom",
        "android:layout_alignBaseline"
    };
    public static List<String> RELATIVE_IDS = RelativeLayoutAttributes.RELATIVE_ID_ATTRIBUTES;

    private final ArrayList<ViewBean> beans = new ArrayList<>();
    private String key = "";
    private HashMap<String, String> value = new HashMap<>();
    private TextView tvName;
    private TextView tvValue;
    private View propertyMenuItem;
    private ImageView imgLeftIcon;
    private PropertyChangedCallback valueChangeListener;
    private ViewBean bean;
    private List<String> ids = new ArrayList<>();

    public PropertyAttributesItem(Context context, boolean useAttrs) {
        super(context);
        initialize(context, useAttrs);
    }

    private void initialize(Context context, boolean useAttrs) {
        ViewUtil.inflateLayoutInto(context, this, R.layout.property_input_item);
        tvName = findViewById(R.id.tv_name);
        tvValue = findViewById(R.id.tv_value);
        imgLeftIcon = findViewById(R.id.img_left_icon);
        propertyMenuItem = findViewById(R.id.property_menu_item);
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        UIHelper.disableTemporarily(this);
        this.key = key;
        int identifier = getResources().getIdentifier(key, "string", getContext().getPackageName());
        if (identifier > 0) {
            tvName.setText(Helper.getResString(identifier));
            int icon = R.drawable.ic_property_parent_attr;
            if (propertyMenuItem.getVisibility() == VISIBLE) {
                ((ImageView) findViewById(R.id.img_icon)).setImageResource(icon);
                ((TextView) findViewById(R.id.tv_title)).setText(Helper.getResString(identifier));
                return;
            }
            tvValue.setText(Helper.getResString(R.string.property_configure_parent_attrs));
            imgLeftIcon.setImageResource(icon);
        }
    }

    public void setBean(ViewBean bean) {
        this.bean = bean.clone();
    }

    public void setBeans(ArrayList<ViewBean> beans) {
        this.beans.addAll(beans);
    }

    public void setAvailableIds(List<String> ids) {
        this.ids = ids;
    }

    public void setOnPropertyValueChangeListener(
            PropertyChangedCallback onPropertyValueChangeListener) {
        valueChangeListener = onPropertyValueChangeListener;
    }

    public HashMap<String, String> getValue() {
        return value;
    }

    public void setValue(HashMap<String, String> value) {
        this.value = new HashMap<>(value);
    }

    @Override
    public void onClick(View v) {
        showParentAttributes();
    }

    private void showParentAttributes() {
        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        var binding = PropertyPopupParentAttrBinding.inflate(LayoutInflater.from(getContext()));
        dialog.setContentView(binding.getRoot());
        dialog.show();

        binding.viewId.setText(bean.id);

        var adapter = new AttributesAdapter();
        binding.recyclerView.setAdapter(adapter);
        var dividerItemDecoration =
                new DividerItemDecoration(
                        binding.recyclerView.getContext(), LinearLayoutManager.VERTICAL);
        binding.recyclerView.addItemDecoration(dividerItemDecoration);
        List<String> keys = new ArrayList<>(value.keySet());
        adapter.submitList(keys);

        binding.add.setOnClickListener(
                v -> {
                    List<String> list = new ArrayList<>();
                    for (String attr : PARENT_RELATIVE) {
                        if (!value.containsKey(attr)) {
                            list.add(attr);
                        }
                    }
                    new MaterialAlertDialogBuilder(getContext())
                            .setTitle(R.string.dialog_title_choose_attr)
                            .setAdapter(
                                    new ArrayAdapter<>(
                                            getContext(),
                                            android.R.layout.simple_list_item_1,
                                            list),
                                    (d, w) -> {
                                        var attr = list.get(w);
                                        if (RELATIVE_IDS.contains(attr)) {
                                            new MaterialAlertDialogBuilder(getContext())
                                                    .setTitle(R.string.dialog_title_choose_id)
                                                    .setAdapter(
                                                            new ArrayAdapter<>(
                                                                    getContext(),
                                                                    android.R.layout
                                                                            .simple_list_item_1,
                                                                    ids),
                                                            (d2, w2) -> {
                                                                var id = ids.get(w2);
                                                                if (new RelativeLayoutRelationValidator(
                                                                                beans, bean)
                                                                        .isLegalAttribute(
                                                                                id, attr)) {
                                                                    value.put(attr, id);
                                                                    if (valueChangeListener != null)
                                                                        valueChangeListener
                                                                                .onPropertyChanged(
                                                                                        key, value);
                                                                    adapter.submitList(
                                                                            new ArrayList<>(
                                                                                    value
                                                                                            .keySet()));
                                                                } else {
                                                                    SketchwareUtil.toastError(
                                                                            Helper.getResString(
                                                                                    R.string
                                                                                            .error_circular_rel_layout));
                                                                }
                                                            })
                                                    .setNegativeButton(
                                                            R.string.common_word_cancel,
                                                            (d2, which) -> d.dismiss())
                                                    .show();
                                        } else {
                                            value.put(attr, "false");
                                            if (valueChangeListener != null)
                                                valueChangeListener.onPropertyChanged(key, value);
                                            adapter.submitList(new ArrayList<>(value.keySet()));
                                        }
                                    })
                            .setNegativeButton(
                                    R.string.common_word_cancel, (d, which) -> d.dismiss())
                            .show();
                });
    }

    private class AttributesAdapter extends ListAdapter<String, RecyclerView.ViewHolder> {

        private static final DiffUtil.ItemCallback<String> DIFF_CALLBACK =
                new DiffUtil.ItemCallback<>() {
                    @Override
                    public boolean areItemsTheSame(
                            @NonNull String oldItem, @NonNull String newItem) {
                        return oldItem.equals(newItem);
                    }

                    @Override
                    public boolean areContentsTheSame(
                            @NonNull String oldItem, @NonNull String newItem) {
                        return true;
                    }
                };

        public AttributesAdapter() {
            super(DIFF_CALLBACK);
        }

        @Override
        public int getItemViewType(int position) {
            if (RELATIVE_IDS.contains(getItem(position))) {
                return 1;
            } else {
                return 0;
            }
        }

        @NonNull
        @Override
        public RecyclerView.ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout root = new FrameLayout(parent.getContext());
            if (viewType == 1) {
                return new IdsViewHolder(root);
            } else {
                return new BooleanViewHolder(root);
            }
        }

        @Override
        public void onBindViewHolder(@NonNull RecyclerView.ViewHolder holder, int position) {
            if (holder instanceof IdsViewHolder idsHolder) {
                idsHolder.bind(getItem(position));
            } else if (holder instanceof BooleanViewHolder booleanHolder) {
                booleanHolder.bind(getItem(position));
            }
        }

        private class IdsViewHolder extends RecyclerView.ViewHolder {
            private final PropertyInputItemBinding binding;

            public IdsViewHolder(FrameLayout view) {
                super(view);
                binding =
                        PropertyInputItemBinding.inflate(
                                LayoutInflater.from(view.getContext()), view, true);
            }

            void bind(String attr) {
                binding.tvName.setText(attr);
                binding.tvValue.setText("@id/" + value.get(attr));
                binding.imgLeftIcon.setImageResource(R.drawable.ic_mtrl_code);
                binding.getRoot().findViewById(R.id.property_menu_item).setVisibility(View.GONE);
                itemView.setOnClickListener(
                        v -> {
                            var filteredIds = new ArrayList<>(ids);
                            filteredIds.remove(value.get(attr));
                            new MaterialAlertDialogBuilder(getContext())
                                    .setTitle(R.string.dialog_title_choose_id)
                                    .setAdapter(
                                            new ArrayAdapter<>(
                                                    getContext(),
                                                    android.R.layout.simple_list_item_1,
                                                    filteredIds),
                                            (d, w) -> {
                                                var id = filteredIds.get(w);
                                                value.put(attr, id);
                                                binding.tvValue.setText("@id/" + id);
                                                if (valueChangeListener != null)
                                                    valueChangeListener.onPropertyChanged(
                                                            key, value);
                                            })
                                    .setNegativeButton(
                                            R.string.common_word_cancel, (d, which) -> d.dismiss())
                                    .show();
                        });
                itemView.setOnLongClickListener(
                        v -> {
                            MaterialAlertDialogBuilder dialog =
                                    new MaterialAlertDialogBuilder(getContext());
                            dialog.setTitle(R.string.dialog_title_delete);
                            dialog.setMessage(
                                    String.format(
                                            Helper.getResString(R.string.dialog_msg_delete_attr),
                                            attr));
                            dialog.setPositiveButton(
                                    R.string.common_word_yes,
                                    (view, which) -> {
                                        value.remove(attr);
                                        if (valueChangeListener != null)
                                            valueChangeListener.onPropertyChanged(key, value);
                                        submitList(new ArrayList<>(value.keySet()));
                                        view.dismiss();
                                    });
                            dialog.setNegativeButton(
                                    R.string.common_word_no, (view, which) -> view.dismiss());
                            dialog.show();
                            return true;
                        });
            }
        }

        private class BooleanViewHolder extends RecyclerView.ViewHolder {
            private final PropertySwitchItemSinglelineBinding binding;

            public BooleanViewHolder(FrameLayout view) {
                super(view);
                binding =
                        PropertySwitchItemSinglelineBinding.inflate(
                                LayoutInflater.from(view.getContext()), view, true);
            }

            void bind(String attr) {
                binding.tvName.setText(attr);
                binding.imgLeftIcon.setImageResource(R.drawable.ic_mtrl_code);
                binding.getRoot().findViewById(R.id.property_menu_item).setVisibility(View.GONE);
                binding.switchValue.setChecked(Boolean.parseBoolean(value.get(attr)));
                itemView.setOnClickListener(
                        v -> {
                            binding.switchValue.setChecked(!binding.switchValue.isChecked());
                            value.put(attr, String.valueOf(binding.switchValue.isChecked()));
                            if (valueChangeListener != null)
                                valueChangeListener.onPropertyChanged(key, value);
                        });
                itemView.setOnLongClickListener(
                        v -> {
                            MaterialAlertDialogBuilder dialog =
                                    new MaterialAlertDialogBuilder(getContext());
                            dialog.setTitle(R.string.dialog_title_delete);
                            dialog.setMessage(
                                    String.format(
                                            Helper.getResString(R.string.dialog_msg_delete_attr),
                                            attr));
                            dialog.setPositiveButton(
                                    R.string.common_word_yes,
                                    (view, which) -> {
                                        value.remove(attr);
                                        if (valueChangeListener != null)
                                            valueChangeListener.onPropertyChanged(key, value);
                                        submitList(new ArrayList<>(value.keySet()));
                                        view.dismiss();
                                    });

                            dialog.setNegativeButton(
                                    R.string.common_word_no, (view, which) -> view.dismiss());
                            dialog.show();
                            return true;
                        });
            }
        }
    }
}
