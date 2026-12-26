package pro.sketchware.core.codegen;

import java.nio.CharBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.core.block.BlockSpecParser;
import pro.sketchware.core.block.ExtraBlockInfo;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.ClassInfo;
import pro.sketchware.core.project.ViewReferences;
import pro.sketchware.util.format.FormatUtil;

/**
 * Converts a chain of {@link BlockBean}s into executable Java source code.
 *
 * <p>Each block's {@code opCode} is looked up in {@link BlockCodeRegistry} to find the
 * corresponding code template. Parameters are recursively resolved: nested blocks (prefixed with
 * {@code @}) are expanded in-place, strings are escaped and quoted, numbers are validated, and view
 * references are optionally transformed to ViewBinding accessors.
 *
 * <p>Usage:
 *
 * <pre>
 * BlockInterpreter interpreter = new BlockInterpreter(activityName, buildConfig, blocks, vbEnabled);
 * String javaCode = interpreter.interpretBlocks();
 * </pre>
 *
 * @see BlockCodeRegistry
 * @see BlockBean
 */
public class BlockInterpreter {
    private static final int PARAM_TYPE_BOOLEAN = 0;
    private static final int PARAM_TYPE_NUMBER = 1;
    private static final int PARAM_TYPE_STRING = 2;
    private static final int PARAM_TYPE_OTHER = 3;

    private static final Pattern EXTRACT_PARAMS_PATTERN = Pattern.compile("%\\w+(?:\\.\\w+)?|%\\w");
    public final boolean isViewBindingEnabled;
    public final CodeContext codeContext;
    private final String currentXmlName;
    private String rowXmlName;
    private static final Set<String> viewParamsTypes =
            Set.of(
                    "%m.view",
                    "%m.layout",
                    "%m.textview",
                    "%m.button",
                    "%m.edittext",
                    "%m.imageview",
                    "%m.recyclerview",
                    "%m.listview",
                    "%m.gridview",
                    "%m.cardview",
                    "%m.viewpager",
                    "%m.webview",
                    "%m.videoview",
                    "%m.progressbar",
                    "%m.seekbar",
                    "%m.switch",
                    "%m.checkbox",
                    "%m.spinner",
                    "%m.calendarview",
                    "%m.tablayout",
                    "%m.bottomnavigation",
                    "%m.adview",
                    "%m.swiperefreshlayout",
                    "%m.textinputlayout",
                    "%m.ratingbar",
                    "%m.datepicker",
                    "%m.otpview",
                    "%m.lottie",
                    "%m.badgeview",
                    "%m.codeview",
                    "%m.patternview",
                    "%m.signinbutton",
                    "%m.youtubeview");
    private static final Set<String> OPERATORS =
            Set.of("repeat", "+", "-", "*", "/", "%", ">", "=", "<", "&&", "||", "not");
    private static final Set<String> ARITHMETIC =
            Set.of("+", "-", "*", "/", "%", ">", "=", "<", "&&", "||");
    public String moreBlock = "";
    public String activityName;
    public BuildConfig buildConfig;
    public ArrayList<BlockBean> eventBlocks;
    public Map<String, BlockBean> blockMap;
    private final boolean isActivity;

    public BlockInterpreter(
            String activityName,
            BuildConfig buildConfig,
            ArrayList<BlockBean> eventBlocks,
            boolean isViewBindingEnabled) {
        this(activityName, buildConfig, eventBlocks, isViewBindingEnabled, null);
    }

    public BlockInterpreter(
            String activityName,
            BuildConfig buildConfig,
            ArrayList<BlockBean> eventBlocks,
            boolean isViewBindingEnabled,
            String currentXmlName) {
        this.activityName = activityName;

        isActivity =
                !(activityName.endsWith("DialogFragmentActivity")
                        || activityName.endsWith("BottomDialogFragmentActivity")
                        || activityName.endsWith("FragmentActivity"));
        this.codeContext = new CodeContext(activityName, !isActivity);

        this.buildConfig = buildConfig;
        this.eventBlocks = eventBlocks;
        this.isViewBindingEnabled = isViewBindingEnabled;
        this.currentXmlName = currentXmlName;
    }

