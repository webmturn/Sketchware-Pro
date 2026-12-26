package pro.sketchware.core.project;

import static pro.sketchware.util.GsonUtils.getGson;

import com.google.gson.JsonParseException;
import java.util.HashMap;
import pro.sketchware.util.FileUtil;
import pro.sketchware.util.Helper;

public class StringfogHandler {

    private final String configPath;

    public StringfogHandler(String projectId) {
        configPath = SketchwarePaths.getProjectStringfogConfigPath(projectId);
    }

    private HashMap<String, String> readConfig() {
        HashMap<String, String> config =
                getGson().fromJson(FileUtil.readFileIfExist(configPath), Helper.TYPE_STRING_MAP);
        return config != null ? config : new HashMap<>();
    }

    public boolean isStringfogEnabled() {
        return "true".equals(readConfig().get("enabled"));
    }

    public void setStringfogEnabled(boolean enabled) {
        HashMap<String, String> config;
        try {
            config = readConfig();
        } catch (JsonParseException e) {
            config = new HashMap<>();
        }
        config.put("enabled", Boolean.toString(enabled));
        FileUtil.writeFile(configPath, getGson().toJson(config));
    }
}
