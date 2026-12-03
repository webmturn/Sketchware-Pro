package pro.sketchware.core.project;

import static pro.sketchware.core.build.BuildDefaults.VAR_DEFAULT_TARGET_SDK_VERSION;

import android.app.Application;
import android.content.pm.ApplicationInfo;
import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.JsonSyntaxException;
import java.io.File;
import java.util.HashMap;
import java.util.Map;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;

public class ProjectSettings {

    /**
     * Setting for the final app's {@code minSdkVersion}
     *
     * @see ApplicationInfo#minSdkVersion
     */
    public static final String SETTING_MINIMUM_SDK_VERSION = "min_sdk";

    /**
     * Setting to make the app's main theme inherit from fully material-styled themes, and not
     * *.Bridge ones
     */
    public static final String SETTING_ENABLE_BRIDGELESS_THEMES = "enable_bridgeless_themes";

    /** Setting to enable view binding in the project */
    public static final String SETTING_ENABLE_VIEWBINDING = "enable_viewbinding";

    /**
     * Setting for the final app's {@link Application} class
     *
     * @see Application
     */
    public static final String SETTING_APPLICATION_CLASS = "app_class";

    /**
     * Setting for the final app's {@code targetSdkVersion}
     *
     * @see ApplicationInfo#targetSdkVersion
     */
    public static final String SETTING_TARGET_SDK_VERSION = "target_sdk";

    /**
     * Setting to disable showing deprecated methods included in every generated class, e.g.
     * showMessage(String)
     */
    public static final String SETTING_DISABLE_OLD_METHODS = "disable_old_methods";

    /** Setting to use new xml command */
    public static final String SETTING_NEW_XML_COMMAND = "xml_command";

    public static final String SETTING_ENABLE_LOCAL_LIBRARY_MANIFEST_MERGE =
            "enable_local_library_manifest_merge";
    public static final String SETTING_GENERIC_VALUE_TRUE = "true";
    public static final String SETTING_GENERIC_VALUE_FALSE = "false";
    private static final String TAG = "ProjectSettings";
    private final String path;
    public String sc_id;
    private HashMap<String, String> settings;

    public ProjectSettings(String scId) {
        sc_id = scId;

        path = getPath();
        load();
    }

    ProjectSettings(String scId, File settingsFile) {
        sc_id = scId;
        path = settingsFile.getAbsolutePath();
        load();
    }

    private void load() {
        if (FileUtil.isExistFile(path)) {
            try {
                settings =
                        new Gson().fromJson(FileUtil.readFile(path).trim(), Helper.TYPE_STRING_MAP);
                if (settings == null) {
                    settings = new HashMap<>();
                }
            } catch (JsonSyntaxException e) {
                Log.e(
                        "ProjectSettings",
                        "Failed to read project settings for project " + sc_id + "!",
                        e);
                settings = new HashMap<>();
                save();
            }
        } else {
            settings = new HashMap<>();
        }
    }

    /**
     * @return The configured minimum SDK version. Returns 21 if none or an invalid value was set.
     * @see #SETTING_MINIMUM_SDK_VERSION
     */
    public int getMinSdkVersion() {
        if (settings.containsKey(SETTING_MINIMUM_SDK_VERSION)) {
            try {
                //noinspection ConstantConditions because we catch that already
                return Integer.parseInt(settings.get(SETTING_MINIMUM_SDK_VERSION));
            } catch (NumberFormatException | NullPointerException e) {
                LogUtil.e(
                        TAG,
                        "Failed to parse the project's minimum SDK version! Defaulting to 21",
                        e);
                return 21;
            }
        } else {
            return 21;
        }
    }

    public String getPath() {
        return SketchwarePaths.getProjectSettingsPath(sc_id);
    }

    public String getValue(String key, String defaultValue) {
        String value = settings.get(key);
        return value == null || value.isEmpty() ? defaultValue : value;
    }

    public int getTargetSdkVersion() {
        try {
            return Integer.parseInt(
                    getValue(
                            SETTING_TARGET_SDK_VERSION,
                            String.valueOf(VAR_DEFAULT_TARGET_SDK_VERSION)));
        } catch (NumberFormatException ignored) {
            return VAR_DEFAULT_TARGET_SDK_VERSION;
        }
    }

    /** Resolves the Application class using Android's relative and fully qualified name rules. */
    public String getApplicationClassName(String packageName) {
        String className = getValue(SETTING_APPLICATION_CLASS, ".SketchApplication").trim();
        if (className.isEmpty()) {
            className = ".SketchApplication";
        }
        if (className.startsWith(".")) {
            return packageName + className;
        }
        return className.indexOf('.') < 0 ? packageName + "." + className : className;
    }

    public void setValues(Map<String, String> values) {
        settings.putAll(values);
        save();
    }

    public void setValue(String key, String value) {
        settings.put(key, value);
        save();
    }

    private void save() {
        FileUtil.writeFile(path, new Gson().toJson(settings));
    }
}
