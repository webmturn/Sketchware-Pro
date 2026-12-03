package pro.sketchware.core.codegen;

import android.text.TextUtils;
import android.util.Pair;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.beans.ComponentBean;
import pro.sketchware.beans.ProjectFileBean;
import pro.sketchware.beans.ViewBean;
import pro.sketchware.beans.ViewBeans;
import pro.sketchware.core.block.BlockTraversal;
import pro.sketchware.core.block.ExtraBlockInfo;
import pro.sketchware.core.build.BuildSettings;
import pro.sketchware.core.build.ViewBindingBuilder;
import pro.sketchware.core.library.ManageLocalLibrary;
import pro.sketchware.core.library.Material3LibraryManager;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.ConstVarComponent;
import pro.sketchware.core.project.ProjectDataManager;
import pro.sketchware.core.project.ProjectDataStore;
import pro.sketchware.core.project.ProjectSettings;

public class ActivityCodeGenerator {

    public static final String EOL = "\r\n";
    public static final Pattern WIDGET_NAME_PATTERN = Pattern.compile("\\w*\\..*\\.");
    private final ProjectSettings settings;
    private final PermissionManager permissionManager;
    private final String packageName;
    private final ProjectFileBean projectFileBean;
    private final ProjectDataStore projectDataManager;
    private final BuildConfig buildConfig;
    private final LayoutGenerator layoutGenerator;
    private final Boolean isViewBindingEnabled;

    /**
     * Fields with static initializer that added Components need, e.g. {"private Timer _timer = new
     * Timer();"}
     */
    private final ArrayList<String> fieldsWithStaticInitializers = new ArrayList<>();

    /** Fields of the currently generating class, e.g. {"private FloatingActionBar _fab;"} */
    private final ArrayList<String> fields = new ArrayList<>();

    private final ArrayList<String> lists = new ArrayList<>();
    private final ArrayList<String> views = new ArrayList<>();

    /** Field declarations from components. Can include static initializer, but doesn't have to. */
    private final ArrayList<String> components = new ArrayList<>();

    /**
     * Statements to be added to initialize(Bundle), e.g. {"_drawer.addDrawerListener(_toggle);"}
     */
    private final ArrayList<String> initializeMethodCode = new ArrayList<>();

    private final ManageLocalLibrary mll;

    /** Component initializer lines which get added to <code>_initialize(Bundle)</code> */
    private final ArrayList<String> componentInitializers = new ArrayList<>();

    /** Code of More Blocks that have been created */
    private final ArrayList<String> moreBlocks = new ArrayList<>();

    /** Code of inner Adapter classes, used for Widgets like ListView or RecyclerView */
    private final ArrayList<String> adapterClasses = new ArrayList<>();

    /** Filled with request code constants for FilePicker components */
    private final ArrayList<String> filePickerRequestCodes = new ArrayList<>();

    private final CodeContext codeContext;
    private EventCodeGenerator eventManager;
    private ArrayList<String> imports = new ArrayList<>();
    private String onCreateEventCode = "";
    private Material3LibraryManager materialLibraryManager;

    public ActivityCodeGenerator(
            BuildConfig jqVar, ProjectFileBean projectFileBean, ProjectDataStore eCVar) {
        this(
                jqVar,
                projectFileBean,
                eCVar,
                new ManageLocalLibrary(eCVar.projectId),
                new ProjectSettings(eCVar.projectId),
                new Material3LibraryManager(eCVar.projectId));
    }

    public ActivityCodeGenerator(
            BuildConfig jqVar,
            ProjectFileBean projectFileBean,
            ProjectDataStore eCVar,
            ManageLocalLibrary sharedMll,
            ProjectSettings sharedSettings,
            Material3LibraryManager sharedMaterialLibraryManager) {
        packageName = jqVar.packageName;
        this.projectFileBean = projectFileBean;
        projectDataManager = eCVar;
        buildConfig = jqVar;
        mll = sharedMll;
        settings = sharedSettings;
        permissionManager = new PermissionManager(eCVar.projectId, projectFileBean.getJavaName());
        layoutGenerator = new LayoutGenerator(buildConfig, projectFileBean);
        isViewBindingEnabled =
                settings.getValue(
                                ProjectSettings.SETTING_ENABLE_VIEWBINDING,
                                BuildSettings.SETTING_GENERIC_VALUE_FALSE)
                        .equals(BuildSettings.SETTING_GENERIC_VALUE_TRUE);
        materialLibraryManager = sharedMaterialLibraryManager;
        boolean isFragment = projectFileBean.fileName.contains("_fragment");
        codeContext = new CodeContext(projectFileBean.getActivityName(), isFragment);
    }

    public String activityResult() {
        ArrayList<BlockBean> blocks =
                ProjectDataManager.getProjectDataManager(projectDataManager.projectId)
                        .getBlocks(
                                projectFileBean.getJavaName(), "onActivityResult_onActivityResult");
        return ComponentCodeGenerator.formatCode(
                new BlockInterpreter(
                                projectFileBean.getActivityName(),
                                buildConfig,
                                blocks,
                                isViewBindingEnabled,
                                projectFileBean.getXmlName())
                        .interpretBlocks(),
                false);
    }

    public String initializeLogic() {
        ArrayList<BlockBean> blocks =
                ProjectDataManager.getProjectDataManager(projectDataManager.projectId)
                        .getBlocks(
                                projectFileBean.getJavaName(), "initializeLogic_initializeLogic");
        return ComponentCodeGenerator.formatCode(
                new BlockInterpreter(
                                projectFileBean.getActivityName(),
                                buildConfig,
                                blocks,
                                isViewBindingEnabled,
                                projectFileBean.getXmlName())
                        .interpretBlocks(),
                false);
    }

    private void extraVariables() {
        for (Map.Entry<String, ArrayList<BlockBean>> blocks :
                ProjectDataManager.getProjectDataManager(projectDataManager.projectId)
                        .getBlockMap(projectFileBean.getJavaName())
                        .entrySet()) {
            for (BlockBean block : blocks.getValue()) {
                switch (block.opCode) {
                    case "addCustomVariable":
                        if (!block.parameters.get(0).trim().isEmpty()) {
                            fields.add(block.parameters.get(0));
                        }
                        break;

                    case "addInitializer":
                        if (!block.parameters.get(0).trim().isEmpty()) {
                            initializeMethodCode.add(block.parameters.get(0));
                        }
                        break;
                }
            }
        }
    }

    private void removeExtraImports() {
        ArrayList<String> newImports = new ArrayList<>();
        for (String value : imports) {
            if (!newImports.contains(value) && !value.trim().isEmpty()) {
                newImports.add(value);
            }
        }
        imports = newImports;
    }

