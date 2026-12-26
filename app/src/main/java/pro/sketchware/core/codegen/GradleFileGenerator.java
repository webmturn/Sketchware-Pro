package pro.sketchware.core.codegen;

import java.io.File;
import java.util.List;
import java.util.Set;
import pro.sketchware.core.build.BuildSettings;
import pro.sketchware.core.library.BuiltInLibraries;
import pro.sketchware.core.library.ExcludeBuiltInLibrariesConfig;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.ConstVarComponent;
import pro.sketchware.core.project.ShrinkingConfig;
import pro.sketchware.core.project.SketchwarePaths;

/**
 * Generates Gradle build files (settings.gradle, build.gradle) for compiled projects. Extracted
 * from {@link ComponentCodeGenerator} to reduce its size.
 */
public class GradleFileGenerator {

    private static final String FIREBASE_BOM_VERSION = "33.7.0";

    /**
     * @return Content of a <code>settings.gradle</code> file, with indentation
     */
    public static String getSettingsGradle() {
        return "include ':app'\r\n";
    }

    /**
     * @return Content of a <code>build.gradle</code> file for the module ':app', with indentation
     */
    public static String getBuildGradleString(
            int compileSdkVersion,
            int minSdkVersion,
            String targetSdkVersion,
            BuildConfig metadata,
            boolean isViewBindingEnabled) {
        StringBuilder content =
                new StringBuilder(
                        "plugins {\r\n"
                                + "id 'com.android.application'\r\n"
                                + "}\r\n"
                                + "\r\n"
                                + "android {\r\n"
                                + "compileSdk "
                                + compileSdkVersion
                                + "\r\n"
                                + "\r\n");
        if (new BuildSettings(metadata.sc_id)
                .getValue(
                        BuildSettings.SETTING_NO_HTTP_LEGACY,
                        BuildSettings.SETTING_GENERIC_VALUE_FALSE)
                .equals(BuildSettings.SETTING_GENERIC_VALUE_FALSE)) {
            content.append(
                    """
                    useLibrary 'org.apache.http.legacy'\r
                    \r
                    """);
        }
        boolean shrinkEnabled =
                ShrinkingConfig.isEnabled(
                        new File(SketchwarePaths.getProjectProguardConfigPath(metadata.sc_id)));
        content.append("defaultConfig {\r\n" + "applicationId \"")
                .append(metadata.packageName)
                .append("\"\r\n")
                .append("namespace \"")
                .append(metadata.packageName)
                .append("\"\r\n")
                .append("minSdkVersion ")
                .append(minSdkVersion)
                .append("\r\n")
                .append("targetSdkVersion ")
                .append(targetSdkVersion)
                .append("\r\n")
                .append("versionCode ")
                .append(metadata.versionCode)
                .append("\r\n")
                .append("versionName \"")
                .append(metadata.versionName)
                .append("\"\r\n")
                .append("}\r\n")
                .append("\r\n")
                .append("buildTypes {\r\n")
                .append("release {\r\n")
                .append("minifyEnabled ")
                .append(shrinkEnabled)
                .append("\r\n")
                .append(
                        "proguardFiles getDefaultProguardFile('proguard-android-optimize.txt'), 'proguard-rules.pro'\r\n")
                .append("}\r\n")
                .append("}\r\n");

        if (isViewBindingEnabled) {
            content.append("buildFeatures {\r\n viewBinding true\r\n}\r\n");
        }

        List<BuiltInLibraries.BuiltInLibrary> excludedLibraries =
                ExcludeBuiltInLibrariesConfig.getExcludedLibraries(metadata.sc_id);
        var localLibraries = GradleLocalLibraries.exportDependencies(metadata.sc_id);
        Set<String> mavenDependencies = localLibraries.mavenCoordinates();
        boolean bundlesYouTubePlayer =
                metadata.constVarComponent.isYoutubePlayerUsed
                        && isLibraryNotExcluded(
                                BuiltInLibraries.ANDROID_YOUTUBE_PLAYER, excludedLibraries);

        content.append("}\r\n\r\n");
        StringBuilder excludes = new StringBuilder();
        appendExclusion(
                excludes,
                excludedLibraries,
                mavenDependencies,
                BuiltInLibraries.ANDROIDX_APPCOMPAT,
                "androidx.appcompat",
                "appcompat");
        appendExclusion(
                excludes,
                excludedLibraries,
                mavenDependencies,
                BuiltInLibraries.MATERIAL,
                "com.google.android.material",
                "material");
        appendExclusion(
                excludes,
                excludedLibraries,
                mavenDependencies,
                BuiltInLibraries.ANDROIDX_CORE,
                "androidx.core",
                "core");
        appendExclusion(
                excludes,
                excludedLibraries,
                mavenDependencies,
                BuiltInLibraries.ANDROIDX_SWIPEREFRESHLAYOUT,
                "androidx.swiperefreshlayout",
                "swiperefreshlayout");
        if (excludes.length() > 0) {
            content.append("configurations.configureEach {\r\n")
                    .append(excludes)
                    .append("}\r\n\r\n");
        }

        content.append("dependencies {\r\n")
                .append("implementation fileTree(dir: 'libs', include: ['*.jar', '*.aar'])\r\n");
        if (localLibraries.suppliesListenableFuture()) {
            // The exported AARs leave the shared interface to this module or full Guava.
            content.append(
                    """
                    modules {
                        module('com.google.guava:listenablefuture') {
                            replacedBy('com.google.guava:guava')
                        }
                    }
                    implementation 'com.google.guava:listenablefuture:1.0'
                    """
                            .replace("\n", "\r\n"));
        }
        if ((metadata.isAppCompatEnabled || bundlesYouTubePlayer)
                && isLibraryNotExcluded(BuiltInLibraries.ANDROIDX_APPCOMPAT, excludedLibraries)) {
            content.append(
                    dependency(
                            "androidx.appcompat",
                            "appcompat",
                            BuiltInLibraries.ANDROIDX_APPCOMPAT));
        }
        if (metadata.isAppCompatEnabled
                && isLibraryNotExcluded(BuiltInLibraries.MATERIAL, excludedLibraries)) {
            content.append(
                    dependency(
                            "com.google.android.material", "material", BuiltInLibraries.MATERIAL));
        }

        ConstVarComponent extraMetadata = metadata.constVarComponent;
        boolean includeMessaging =
                extraMetadata.isFCMUsed
                        && isLibraryNotExcluded(
                                BuiltInLibraries.FIREBASE_MESSAGING, excludedLibraries);
        if (metadata.isFirebaseEnabled || includeMessaging) {
            content.append("implementation platform('com.google.firebase:firebase-bom:")
                    .append(FIREBASE_BOM_VERSION)
                    .append("')\r\n");
        }

        if (isLibraryNotExcluded(BuiltInLibraries.FIREBASE_AUTH, excludedLibraries)
                && metadata.isFirebaseAuthUsed) {
            content.append("implementation 'com.google.firebase:firebase-auth'\r\n");
        }

        if (isLibraryNotExcluded(BuiltInLibraries.FIREBASE_DATABASE, excludedLibraries)
                && metadata.isFirebaseDatabaseUsed) {
            content.append("implementation 'com.google.firebase:firebase-database'\r\n");
        }

        if (isLibraryNotExcluded(BuiltInLibraries.FIREBASE_STORAGE, excludedLibraries)
                && metadata.isFirebaseStorageUsed) {
            content.append("implementation 'com.google.firebase:firebase-storage'\r\n");
        }

        if (isLibraryNotExcluded(BuiltInLibraries.PLAY_SERVICES_ADS, excludedLibraries)
                && metadata.isAdMobEnabled) {
            content.append(
                    dependency(
                            "com.google.android.gms",
                            "play-services-ads",
                            BuiltInLibraries.PLAY_SERVICES_ADS));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.PLAY_SERVICES_MAPS, excludedLibraries)
                && metadata.isMapUsed) {
            content.append(
                    dependency(
                            "com.google.android.gms",
                            "play-services-maps",
                            BuiltInLibraries.PLAY_SERVICES_MAPS));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.GLIDE, excludedLibraries)
                && metadata.isGlideUsed) {
            content.append(
                    dependency("com.github.bumptech.glide", "glide", BuiltInLibraries.GLIDE));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.GSON, excludedLibraries) && metadata.isGsonUsed) {
            content.append(dependency("com.google.code.gson", "gson", BuiltInLibraries.GSON));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.OKHTTP_ANDROID, excludedLibraries)
                && metadata.isHttp3Used) {
            content.append(
                    dependency(
                            "com.squareup.okhttp3",
                            "okhttp",
                            BuiltInLibraries.OKHTTP_ANDROID,
                            "okhttp-android"));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.CIRCLEIMAGEVIEW, excludedLibraries)
                && extraMetadata.isCircleImageViewUsed) {
            content.append(
                    dependency(
                            "de.hdodenhof", "circleimageview", BuiltInLibraries.CIRCLEIMAGEVIEW));
        }

        if (bundlesYouTubePlayer) {
            if (isLibraryNotExcluded(BuiltInLibraries.ANDROIDX_RECYCLERVIEW, excludedLibraries)) {
                content.append(
                        dependency(
                                "androidx.recyclerview",
                                "recyclerview",
                                BuiltInLibraries.ANDROIDX_RECYCLERVIEW));
            }
            if (isLibraryNotExcluded(
                    BuiltInLibraries.ANDROIDX_LIFECYCLE_COMMON, excludedLibraries)) {
                content.append(
                        dependency(
                                "androidx.lifecycle",
                                "lifecycle-common",
                                BuiltInLibraries.ANDROIDX_LIFECYCLE_COMMON));
            }
            if (isLibraryNotExcluded(BuiltInLibraries.JETBRAINS_KOTLIN_STDLIB, excludedLibraries)) {
                content.append(
                        dependency(
                                "org.jetbrains.kotlin",
                                "kotlin-stdlib",
                                BuiltInLibraries.JETBRAINS_KOTLIN_STDLIB));
            }
        }

        if (isLibraryNotExcluded(BuiltInLibraries.CODEVIEW, excludedLibraries)
                && extraMetadata.isCodeViewUsed) {
            content.append(
                    dependency("br.tiagohm", "codeview", BuiltInLibraries.CODEVIEW, "CodeView"));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.LOTTIE, excludedLibraries)
                && extraMetadata.isLottieUsed) {
            content.append(dependency("com.airbnb.android", "lottie", BuiltInLibraries.LOTTIE));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.OTPVIEW, excludedLibraries)
                && extraMetadata.isOTPViewUsed) {
            content.append("implementation 'affan.ahmad:otp:0.1.0'\r\n");
        }

        if (isLibraryNotExcluded(BuiltInLibraries.PATTERN_LOCK_VIEW, excludedLibraries)
                && extraMetadata.isPatternLockViewUsed) {
            content.append("implementation 'com.andrognito:patternlockview:1.0.0'\r\n");
        }

        if (extraMetadata.isSwipeRefreshLayoutUsed
                && isLibraryNotExcluded(
                        BuiltInLibraries.ANDROIDX_SWIPEREFRESHLAYOUT, excludedLibraries)
                && mavenDependencies.stream()
                        .noneMatch(
                                name ->
                                        name.startsWith(
                                                "androidx.swiperefreshlayout:swiperefreshlayout:"))) {
            content.append(
                    dependency(
                            "androidx.swiperefreshlayout",
                            "swiperefreshlayout",
                            BuiltInLibraries.ANDROIDX_SWIPEREFRESHLAYOUT));
        }

        if (isLibraryNotExcluded(BuiltInLibraries.PLAY_SERVICES_AUTH, excludedLibraries)
                && extraMetadata.isFBGoogleUsed) {
            content.append(
                    dependency(
                            "com.google.android.gms",
                            "play-services-auth",
                            BuiltInLibraries.PLAY_SERVICES_AUTH));
        }

        if (includeMessaging) {
            content.append("implementation 'com.google.firebase:firebase-messaging'\r\n");
        }

        for (String coordinate : mavenDependencies) {
            content.append("implementation '").append(coordinate).append("'\r\n");
        }

        return CodeFormatter.formatCode(content + "}\r\n", false);
    }

    private static boolean isLibraryNotExcluded(
            String libraryName, List<BuiltInLibraries.BuiltInLibrary> excludedLibraries) {
        var library = BuiltInLibraries.BuiltInLibrary.ofName(libraryName);
        return library.isPresent() && !excludedLibraries.contains(library.get());
    }

    private static String dependency(String groupId, String artifactId, String builtInLibraryName) {
        return dependency(groupId, artifactId, builtInLibraryName, artifactId);
    }

    private static String dependency(
            String groupId,
            String artifactId,
            String builtInLibraryName,
            String builtInArtifactName) {
        return "implementation '"
                + groupId
                + ":"
                + artifactId
                + ":"
                + getBuiltInLibraryVersion(builtInLibraryName, builtInArtifactName)
                + "'\r\n";
    }

    private static String getBuiltInLibraryVersion(String builtInLibraryName, String artifactName) {
        String versionPrefix = artifactName + "-";
        if (!builtInLibraryName.startsWith(versionPrefix)) {
            throw new IllegalArgumentException(
                    "Built-in library name does not start with "
                            + versionPrefix
                            + ": "
                            + builtInLibraryName);
        }
        return builtInLibraryName.substring(versionPrefix.length());
    }

    private static void appendExclusion(
            StringBuilder content,
            List<BuiltInLibraries.BuiltInLibrary> excluded,
            Set<String> mavenDependencies,
            String libraryName,
            String group,
            String module) {
        if (BuiltInLibraries.BuiltInLibrary.ofName(libraryName)
                .filter(excluded::contains)
                .isEmpty()) {
            return;
        }
        // A configuration-wide exclusion would also remove a direct Maven replacement.
        String prefix = group + ":" + module + ":";
        if (mavenDependencies.stream().noneMatch(coordinate -> coordinate.startsWith(prefix))) {
            content.append("exclude group: '")
                    .append(group)
                    .append("', module: '")
                    .append(module)
                    .append("'\r\n");
        }
    }

    /**
     * @return A generated top-level <code>build.gradle</code> file, with indentation
     */
    public static String getTopLevelBuildGradle(
            String androidGradlePluginVersion, String googleMobileServicesVersion) {
        return "// Top-level build file where you can add configuration options common to all sub-projects/modules.\r\n"
                + "buildscript {\r\n"
                + "    repositories {\r\n"
                + "        google()\r\n"
                + "        mavenCentral()\r\n"
                + "    }\r\n"
                + "    dependencies {\r\n"
                + "        classpath 'com.android.tools.build:gradle:"
                + androidGradlePluginVersion
                + "'\r\n"
                + "        classpath 'com.google.gms:google-services:"
                + googleMobileServicesVersion
                + "'\r\n"
                + "        // NOTE: Do not place your application dependencies here; they belong\r\n"
                + "        // in the individual module build.gradle files\r\n"
                + "    }\r\n"
                + "}\r\n"
                + "\r\n"
                + "allprojects {\r\n"
                + "    repositories {\r\n"
                + "        google()\r\n"
                + "        mavenCentral()\r\n"
                + "    }\r\n"
                + "}\r\n"
                + "\r\n"
                + "tasks.register(\"clean\", Delete) {\r\n"
                + "    delete rootProject.buildDir\r\n"
                + "}\r\n";
    }
}
