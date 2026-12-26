package pro.sketchware.core.project;

public class FontCollectionManager extends ResourceCollectionManager {
    private static volatile FontCollectionManager instance;

    public static FontCollectionManager getInstance() {
        if (instance == null) {
            synchronized (FontCollectionManager.class) {
                if (instance == null) {
                    instance = new FontCollectionManager();
                }
            }
        }
        return instance;
    }

    @Override
    public void initializePaths() {
        initializePaths("font");
    }

    @Override
    protected String projectResourcePath() {
        return SketchwarePaths.getFontsResourcePath();
    }

    @Override
    public void clearCollections() {
        super.clearCollections();
        instance = null;
    }
}