    /**
     * @return Import to be added to the currently generating class (includes import of default
     *     launcher activity)
     */
    private String getLauncherActivity(String packageName) {
        String theImport = "";

        String activityName =
                ProjectFileBean.getActivityName(
                        AndroidManifestInjector.getLauncherActivity(projectDataManager.projectId));
        if (!activityName.equals("MainActivity")) {
            theImport = "import " + packageName + "." + activityName + ";" + EOL;
        }

        return theImport;
    }

    private String getBillingResponseCode(ConstVarComponent component) {
        HashMap<String, ArrayList<String>> param = component.param;
        if (param == null || !param.containsKey("OnResultBillingResponse")) {
            return "";
        }

        ArrayList<String> billingParams = param.get("OnResultBillingResponse");
        return "if (!"
                + billingParams.get(0)
                + ".handleActivityResult(_requestCode, _resultCode, _data))";
    }

    /**
     * @return Generated Java code of the current View (not Widget)
     */
    public String generateCode(boolean isAndroidStudioExport, String sc_id) {
        return generateCode(isAndroidStudioExport, sc_id, true);
    }

    /**
     * @param applyFormatting if false, returns raw code without CommandBlock.CB + formatCode (Phase
     *     1, thread-safe)
     */
    public String generateCode(
            boolean isAndroidStudioExport, String sc_id, boolean applyFormatting) {
        boolean isDialogFragment = projectFileBean.fileName.contains("_dialog_fragment");
        boolean isBottomDialogFragment =
                projectFileBean.fileName.contains("_bottomdialog_fragment");
        boolean isFragment = projectFileBean.fileName.contains("_fragment");

        extraVariables();
        handleAppCompat();
        addFieldsDeclaration();
        addDrawerComponentInitializer();

        initializeEventsCodeGenerator();

        addMoreBlockCodes();

        addAdapterCode();

        addRequestCodeConstants();
        addImportsForBlocks();
        addLocalLibraryImports();

        StringBuilder sb = new StringBuilder(8192);
        sb.append("package ").append(packageName).append(";").append(EOL).append(EOL);
        if (projectFileBean.getActivityName().equals("MainActivity")) {
            sb.append(getLauncherActivity(packageName));
        }

        if (buildConfig.isFirebaseEnabled) addImport("com.google.firebase.FirebaseApp");

        if (buildConfig.isAdMobEnabled) {
            addImport("com.google.android.gms.ads.MobileAds");

            if (buildConfig.isDebugBuild)
                addImport("com.google.android.gms.ads.RequestConfiguration");
        }

        if (buildConfig.isAppCompatEnabled) {
            addImport("androidx.fragment.app.Fragment");
            addImport("androidx.fragment.app.FragmentManager");
            addImport("androidx.fragment.app.DialogFragment");
            if (isBottomDialogFragment) {
                addImport("com.google.android.material.bottomsheet.BottomSheetDialogFragment");
            }
        } else {
            addImport("android.app.Fragment");
            addImport("android.app.FragmentManager");
            addImport("android.app.DialogFragment");
        }
        if (permissionManager.hasNewPermission()
                || buildConfig
                        .getActivityPermissions(projectFileBean.getActivityName())
                        .needsRuntimePermissions()) {
            if (buildConfig.isAppCompatEnabled) {
                addImport("androidx.core.content.ContextCompat");
                addImport("androidx.core.app.ActivityCompat");
            }
            addImport("android.Manifest");
            addImport("android.content.pm.PackageManager");
        }
        if (isViewBindingEnabled) {
            addImport(packageName + ".databinding.*");
        }

        removeExtraImports();
        Collections.sort(imports);
        for (String anImport : imports) {
            sb.append("import ").append(anImport).append(";").append(EOL);
        }

        String importsAddedByImportBlocks =
                LogicHandler.imports(eventManager.generateActivityLifecycleEventCode());
        if (!importsAddedByImportBlocks.isEmpty()) {
            sb.append(importsAddedByImportBlocks).append(EOL);
        }
        sb.append(EOL);

        sb.append("public class ").append(projectFileBean.getActivityName()).append(" extends ");
        if (buildConfig.isAppCompatEnabled) {
            if (isBottomDialogFragment) {
                sb.append("BottomSheetDialogFragment");
            } else if (isDialogFragment) {
                sb.append("DialogFragment");
            } else if (isFragment) {
                sb.append("Fragment");
            } else {
                sb.append("AppCompatActivity");
            }
        } else {
            if (isBottomDialogFragment) {
                sb.append("/* Enable AppCompat to use it */");
            } else if (isDialogFragment) {
                sb.append("DialogFragment");
            } else if (isFragment) {
                sb.append("Fragment");
            } else {
                sb.append("Activity");
            }
        }
        sb.append(" {").append(EOL);

        boolean activityHasFields = false;

        for (String constant : filePickerRequestCodes) {
            if (!constant.isEmpty()) {
                activityHasFields = true;
                sb.append(EOL);
                sb.append(constant);
            }
        }

        if (!fieldsWithStaticInitializers.isEmpty()) {
            if (activityHasFields) sb.append(EOL);
            activityHasFields = true;

            for (String componentFieldDeclaration : fieldsWithStaticInitializers) {
                if (!componentFieldDeclaration.isEmpty()) {
                    sb.append(EOL);
                    sb.append(componentFieldDeclaration);
                }
            }
        }

        if (!fields.isEmpty()) {
            if (activityHasFields) sb.append(EOL);
            activityHasFields = true;

            for (String field : fields) {
                if (!field.isEmpty()) {
                    sb.append(EOL);
                    sb.append(field);
                }
            }
        }

        if (!lists.isEmpty()) {
            if (activityHasFields) sb.append(EOL);
            activityHasFields = true;

            for (String value : lists) {
                if (!value.isEmpty()) {
                    sb.append(EOL);
                    sb.append(value);
                }
            }
        }

        if (!views.isEmpty()) {
            if (activityHasFields) sb.append(EOL);
            activityHasFields = true;

            for (String viewDeclaration : views) {
                if (!viewDeclaration.isEmpty()) {
                    sb.append(EOL);
                    sb.append(viewDeclaration);
                }
            }
        }

        if (!components.isEmpty()) {
            if (activityHasFields) sb.append(EOL);
            activityHasFields = true;

            for (String componentFieldDeclaration : components) {
                if (!componentFieldDeclaration.isEmpty()) {
                    sb.append(EOL);
                    sb.append(componentFieldDeclaration);
                }
            }
        }

        if (activityHasFields) sb.append(EOL);

        sb.append(EOL);
        String bindingName = ViewBindingBuilder.generateFileNameForLayout(projectFileBean.fileName);
        if (isFragment) {
            if (buildConfig.isAppCompatEnabled) {
                sb.append("@NonNull").append(EOL);
                sb.append("@Override").append(EOL);
                sb.append(
                                "public View onCreateView(@NonNull LayoutInflater _inflater, "
                                        + "@Nullable ViewGroup _container, @Nullable Bundle _savedInstanceState) {")
                        .append(EOL);
            } else {
                sb.append("@Override").append(EOL);
                sb.append(
                                "public View onCreateView(LayoutInflater _inflater, ViewGroup _container, "
                                        + "Bundle _savedInstanceState) {")
                        .append(EOL);
            }
            if (isViewBindingEnabled) {
                sb.append("binding = ")
                        .append(bindingName)
                        .append(".inflate(_inflater, _container, false);")
                        .append(EOL);
                sb.append("initialize(_savedInstanceState, binding.getRoot());");
            } else {
                sb.append("View _view = _inflater.inflate(R.layout.")
                        .append(projectFileBean.fileName)
                        .append(", _container, false);")
                        .append(EOL);
                sb.append("initialize(_savedInstanceState, _view);");
            }
        } else {
            sb.append("@Override").append(EOL);
            sb.append("protected void onCreate(Bundle _savedInstanceState) {").append(EOL);
            sb.append("super.onCreate(_savedInstanceState);").append(EOL);

            if (isViewBindingEnabled) {
                sb.append("binding = ")
                        .append(bindingName)
                        .append(".inflate(getLayoutInflater());")
                        .append(EOL);
                sb.append("setContentView(binding.getRoot());").append(EOL);
            } else {
                sb.append("setContentView(R.layout.")
                        .append(projectFileBean.fileName)
                        .append(");")
                        .append(EOL);
            }
            if (settings.getTargetSdkVersion() >= 35) {
                appendWindowInsets(sb);
            }
            sb.append("initialize(_savedInstanceState);");
        }
        sb.append(EOL);
        if (buildConfig.isFirebaseEnabled) {
            sb.append("FirebaseApp.initializeApp(").append(codeContext.thisContext()).append(");");
            sb.append(EOL);
        }

        if (buildConfig.isAdMobEnabled && !isFragment) {
            if (!buildConfig.isFirebaseEnabled) {
                sb.append(EOL);
            }
            sb.append("MobileAds.initialize(this);");
            sb.append(EOL);
            if (fieldsWithStaticInitializers.contains(
                    ComponentCodeGenerator.getComponentFieldCode("InterstitialAd"))) {
                sb.append("_ad_unit_id = \"")
                        .append(
                                buildConfig.isDebugBuild
                                        ? "ca-app-pub-3940256099942544/1033173712"
                                        : buildConfig.interstitialAdUnitId)
                        .append("\";");
            }
            if (fieldsWithStaticInitializers.contains(
                    ComponentCodeGenerator.getComponentFieldCode("RewardedVideoAd"))) {
                sb.append("_reward_ad_unit_id = \"")
                        .append(
                                buildConfig.isDebugBuild
                                        ? "ca-app-pub-3940256099942544/5224354917"
                                        : buildConfig.rewardAdUnitId)
                        .append("\";");
            }

            if (buildConfig.isDebugBuild) {
                StringBuilder testDevicesListCode =
                        new StringBuilder("List<String> testDeviceIds = Arrays.asList(");
                ArrayList<String> testDevices = buildConfig.testDeviceIds;
                for (int j = 0, testDevicesSize = testDevices.size(); j < testDevicesSize; j++) {
                    String testDeviceId = testDevices.get(j);

                    testDevicesListCode.append("\"").append(testDeviceId).append("\"");
                    if (j != testDevicesSize - 1) {
                        testDevicesListCode.append(", ");
                    }
                }
                testDevicesListCode.append(");").append(EOL);

                sb.append(EOL);
                sb.append(testDevicesListCode);
                sb.append(
                        "MobileAds.setRequestConfiguration(new RequestConfiguration.Builder().setTestDeviceIds(testDeviceIds).build());");
            }

            sb.append(EOL);
        }

        if (!isFragment) {
            // Adds initializeLogic() call too, don't worry
            sb.append(
                    permissionManager.writePermission(
                            buildConfig.isAppCompatEnabled,
                            buildConfig.getActivityPermissions(projectFileBean.getActivityName())
                                    .permissions));
        } else {
            sb.append("initializeLogic();").append(EOL);
            if (isViewBindingEnabled) {
                sb.append("return binding.getRoot();").append(EOL);
            } else {
                sb.append("return _view;").append(EOL);
            }
        }
        sb.append("}").append(EOL);

        if (permissionManager.hasPermission && !isFragment) {
            sb.append(EOL);
            sb.append("@Override").append(EOL);
            sb.append(
                            "public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {")
                    .append(EOL);
            sb.append("super.onRequestPermissionsResult(requestCode, permissions, grantResults);")
                    .append(EOL);
            sb.append(
                            "if (requestCode == "
                                    + GeneratedPermissionRequestCodes.INITIALIZE_LOGIC
                                    + ") {")
                    .append(EOL);
            sb.append("initializeLogic();").append(EOL);
            sb.append("}").append(EOL);
            sb.append("}").append(EOL);
        }
        sb.append(EOL);

        if (isFragment) {
            sb.append("private void initialize(Bundle _savedInstanceState, View _view) {");
        } else {
            sb.append("private void initialize(Bundle _savedInstanceState) {");
        }
        String initLogic = initializeLogic();
        if (!TextUtils.isEmpty(initLogic)) {
            sb.append(EOL);
            sb.append(initLogic);
        }

        for (String value : initializeMethodCode) {
            if (!value.isEmpty()) {
                sb.append(EOL);
                sb.append(value);
            }
        }

        for (String componentInitializer : componentInitializers) {
            if (!componentInitializer.isEmpty()) {
                sb.append(EOL);
                sb.append(componentInitializer);
            }
        }

        String hxG = eventManager.generateViewEvents();
        if (!hxG.isEmpty()) {
            sb.append(EOL);
            sb.append(EOL);
            sb.append(hxG);
        }

        String hxC = eventManager.generateComponentEvents();
        if (!hxC.isEmpty()) {
            sb.append(EOL);
            sb.append(EOL);
            sb.append(hxC);
        }

        String hxD = eventManager.generateDrawerEvents();
        if (!hxD.isEmpty()) {
            sb.append(EOL);
            sb.append(EOL);
            sb.append(hxD);
        }

        String hxF = eventManager.generateAuthEvents();
        if (!hxF.isEmpty()) {
            sb.append(EOL);
            sb.append(EOL);
            sb.append(hxF);
        }

        sb.append(EOL);
        sb.append("}").append(EOL);
        sb.append(EOL);
        sb.append("private void initializeLogic() {").append(EOL);
        if (!onCreateEventCode.isEmpty()) {
            sb.append(onCreateEventCode).append(EOL);
        }
        sb.append("}").append(EOL);

        String agusComponentsOnActivityResultCode =
                getBillingResponseCode(buildConfig.constVarComponent);
        String onActivityResultLogic = activityResult();
        String onActivityResultSwitchLogic = eventManager.getOnActivityResultSwitchCases();
        if (!agusComponentsOnActivityResultCode.isEmpty()
                || !onActivityResultLogic.isEmpty()
                || !onActivityResultSwitchLogic.isEmpty()) {
            sb.append(EOL);
            sb.append("@Override").append(EOL);
            if (isFragment) {
                sb.append("public");
            } else {
                sb.append("protected");
            }
            sb.append(" void onActivityResult(int _requestCode, int _resultCode, Intent _data) {")
                    .append(EOL);
            sb.append(agusComponentsOnActivityResultCode);
            sb.append("super.onActivityResult(_requestCode, _resultCode, _data);").append(EOL);
            sb.append(onActivityResultLogic).append(EOL);
            sb.append("switch (_requestCode) {").append(EOL);
            sb.append(onActivityResultSwitchLogic).append(EOL);
            sb.append("default:").append(EOL);
            sb.append("break;").append(EOL);
            sb.append("}").append(EOL);
            sb.append("}").append(EOL);
        }

        if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            String drawerId =
                    isViewBindingEnabled
                            ? "binding." + ViewBindingBuilder.generateParameterFromId("_drawer")
                            : "_drawer";
            eventManager.addLifecycleEvent("onBackPressed", "DrawerLayout", drawerId);
        }

