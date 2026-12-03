package pro.sketchware.core.codegen;

import android.os.Build;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.StringJoiner;
import pro.sketchware.beans.BlockBean;
import pro.sketchware.core.block.BlockTraversal;
import pro.sketchware.core.project.BuildConfig;
import pro.sketchware.core.project.ProjectDataStore;

public class PermissionManager {

    private final ArrayList<String> addedPermissions = new ArrayList<>();
    private final Set<String> removedPermissions = new HashSet<>();
    public boolean hasPermission = false;

    public PermissionManager(ProjectDataStore project, String javaName) {
        for (var blocks : project.getBlockMap(javaName).values()) {
            for (BlockBean block : BlockTraversal.reachableEnabledBlocks(blocks)) {
                switch (block.opCode) {
                    case "addPermission" -> addPermissionName(block, addedPermissions);
                    case "removePermission" -> addPermissionName(block, removedPermissions);
                }
            }
        }
    }

    private static void addPermissionName(BlockBean block, Collection<String> names) {
        if (block.parameters.isEmpty() || block.parameters.get(0) == null) return;
        String name = block.parameters.get(0).trim();
        if (!name.isEmpty()) {
            names.add(name.startsWith("Manifest") ? name : "Manifest.permission." + name);
        }
    }

    private static String formatPermission(boolean isAppCompat, String permission) {
        if (isAppCompat) {
            return "ContextCompat.checkSelfPermission(this, "
                    + permission
                    + ") == PackageManager.PERMISSION_DENIED";
        } else {
            return "checkSelfPermission(" + permission + ") == PackageManager.PERMISSION_DENIED";
        }
    }

    public boolean hasNewPermission() {
        return !addedPermissions.isEmpty();
    }

