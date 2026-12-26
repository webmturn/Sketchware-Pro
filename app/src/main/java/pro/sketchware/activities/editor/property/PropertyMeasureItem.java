package pro.sketchware.activities.editor.property;

import android.annotation.SuppressLint;
import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import pro.sketchware.R;
import pro.sketchware.core.callback.PropertyChangedCallback;
import pro.sketchware.core.project.SketchwareConstants;
import pro.sketchware.core.validation.MinMaxInputValidator;
import pro.sketchware.databinding.PropertyPopupMeasurementBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;
import pro.sketchware.util.format.FormatUtil;
import pro.sketchware.util.locale.PropertyDisplayNames;

@SuppressLint("ViewConstructor")
public class PropertyMeasureItem extends RelativeLayout implements View.OnClickListener {

    private String key = "";
    private int measureValue = -1;
    private TextView tvName;
    private TextView tvValue;
    private ImageView imgLeftIcon;
    private View propertyMenuItem;
    private PropertyChangedCallback valueChangeListener;
    private boolean isWrapContent = true;
    private boolean isCustomValue = true;
    private int imgLeftIconDrawableResId;

    public PropertyMeasureItem(Context context, boolean useAttrs) {
        super(context);
        initialize(context, useAttrs);
    }

    private void setIcon(ImageView imageView) {
        if (key.equals("property_layout_width")) {
            imgLeftIconDrawableResId = R.drawable.ic_mtrl_width;
        } else if (key.equals("property_layout_height")) {
            imgLeftIconDrawableResId = R.drawable.ic_mtrl_height;
        }
        imageView.setImageResource(imgLeftIconDrawableResId);
    }

    public String getKey() {
        return key;
    }

    public void setKey(String key) {
        this.key = key;
        int identifier = getResources().getIdentifier(key, "string", getContext().getPackageName());
        if (identifier > 0) {
            tvName.setText(Helper.getResString(identifier));
            if (propertyMenuItem.getVisibility() == VISIBLE) {
                setIcon(findViewById(R.id.img_icon));
                ((TextView) findViewById(R.id.tv_title)).setText(Helper.getResString(identifier));
                return;
            }
            setIcon(imgLeftIcon);
        }
    }

    public int getValue() {
        return measureValue;
    }

    public void setValue(int value) {
        measureValue = value;
        if (!isWrapContent && value == LayoutParams.WRAP_CONTENT) {
            tvValue.setText(
                    PropertyDisplayNames.get(
                            getContext(),
                            key,
                            SketchwareConstants.getPropertyValueString(
                                    key, LayoutParams.MATCH_PARENT)));
        } else if (isCustomValue || value < 0) {
            tvValue.setText(
                    PropertyDisplayNames.get(
                            getContext(),
                            key,
                            SketchwareConstants.getPropertyValueString(key, value)));
        } else {
            tvValue.setText(
                    PropertyDisplayNames.get(
                            getContext(),
                            key,
                            SketchwareConstants.getPropertyValueString(
                                    key, LayoutParams.WRAP_CONTENT)));
        }
    }

    @Override
    public void onClick(View v) {
        if (!UIHelper.isClickThrottled()) {
            showDialog();
        }
    }

    public void setItemEnabled(int itemEnabled) {
        boolean isMatchParent = (itemEnabled & 1) == 1;
        isWrapContent = (itemEnabled & 2) == 2;
        isCustomValue = (itemEnabled & 4) == 4;
    }

    public void setOnPropertyValueChangeListener(
            PropertyChangedCallback onPropertyValueChangeListener) {
        valueChangeListener = onPropertyValueChangeListener;
    }

    private void initialize(Context context, boolean useAttrs) {
        ViewUtil.inflateLayoutInto(context, this, R.layout.property_selector_item);
        tvName = findViewById(R.id.tv_name);
        tvValue = findViewById(R.id.tv_value);
        imgLeftIcon = findViewById(R.id.img_left_icon);
        propertyMenuItem = findViewById(R.id.property_menu_item);
    }

    private void showDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(Helper.getText(tvName));
        dialog.setIcon(imgLeftIconDrawableResId);

        PropertyPopupMeasurementBinding binding =
                PropertyPopupMeasurementBinding.inflate(LayoutInflater.from(getContext()));
        binding.tiInput.setHint(
                String.format(
                        Helper.getResString(R.string.property_enter_value),
                        Helper.getText(tvName)));

        MinMaxInputValidator minMaxInputValidator =
                new MinMaxInputValidator(getContext(), binding.tiInput, 0, 999);

        binding.rgWidthHeight.setOnCheckedChangeListener(
                (group, checkedId) -> {
                    if (checkedId == R.id.rb_directinput) {
                        binding.directInput.setVisibility(VISIBLE);
                        minMaxInputValidator.setText(Helper.getText(binding.edInput));
                    } else {
                        binding.directInput.setVisibility(GONE);
                    }
                });
        binding.rgWidthHeight.clearCheck();
        if (measureValue >= 0) {
            if (isCustomValue) {
                binding.rgWidthHeight.check(R.id.rb_directinput);
                minMaxInputValidator.setText(String.valueOf(measureValue));
                binding.directInput.setVisibility(VISIBLE);
            } else {
                binding.rgWidthHeight.check(R.id.rb_wrapcontent);
            }
        } else if (measureValue == LayoutParams.MATCH_PARENT) {
            binding.rgWidthHeight.check(R.id.rb_matchparent);
        } else if (isWrapContent) {
            binding.rgWidthHeight.check(R.id.rb_wrapcontent);
        } else {
            binding.rgWidthHeight.check(R.id.rb_matchparent);
        }

        binding.tvInputDp.setVisibility(View.GONE);
        binding.tiInput.setSuffixText("dp");

        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_select),
                (v, which) -> {
                    int checkedRadioButtonId = binding.rgWidthHeight.getCheckedRadioButtonId();
                    if (checkedRadioButtonId == R.id.rb_matchparent) {
                        setValue(LayoutParams.MATCH_PARENT);
                    } else if (checkedRadioButtonId == R.id.rb_wrapcontent) {
                        setValue(LayoutParams.WRAP_CONTENT);
                    } else if (minMaxInputValidator.isValid()) {
                        setValue(
                                FormatUtil.safeParseInt(
                                        Helper.getText(binding.edInput), measureValue));
                    } else {
                        return;
                    }
                    if (valueChangeListener != null) {
                        valueChangeListener.onPropertyChanged(key, measureValue);
                    }
                    v.dismiss();
                });
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }
}
