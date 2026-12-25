package pro.sketchware.activities.editor.makeblock;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.graphics.Rect;
import android.text.Editable;
import android.util.Pair;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ImageView.ScaleType;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.regex.Pattern;
import pro.sketchware.R;
import pro.sketchware.core.block.MoreblockSpecUtils;
import pro.sketchware.core.block.view.BlockUtil;
import pro.sketchware.core.block.view.BlockView;
import pro.sketchware.core.project.BlockConstants;
import pro.sketchware.core.validation.IdentifierValidator;
import pro.sketchware.databinding.MakeBlockLayoutBinding;
import pro.sketchware.util.BaseTextWatcher;
import pro.sketchware.util.Helper;
import pro.sketchware.util.SketchToast;
import pro.sketchware.util.UIHelper;
import pro.sketchware.util.ViewUtil;

@SuppressLint("ViewConstructor")
public class MoreBlockBuilderView extends LinearLayout {

    private static final Pattern CUSTOM_VARIABLE_PATTERN = Pattern.compile("[mldb]\\.[a-zA-Z]+");
    private final ArrayList<Pair<String, String>> variablesSpecAndNamePair = new ArrayList<>();
    private boolean customVariableInvalid;
    private Activity activity;
    private VariableItemView addVariable;
    private IdentifierValidator variableNameValidator;
    private IdentifierValidator labelTextValidator;
    private MoreblockValidator blockNameValidator;
    private BlockView block;

    private MakeBlockLayoutBinding binding;

    public MoreBlockBuilderView(Activity activity) {
        super(activity);
        initialize(activity);
    }