    /**
     * Interprets the entire block chain starting from the first block, building a map of all blocks
     * by ID and recursively generating code.
     *
     * @return the generated Java code string, or empty string if no blocks exist
     */
    public String interpretBlocks() {
        return interpretBlocks(null);
    }

    public String interpretBlocks(String rowXmlName) {
        this.rowXmlName = rowXmlName;
        blockMap = new HashMap<>();
        ArrayList<BlockBean> beans = eventBlocks;

        if (beans != null && !beans.isEmpty()) {
            for (BlockBean bean : eventBlocks) {
                blockMap.put(bean.id, bean);
            }

            return generateBlock(eventBlocks.get(0), "");
        } else {
            return "";
        }
    }

    /**
     * Generates Java code for a single block and its {@code nextBlock} chain. Wraps arithmetic
     * sub-expressions in parentheses when nested inside operators.
     *
     * @param bean the block to generate code for
     * @param parentOpcode the opCode of the parent block (for precedence handling)
     * @return the generated Java code fragment
     */
    public final String generateBlock(BlockBean bean, String parentOpcode) {
        if (bean.disabled) {
            BlockBean next = firstEnabledBlock(bean);
            return next == null ? "" : generateBlock(next, moreBlock);
        }

        ArrayList<String> params = getBlockParams(bean);

        String opcode = getBlockCode(bean, params);

        String code = opcode;

        if (needsParentheses(bean.opCode, parentOpcode)) {
            code = "(" + opcode + ")";
        }

        if (bean.nextBlock >= 0) {
            code +=
                    (code.isEmpty() ? "" : "\r\n")
                            + resolveBlock(String.valueOf(bean.nextBlock), moreBlock);
        }

        return code;
    }

    BlockBean firstEnabledBlock(BlockBean block) {
        int remaining = blockMap == null ? 0 : blockMap.size();
        while (block != null && block.disabled && remaining-- > 0) {
            block = block.nextBlock < 0 ? null : blockMap.get(Integer.toString(block.nextBlock));
        }
        return block == null || block.disabled ? null : block;
    }

    private boolean hasEmptySelectorParam(ArrayList<String> params, String spec) {
        if (BlockSpecParser.findInvalidMenuParameterEnd(spec) >= 0) return false;
        ArrayList<String> parameters = BlockSpecParser.parseParameters(spec);
        for (int i = 0; i < parameters.size() && i < params.size(); i++) {
            if (parameters.get(i).startsWith("%m")) {
                String param = params.get(i);
                if (param == null || param.isEmpty()) return true;
            }
        }
        return false;
    }

    private String escapeString(String input) {
        StringBuilder escapedString = new StringBuilder(4096);
        CharBuffer charBuffer = CharBuffer.wrap(input);

        for (int i = 0; i < charBuffer.length(); ++i) {
            char currentChar = charBuffer.get(i);
            if (currentChar == '"') {
                escapedString.append("\\\"");
            } else if (currentChar == '\\') {
                if (i < charBuffer.length() - 1) {
                    int nextIndex = i + 1;
                    currentChar = charBuffer.get(nextIndex);
                    if (currentChar != 'n' && currentChar != 't') {
                        escapedString.append("\\\\");
                    } else {
                        escapedString.append("\\").append(currentChar);
                        i = nextIndex;
                    }
                } else {
                    escapedString.append("\\\\");
                }
            } else if (currentChar == '\n') {
                escapedString.append("\\n");
            } else {
                escapedString.append(currentChar);
            }
        }

        return escapedString.toString();
    }

