package pro.sketchware.core.project;

public class SoundCollectionManager extends ResourceCollectionManager {
    private static volatile SoundCollectionManager instance;

    public static SoundCollectionManager getInstance() {
        if (instance == null) {
            synchronized (SoundCollectionManager.class) {
                if (instance == null) {
                    instance = new SoundCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("sound");
    }

    @Override
    protected String projectResourcePath() {
        return SketchwarePaths.getSoundsPath();
    }

    @Override
    public void clearCollections() {
        super.clearCollections();
        instance = null;
    }
}