        ArrayList<ViewBean> beans = projectDataManager.getViews(projectFileBean.getXmlName());
        for (ViewBean next : beans) {
            String resolvedId =
                    isViewBindingEnabled
                            ? "binding." + ViewBindingBuilder.generateParameterFromId(next.id)
                            : next.id;
            if (next.type == ViewBean.VIEW_TYPE_WIDGET_MAPVIEW) {
                eventManager.addLifecycleEvent("onStart", "MapView", resolvedId);
                eventManager.addLifecycleEvent("onResume", "MapView", resolvedId);
                eventManager.addLifecycleEvent("onPause", "MapView", resolvedId);
                eventManager.addLifecycleEvent("onStop", "MapView", resolvedId);
                eventManager.addLifecycleEvent("onDestroy", "MapView", resolvedId);
            }
            if (next.type == ViewBean.VIEW_TYPE_WIDGET_ADVIEW) {
                eventManager.addLifecycleEvent("onResume", "AdView", resolvedId);
                eventManager.addLifecycleEvent("onPause", "AdView", resolvedId);
                eventManager.addLifecycleEvent("onDestroy", "AdView", resolvedId);
            }
        }
        for (ComponentBean comp : projectDataManager.getComponents(projectFileBean.getJavaName())) {
            if (comp.type == ComponentBean.COMPONENT_TYPE_SQLITE) {
                eventManager.addLifecycleEvent("onDestroy", "SQLiteDatabase", comp.componentId);
            }
            if (comp.type == ComponentBean.COMPONENT_TYPE_GYROSCOPE) {
                eventManager.addLifecycleEvent("onDestroy", "Gyroscope", comp.componentId);
            }
        }
        if (!eventManager.eventLogic.isEmpty()) {
            sb.append(EOL);
            sb.append(eventManager.eventLogic).append(EOL);
        }
        if (!eventManager.eventListenerCode.isEmpty()) {
            sb.append(EOL);
            sb.append(eventManager.eventListenerCode);
            sb.append(EOL);
        }

