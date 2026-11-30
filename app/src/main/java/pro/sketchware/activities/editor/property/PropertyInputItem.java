package pro.sketchware.activities.editor.property;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.RelativeLayout;
import android.widget.TextView;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.DiffUtil;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.ListAdapter;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.bottomsheet.BottomSheetDialog;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.slider.Slider;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputLayout;
import java.io.IOException;
import java.io.StringReader;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;
import org.xmlpull.v1.XmlPullParserFactory;
import pro.sketchware.R;
import pro.sketchware.activities.editor.code.highlight.SyntaxScheme;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.callback.PropertyChangedCallback;
import pro.sketchware.core.codegen.ActivityCodeGenerator;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.SketchwarePaths;
import pro.sketchware.core.resources.StringResourceResolver;
import pro.sketchware.core.validation.LengthRangeValidator;
import pro.sketchware.core.validation.NumberRangeValidator;
import pro.sketchware.core.validation.PropertyNameValidator;
import pro.sketchware.databinding.PropertyInputItemBinding;
import pro.sketchware.databinding.PropertyPopupHybridBinding;
import pro.sketchware.databinding.PropertyPopupInputTextBinding;
import pro.sketchware.databinding.PropertyPopupParentAttrBinding;
import pro.sketchware.util.BaseTextWatcher;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.MapValueHelper;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

@SuppressLint("ViewConstructor")
public class PropertyInputItem extends RelativeLayout implements View.OnClickListener {

    private final String stringsStart = "@string/";
    private final ArrayList<HashMap<String, Object>> stringsListMap = new ArrayList<>();
    private Context context;
    private String typeView = "";
    private String key = "";
    private String value = "";
    private ImageView imgLeftIcon;
    private int icon;
    private TextView tvName;
    private TextView tvValue;
    private View propertyItem;
    private View propertyMenuItem;
    private String sc_id;
    private ProjectFileBean projectFileBean;
    private PropertyChangedCallback valueChangeListener;
    private List<String> keysList = new ArrayList<>();
    private ViewBean bean;

    public PropertyInputItem(Context context, boolean useAttrs) {
        super(context);
        initialize(context, useAttrs);
    }

    private void setIcon(ImageView imageView) {
        switch (key) {
            case "property_id" -> icon = R.drawable.ic_mtrl_id;
            case "property_text" -> icon = R.drawable.ic_mtrl_text_select;
            case "property_hint" -> icon = R.drawable.ic_mtrl_bulb;
            case "property_weight", "property_weight_sum" -> icon = R.drawable.ic_mtrl_weight;
            case "property_elevation" -> icon = R.drawable.ic_mtrl_elevation;
            case "property_rotate" -> icon = R.drawable.ic_mtrl_rotate;
            case "property_lines" -> icon = R.drawable.ic_mtrl_numbers;
            case "property_progress" -> icon = R.drawable.ic_mtrl_prog_min;
            case "property_max" -> icon = R.drawable.ic_mtrl_prog_max;
            case "property_alpha" -> icon = R.drawable.ic_mtrl_opacity_full;
            case "property_translation_x" -> icon = R.drawable.ic_mtrl_move_x;
            case "property_translation_y" -> icon = R.drawable.ic_mtrl_move_y;
            case "property_scale_y" -> icon = R.drawable.ic_mtrl_scale_y;
            case "property_scale_x" -> icon = R.drawable.ic_mtrl_scale_x;
            case "property_inject" -> icon = R.drawable.ic_mtrl_code;
            case "property_convert" -> icon = R.drawable.ic_mtrl_switch;
            case "property_text_size" -> icon = R.drawable.ic_mtrl_font;
        }
        imageView.setImageResource(icon);
    }

    public void setTypeView(String typeView) {
        this.typeView = typeView;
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

    public String getValue() {
        return value;
    }

    public void setValue(String value) {
        this.value = value;
        tvValue.setText(value);
    }

    public void setBean(ViewBean bean) {
        this.bean = bean;
    }

    private float safeParseFloat(String val, float defaultValue) {
        if (val == null || val.isEmpty()) return defaultValue;
        try {
            float parsed = Float.parseFloat(val);
            return Float.isFinite(parsed) ? parsed : defaultValue;
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Override
    public void onClick(View v) {
        if (!UIHelper.isClickThrottled()) {
            switch (key) {
                case "property_id" -> showViewIdDialog();
                case "property_text", "property_hint" -> showTextInputDialog(9999, false);
                case "property_rotate" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 0f),
                                -360f,
                                360f,
                                1f,
                                true);
                case "property_alpha" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 1f),
                                0f,
                                1f,
                                0.1f,
                                false);
                case "property_translation_x", "property_translation_y" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 0f),
                                -200f,
                                200f,
                                1f,
                                true);
                case "property_scale_x", "property_scale_y" -> {
                    float currentVal = safeParseFloat(value, 1f);
                    float maxRange = Math.max(10f, currentVal * 1.2f);
                    showHybridSliderDialog(
                            Helper.getText(tvName), currentVal, 0.1f, maxRange, 0.1f, false);
                }

