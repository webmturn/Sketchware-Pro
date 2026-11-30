package pro.sketchware.activities.main.fragments.projects;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import android.content.ContentProvider;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.pm.ProviderInfo;
import android.content.res.AssetFileDescriptor;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.filters.SdkSuppress;
import androidx.test.platform.app.InstrumentationRegistry;
import java.io.File;
import java.io.FileNotFoundException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;
import org.junit.runner.RunWith;
import pro.sketchware.R;

@RunWith(AndroidJUnit4.class)
@SdkSuppress(minSdkVersion = 29)
public class SingleCopyTaskTest {
    private static final Uri DOCUMENT = Uri.parse("content://backup-copy-test/document");
    private static final byte[] CONTENT = {1, 2, 3, 4};
    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();

    @Rule public TemporaryFolder folder = new TemporaryFolder();

    @Test
    public void copiesWhenSizeIsNullOrOmitted() throws Exception {
        File source = folder.newFile();
        Files.write(source.toPath(), CONTENT);
        for (boolean hasSizeColumn : new boolean[] {true, false}) {
            CopyResult result = copy(source, hasSizeColumn, null);
            assertTrue(result.error(), result.success());
            assertArrayEquals(CONTENT, Files.readAllBytes(new File(result.path()).toPath()));
            assertTrue(result.progress().isEmpty());
        }
    }

    @Test
    public void fourGiBSizeMetadataDoesNotOverflowToZero() throws Exception {
        File source = folder.newFile();
        Files.write(source.toPath(), CONTENT);
        CopyResult result = copy(source, true, 1L << 32);
        assertTrue(result.error(), result.success());
        assertArrayEquals(CONTENT, Files.readAllBytes(new File(result.path()).toPath()));
        assertEquals(List.of(0), result.progress());
    }

    @Test
    public void actualEmptyFilesAndUnavailableStreamsFail() throws Exception {
        CopyResult empty = copy(folder.newFile(), false, null);
        assertFalse(empty.success());
        assertEquals("", empty.path());
        assertEquals(context.getString(R.string.copy_empty_file), empty.error());

        CopyResult unavailable = copy(null, true, 10L);
        assertFalse(unavailable.success());
        assertEquals("", unavailable.path());
        assertEquals(context.getString(R.string.copy_open_stream_failed), unavailable.error());
    }

    @Test
    public void copiesWithTheSameDisplayNameHaveSeparatePaths() throws Exception {
        File source = folder.newFile();
        Files.write(source.toPath(), CONTENT);
        CopyResult first = copy(source, true, (long) CONTENT.length);
        Files.write(source.toPath(), new byte[] {5});
        CopyResult second = copy(source, true, 1L);
        assertTrue(first.error(), first.success());
        assertTrue(second.error(), second.success());
        assertNotEquals(first.path(), second.path());
        assertEquals("sample.swb", new File(second.path()).getName());
        assertArrayEquals(CONTENT, Files.readAllBytes(new File(first.path()).toPath()));
        assertArrayEquals(new byte[] {5}, Files.readAllBytes(new File(second.path()).toPath()));
    }

    private CopyResult copy(File source, boolean hasSizeColumn, Long size) throws Exception {
        var provider = new BackupProvider(source, hasSizeColumn, size);
        var info = new ProviderInfo();
        info.authority = DOCUMENT.getAuthority();
        provider.attachInfo(context, info);
        var resolver = ContentResolver.wrap(provider);
        Context copyContext =
                new ContextWrapper(context) {
                    @Override
                    public ContentResolver getContentResolver() {
                        return resolver;
                    }

                    @Override
                    public File getCacheDir() {
                        return folder.getRoot();
                    }
                };
        var finished = new CountDownLatch(1);
        var result = new AtomicReference<CopyResult>();
        var progressValues = new ArrayList<Integer>();
        new SingleCopyTask(
                        copyContext,
                        new SingleCopyTask.CallBackTask() {
                            @Override
                            public void onCopyPreExecute() {}

                            @Override
                            public void onCopyProgressUpdate(int progress) {
                                progressValues.add(progress);
                            }

                            @Override
                            public void onCopyPostExecute(
                                    String path, boolean success, String error) {
                                result.set(
                                        new CopyResult(
                                                path, success, error, List.copyOf(progressValues)));
                                finished.countDown();
                            }
                        })
                .copyFile(DOCUMENT);
        assertTrue("Backup copy did not finish", finished.await(10, TimeUnit.SECONDS));
        return result.get();
    }

    private record CopyResult(String path, boolean success, String error, List<Integer> progress) {}

    private static final class BackupProvider extends ContentProvider {
        private final File source;
        private final boolean hasSizeColumn;
        private final Long size;

        BackupProvider(File source, boolean hasSizeColumn, Long size) {
            this.source = source;
            this.hasSizeColumn = hasSizeColumn;
            this.size = size;
        }

        @Override
        public boolean onCreate() {
            return true;
        }

        @Override
        public Cursor query(
                Uri uri,
                String[] projection,
                String selection,
                String[] selectionArgs,
                String sortOrder) {
            if (!hasSizeColumn
                    && projection != null
                    && Arrays.asList(projection).contains(OpenableColumns.SIZE)) {
                throw new IllegalArgumentException("Size column unavailable");
            }
            String[] columns =
                    hasSizeColumn
                            ? new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}
                            : new String[] {OpenableColumns.DISPLAY_NAME};
            var cursor = new MatrixCursor(columns);
            cursor.addRow(
                    hasSizeColumn
                            ? new Object[] {"sample.swb", size}
                            : new Object[] {"sample.swb"});
            return cursor;
        }

        @Override
        public AssetFileDescriptor openAssetFile(Uri uri, String mode)
                throws FileNotFoundException {
            if (source == null) return null;
            return new AssetFileDescriptor(
                    ParcelFileDescriptor.open(source, ParcelFileDescriptor.MODE_READ_ONLY),
                    0,
                    AssetFileDescriptor.UNKNOWN_LENGTH);
        }

        @Override
        public String getType(Uri uri) {
            return "application/octet-stream";
        }

        @Override
        public Uri insert(Uri uri, ContentValues values) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int delete(Uri uri, String selection, String[] args) {
            throw new UnsupportedOperationException();
        }

        @Override
        public int update(Uri uri, ContentValues values, String selection, String[] args) {
            throw new UnsupportedOperationException();
        }
    }
}