        String base = LogicHandler.base(eventManager.generateActivityLifecycleEventCode());
        if (!base.isEmpty()) {
            sb.append(EOL);
            sb.append(base);
        }

        for (String moreBlocksCode : moreBlocks) {
            sb.append(EOL);
            sb.append(moreBlocksCode).append(EOL);
        }

        sb.append(EOL);
        for (int j = 0, qSize = adapterClasses.size(); j < qSize; j++) {
            String adapterCode = adapterClasses.get(j);

            if (base.contains("public CharSequence onTabLayoutNewTabAdded(int _position) {")
                    || !adapterCode.contains("return onTabLayoutNewTabAdded(pos);")) {
                sb.append(adapterCode);
            } else {
                sb.append(
                        adapterCode.replace(
                                "return onTabLayoutNewTabAdded(pos);",
                                "// Use the Activity Event (onTabLayoutNewTabAdded) in order to use this method"
                                        + EOL
                                        + "return \"page \" + String.valueOf(pos);"));
            }
            if (j != qSize - 1) {
                sb.append(EOL);
            }
        }
        if (!isFragment
                && !settings.getValue(
                                ProjectSettings.SETTING_DISABLE_OLD_METHODS,
                                BuildSettings.SETTING_GENERIC_VALUE_TRUE)
                        .equals(BuildSettings.SETTING_GENERIC_VALUE_TRUE)) {
            sb.append(getDeprecatedMethodsCode());
        }
        sb.append("}").append(EOL);
        String code = sb.toString();

        code =
                code.replace(
                                "LinearLayoutManager(this)",
                                "LinearLayoutManager(getApplicationContext())")
                        .replace(
                                "LinearLayoutManager(this,",
                                "LinearLayoutManager(getApplicationContext(),");

        // Most Fragment-specific replacements are handled at generation time by CodeContext
        // in BlockCodeRegistry, ComponentCodeGenerator, etc. However, Extra Blocks (built-in
        // and user-defined custom blocks) bypass CodeContext and use String.format() directly,
        // so we keep a fallback safety net for patterns they may produce.
        if (isFragment) {
            // Use negative lookbehind to avoid double-transforming CodeContext-generated code
            // (e.g., getContext().getApplicationContext() must NOT become
            // getContext().getContext().getApplicationContext())
            code =
                    code.replaceAll(
                                    "(?<!\\.)getApplicationContext\\(\\)",
                                    "getContext().getApplicationContext()")
                            .replaceAll(
                                    "(?<!\\.)getBaseContext\\(\\)",
                                    "getActivity().getBaseContext()")
                            .replaceAll("(?<!\\.)getAssets\\(\\)", "getContext().getAssets()")
                            .replaceAll(
                                    "(?<!\\.)getSupportFragmentManager\\(\\)",
                                    "getActivity().getSupportFragmentManager()")
                            .replace("CropImage(this,", "CropImage(getActivity(),");
        }
        if (!isFragment && buildConfig.isAppCompatEnabled) {
            code = code.replace("getFragmentManager", "getSupportFragmentManager");
        }

        if (!applyFormatting) {
            return ComponentCodeGenerator.formatCode(code, false);
        }