    /**
     * Resolves a single block parameter to its Java code representation.
     *
     * <ul>
     *   <li>If the param starts with {@code @}, it references another block (recursive)
     *   <li>Type 0 (boolean): returns the param as-is, defaults to {@code "true"}
     *   <li>Type 1 (number): validates and appends {@code "d"} suffix for doubles
     *   <li>Type 2 (string): escapes special characters and wraps in quotes
     * </ul>
     *
     * @param param the raw parameter value (may be a block reference like {@code "@5"})
     * @param type the parameter type: 0=boolean, 1=number, 2=string, 3=other
     * @param opcode the parent block's opCode (passed to recursive resolution)
     * @return the resolved Java code for this parameter
     */
    public final String resolveParam(String param, int type, String opcode) {
        if (!param.isEmpty() && param.charAt(0) == '@') {
            opcode = resolveBlock(param.substring(1), opcode);
            if (type == PARAM_TYPE_STRING && opcode.isEmpty()) {
                return "\"\"";
            }
            return opcode;
        } else if (type == PARAM_TYPE_STRING) {
            return "\"" + escapeString(param) + "\"";
        } else if (type == PARAM_TYPE_NUMBER) {
            // Keep empty numeric fields compilable and preserve decimal values as doubles.
            try {
                if (param.isEmpty()) {
                    return "0";
                }
                if (param.contains(".")) {
                    Double.parseDouble(param);
                    return param + "d";
                }
                Integer.parseInt(param);
                return param;
            } catch (NumberFormatException e) {
                return param;
            }
        } else if (type == PARAM_TYPE_BOOLEAN) {
            // Same fallback idea as the numeric branch above, but for booleans.
            if (param.isEmpty()) {
                return "true";
            }
        }
        return param;
    }

    /**
     * Resolves a block reference by its ID, generating code for the referenced block.
     *
     * @param blockId the ID of the block to resolve
     * @param parentOpcode the parent block's opCode (for precedence handling)
     * @return the generated code, or empty string if the block is not found
     */
    public final String resolveBlock(String blockId, String parentOpcode) {
        BlockBean block = blockMap.get(blockId);
        return block == null ? "" : generateBlock(block, parentOpcode);
    }

    /**
     * Determines if the current block needs parentheses to preserve operator precedence.
     *
     * @param opcode the current block's opCode
     * @param parentOpcode the parent block's opCode
     * @return {@code true} if the parent is an operator and the child is arithmetic
     */
    public final boolean needsParentheses(String opcode, String parentOpcode) {
        return OPERATORS.contains(parentOpcode) && ARITHMETIC.contains(opcode);
    }

    /**
     * Resolves all parameters of a block to their Java code representations. Each parameter is
     * processed according to its type (extracted from the block spec) and may involve recursive
     * block resolution, ViewBinding transformation, or color attribute resolution.
     *
     * @param bean the block whose parameters to resolve
     * @return list of resolved parameter code strings
     */
    public ArrayList<String> getBlockParams(BlockBean bean) {
        ArrayList<String> params = new ArrayList<>();
        ArrayList<String> paramsTypes = extractParamsTypes(bean.spec);
        for (int i = 0; i < bean.parameters.size(); i++) {
            String param = getParamValue(bean.parameters.get(i), getParamType(paramsTypes, i));
            int type = getBlockType(bean, i);
            params.add(resolveParam(param, type, bean.opCode));
        }
        return params;
    }

    String getParamType(ArrayList<String> paramsTypes, int parameterIndex) {
        if (parameterIndex < 0 || parameterIndex >= paramsTypes.size()) {
            return "";
        }
        return paramsTypes.get(parameterIndex);
    }

    ClassInfo getParamClassInfo(BlockBean blockBean, int parameterIndex) {
        ArrayList<ClassInfo> paramClassInfos = blockBean.getParamClassInfo();
        if (parameterIndex < 0 || parameterIndex >= paramClassInfos.size()) {
            return null;
        }
        return paramClassInfos.get(parameterIndex);
    }

    private ViewBean findView(String reference) {
        if (buildConfig == null
                || currentXmlName == null
                || buildConfig.sc_id == null
                || buildConfig.sc_id.isEmpty()) return null;
        return buildConfig.getViewByReference(currentXmlName, rowXmlName, reference);
    }

    String viewReference(String reference, boolean selector) {
        if (reference.isEmpty() || reference.startsWith("@")) return reference;
        var view = findView(reference);
        if (view == null) {
            // Standalone block previews have no layout to look up.
            if (selector
                    && currentXmlName == null
                    && isViewBindingEnabled
                    && !reference.startsWith("binding.")) {
                return ViewReferences.name(reference, false, true);
            }
            return reference;
        }
        boolean drawer = ViewReferences.isDrawer(reference);
        if (!selector && !drawer && !reference.startsWith("binding.") && !reference.equals(view.id))
            return reference;
        String name = ViewReferences.name(view.id, drawer, isViewBindingEnabled);
        // Adapters declare a local binding for each row, hiding the activity's binding.
        if (drawer && rowXmlName != null && isViewBindingEnabled)
            return activityName + ".this." + name;
        return name;
    }