    private static void addSystemPermissions(
            ArrayList<PermissionEntry> permissions, int permissionFlags) {
        String targetsSdk33OrHigher =
                "(getApplicationInfo().targetSdkVersion >= " + Build.VERSION_CODES.TIRAMISU + ")";
        if ((permissionFlags & BuildConfig.PERMISSION_CALL_PHONE)
                == BuildConfig.PERMISSION_CALL_PHONE) {
            permissions.add(new PermissionEntry("Manifest.permission.CALL_PHONE", null));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_CAMERA) == BuildConfig.PERMISSION_CAMERA) {
            permissions.add(new PermissionEntry("Manifest.permission.CAMERA", null));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_READ_EXTERNAL_STORAGE)
                == BuildConfig.PERMISSION_READ_EXTERNAL_STORAGE) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.READ_EXTERNAL_STORAGE",
                            "Build.VERSION.SDK_INT < "
                                    + Build.VERSION_CODES.TIRAMISU
                                    + " || !"
                                    + targetsSdk33OrHigher));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_WRITE_EXTERNAL_STORAGE)
                == BuildConfig.PERMISSION_WRITE_EXTERNAL_STORAGE) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.WRITE_EXTERNAL_STORAGE",
                            "Build.VERSION.SDK_INT < " + Build.VERSION_CODES.R));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_RECORD_AUDIO)
                == BuildConfig.PERMISSION_RECORD_AUDIO) {
            permissions.add(new PermissionEntry("Manifest.permission.RECORD_AUDIO", null));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_ACCESS_FINE_LOCATION)
                == BuildConfig.PERMISSION_ACCESS_FINE_LOCATION) {
            permissions.add(new PermissionEntry("Manifest.permission.ACCESS_FINE_LOCATION", null));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_BLUETOOTH_CONNECT)
                == BuildConfig.PERMISSION_BLUETOOTH_CONNECT) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.BLUETOOTH_CONNECT",
                            "Build.VERSION.SDK_INT >= " + Build.VERSION_CODES.S));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_READ_MEDIA_IMAGES)
                == BuildConfig.PERMISSION_READ_MEDIA_IMAGES) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.READ_MEDIA_IMAGES",
                            "Build.VERSION.SDK_INT >= "
                                    + Build.VERSION_CODES.TIRAMISU
                                    + " && "
                                    + targetsSdk33OrHigher));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_READ_MEDIA_VIDEO)
                == BuildConfig.PERMISSION_READ_MEDIA_VIDEO) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.READ_MEDIA_VIDEO",
                            "Build.VERSION.SDK_INT >= "
                                    + Build.VERSION_CODES.TIRAMISU
                                    + " && "
                                    + targetsSdk33OrHigher));
        }
        if ((permissionFlags & BuildConfig.PERMISSION_READ_MEDIA_AUDIO)
                == BuildConfig.PERMISSION_READ_MEDIA_AUDIO) {
            permissions.add(
                    new PermissionEntry(
                            "Manifest.permission.READ_MEDIA_AUDIO",
                            "Build.VERSION.SDK_INT >= "
                                    + Build.VERSION_CODES.TIRAMISU
                                    + " && "
                                    + targetsSdk33OrHigher));
        }
    }

    public String writePermission(boolean isAppCompat, int permissionFlags) {
        ArrayList<PermissionEntry> permissions = new ArrayList<>();
        for (String permission : addedPermissions) {
            permissions.add(new PermissionEntry(permission, null));
        }
        addSystemPermissions(permissions, permissionFlags);
        permissions.removeIf(entry -> removedPermissions.contains(entry.permission));

        String lineEnd = ActivityCodeGenerator.EOL;
        hasPermission = !permissions.isEmpty();
        if (!hasPermission) return "initializeLogic();" + lineEnd;

        StringBuilder code = new StringBuilder(lineEnd);
        if (!isAppCompat) {
            code.append("if (Build.VERSION.SDK_INT >= ")
                    .append(Build.VERSION_CODES.M)
                    .append(") {")
                    .append(lineEnd);
        }

        StringJoiner checks = new StringJoiner(lineEnd + (isAppCompat ? "|| " : "||"));
        for (PermissionEntry permission : permissions) {
            checks.add(permission.getCheckExpression(isAppCompat));
        }
        code.append("if (")
                .append(checks)
                .append(") {")
                .append(lineEnd)
                .append("ArrayList<String> _permissions = new ArrayList<>();")
                .append(lineEnd);
        for (PermissionEntry permission : permissions) {
            code.append(permission.getRequestCode()).append(lineEnd);
        }

        code.append(
                        isAppCompat
                                ? "ActivityCompat.requestPermissions(this, "
                                : "requestPermissions(")
                .append("_permissions.toArray(new String[0]), ")
                .append(GeneratedPermissionRequestCodes.INITIALIZE_LOGIC)
                .append(");")
                .append(lineEnd)
                .append("} else {")
                .append(lineEnd)
                .append("initializeLogic();")
                .append(lineEnd)
                .append("}")
                .append(lineEnd);
        if (!isAppCompat) {
            code.append("} else {")
                    .append(lineEnd)
                    .append("initializeLogic();")
                    .append(lineEnd)
                    .append("}")
                    .append(lineEnd);
        }
        return code.toString();
    }

    private static class PermissionEntry {
        private final String permission;
        private final String sdkCondition;

        private PermissionEntry(String permission, String sdkCondition) {
            this.permission = permission;
            this.sdkCondition = sdkCondition;
        }

        private String getCheckExpression(boolean isAppCompat) {
            String checkExpression = formatPermission(isAppCompat, permission);
            if (sdkCondition == null) {
                return checkExpression;
            }
            return "(" + sdkCondition + ") && " + checkExpression;
        }

        private String getRequestCode() {
            String requestCode = "_permissions.add(" + permission + ");";
            if (sdkCondition == null) {
                return requestCode;
            }
            return "if (("
                    + sdkCondition
                    + ")) {"
                    + ActivityCodeGenerator.EOL
                    + requestCode
                    + ActivityCodeGenerator.EOL
                    + "}";
        }
    }
}