        return CommandBlock.processCommandBlocks(ComponentCodeGenerator.formatCode(code, false));
    }

    private static void appendWindowInsets(StringBuilder code) {
        // Pad the window content so DrawerLayout and its content share the same safe area.
        code.append(
                """
                if (Build.VERSION.SDK_INT >= 35 && !getWindow().isFloating()) {
                    boolean _canOptOut = Build.VERSION.SDK_INT < 36
                            || getApplicationInfo().targetSdkVersion < 36;
                    int _optOutAttr = _canOptOut ? getResources().getIdentifier(
                            "windowOptOutEdgeToEdgeEnforcement", "attr", "android") : 0;
                    android.util.TypedValue _optOut = new android.util.TypedValue();
                    if (_optOutAttr == 0 || !getTheme().resolveAttribute(_optOutAttr, _optOut, true)
                            || _optOut.data == 0) {
                        View _content = findViewById(android.R.id.content);
                        android.graphics.Rect _contentPadding = new android.graphics.Rect(
                                _content.getPaddingLeft(), _content.getPaddingTop(),
                                _content.getPaddingRight(), _content.getPaddingBottom());
                        _content.setOnApplyWindowInsetsListener((_view, _insets) -> {
                            int _types = WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout();
                            int _adjust = getWindow().getAttributes().softInputMode
                                    & WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST;
                            if (_adjust == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE) {
                                _types |= WindowInsets.Type.ime();
                            }
                            android.graphics.Insets _safeArea = _insets.getInsets(_types);
                            _view.setPadding(_contentPadding.left + _safeArea.left,
                                    _contentPadding.top + _safeArea.top,
                                    _contentPadding.right + _safeArea.right,
                                    _contentPadding.bottom + _safeArea.bottom);
                            // Child views receive only the insets the content hasn't applied.
                            return new WindowInsets.Builder(_insets)
                                    .setInsets(_types, android.graphics.Insets.NONE).build();
                        });
                        _content.requestApplyInsets();
                    }
                }
                """
                        .replace("\n", EOL));
    }

    /**
     * Phase 2 of parallel code generation: applies command blocks only. Must run serially because
     * command blocks share files.
     */
    public static String applyCommands(String formattedCode) {
        return CommandBlock.processCommandBlocks(formattedCode);
    }

    private String getListDeclarationAndAddImports(int listType, String listName) {
        String typeName = ComponentTypeMapper.getListInternalName(listType);
        addImports(
                ComponentTypeMapper.getImportsByTypeName(
                        projectDataManager.projectId, typeName, null));
        return ComponentCodeGenerator.getFieldDeclaration(
                typeName, listName, ComponentCodeGenerator.AccessModifier.PRIVATE);
    }

    private String getComponentDeclarationAndAddImports(ComponentBean componentBean) {
        String typeName = ComponentTypeMapper.getComponentTypeName(componentBean.type);
        addImports(
                ComponentTypeMapper.getImportsByTypeName(
                        projectDataManager.projectId, typeName, null));
        return ComponentCodeGenerator.getFieldDeclaration(
                typeName,
                componentBean.componentId,
                ComponentCodeGenerator.AccessModifier.PRIVATE,
                componentBean.param1,
                componentBean.param2,
                componentBean.param3);
    }

    private String getDrawerViewDeclarationAndAddImports(ViewBean viewBean) {
        String viewType = WIDGET_NAME_PATTERN.matcher(viewBean.convert).replaceAll("");
        if (viewType.isEmpty()) {
            viewType = viewBean.getClassInfo().getClassName();
        }
        addImports(
                ComponentTypeMapper.getImportsByTypeName(
                        projectDataManager.projectId, viewType, null));
        return ComponentCodeGenerator.getFieldDeclaration(
                viewType,
                "_drawer_" + viewBean.id,
                ComponentCodeGenerator.AccessModifier.PRIVATE,
                isViewBindingEnabled);
    }

    /**
     * @return Definition line for a Variable
     */
    private String getVariableDeclarationAndAddImports(int variableType, String name) {
        String variableTypeName = ComponentTypeMapper.getVariableTypeName(variableType);
        addImports(
                ComponentTypeMapper.getImportsByTypeName(
                        projectDataManager.projectId, variableTypeName, null));
        return ComponentCodeGenerator.getFieldDeclaration(
                variableTypeName, name, ComponentCodeGenerator.AccessModifier.PRIVATE);
    }

    private String getViewDeclarationAndAddImports(ViewBean viewBean) {
        String viewType = WIDGET_NAME_PATTERN.matcher(viewBean.convert).replaceAll("");
        if (viewType.isEmpty()) {
            viewType = viewBean.getClassInfo().getClassName();
        }
        if (requireImports(viewBean)) {
            addImports(
                    ComponentTypeMapper.getImportsByTypeName(
                            projectDataManager.projectId, viewType, viewBean.convert));
        }
        return ComponentCodeGenerator.getFieldDeclaration(
                viewType,
                viewBean.id,
                ComponentCodeGenerator.AccessModifier.PRIVATE,
                isViewBindingEnabled);
    }

    private String getDeprecatedMethodsCode() {
        return EOL
                + "@Deprecated"
                + EOL
                + "public void showMessage(String _s) {"
                + EOL
                + "Toast.makeText(getApplicationContext(), _s, Toast.LENGTH_SHORT).show();"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public int getLocationX(View _v) {"
                + EOL
                + "int _location[] = new int[2];"
                + EOL
                + "_v.getLocationInWindow(_location);"
                + EOL
                + "return _location[0];"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public int getLocationY(View _v) {"
                + EOL
                + "int _location[] = new int[2];"
                + EOL
                + "_v.getLocationInWindow(_location);"
                + EOL
                + "return _location[1];"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public int getRandom(int _min, int _max) {"
                + EOL
                + "Random random = new Random();"
                + EOL
                + "return random.nextInt(_max - _min + 1) + _min;"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public ArrayList<Double> getCheckedItemPositionsToArray(ListView _list) {"
                + EOL
                + "ArrayList<Double> _result = new ArrayList<Double>();"
                + EOL
                + "SparseBooleanArray _arr = _list.getCheckedItemPositions();"
                + EOL
                + "for (int _iIdx = 0; _iIdx < _arr.size(); _iIdx++) {"
                + EOL
                + "if (_arr.valueAt(_iIdx))"
                + EOL
                + "_result.add((double)_arr.keyAt(_iIdx));"
                + EOL
                + "}"
                + EOL
                + "return _result;"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public float getDip(int _input) {"
                + EOL
                + "return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, _input, getResources().getDisplayMetrics());"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public int getDisplayWidthPixels() {"
                + EOL
                + "return getResources().getDisplayMetrics().widthPixels;"
                + EOL
                + "}"
                + EOL
                + EOL
                + "@Deprecated"
                + EOL
                + "public int getDisplayHeightPixels() {"
                + EOL
                + "return getResources().getDisplayMetrics().heightPixels;"
                + EOL
                + "}"
                + EOL;
    }

    private void addImport(String classToImport) {
        if (!imports.contains(classToImport)) {
            imports.add(classToImport);
        }
    }

    private void addImports(ArrayList<String> imports) {
        if (imports != null) {
            for (String value : imports) {
                addImport(value);
            }
        }
    }

    /**
     * @see ComponentCodeGenerator#getComponentInitializerCode(String, String, String...)
     */
    private String getComponentBeanInitializer(ComponentBean componentBean) {
        return ComponentCodeGenerator.getComponentInitializerCode(
                codeContext,
                ComponentTypeMapper.getComponentTypeName(componentBean.type),
                componentBean.componentId,
                componentBean.param1,
                componentBean.param2,
                componentBean.param3);
    }

    private void handleAppCompat() {
        if (buildConfig.isAppCompatEnabled) {
            addImport("androidx.appcompat.app.AppCompatActivity");
            addImport("androidx.annotation.*");
        } else {
            addImport("android.app.Activity");
        }
        if (isViewBindingEnabled) {
            fields.add(
                    "private "
                            + ViewBindingBuilder.generateFileNameForLayout(projectFileBean.fileName)
                            + " binding;");
        }

        if (buildConfig.isAppCompatEnabled) {
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_TOOLBAR)
                    && !projectFileBean.fileName.contains("_fragment")) {
                addImport(
                        (materialLibraryManager.isMaterial3Enabled())
                                ? "com.google.android.material.appbar.MaterialToolbar"
                                : "androidx.appcompat.widget.Toolbar");
                addImport("androidx.coordinatorlayout.widget.CoordinatorLayout");
                addImport("com.google.android.material.appbar.AppBarLayout");

                if (isViewBindingEnabled) {
                    initializeMethodCode.add(
                            "setSupportActionBar(binding.Toolbar);"
                                    + EOL
                                    + "getSupportActionBar().setDisplayHomeAsUpEnabled(true);"
                                    + EOL
                                    + "getSupportActionBar().setHomeButtonEnabled(true);"
                                    + EOL
                                    + "binding.Toolbar.setNavigationOnClickListener(new View.OnClickListener() {"
                                    + EOL
                                    + "@Override"
                                    + EOL
                                    + "public void onClick(View _v) {"
                                    + EOL
                                    + "onBackPressed();"
                                    + EOL
                                    + "}"
                                    + EOL
                                    + "});");
                } else {
                    fields.add(
                            "private "
                                    + (materialLibraryManager.isMaterial3Enabled()
                                            ? "MaterialToolbar"
                                            : "Toolbar")
                                    + " _toolbar;");
                    fields.add("private AppBarLayout _app_bar;");
                    fields.add("private CoordinatorLayout _coordinator;");

                    initializeMethodCode.add(
                            "_app_bar = findViewById(R.id._app_bar);"
                                    + EOL
                                    + "_coordinator = findViewById(R.id._coordinator);"
                                    + EOL
                                    + "_toolbar = findViewById(R.id._toolbar);"
                                    + EOL
                                    + "setSupportActionBar(_toolbar);"
                                    + EOL
                                    + "getSupportActionBar().setDisplayHomeAsUpEnabled(true);"
                                    + EOL
                                    + "getSupportActionBar().setHomeButtonEnabled(true);"
                                    + EOL
                                    + "_toolbar.setNavigationOnClickListener(new View.OnClickListener() {"
                                    + EOL
                                    + "@Override"
                                    + EOL
                                    + "public void onClick(View _v) {"
                                    + EOL
                                    + "onBackPressed();"
                                    + EOL
                                    + "}"
                                    + EOL
                                    + "});");
                }
            }
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_FAB)) {
                addImport("com.google.android.material.floatingactionbutton.FloatingActionButton");

                if (!isViewBindingEnabled) {
                    fields.add("private FloatingActionButton _fab;");
                    initializeMethodCode.add(
                            "_fab = "
                                    + (projectFileBean.fileName.contains("_fragment")
                                            ? "_view."
                                            : "")
                                    + "findViewById(R.id._fab);");
                }
            }
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)
                    && !projectFileBean.fileName.contains("_fragment")) {
                addImport("androidx.core.view.GravityCompat");
                addImport("androidx.drawerlayout.widget.DrawerLayout");
                addImport("androidx.appcompat.app.ActionBarDrawerToggle");

                if (isViewBindingEnabled) {
                    initializeMethodCode.add(
                            "ActionBarDrawerToggle _toggle = new ActionBarDrawerToggle("
                                    + projectFileBean.getActivityName()
                                    + ".this, binding.Drawer, "
                                    + (projectFileBean.hasActivityOption(
                                                    ProjectFileBean.OPTION_ACTIVITY_TOOLBAR)
                                            ? "binding.Toolbar, "
                                            : "")
                                    + "R.string.app_name, R.string.app_name);"
                                    + EOL
                                    + "binding.Drawer.addDrawerListener(_toggle);"
                                    + EOL
                                    + "_toggle.syncState();"
                                    + EOL);
                } else {
                    fields.add("private DrawerLayout _drawer;");
                    initializeMethodCode.add(
                            "_drawer = findViewById(R.id._drawer);"
                                    + EOL
                                    + "ActionBarDrawerToggle _toggle = new ActionBarDrawerToggle("
                                    + projectFileBean.getActivityName()
                                    + ".this, _drawer, "
                                    + (projectFileBean.hasActivityOption(
                                                    ProjectFileBean.OPTION_ACTIVITY_TOOLBAR)
                                            ? "_toolbar, "
                                            : "")
                                    + "R.string.app_name, R.string.app_name);"
                                    + EOL
                                    + "_drawer.addDrawerListener(_toggle);"
                                    + EOL
                                    + "_toggle.syncState();"
                                    + EOL
                                    + EOL
                                    + "LinearLayout _nav_view = findViewById(R.id._nav_view);"
                                    + EOL);
                }
                addImports(
                        ComponentTypeMapper.getImportsByTypeName(
                                projectDataManager.projectId, "LinearLayout", null));
            }
        }
        addImport("android.app.*");
        addImport("android.os.*");
        addImport("android.view.*");
        addImport("android.view.View.*");
        addImport("android.widget.*");
        addImport("android.content.*");
        addImport("android.content.res.*");
        addImport("android.graphics.*");
        addImport("android.graphics.drawable.*");
        addImport("android.media.*");
        addImport("android.net.*");
        addImport("android.text.*");
        addImport("android.text.style.*");
        addImport("android.util.*");
        addImport("android.webkit.*");
        addImport("android.animation.*");
        addImport("android.view.animation.*");
        addImport("java.io.*");
        addImport("java.util.*");
        addImport("java.util.regex.*");
        addImport("java.text.*");
        addImport("org.json.*");
        onCreateEventCode =
                new BlockInterpreter(
                                projectFileBean.getActivityName(),
                                buildConfig,
                                projectDataManager.getBlocks(
                                        projectFileBean.getJavaName(), "onCreate_initializeLogic"),
                                isViewBindingEnabled,
                                projectFileBean.getXmlName())
                        .interpretBlocks();
    }

    private String getDrawerViewInitializer(ViewBean viewBean) {
        String replaceAll = WIDGET_NAME_PATTERN.matcher(viewBean.convert).replaceAll("");
        if (replaceAll.isEmpty()) {
            replaceAll = viewBean.getClassInfo().getClassName();
        }
        return ComponentCodeGenerator.getDrawerViewInitializer(
                replaceAll, viewBean.id, "_nav_view");
    }

    private void addAdapterCode() {
        for (ViewBean viewBean :
                projectDataManager.getCustomViewBeans(projectFileBean.getXmlName())) {
            String xmlName = ProjectFileBean.getXmlName(viewBean.customView);
            projectFileBean.getJavaName();
            String eventName = viewBean.id + "_onBindCustomView";
            String adapterLogic =
                    new BlockInterpreter(
                                    projectFileBean.getActivityName(),
                                    buildConfig,
                                    projectDataManager.getBlocks(
                                            projectFileBean.getJavaName(), eventName),
                                    isViewBindingEnabled,
                                    projectFileBean.getXmlName())
                            .interpretBlocks();
            String adapterCode;
            if (viewBean.type == ViewBeans.VIEW_TYPE_LAYOUT_VIEWPAGER) {
                adapterCode =
                        ComponentCodeGenerator.pagerAdapter(
                                codeContext,
                                layoutGenerator,
                                viewBean.id,
                                viewBean.customView,
                                projectDataManager.getViews(xmlName),
                                adapterLogic,
                                isViewBindingEnabled);
            } else if (viewBean.type == ViewBeans.VIEW_TYPE_WIDGET_RECYCLERVIEW) {
                adapterCode =
                        ComponentCodeGenerator.recyclerViewAdapter(
                                codeContext,
                                layoutGenerator,
                                viewBean.id,
                                viewBean.customView,
                                projectDataManager.getViews(xmlName),
                                adapterLogic,
                                isViewBindingEnabled);
                addImport("androidx.recyclerview.widget.LinearLayoutManager");
                addImport("androidx.recyclerview.widget.RecyclerView");
            } else {
                adapterCode =
                        ComponentCodeGenerator.getListAdapterCode(
                                codeContext,
                                layoutGenerator,
                                viewBean.id,
                                viewBean.customView,
                                projectDataManager.getViews(xmlName),
                                adapterLogic,
                                isViewBindingEnabled);
            }
            adapterClasses.add(adapterCode);
        }
    }

    private String getViewInitializer(ViewBean viewBean) {
        String replaceAll = WIDGET_NAME_PATTERN.matcher(viewBean.convert).replaceAll("");
        if (replaceAll.isEmpty()) {
            replaceAll = viewBean.getClassInfo().getClassName();
        }
        if (projectFileBean.fileName.contains("_fragment")) {
            return ComponentCodeGenerator.getViewInitializer(
                    replaceAll, viewBean.id, true, isViewBindingEnabled);
        }
        return ComponentCodeGenerator.getViewInitializer(
                replaceAll, viewBean.id, false, isViewBindingEnabled);
    }

    private void addMoreBlockCodes() {
        String javaName = projectFileBean.getJavaName();
        ArrayList<Pair<String, String>> pairs = projectDataManager.getMoreBlocks(javaName);
        for (int index = 0, pairsSize = pairs.size(); index < pairsSize; index++) {
            Pair<String, String> next = pairs.get(index);
            String name = next.first + "_moreBlock";
            String code =
                    ComponentCodeGenerator.getMoreBlockCode(
                            next.first,
                            next.second,
                            new BlockInterpreter(
                                            projectFileBean.getActivityName(),
                                            buildConfig,
                                            projectDataManager.getBlocks(javaName, name),
                                            isViewBindingEnabled,
                                            projectFileBean.getXmlName())
                                    .interpretBlocks());
            if (index < (pairsSize - 1)) {
                moreBlocks.add(code);
            } else {
                // Removes unnecessary newline at end of More Block code
                moreBlocks.add(code.substring(0, code.length() - 2));
            }
        }
    }

    private void initializeEventsCodeGenerator() {
        eventManager =
                new EventCodeGenerator(
                        buildConfig, projectFileBean, projectDataManager, codeContext);
        addImports(eventManager.getImports());
    }

    /** Adds imports for blocks used in the currently generated Activity. */
    private void addImportsForBlocks() {
        for (ArrayList<BlockBean> blocks :
                projectDataManager.getBlockMap(projectFileBean.getJavaName()).values()) {
            for (BlockBean blockBean : BlockTraversal.reachableEnabledBlocks(blocks)) {
                switch (blockBean.opCode) {
                    case "toStringWithDecimal":
                    case "toStringFormat":
                        addImport("java.text.DecimalFormat");
                        break;

                    case "strToListMap":
                    case "strToListStr":
                    case "strToMap":
                    case "GsonStringToListString":
                    case "GsonStringToListNumber":
                        addImport("com.google.gson.Gson");
                        addImport("com.google.gson.reflect.TypeToken");
                        break;

                    case "mapToStr":
                    case "listMapToStr":
                    case "GsonListTojsonString":
                        addImport("com.google.gson.Gson");
                        break;

                    case "setTypeface":
                        addImport("android.graphics.Typeface");
                        break;

                    case "copyToClipboard":
                    case "getClipboard":
                        addImport("android.content.ClipData");
                        addImport("android.content.ClipboardManager");
                        break;

                    case "fileutilGetLastSegmentPath":
                        addImport("android.net.Uri");
                        break;

                    case "setImageUrl":
                        addImport("com.bumptech.glide.Glide");
                        break;

                    case "interstitialAdLoad":
                    case "rewardedVideoAdLoad":
                        addImport("com.google.android.gms.ads.AdRequest");
                        addImport("com.google.android.gms.ads.LoadAdError");
                        break;
                    default:
                        ExtraBlockInfo block = BlockLoader.getBlockInfo(blockBean.opCode);
                        if (block.isMissing) {
                            block =
                                    BlockLoader.getBlockFromProject(
                                            buildConfig.sc_id, blockBean.opCode);
                        }
                        // Imports must come from the same definition as BlockInterpreter's code.
                        for (String importCode : block.getImports().split("\n")) {
                            addImport(importCode);
                        }
                        break;
                }
            }
        }
    }

    /** Handles the Activity's Drawer Views and Components */
    private void addDrawerComponentInitializer() {
        ArrayList<ViewBean> viewBeans = projectDataManager.getViews(projectFileBean.getXmlName());
        for (ViewBean viewBean : viewBeans) {
            if (!viewBean.convert.equals("include")) {
                Set<String> toNotAdd = layoutGenerator.readAttributesToReplace(viewBean);
                if (!toNotAdd.contains("android:id")) {
                    initializeMethodCode.add(getViewInitializer(viewBean));
                }
            }
        }
        if (!isViewBindingEnabled) {
            if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
                ArrayList<ViewBean> drawerBeans =
                        projectDataManager.getViews(projectFileBean.getDrawerXmlName());
                for (ViewBean viewBean : drawerBeans) {
                    if (!viewBean.convert.equals("include")) {
                        Set<String> toNotAdd = layoutGenerator.readAttributesToReplace(viewBean);
                        if (!toNotAdd.contains("android:id")) {
                            initializeMethodCode.add(getDrawerViewInitializer(viewBean));
                        }
                    }
                }
            }
        }
        ArrayList<ComponentBean> componentBeans =
                projectDataManager.getComponents(projectFileBean.getJavaName());
        for (ComponentBean componentBean : componentBeans) {
            componentInitializers.add(getComponentBeanInitializer(componentBean));
        }
    }

    /** Handles the file's request code constants. */
    private void addRequestCodeConstants() {
        int startValue = 100;
        for (ComponentBean next : projectDataManager.getComponents(projectFileBean.getJavaName())) {
            switch (next.type) {
                case ComponentBean.COMPONENT_TYPE_CAMERA:
                case ComponentBean.COMPONENT_TYPE_FILE_PICKER:
                case 31:
                    int incrementedValue = startValue + 1;
                    filePickerRequestCodes.add(
                            ComponentCodeGenerator.getRequestCodeConstant(
                                    next.componentId, incrementedValue));
                    startValue = incrementedValue;
                    break;
            }
        }
    }

    private void addFieldsDeclaration() {
        String javaName = projectFileBean.getJavaName();
        for (Pair<Integer, String> next :
                new ArrayList<>(projectDataManager.getVariables(javaName))) {
            int variableId = next.first;
            String variableValue = next.second;
            if (variableId == 9) {
                addImport(variableValue);
            } else if (variableId == 6) {
                fields.add(variableValue + ";");
            } else {
                fields.add(getVariableDeclarationAndAddImports(variableId, variableValue));
            }
        }
        for (Pair<Integer, String> listVar : projectDataManager.getListVariables(javaName)) {
            lists.add(getListDeclarationAndAddImports(listVar.first, listVar.second));
        }
        for (ViewBean viewBean : projectDataManager.getViews(projectFileBean.getXmlName())) {
            if (!viewBean.convert.equals("include")) {
                Set<String> toNotAdd = layoutGenerator.readAttributesToReplace(viewBean);
                if (!toNotAdd.contains("android:id")) {
                    String viewDeclarations = getViewDeclarationAndAddImports(viewBean);
                    if (!viewDeclarations.isEmpty()) {
                        views.add(viewDeclarations);
                    }
                }
            }
        }

        if (projectFileBean.hasActivityOption(ProjectFileBean.OPTION_ACTIVITY_DRAWER)) {
            for (ViewBean viewBean :
                    projectDataManager.getViews(projectFileBean.getDrawerXmlName())) {
                if (!viewBean.convert.equals("include")) {
                    Set<String> toNotAdd = layoutGenerator.readAttributesToReplace(viewBean);
                    if (!toNotAdd.contains("android:id")) {
                        String drawerViewDeclarations =
                                getDrawerViewDeclarationAndAddImports(viewBean);
                        if (!drawerViewDeclarations.isEmpty()) {
                            views.add(drawerViewDeclarations);
                        }
                    }
                }
            }
        }
        ArrayList<ComponentBean> componentBeans = projectDataManager.getComponents(javaName);
        for (ComponentBean bean : componentBeans) {
            components.add(getComponentDeclarationAndAddImports(bean));
        }

        boolean hasTimer = false;
        boolean hasFirebaseDB = false;
        boolean hasFirebaseStorage = false;
        boolean hasInterstitialAd = false;
        boolean hasRewardedVideoAd = false;
        for (ComponentBean bean : componentBeans) {
            switch (bean.type) {
                case ComponentBean.COMPONENT_TYPE_TIMERTASK:
                    hasTimer = true;
                    break;

                case ComponentBean.COMPONENT_TYPE_FIREBASE:
                    hasFirebaseDB = true;
                    break;

                case ComponentBean.COMPONENT_TYPE_FIREBASE_STORAGE:
                    hasFirebaseStorage = true;
                    break;

                case ComponentBean.COMPONENT_TYPE_INTERSTITIAL_AD:
                    hasInterstitialAd = true;
                    break;

                case ComponentBean.COMPONENT_TYPE_REWARDED_VIDEO_AD:
                    hasRewardedVideoAd = true;
                    break;
            }
        }
        if (hasTimer) {
            fieldsWithStaticInitializers.add(ComponentCodeGenerator.getComponentFieldCode("Timer"));
        }
        if (hasFirebaseDB) {
            fieldsWithStaticInitializers.add(
                    ComponentCodeGenerator.getComponentFieldCode("FirebaseDB"));
        }
        if (hasFirebaseStorage) {
            fieldsWithStaticInitializers.add(
                    ComponentCodeGenerator.getComponentFieldCode("FirebaseStorage"));
        }
        if (hasInterstitialAd) {
            fieldsWithStaticInitializers.add(
                    ComponentCodeGenerator.getComponentFieldCode("InterstitialAd"));
        }
        if (hasRewardedVideoAd) {
            fieldsWithStaticInitializers.add(
                    ComponentCodeGenerator.getComponentFieldCode("RewardedVideoAd"));
        }
    }

    private boolean requireImports(ViewBean viewBean) {
        if (!isViewBindingEnabled) {
            return true;
        }
        return switch (viewBean.type) {
            case ViewBean.VIEW_TYPE_WIDGET_LISTVIEW,
                    ViewBeans.VIEW_TYPE_WIDGET_RECYCLERVIEW,
                    ViewBeans.VIEW_TYPE_LAYOUT_BOTTOMNAVIGATIONVIEW,
                    ViewBean.VIEW_TYPE_WIDGET_SPINNER,
                    ViewBean.VIEW_TYPE_WIDGET_WEBVIEW,
                    ViewBean.VIEW_TYPE_WIDGET_ADVIEW,
                    ViewBean.VIEW_TYPE_WIDGET_MAPVIEW,
                    ViewBeans.VIEW_TYPE_LAYOUT_SWIPEREFRESHLAYOUT,
                    ViewBeans.VIEW_TYPE_WIDGET_PATTERNLOCKVIEW,
                    ViewBeans.VIEW_TYPE_WIDGET_CODEVIEW,
                    ViewBeans.VIEW_TYPE_WIDGET_LOTTIEANIMATIONVIEW,
                    ViewBeans.VIEW_TYPE_WIDGET_YOUTUBEPLAYERVIEW,
                    ViewBeans.VIEW_TYPE_LAYOUT_TABLAYOUT,
                    ViewBeans.VIEW_TYPE_LAYOUT_VIEWPAGER ->
                    true; // it's necessary for the adapters, listeners...
            default -> false;
        };
    }

    /** Adds Local libraries' imports */
    private void addLocalLibraryImports() {
        for (String value : mll.getImportLocalLibrary()) {
            addImport(value);
        }
    }
}
