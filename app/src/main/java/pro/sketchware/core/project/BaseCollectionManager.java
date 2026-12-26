package pro.sketchware.core.project;

import android.text.TextUtils;
import android.util.Log;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import pro.sketchware.beans.CollectionBean;
import pro.sketchware.util.io.EncryptedFileUtil;

public abstract class BaseCollectionManager {
    protected String collectionFilePath;
    protected String dataDirPath;
    protected EncryptedFileUtil fileUtil;
    protected Gson gson;
    protected ArrayList<CollectionBean> collections;

    public BaseCollectionManager() {
        initialize();
    }

    public synchronized void initialize() {
        initializePaths();
        fileUtil = new EncryptedFileUtil();
        gson = new GsonBuilder().create();
        loadCollections();
    }

    public abstract void initializePaths();

    public synchronized void loadCollections() {
        collections = new ArrayList<>();
        try {
            String content = fileUtil.readFile(collectionFilePath);
            try (BufferedReader reader = new BufferedReader(new StringReader(content))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (line.isEmpty()) continue;
                    CollectionBean collection;
                    try {
                        collection = gson.fromJson(line, CollectionBean.class);
                    } catch (JsonParseException e) {
                        Log.w("BaseCollectionManager", "Skipping invalid collection entry", e);
                        continue;
                    }
                    if (collection != null && isValidEntry(collection)) {
                        collections.add(collection);
                    }
                }
            }
        } catch (IOException e) {
            Log.e("BaseCollectionManager", "Failed to load collections", e);
        }
    }

    protected boolean isValidEntry(CollectionBean entry) {
        return !TextUtils.isEmpty(entry.name)
                && !TextUtils.isEmpty(entry.data)
                && fileUtil.exists(dataDirPath + File.separator + entry.data);
    }

    public synchronized void clearCollections() {
        if (collections != null) {
            collections.clear();
            collections = null;
        }
    }

    public synchronized boolean saveCollections() {
        if (collections == null || writeCollections(collections)) return true;
        loadCollections();
        return false;
    }

    protected boolean writeCollections(List<CollectionBean> entries) {
        StringBuilder contentBuilder = new StringBuilder(1024);
        for (CollectionBean collection : entries) {
            contentBuilder.append(gson.toJson(collection)).append("\n");
        }
        try {
            return fileUtil.writeText(collectionFilePath, contentBuilder.toString());
        } catch (SecurityException e) {
            Log.e("BaseCollectionManager", "Failed to save collections", e);
            return false;
        }
    }
}