    private void initialize(Activity activity) {
        this.activity = activity;
        binding = MakeBlockLayoutBinding.inflate(activity.getLayoutInflater(), this, true);
        initRefresh();
        addVariable = new VariableItemView(activity);
        binding.varTypeSpinner.addView(addVariable);
        blockNameValidator =
                new MoreblockValidator(
                        activity,
                        binding.tiName,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        new ArrayList<>());
        labelTextValidator =
                new IdentifierValidator(
                        activity,
                        binding.tiLabel,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        new ArrayList<>());
        variableNameValidator =
                new IdentifierValidator(
                        activity,
                        binding.tiVariableName,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        new ArrayList<>());
        binding.edName.setPrivateImeOptions("defaultInputmode=english;");
        binding.edLabel.setPrivateImeOptions("defaultInputmode=english;");
        binding.edVariableName.setPrivateImeOptions("defaultInputmode=english;");
        binding.edName.addTextChangedListener(
                new BaseTextWatcher() {
                    @Override
                    public void afterTextChanged(Editable s) {
                        if (s.toString().isEmpty() || blockNameValidator.isValid()) {
                            updateBlockPreview(
                                    binding.blockArea,
                                    binding.removeArea,
                                    block,
                                    s.toString(),
                                    variablesSpecAndNamePair);
                        }
                    }
                });

        binding.addVariable.setOnClickListener(
                view -> {
                    if (!UIHelper.isClickThrottled()) {
                        if (variableNameValidator.isValid() && blockNameValidator.isValid()) {
                            Pair<String, String> variableSpec = addVariable.getSelectedItem();
                            String variableType = variableSpec.first;
                            String fullSpec = variableType;
                            if (!variableSpec.second.isEmpty()) {
                                fullSpec = variableType + "." + variableSpec.second;
                            }

                            variablesSpecAndNamePair.add(
                                    new Pair<>(fullSpec, Helper.getText(binding.edVariableName)));
                            updateBlockPreview(
                                    binding.blockArea,
                                    binding.removeArea,
                                    block,
                                    Helper.getText(binding.edName),
                                    variablesSpecAndNamePair);

                            ArrayList<String> reservedVariableNames =
                                    new ArrayList<>(Arrays.asList(BlockConstants.COMPONENT_TYPES));

                            for (Pair<String, String> variable : variablesSpecAndNamePair) {
                                if (!variable.first.equals("t")) {
                                    reservedVariableNames.add(variable.second);
                                }
                            }

                            variableNameValidator.setReservedNames(
                                    reservedVariableNames.toArray(new String[0]));
                            binding.edVariableName.setText("");
                        }
                    }
                });
        binding.parameter.addTextChangedListener(
                new BaseTextWatcher() {
                    @Override
                    public void onTextChanged(
                            CharSequence sequence, int start, int before, int count) {
                        String input = sequence.toString();

                        if (CUSTOM_VARIABLE_PATTERN.matcher(input).matches()) {
                            customVariableInvalid = false;
                        } else {
                            customVariableInvalid = !input.isEmpty();
                        }
                        binding.tiParameter.setError(
                                Helper.getResString(R.string.error_invalid_format));
                        binding.tiParameter.setErrorEnabled(customVariableInvalid);
                    }
                });

        binding.add.setOnClickListener(
                v -> {
                    if (!customVariableInvalid
                            && !Helper.getText(binding.name).isEmpty()
                            && !Helper.getText(binding.parameter).isEmpty()) {
                        variablesSpecAndNamePair.add(
                                new Pair<>(
                                        Helper.getText(binding.parameter),
                                        Helper.getText(binding.name)));
                        updateBlockPreview(
                                binding.blockArea,
                                binding.removeArea,
                                block,
                                Helper.getText(binding.edName),
                                variablesSpecAndNamePair);
                        binding.parameter.setText("");
                        binding.name.setText("");

                        ArrayList<String> prohibitedVariableNames =
                                new ArrayList<>(Arrays.asList(BlockConstants.COMPONENT_TYPES));
                        for (Pair<String, String> variable : variablesSpecAndNamePair) {
                            if (!(variable.first).equals("t")) {
                                prohibitedVariableNames.add(variable.second);
                            }
                        }
                        variableNameValidator.setReservedNames(
                                prohibitedVariableNames.toArray(new String[0]));
                    }
                });
        binding.addLabel.setOnClickListener(
                v -> {
                    if (!UIHelper.isClickThrottled()) {
                        if (labelTextValidator.isValid() && blockNameValidator.isValid()) {
                            variablesSpecAndNamePair.add(
                                    new Pair<>("t", Helper.getText(binding.edLabel)));
                            updateBlockPreview(
                                    binding.blockArea,
                                    binding.removeArea,
                                    block,
                                    Helper.getText(binding.edName),
                                    variablesSpecAndNamePair);
                            binding.edLabel.setText("");
                        }
                    }
                });
        block = new BlockView(activity, 0, "", " ", "definedFunc");
        binding.blockArea.addView(block);
    }