                case "property_text_size" -> {
                    float currentVal = safeParseFloat(value, 14f);
                    float maxRange = Math.max(100f, currentVal);
                    float minRange = Math.min(10f, currentVal);
                    showHybridSliderDialog(
                            Helper.getText(tvName), currentVal, minRange, maxRange, 1f, true);
                }
                case "property_weight", "property_weight_sum" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 0f),
                                0f,
                                10f,
                                1f,
                                true);
                case "property_elevation" -> {
                    float currentVal = safeParseFloat(value, 0f);
                    float maxRange = Math.max(24f, currentVal);
                    showHybridSliderDialog(
                            Helper.getText(tvName), currentVal, 0f, maxRange, 1f, true);
                }
                case "property_lines" -> {
                    float currentVal = safeParseFloat(value, 0f);
                    float maxRange = Math.max(20f, currentVal);
                    float minRange = Math.min(0f, currentVal);
                    showHybridSliderDialog(
                            Helper.getText(tvName), currentVal, minRange, maxRange, 1f, true);
                }
                case "property_max" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 100f),
                                1f,
                                1000f,
                                1f,
                                true);
                case "property_progress" -> {
                    float maxValue = bean != null ? bean.max : 100f;
                    showHybridSliderDialog(
                            Helper.getText(tvName),
                            safeParseFloat(value, 0f),
                            0f,
                            maxValue,
                            1f,
                            true);
                }
                case "property_divider_height" ->
                        showHybridSliderDialog(
                                Helper.getText(tvName),
                                safeParseFloat(value, 1f),
                                0f,
                                50f,
                                1f,
                                true);
                case "property_convert" -> showAutoCompleteDialog();
                case "property_inject" -> showInjectDialog();
            }
        }
    }

    private void showHybridSliderDialog(
            String propertyName,
            float currentValue,
            float minValue,
            float maxValue,
            float stepSize,
            boolean isInteger) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(propertyName);
        dialog.setIcon(icon);

        PropertyPopupHybridBinding binding =
                PropertyPopupHybridBinding.inflate(LayoutInflater.from(getContext()));

        float validCurrentValue = Math.max(minValue, Math.min(maxValue, currentValue));
        SliderAnimation valueAnimation = new SliderAnimation();

        BigDecimal step = new BigDecimal(Float.toString(stepSize));
        float sliderMin = roundToStep(minValue, step, RoundingMode.FLOOR);
        float sliderMax = roundToStep(maxValue, step, RoundingMode.CEILING);
        boolean hasSliderRange = sliderMax > sliderMin;
        binding.slider.setValueFrom(sliderMin);
        binding.slider.setValueTo(hasSliderRange ? sliderMax : sliderMin + stepSize);
        binding.slider.setStepSize(stepSize);
        binding.slider.setEnabled(hasSliderRange);

        boolean isCenteredProperty =
                key.equals("property_translation_x")
                        || key.equals("property_translation_y")
                        || key.equals("property_rotate");

        if (isCenteredProperty) {
            binding.slider.setCentered(true);
        }

        binding.slider.setValue(sliderMin);

        binding.edInput.setText(
                isInteger
                        ? String.valueOf((int) validCurrentValue)
                        : String.valueOf(validCurrentValue));
        binding.tiInput.setHint(
                String.format(Helper.getResString(R.string.property_enter_value), propertyName));

        updateValueDisplay(binding.tvCurrentValue, validCurrentValue, isInteger);

        binding.slider.addOnChangeListener(
                (s, value, fromUser) -> {
                    float roundedSliderValue = Math.round(value * 10.0f) / 10.0f;
                    updateValueDisplay(binding.tvCurrentValue, roundedSliderValue, isInteger);
                    if (fromUser) {
                        valueAnimation.cancel();
                        binding.edInput.setText(
                                isInteger
                                        ? String.valueOf((int) roundedSliderValue)
                                        : String.format(Locale.US, "%.1f", roundedSliderValue));
                    }
                });
        binding.slider.addOnSliderTouchListener(
                new Slider.OnSliderTouchListener() {
                    @Override
                    public void onStartTrackingTouch(@NonNull Slider slider) {
                        valueAnimation.cancel();
                        float selectedValue = slider.getValue();
                        binding.edInput.setText(
                                isInteger
                                        ? String.valueOf((int) selectedValue)
                                        : String.format(Locale.US, "%.1f", selectedValue));
                    }

                    @Override
                    public void onStopTrackingTouch(@NonNull Slider slider) {}
                });

        binding.edInput.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        if (!valueAnimation.applyingValue) valueAnimation.cancel();
                        try {
                            float inputValue = Float.parseFloat(s.toString());
                            if (!Float.isFinite(inputValue)) throw new NumberFormatException();
                            boolean isUnlimited =
                                    key.equals("property_translation_x")
                                            || key.equals("property_translation_y")
                                            || key.equals("property_text_size")
                                            || key.equals("property_lines")
                                            || key.equals("property_scale_x")
                                            || key.equals("property_scale_y");

                            if (isUnlimited) {
                                float minLimit = 0.0f;
                                if (key.equals("property_translation_x")
                                        || key.equals("property_translation_y")) {
                                    minLimit = Float.NEGATIVE_INFINITY;
                                } else if (key.equals("property_scale_x")
                                        || key.equals("property_scale_y")) {
                                    minLimit = 0.1f;
                                }

                                if (inputValue >= minLimit) {
                                    if (inputValue >= minValue && inputValue <= maxValue) {
                                        binding.slider.setValue(
                                                snapToStep(binding.slider, inputValue, step));
                                    }
                                    binding.tiInput.setError(null);
                                } else {
                                    if (key.equals("property_scale_x")
                                            || key.equals("property_scale_y")) {
                                        binding.tiInput.setError(
                                                Helper.getResString(R.string.error_value_min_01));
                                    } else {
                                        binding.tiInput.setError(
                                                Helper.getResString(R.string.error_value_min_0));
                                    }
                                }
                            } else if (key.equals("property_progress") && bean != null) {
                                float maxLimit = bean.max;
                                if (inputValue >= 0 && inputValue <= maxLimit) {
                                    binding.slider.setValue(
                                            snapToStep(binding.slider, inputValue, step));
                                    binding.tiInput.setError(null);
                                } else {
                                    binding.tiInput.setError(
                                            String.format(
                                                    Helper.getResString(
                                                            R.string.property_range_zero),
                                                    maxLimit));
                                }
                            } else {
                                if (inputValue >= sliderMin && inputValue <= sliderMax) {
                                    binding.slider.setValue(
                                            snapToStep(binding.slider, inputValue, step));
                                    binding.tiInput.setError(null);
                                } else {
                                    binding.tiInput.setError(
                                            String.format(
                                                    Helper.getResString(
                                                            R.string.property_range_decimal),
                                                    sliderMin,
                                                    sliderMax));
                                }
                            }
                        } catch (NumberFormatException e) {
                            binding.tiInput.setError(
                                    Helper.getResString(R.string.error_invalid_value));
                        }
                    }
                });

        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) -> {
                    float finalValue =
                            safeParseFloat(binding.edInput.getText().toString(), validCurrentValue);

                    if (binding.sliderSection.getVisibility() == View.VISIBLE) {
                        setValue(
                                isInteger
                                        ? String.valueOf((int) finalValue)
                                        : String.format(
                                                Locale.US,
                                                "%.1f",
                                                Math.round(finalValue * 10.0f) / 10.0f));
                    } else {
                        setValue(
                                isInteger
                                        ? String.valueOf((int) finalValue)
                                        : String.format(Locale.US, "%.2f", finalValue));
                    }

                    if (valueChangeListener != null) {
                        valueChangeListener.onPropertyChanged(key, value);
                    }

                    v.dismiss();
                });

        dialog.setNegativeButton(Helper.getResString(R.string.common_word_reset), null);
        dialog.setNeutralButton(R.string.common_word_custom, null);

        AlertDialog alertDialog = dialog.create();
        alertDialog.setOnDismissListener(d -> valueAnimation.cancel());

        alertDialog.setOnShowListener(
                dialogInterface -> {
                    float animationStartValue;
                    if (key.equals("property_translation_x")
                            || key.equals("property_translation_y")
                            || key.equals("property_rotate")) {
                        animationStartValue = 0f;
                    } else {
                        animationStartValue = minValue;
                    }

                    ValueAnimator sliderAnimator =
                            ValueAnimator.ofFloat(animationStartValue, validCurrentValue);
                    sliderAnimator.setDuration(800);
                    sliderAnimator.setInterpolator(new DecelerateInterpolator());

                    sliderAnimator.addUpdateListener(
                            animation -> {
                                float animatedValue = (float) animation.getAnimatedValue();
                                float displayedValue =
                                        snapToStep(binding.slider, animatedValue, step);
                                valueAnimation.apply(
                                        () -> {
                                            binding.slider.setValue(displayedValue);
                                            updateValueDisplay(
                                                    binding.tvCurrentValue,
                                                    displayedValue,
                                                    isInteger);
                                        });
                            });

                    valueAnimation.start(sliderAnimator);

                    Button customButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                    Button resetButton = alertDialog.getButton(AlertDialog.BUTTON_NEGATIVE);

                    customButton.setOnClickListener(
                            v -> {
                                if (binding.sliderSection.getVisibility() == View.VISIBLE) {
                                    binding.sliderSection.setVisibility(View.GONE);
                                    binding.tiInput.setVisibility(View.VISIBLE);
                                    binding.edInput.requestFocus();
                                    customButton.setText(
                                            Helper.getResString(R.string.property_slider));
                                } else {
                                    binding.sliderSection.setVisibility(View.VISIBLE);
                                    binding.tiInput.setVisibility(View.GONE);
                                    customButton.setText(
                                            Helper.getResString(R.string.common_word_custom));
                                }
                            });

                    resetButton.setOnClickListener(
                            v -> {
                                valueAnimation.cancel();
                                float defaultValue = getDefaultValue(key);

                                ValueAnimator resetAnimator =
                                        ValueAnimator.ofFloat(
                                                binding.slider.getValue(), defaultValue);
                                resetAnimator.setDuration(400);
                                resetAnimator.setInterpolator(new DecelerateInterpolator());

                                resetAnimator.addUpdateListener(
                                        animation -> {
                                            float animatedValue =
                                                    (float) animation.getAnimatedValue();
                                            float displayedValue =
                                                    snapToStep(binding.slider, animatedValue, step);
                                            valueAnimation.apply(
                                                    () -> {
                                                        binding.slider.setValue(displayedValue);
                                                        updateValueDisplay(
                                                                binding.tvCurrentValue,
                                                                displayedValue,
                                                                isInteger);
                                                        binding.edInput.setText(
                                                                isInteger
                                                                        ? String.valueOf(
                                                                                (int)
                                                                                        displayedValue)
                                                                        : String.format(
                                                                                Locale.US,
                                                                                "%.1f",
                                                                                displayedValue));
                                                    });
                                        });

                                valueAnimation.start(resetAnimator);
                                binding.tiInput.setError(null);
                            });
                });

        alertDialog.show();
    }

    private static float snapToStep(Slider slider, float value, BigDecimal step) {
        if (!slider.isEnabled()) return slider.getValueFrom();
        float clamped = Math.max(slider.getValueFrom(), Math.min(slider.getValueTo(), value));
        return roundToStep(clamped, step, RoundingMode.HALF_UP);
    }

    private static float roundToStep(float value, BigDecimal step, RoundingMode rounding) {
        return new BigDecimal(Float.toString(value))
                .divide(step, 0, rounding)
                .multiply(step)
                .floatValue();
    }

    /** One owner for this dialog's value animation; user input always takes precedence. */
    private static final class SliderAnimation {
        private ValueAnimator current;
        private boolean applyingValue;

        private void cancel() {
            ValueAnimator previous = current;
            current = null;
            if (previous != null) previous.cancel();
        }

        private void start(ValueAnimator animator) {
            cancel();
            current = animator;
            animator.addListener(
                    new AnimatorListenerAdapter() {
                        @Override
                        public void onAnimationEnd(Animator animation) {
                            if (current == animation) current = null;
                        }
                    });
            animator.start();
        }

        private void apply(Runnable update) {
            applyingValue = true;
            try {
                update.run();
            } finally {
                applyingValue = false;
            }
        }
    }

    private void updateValueDisplay(TextView textView, float value, boolean isInteger) {
        if (key.equals("property_rotate")) {
            textView.setText(Math.round(value) + "°");
        } else if (key.equals("property_text_size")) {
            textView.setText(Math.round(value) + "sp");
        } else if (key.equals("property_divider_height") || key.equals("property_elevation")) {
            textView.setText(Math.round(value) + "dp");
        } else if (isInteger) {
            textView.setText(String.valueOf(Math.round(value)));
        } else {
            textView.setText(String.format("%.2f", value));
        }
    }

    private float getDefaultValue(String key) {
        return switch (key) {
            case "property_alpha", "property_scale_x", "property_scale_y" -> 1.0f;
            case "property_text_size" -> 14.0f;
            case "property_max" -> 100.0f;
            default -> 0.0f;
        };
    }

    public void setOnPropertyValueChangeListener(
            PropertyChangedCallback onPropertyValueChangeListener) {
        valueChangeListener = onPropertyValueChangeListener;
    }

    public void setOrientationItem(int orientationItem) {
        if (orientationItem == 0) {
            propertyItem.setVisibility(GONE);
            propertyMenuItem.setVisibility(VISIBLE);
            propertyItem.setOnClickListener(null);
            propertyMenuItem.setOnClickListener(this);
        } else {
            propertyItem.setVisibility(VISIBLE);
            propertyMenuItem.setVisibility(GONE);
            propertyItem.setOnClickListener(this);
            propertyMenuItem.setOnClickListener(null);
        }
    }

    private void initialize(Context context, boolean useAttrs) {
        this.context = context;
        ViewUtil.inflateLayoutInto(context, this, R.layout.property_input_item);
        tvName = findViewById(R.id.tv_name);
        tvValue = findViewById(R.id.tv_value);
        imgLeftIcon = findViewById(R.id.img_left_icon);
        propertyItem = findViewById(R.id.property_item);
        propertyMenuItem = findViewById(R.id.property_menu_item);
        //        if (z) {
        //            propertyMenuItem.setSoundEffectsEnabled(true);
        //            propertyMenuItem.setOnClickListener(this);
        //        }
    }

    private void showViewIdDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(Helper.getText(tvName));
        dialog.setIcon(icon);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));

        binding.tiInput.setHint(
                String.format(
                        Helper.getResString(R.string.property_enter_value),
                        Helper.getResString(R.string.property_widget_id)));

        binding.edInput.setSingleLine();
        PropertyNameValidator validator =
                new PropertyNameValidator(
                        context,
                        binding.tiInput,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        ProjectDataManager.getProjectDataManager(sc_id)
                                .getAllIdentifiers(projectFileBean),
                        value);
        validator.setText(value);
        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) -> {
                    if (validator.isValid()) {
                        setValue(Helper.getText(binding.edInput));
                        if (valueChangeListener != null)
                            valueChangeListener.onPropertyChanged(key, value);
                        v.dismiss();
                    }
                });
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }

    public void setProjectData(String projectId, ProjectFileBean projectFileBean) {
        sc_id = projectId;
        this.projectFileBean = projectFileBean;
    }

    private void showTextInputDialog(int maxValue, boolean isInject) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(Helper.getText(tvName));
        dialog.setIcon(icon);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));

        binding.tiInput.setHint(
                String.format(
                        Helper.getResString(R.string.property_enter_value),
                        Helper.getText(tvName)));

        LengthRangeValidator lengthValidator;

        if (isInject) {
            lengthValidator = new LengthRangeValidator(context, binding.tiInput, 0, maxValue);
            binding.tiAutoCompleteInput.setVisibility(View.GONE);
            SyntaxScheme.setXMLHighlighter(binding.edInput);
        } else {
            loadStringsListMap();
            setupTextWatcher(binding.tiAutoCompleteInput, binding.edTiAutoCompleteInput);

            lengthValidator =
                    new LengthRangeValidator(context, binding.tiAutoCompleteInput, 0, maxValue);
            binding.tiAutoCompleteInput.setVisibility(View.VISIBLE);
            binding.tiInput.setVisibility(View.GONE);

            dialog.setView(binding.getRoot());

            setupAutoCompleteTextView(binding.edTiAutoCompleteInput);
        }

        lengthValidator.setText(value);
        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) ->
                        handleSave(
                                lengthValidator,
                                binding.edInput,
                                binding.edTiAutoCompleteInput,
                                binding.tiAutoCompleteInput,
                                isInject,
                                v));
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);

        AlertDialog alertDialog = dialog.create();

        alertDialog.setOnShowListener(
                d -> {
                    if (!isInject) {
                        Button neutralButton = alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL);
                        neutralButton.setVisibility(View.VISIBLE);
                        neutralButton.setText(Helper.getResString(R.string.strings_xml));
                        neutralButton.setOnClickListener(
                                view -> {
                                    if (binding.edTiAutoCompleteInput
                                            .getText()
                                            .toString()
                                            .isEmpty()) {
                                        binding.edTiAutoCompleteInput.setText(stringsStart);
                                        binding.edTiAutoCompleteInput.setSelection(
                                                stringsStart.length());
                                    }
                                    binding.edTiAutoCompleteInput.requestFocus();
                                });
                    }
                });
        alertDialog.show();
    }

    private void setupAutoCompleteTextView(MaterialAutoCompleteTextView autoCompleteTextView) {
        keysList = new ArrayList<>();
        List<String> mergedList = new ArrayList<>();

        for (HashMap<String, Object> map : stringsListMap) {
            Object keyObject = map.get("key");
            String keyValue = keyObject != null ? keyObject.toString() : "";
            keysList.add(stringsStart + keyValue);
            Object textObject = map.get("text");
            mergedList.add(
                    stringsStart
                            + keyValue
                            + " ( "
                            + (textObject != null ? textObject.toString() : "")
                            + " )");
        }

        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        context, android.R.layout.simple_dropdown_item_1line, mergedList);
        autoCompleteTextView.setAdapter(adapter);
        autoCompleteTextView.setThreshold(1);
        autoCompleteTextView.setOnItemClickListener(
                (parent, view, position, id) -> {
                    String value = Helper.getText(autoCompleteTextView);
                    int parenIdx = value.indexOf(" (");
                    autoCompleteTextView.setText(
                            parenIdx >= 0 ? value.substring(0, parenIdx) : value);
                    autoCompleteTextView.setSelection(autoCompleteTextView.getText().length());
                });
    }

    private void handleSave(
            LengthRangeValidator lengthValidator,
            EditText input,
            MaterialAutoCompleteTextView autoCompleteTextView,
            TextInputLayout textAutoCompleteInput,
            boolean isInject,
            DialogInterface dialog) {
        if (lengthValidator.isValid() && textAutoCompleteInput.getError() == null) {
            if (isInject) {
                setValue(Helper.getText(input));
            } else {
                setValue(Helper.getText(autoCompleteTextView));
            }
            if (valueChangeListener != null) {
                String inputText = Helper.getText(autoCompleteTextView);

                if (inputText.equals(stringsStart)) {

                    String errorMessage =
                            Helper.getResString(
                                    R.string.property_select_string_resource, stringsStart);
                    textAutoCompleteInput.setError(errorMessage);
                } else {
                    valueChangeListener.onPropertyChanged(key, value);
                    dialog.dismiss();
                }
            }
        }
    }

    private void loadStringsListMap() {
        String filePath = SketchwarePaths.getProjectResourceValuesFilePath(sc_id, "strings.xml");
        StringResourceResolver stringResourceResolver = new StringResourceResolver();
        stringResourceResolver.convertXmlStringsToListMap(
                FileUtil.readFileIfExist(filePath), stringsListMap);

        if (!stringResourceResolver.isXmlStringsExist(stringsListMap, "app_name")
                && filePath != null) {
            HashMap<String, Object> map = new HashMap<>();
            map.put("key", "app_name");
            map.put(
                    "text",
                    MapValueHelper.getString(
                            ProjectListManager.getProjectById(sc_id), "my_app_name"));
            stringsListMap.add(0, map);
        }
    }

    public void setupTextWatcher(
            TextInputLayout textAutoCompleteInput, MaterialAutoCompleteTextView editText) {
        editText.addTextChangedListener(
                new TextWatcher() {
                    @Override
                    public void beforeTextChanged(
                            CharSequence s, int start, int count, int after) {}

                    @Override
                    public void onTextChanged(CharSequence s, int start, int before, int count) {}

                    @Override
                    public void afterTextChanged(Editable s) {
                        String text = s.toString().trim();
                        if (!text.startsWith(stringsStart) || text.equals(stringsStart)) {
                            textAutoCompleteInput.setError(null);
                            return;
                        }

                        boolean isExactMatch = keysList.contains(text);
                        textAutoCompleteInput.setError(
                                isExactMatch
                                        ? null
                                        : Helper.getResString(R.string.property_string_not_found));
                    }
                });
    }

    private void showNumberDecimalInputDialog(int minValue, int maxValue) {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(Helper.getText(tvName));
        dialog.setIcon(icon);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));
        binding.tiInput.setHint(
                String.format(
                        Helper.getResString(R.string.property_enter_value),
                        Helper.getText(tvName)));

        binding.edInput.setInputType(
                (minValue < 0)
                        ? InputType.TYPE_CLASS_NUMBER
                                | InputType.TYPE_NUMBER_FLAG_SIGNED
                                | InputType.TYPE_NUMBER_FLAG_DECIMAL
                        : InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);

        binding.edInput.setText(value);

        NumberRangeValidator validator =
                new NumberRangeValidator(context, binding.tiInput, minValue, maxValue);

        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) -> {
                    if (validator.isValid()) {
                        setValue(Helper.getText(binding.edInput));
                        if (valueChangeListener != null)
                            valueChangeListener.onPropertyChanged(key, value);
                        v.dismiss();
                    }
                });
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }

    private void showAutoCompleteDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(getContext());
        dialog.setTitle(Helper.getText(tvName));
        dialog.setIcon(icon);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));
        MaterialAutoCompleteTextView input = binding.edTiAutoCompleteInput;
        ArrayAdapter<String> adapter =
                new ArrayAdapter<>(
                        getContext(),
                        android.R.layout.simple_list_item_1,
                        getPrioritizedSuggestions(typeView));
        input.setText(value);
        input.setAdapter(adapter);
        binding.tiInput.setVisibility(View.GONE);
        binding.tiAutoCompleteInput.setVisibility(View.VISIBLE);
        LengthRangeValidator lengthValidator =
                new LengthRangeValidator(context, binding.tiInput, 0, 99);
        lengthValidator.setText(value);
        dialog.setView(binding.getRoot());
        dialog.setPositiveButton(
                Helper.getResString(R.string.common_word_save),
                (v, which) -> {
                    if (lengthValidator.isValid()) {
                        setValue(Helper.getText(input));
                        if (valueChangeListener != null)
                            valueChangeListener.onPropertyChanged(key, value);
                        v.dismiss();
                    }
                });
        dialog.setNegativeButton(Helper.getResString(R.string.common_word_cancel), null);
        dialog.show();
    }

    public List<String> getPrioritizedSuggestions(String typeView) {
        List<String> prioritizedSuggestions = new ArrayList<>();

        switch (typeView) {
            case "0": // LinearLayout
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "LinearLayout",
                                "FrameLayout",
                                "RelativeLayout",
                                "androidx.constraintlayout.widget.ConstraintLayout",
                                "TableLayout",
                                "GridLayout",
                                "androidx.coordinatorlayout.widget.CoordinatorLayout",
                                "Space"));
                break;

            case "2": // HorizontalScrollView
            case "12": // VerticalScrollView
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "HorizontalScrollView",
                                "VerticalScrollView",
                                "ScrollView",
                                "androidx.core.widget.NestedScrollView"));
                break;

            case "9": // ListView
            case "25": // GridView
            case "48": // RecyclerView
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "ListView",
                                "GridView",
                                "androidx.recyclerview.widget.RecyclerView",
                                "ExpandableListView",
                                "androidx.viewpager2.widget.ViewPager2"));
                break;

            case "3": // Button
            case "41": // MaterialButton
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "Button",
                                "com.google.android.material.button.MaterialButton",
                                "ImageButton",
                                "ToggleButton",
                                "CompoundButton",
                                "androidx.appcompat.widget.AppCompatButton"));
                break;

            case "4": // TextView
            case "5": // EditText
            case "38": // TextInputLayout
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "TextView",
                                "EditText",
                                "com.google.android.material.textfield.TextInputLayout",
                                "com.google.android.material.textfield.TextInputEditText",
                                "AutoCompleteTextView",
                                "androidx.appcompat.widget.AppCompatTextView",
                                "androidx.appcompat.widget.AppCompatEditText"));
                break;

            case "21": // VideoView
            case "7": // WebView
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "VideoView",
                                "android.webkit.WebView",
                                "androidx.media.widget.VideoView",
                                "android.webkit.WebViewClient",
                                "android.webkit.WebChromeClient"));
                break;

            case "8": // ProgressBar
            case "14": // SeekBar
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "ProgressBar",
                                "SeekBar",
                                "HorizontalScrollBar",
                                "VerticalSeekBar",
                                "IndeterminateProgressBar"));
                break;

            case "11": // CheckBox
            case "19": // RadioButton
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "CheckBox",
                                "RadioButton",
                                "androidx.appcompat.widget.AppCompatCheckBox",
                                "androidx.appcompat.widget.AppCompatRadioButton"));
                break;

            case "30": // TabLayout
            case "31": // ViewPager
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "com.google.android.material.tabs.TabLayout",
                                "androidx.viewpager.widget.ViewPager",
                                "androidx.viewpager2.widget.ViewPager2",
                                "androidx.fragment.app.FragmentPagerAdapter",
                                "androidx.fragment.app.FragmentStatePagerAdapter",
                                "com.google.android.material.tabs.TabLayoutMediator"));
                break;

            case "32": // BottomNavigationView
                prioritizedSuggestions.add(
                        "com.google.android.material.bottomnavigation.BottomNavigationView");
                break;

            case "36": // CardView
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "androidx.cardview.widget.CardView",
                                "com.google.android.material.card.MaterialCardView"));
                break;

            case "39": // SwipeRefreshLayout
                prioritizedSuggestions.addAll(
                        Arrays.asList(
                                "androidx.swiperefreshlayout.widget.SwipeRefreshLayout",
                                "com.google.android.material.progressindicator.CircularProgressIndicator",
                                "com.google.android.material.progressindicator.LinearProgressIndicator"));
                break;
        }

        List<String> allSuggestions = new ArrayList<>(getFullSuggestions());

        allSuggestions.removeAll(prioritizedSuggestions);

        List<String> finalSuggestions = new ArrayList<>(prioritizedSuggestions);
        finalSuggestions.addAll(allSuggestions);

        return finalSuggestions;
    }

    public List<String> getFullSuggestions() {
        return Arrays.asList(getResources().getStringArray(R.array.property_convert_options));
    }

    /**
     * Populates additional attributes for specific view types.
     *
     * <p>You can add more attributes directly to this list instead of introducing another variable
     * in the ViewBean class. Use the ViewBean#type field or getClassInfo methods to identify the
     * type of view and add attributes accordingly.
     *
     * <p>Examples:
     *
     * <p>// Using ViewBean#type if (bean.type == ViewBean.VIEW_TYPE_WIDGET_TEXTVIEW) {
     * attrs.add("android:text"); }
     *
     * <p>// Using getClassInfo if (bean.getClassInfo().matchesType("TextView")) {
     * attrs.add("android:text"); } if (bean.getClassInfo().isExactType("LinearLayout")) {
     * attrs.add("android:orientation"); }
     *
     * <p>Notes for getClassInfo: - matchesType(String): checks the full type path, similar to an
     * instanceof-style test. - isExactType(String): checks only the concrete widget/layout type.
     * ViewBean#type stores the numeric editor type, while ClassInfo carries the resolved class
     * hierarchy.
     *
     * @return A list of additional attributes for the specified view type.
     */
    private List<String> populateAttributes() {
        List<String> attrs = new ArrayList<>();
        attrs.add("android:elevation");
        if (bean != null) {
            var simpleName = getSimpleName(bean);
            var classInfo = bean.getClassInfo();
            if (classInfo.isExactType("CardView")) {
                attrs.add("app:cardBackgroundColor");
                attrs.add("app:cardElevation");
                attrs.add("app:cardCornerRadius");
                attrs.add("app:cardUseCompatPadding");
                if (simpleName.equals("MaterialCardView")) {
                    attrs.add("app:strokeColor");
                    attrs.add("app:strokeWidth");
                }
            }
        }
        // Add more attributes here based on the view type
        return attrs;
    }

    private String getSimpleName(ViewBean bean) {
        return ActivityCodeGenerator.WIDGET_NAME_PATTERN.matcher(bean.convert).replaceAll("");
    }

    private void showInjectDialog() {
        BottomSheetDialog dialog = new BottomSheetDialog(getContext());
        var binding = PropertyPopupParentAttrBinding.inflate(LayoutInflater.from(getContext()));
        dialog.setContentView(binding.getRoot());
        dialog.show();

        binding.title.setText(Helper.getText(tvName));

        var adapter = new AttributesAdapter();
        adapter.setOnItemClickListener(
                new AttributesAdapter.ItemClickListener() {
                    @Override
                    public void onItemClick(LinkedHashMap<String, String> attributes, String attr) {
                        setAttributeValue(attr, attributes);
                        dialog.dismiss();
                    }

                    @Override
                    public void onItemLongClick(
                            LinkedHashMap<String, String> attributes, String attr) {
                        dialog.dismiss();
                        var builder =
                                new MaterialAlertDialogBuilder(getContext())
                                        .setTitle(R.string.dialog_title_delete)
                                        .setMessage(
                                                String.format(
                                                        Helper.getResString(
                                                                R.string.dialog_msg_delete_attr),
                                                        attr))
                                        .setPositiveButton(
                                                R.string.common_word_yes,
                                                (d, w) -> {
                                                    attributes.remove(attr);
                                                    saveAttributes(attributes);
                                                })
                                        .setNegativeButton(R.string.common_word_no, null);
                        var deleteDialog = builder.create();
                        deleteDialog.setOnDismissListener(d -> showInjectDialog());
                        deleteDialog.show();
                    }
                });
        binding.recyclerView.setAdapter(adapter);
        var dividerItemDecoration =
                new DividerItemDecoration(
                        binding.recyclerView.getContext(), LinearLayoutManager.VERTICAL);
        binding.recyclerView.addItemDecoration(dividerItemDecoration);
        var attributes = readAttributes();
        adapter.setAttributes(attributes);
        List<String> keys = new ArrayList<>(attributes.keySet());
        adapter.submitList(keys);

        binding.add.setOnClickListener(
                v -> {
                    addNewAttribute(attributes);
                    dialog.dismiss();
                });
        binding.sourceCode.setVisibility(View.VISIBLE);
        binding.sourceCode.setOnClickListener(
                v -> {
                    showTextInputDialog(9999, true);
                    dialog.dismiss();
                });
    }

    private void addNewAttribute(Map<String, String> attributes) {
        var builder = new MaterialAlertDialogBuilder(getContext());
        builder.setTitle(R.string.dialog_title_add_attribute);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));

        var input = binding.edTiAutoCompleteInput;
        binding.tiInput.setVisibility(View.GONE);
        binding.tiAutoCompleteInput.setVisibility(View.VISIBLE);
        binding.tiAutoCompleteInput.setHint(
                Helper.getResString(R.string.property_hint_enter_new_attr));
        input.setAdapter(
                new ArrayAdapter<>(
                        getContext(),
                        android.R.layout.simple_list_item_1,
                        populateAttributes().stream()
                                .filter(attr -> !attributes.containsKey(attr))
                                .collect(Collectors.toList())));

        builder.setView(binding.getRoot());
        builder.setPositiveButton(
                R.string.common_word_next,
                (d, w) -> {
                    var inputValue = Helper.getText(input).trim();
                    if (!inputValue.isEmpty()) {
                        setAttributeValue(inputValue, attributes);
                    } else {
                        d.cancel();
                    }
                });
        builder.setNegativeButton(R.string.common_word_cancel, (d, w) -> d.cancel());
        var dialog = builder.create();
        dialog.setOnCancelListener(d -> showInjectDialog());
        dialog.setOnShowListener(
                d -> {
                    var positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                    positiveButton.setEnabled(!Helper.getText(input).trim().isEmpty());

                    input.addTextChangedListener(
                            new BaseTextWatcher() {
                                @Override
                                public void onTextChanged(
                                        CharSequence charSequence,
                                        int start,
                                        int before,
                                        int after) {
                                    positiveButton.setEnabled(
                                            !Helper.getText(input).trim().isEmpty());
                                }
                            });
                });
        dialog.show();
    }

    private void setAttributeValue(String attr, Map<String, String> attributes) {
        var builder = new MaterialAlertDialogBuilder(getContext());
        builder.setTitle(attr);

        PropertyPopupInputTextBinding binding =
                PropertyPopupInputTextBinding.inflate(LayoutInflater.from(getContext()));

        var input = binding.edInput;
        if (attributes.containsKey(attr)) {
            input.setText(attributes.get(attr));
        }

        binding.tiInput.setHint(
                String.format(Helper.getResString(R.string.property_enter_value), attr));

        builder.setView(binding.getRoot());
        builder.setPositiveButton(
                R.string.common_word_save,
                (d, w) -> {
                    var inputValue = Helper.getText(input).trim();
                    if (!inputValue.isEmpty()) {
                        attributes.put(attr, inputValue);
                        saveAttributes(attributes);
                    } else {
                        d.cancel();
                    }
                });
        builder.setNegativeButton(R.string.common_word_cancel, null);
        var dialog = builder.create();
        dialog.setOnShowListener(
                d -> {
                    var positiveButton = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                    positiveButton.setEnabled(!Helper.getText(input).trim().isEmpty());

                    input.addTextChangedListener(
                            new BaseTextWatcher() {
                                @Override
                                public void onTextChanged(
                                        CharSequence charSequence,
                                        int start,
                                        int before,
                                        int after) {
                                    positiveButton.setEnabled(
                                            !Helper.getText(input).trim().isEmpty());
                                }
                            });
                });
        dialog.show();
        dialog.setOnDismissListener(d -> showInjectDialog());
    }

    private void saveAttributes(Map<String, String> attributes) {
        String result =
                attributes.entrySet().stream()
                        .map(entry -> entry.getKey() + "=\"" + entry.getValue() + "\"")
                        .collect(Collectors.joining("\n"));
        setValue(result);
        if (valueChangeListener != null) valueChangeListener.onPropertyChanged(key, value);
    }

    private LinkedHashMap<String, String> readAttributes() {
        LinkedHashMap<String, String> attributes = new LinkedHashMap<>();

        try {
            XmlPullParserFactory factory = XmlPullParserFactory.newInstance();
            XmlPullParser parser = factory.newPullParser();
            parser.setInput(new StringReader("<tag " + value + "></tag>"));

            int eventType = parser.getEventType();
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    for (int i = 0; i < parser.getAttributeCount(); i++) {
                        attributes.put(parser.getAttributeName(i), parser.getAttributeValue(i));
                    }
                }
                eventType = parser.next();
            }
        } catch (XmlPullParserException | IOException | RuntimeException e) {
            LogUtil.e("PropertyInputItem", "Failed to parse XML attributes: " + value, e);
        }

        return attributes;
    }

    public static class AttributesAdapter
            extends ListAdapter<String, AttributesAdapter.ViewHolder> {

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

        private LinkedHashMap<String, String> attributes;
        private ItemClickListener listener;

        public void setAttributes(LinkedHashMap<String, String> attributes) {
            this.attributes = attributes;
        }

        public void setOnItemClickListener(ItemClickListener listener) {
            this.listener = listener;
        }

        @NonNull
        @Override
        public ViewHolder onCreateViewHolder(ViewGroup parent, int viewType) {
            FrameLayout root = new FrameLayout(parent.getContext());
            return new ViewHolder(root);
        }

        @Override
        public void onBindViewHolder(@NonNull ViewHolder holder, int position) {
            holder.bind(getItem(position));
        }

        public class ViewHolder extends RecyclerView.ViewHolder {
            private final PropertyInputItemBinding binding;

            public ViewHolder(FrameLayout view) {
                super(view);
                binding =
                        PropertyInputItemBinding.inflate(
                                LayoutInflater.from(view.getContext()), view, true);
            }

            void bind(String attr) {
                binding.tvName.setText(attr);
                binding.tvValue.setText(attributes.get(attr));
                binding.imgLeftIcon.setImageResource(R.drawable.ic_mtrl_code);
                binding.getRoot().findViewById(R.id.property_menu_item).setVisibility(View.GONE);
                itemView.setOnClickListener(
                        view -> {
                            if (listener != null) listener.onItemClick(attributes, attr);
                        });
                itemView.setOnLongClickListener(
                        v -> {
                            if (listener != null) listener.onItemLongClick(attributes, attr);
                            return true;
                        });
            }
        }

        public interface ItemClickListener {

            void onItemClick(LinkedHashMap<String, String> attributes, String item);

            void onItemLongClick(LinkedHashMap<String, String> attributes, String item);
        }
    }
}