    String adapterClassName(String target) {
        String owner = activityName + ".this.";
        if (target.startsWith(owner)) target = target.substring(owner.length());
        // Only lists declared on the page or in its drawer have generated adapters.
        if (rowXmlName != null && !ViewReferences.isDrawer(target)) return null;
        var view = findView(target);
        if (view != null && !ViewReferences.hasCustomView(view)) return null;
        return ComponentCodeGenerator.getAdapterClassName(target, isViewBindingEnabled);
    }

    String getParamValue(String param, String type) {
        boolean isWidgetParam = viewParamsTypes.contains(type);
        boolean isColorParam = type.equals("%m.color");

        if (isWidgetParam) return viewReference(param, true);
        if (isColorParam) {
            if (param.startsWith("R.color.")) {
                return "getResources().getColor(" + param + ")";
            }
            String context = isActivity ? activityName + ".this" : "getContext()";
            String attr = null;
            if (param.startsWith("R.attr.")) {
                attr = param;
            } else if (param.startsWith("getMaterialColor(") && param.endsWith(")")) {
                // to keep backward compatibility with old getMaterialColor calls
                attr = param.substring("getMaterialColor(".length(), param.length() - 1);
            }
            if (attr != null) {
                return String.format("SketchwareUtil.getMaterialColor(%s, %s)", context, attr);
            }
        }
        return param;
    }

    ArrayList<String> extractParamsTypes(String input) {
        ArrayList<String> matches = new ArrayList<>();
        for (String token : FormatUtil.parseBlockSpec(input)) {
            // Keep legacy type prefixes and extensions, but ignore escaped labels and suffixes.
            Matcher matcher = EXTRACT_PARAMS_PATTERN.matcher(token);
            if (matcher.lookingAt()) matches.add(matcher.group().toLowerCase());
        }
        return matches;
    }

    private String getBlockCode(BlockBean bean, ArrayList<String> params) {
        String opcode = "";

        BlockCodeHandler handler = BlockCodeRegistry.get(bean.opCode);
        if (handler != null) {
            opcode = handler.generate(bean, params, this);
        } else {
            opcode = getCodeExtraBlock(bean, params);
        }

        // Skip code generation when a selector parameter has no selected value.
        if (hasEmptySelectorParam(params, bean.spec)) {
            opcode = "";
        }
        return opcode;
    }

    private String getCodeExtraBlock(BlockBean blockBean, ArrayList<String> resolvedParams) {
        ArrayList<String> parameters = new ArrayList<>(resolvedParams);

        if (blockBean.subStack1 >= 0) {
            parameters.add(resolveBlock(String.valueOf(blockBean.subStack1), blockBean.opCode));
        } else {
            parameters.add("");
        }

        if (blockBean.subStack2 >= 0) {
            parameters.add(resolveBlock(String.valueOf(blockBean.subStack2), blockBean.opCode));
        } else {
            parameters.add("");
        }

        ExtraBlockInfo blockInfo = BlockLoader.getBlockInfo(blockBean.opCode);

        if (blockInfo.isMissing) {
            blockInfo = BlockLoader.getBlockFromProject(buildConfig.sc_id, blockBean.opCode);
        }

        String formattedCode;
        if (!parameters.isEmpty()) {
            try {
                formattedCode =
                        String.format(blockInfo.getCode(), parameters.toArray(new Object[0]));
            } catch (Exception e) {
                formattedCode = "/* Failed to resolve Custom Block's code: " + e + " */";
            }
        } else {
            formattedCode = blockInfo.getCode();
        }

        return formattedCode;
    }

    private int getBlockType(BlockBean blockBean, int parameterIndex) {
        int blockType;

        ClassInfo classInfo = getParamClassInfo(blockBean, parameterIndex);

        if (classInfo == null) {
            return PARAM_TYPE_OTHER;
        }

        if (classInfo.isExactType("boolean")) {
            blockType = PARAM_TYPE_BOOLEAN;
        } else if (classInfo.isExactType("double")) {
            blockType = PARAM_TYPE_NUMBER;
        } else if (classInfo.isExactType("String")) {
            blockType = PARAM_TYPE_STRING;
        } else {
            blockType = PARAM_TYPE_OTHER;
        }

        return blockType;
    }
}