    private void updateBlockPreview(
            ViewGroup blockArea,
            ViewGroup removeArea,
            BlockView rs,
            String blockName,
            ArrayList<Pair<String, String>> variables) {
        blockArea.removeAllViews();
        blockArea.addView(rs);

        StringBuilder fullSpec = new StringBuilder(blockName);
        for (Pair<String, String> parameter : variables) {
            String parameterType = parameter.first;
            String parameterName = parameter.second;

            switch (parameter.first) {
                case "b":
                    fullSpec.append(" %b.").append(parameterName);
                    break;

                case "d":
                    fullSpec.append(" %d.").append(parameterName);
                    break;

                case "s":
                    fullSpec.append(" %s.").append(parameterName);
                    break;

                default:
                    if (parameterType.length() > 2 && parameterType.contains(".")) {
                        fullSpec.append(" %")
                                .append(parameterType)
                                .append(".")
                                .append(parameterName);
                    } else {
                        fullSpec.append(" ").append(parameterName);
                    }
                    break;
            }
        }
        var spec = fullSpec.toString();
        rs.setSpec(spec);
        BlockUtil.loadPreviewBlockVariables(blockArea, rs, spec);
        rs.layoutChain();
        removeArea.removeAllViews();
        removeArea.setVisibility(variables.isEmpty() ? View.GONE : View.VISIBLE);

        for (int i = 0; i < rs.specViews.size(); ++i) {
            View view = rs.specViews.get(i);

            int width;
            if (rs.specTypes.get(i).equals("label")) {
                TextView textView = (TextView) view;

                Rect rect = new Rect();
                textView.getPaint()
                        .getTextBounds(
                                Helper.getText(textView), 0, textView.getText().length(), rect);
                width = rect.width();
            } else if (view instanceof BlockView) {
                width = ((BlockView) view).getWidthSum();
            } else {
                width = 0;
            }

            width += (int) ViewUtil.dpToPx(activity, 4.0f);

            ImageView removeIcon = new ImageView(activity);
            removeIcon.setImageResource(R.drawable.ic_remove_grey600_24dp);
            removeIcon.setScaleType(ScaleType.CENTER_INSIDE);
            removeIcon.setPadding(
                    0,
                    (int) ViewUtil.dpToPx(activity, 4.0F),
                    0,
                    (int) ViewUtil.dpToPx(activity, 4.0F));
            removeIcon.setLayoutParams(
                    new LayoutParams(width, ViewGroup.LayoutParams.MATCH_PARENT));
            removeArea.addView(removeIcon);
            if (i == 0 && binding.edName.getText().length() > 0) {
                removeIcon.setVisibility(View.INVISIBLE);
                removeIcon.setEnabled(false);
            } else {
                removeIcon.setOnClickListener(
                        v -> {
                            int indexOfChild;
                            if (binding.edName.getText().length() > 0) {
                                indexOfChild = removeArea.indexOfChild(v) - 1;
                            } else {
                                indexOfChild = removeArea.indexOfChild(v);
                            }

                            variables.remove(indexOfChild);
                            ArrayList<String> reservedVariableNames =
                                    new ArrayList<>(Arrays.asList(BlockConstants.COMPONENT_TYPES));

                            for (Pair<String, String> parameter : variables) {
                                if (!parameter.first.equals("t")) {
                                    reservedVariableNames.add(parameter.second);
                                }
                            }

                            variableNameValidator.setReservedNames(
                                    reservedVariableNames.toArray(new String[0]));
                            updateBlockPreview(blockArea, removeArea, rs, blockName, variables);
                        });
            }
        }
    }

    public boolean isEmpty() {
        return Helper.getText(binding.edName).isEmpty() && variablesSpecAndNamePair.isEmpty();
    }

    public boolean isValid() {
        if (!Helper.getText(binding.edName).isEmpty() && blockNameValidator.isValid()) {
            return true;
        } else {
            SketchToast.warning(
                            getContext(),
                            Helper.getResString(R.string.logic_editor_message_name_requied),
                            Toast.LENGTH_SHORT)
                    .show();
            return false;
        }
    }

    public Pair<String, String> getBlockInformation() {
        String funcName = Helper.getText(binding.edName).trim();
        String type = getType();
        return new Pair<>(
                MoreblockSpecUtils.injectMbType(funcName, funcName, type),
                MoreblockSpecUtils.injectMbType(block.spec, funcName, type));
    }

    private String getType() {
        return ReturnMoreblockManager.getMbTypeFromChipGroup(binding.radioMbType);
    }

    private void initRefresh() {
        binding.radioMbType.setOnCheckedStateChangeListener((chipGroup, ids) -> refresh(getType()));
    }

    private void refresh(String type) {
        type = MoreblockSpecUtils.getPreviewType(type);
        BlockView blockView = new BlockView(activity, 0, "", type, "definedFunc");
        block = blockView;
        updateBlockPreview(
                binding.blockArea,
                binding.removeArea,
                blockView,
                Helper.getText(binding.edName),
                variablesSpecAndNamePair);
    }

    public void setFuncNameValidator(ArrayList<String> existingNames) {
        blockNameValidator =
                new MoreblockValidator(
                        activity,
                        binding.tiName,
                        BlockConstants.RESERVED_KEYWORDS,
                        BlockConstants.COMPONENT_TYPES,
                        existingNames);
    }
}
