package pro.sketchware.core.project;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonSyntaxException;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import pro.sketchware.R;
import pro.sketchware.core.build.BuildProgressReceiver;
import pro.sketchware.core.build.BuildStage;
import pro.sketchware.core.build.ProjectBuilder;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;
import pro.sketchware.util.LogUtil;
import pro.sketchware.util.io.EncryptedFileUtil;

public class ProguardHandler {
    private static final Gson GSON = new GsonBuilder().serializeNulls().create();
    public static String ANDROID_PROGUARD_RULES_PATH = createAndroidRules();
    private final String customRulesPath;
    private final String config_path;
    private final String fm_config_path;

    public ProguardHandler(String sc_id) {
        customRulesPath = createDefaultRules(sc_id);
        config_path = SketchwarePaths.getProjectProguardConfigPath(sc_id);
        fm_config_path = SketchwarePaths.getProjectProguardFullModeConfigPath(sc_id);

        if (!FileUtil.isExistFile(config_path)) {
            FileUtil.writeFile(
                    config_path, GSON.toJson(Map.of("enabled", "false", "debug", "false")));
        }
    }

    private static String createAndroidRules() {
        String rulePath = SketchwarePaths.getAndroidProguardRulesPath();

        if (!FileUtil.isExistFile(rulePath)) {
            FileUtil.writeFile(
                    rulePath,
                    """
                    -dontusemixedcaseclassnames
                    -dontskipnonpubliclibraryclasses
                    -verbose

                    -dontoptimize

                    -keepattributes *Annotation*
                    -keep public class com.google.vending.licensing.ILicensingService
                    -keep public class com.android.vending.licensing.ILicensingService

                    -keepclasseswithmembernames class * {
                        native <methods>;
                    }

                    -keepclassmembers public class * extends android.view.View {
                       void set*(***);
                       *** get*();
                    }

                    -keepclassmembers class * extends android.app.Activity {
                       public void *(android.view.View);
                    }

                    -keepclassmembers enum * {
                        public static **[] values();
                        public static ** valueOf(java.lang.String);
                    }

                    -keepclassmembers class * implements android.os.Parcelable {
                      public static final android.os.Parcelable$Creator CREATOR;
                    }

                    -keepclassmembers class **.R$* {
                        public static <fields>;
                    }

                    -keepclassmembers class * {
                        @android.webkit.JavascriptInterface <methods>;
                    }

                    -dontwarn androidx.arch.**
                    -dontwarn androidx.lifecycle.**
                    -keep class androidx.arch.** { *; }
                    -keep class androidx.lifecycle.** { *; }
                    """);
        }

        return rulePath;
    }

    private static String createDefaultRules(String sc_id) {
        String path = SketchwarePaths.getProjectProguardRulesPath(sc_id);

        if (!FileUtil.isExistFile(path)) {
            FileUtil.writeFile(
                    path,
                    """
                    -repackageclasses
                    -dontwarn
                    -dontnote
                    """);
        }

        return path;
    }

    public String getCustomProguardRules() {
        return customRulesPath;
    }

    public ShrinkingConfig readConfig() {
        return ShrinkingConfig.read(new File(config_path));
    }

    public boolean isShrinkingEnabled() {
        return readConfig().enabled();
    }

    public boolean isDebugFilesEnabled() {
        return readConfig().debug();
    }

    public boolean isR8Enabled() {
        return readConfig().r8();
    }

    private boolean setFlag(String key, boolean enabled) {
        var values = ShrinkingConfig.readValues(new File(config_path));
        if (values == null) return false;
        values.put(key, Boolean.toString(enabled));
        return new EncryptedFileUtil().writeText(config_path, GSON.toJson(values));
    }

    public boolean setProguardEnabled(boolean enabled) {
        return setFlag("enabled", enabled);
    }

    public boolean setR8Enabled(boolean enabled) {
        return setFlag("r8", enabled);
    }

    public boolean setDebugEnabled(boolean enabled) {
        return setFlag("debug", enabled);
    }

    public Set<String> getFullModeLibraries() {
        if (!FileUtil.isExistFile(fm_config_path) || !isShrinkingEnabled()) return Set.of();

        try {
            var libraries = GSON.fromJson(FileUtil.readFile(fm_config_path), Helper.TYPE_STRING);
            return libraries == null ? Set.of() : new HashSet<>(libraries);
        } catch (JsonSyntaxException e) {
            LogUtil.e("ProguardHandler", "Invalid full-mode library list", e);
            return Set.of();
        }
    }

    public boolean setProguardFMLibs(ArrayList<String> fullModeLibs) {
        return new EncryptedFileUtil().writeText(fm_config_path, GSON.toJson(fullModeLibs));
    }

    public void start(BuildProgressReceiver progressReceiver, ProjectBuilder builder)
            throws IOException {
        var config = readConfig();
        if (!config.enabled()) return;
        if (config.r8()) {
            progressReceiver.onProgress(
                    Helper.getResString(R.string.build_progress_running_r8_on_classes),
                    BuildStage.SHRINK_WITH_R8);
            builder.runR8();
        } else {
            progressReceiver.onProgress(
                    Helper.getResString(R.string.build_progress_proguarding_classes),
                    BuildStage.SHRINK_WITH_PROGUARD);
            builder.runProguard();
        }
    }
}
