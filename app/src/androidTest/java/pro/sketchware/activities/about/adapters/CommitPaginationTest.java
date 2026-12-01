package pro.sketchware.activities.about.adapters;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

import androidx.lifecycle.Observer;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import java.util.ArrayList;
import org.junit.Test;
import org.junit.runner.RunWith;
import pro.sketchware.activities.about.models.AboutAppViewModel;
import pro.sketchware.activities.about.models.AboutResponseModel.CommitDetails;

@RunWith(AndroidJUnit4.class)
public class CommitPaginationTest {
    @Test
    public void renderingCumulativePagesDoesNotDuplicateEarlierCommits() {
        InstrumentationRegistry.getInstrumentation()
                .runOnMainSync(
                        () -> {
                            var model = new AboutAppViewModel();
                            var adapter = new CommitAdapter(model);
                            Observer<ArrayList<CommitDetails>> observer = adapter::setItems;
                            model.getCommitDetailsList().observeForever(observer);
                            try {
                                var firstPage =
                                        new CommitDetails[] {
                                            new CommitDetails(), new CommitDetails()
                                        };
                                model.appendCommitPage(1, 2, firstPage);
                                assertEquals(2, adapter.getItemCount());
                                model.appendCommitPage(1, 2, firstPage);
                                assertEquals(2, adapter.getItemCount());
                                model.appendCommitPage(
                                        2, 2, new CommitDetails[] {new CommitDetails()});
                                assertEquals(3, adapter.getItemCount());
                                assertFalse(model.hasMoreCommits());
                            } finally {
                                model.getCommitDetailsList().removeObserver(observer);
                            }
                        });
    }
}
