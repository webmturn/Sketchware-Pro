package pro.sketchware.activities.about.fragments;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.RecyclerView;
import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import pro.sketchware.R;
import pro.sketchware.activities.about.adapters.CommitAdapter;
import pro.sketchware.activities.about.models.AboutAppViewModel;
import pro.sketchware.activities.about.models.AboutResponseModel;
import pro.sketchware.databinding.FragmentBetaChangesBinding;
import pro.sketchware.util.Helper;
import pro.sketchware.util.Network;
import pro.sketchware.util.SketchwareUtil;

public class BetaChangesFragment extends Fragment {

    private FragmentBetaChangesBinding binding;
    private AboutAppViewModel aboutAppData;
    private CommitAdapter adapter;

    private boolean isLoading = false;

    private static final int COMMITS_PER_PAGE = 100;

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        binding = FragmentBetaChangesBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        aboutAppData = new ViewModelProvider(requireActivity()).get(AboutAppViewModel.class);

        adapter = new CommitAdapter(aboutAppData);
        binding.list.setAdapter(adapter);

        aboutAppData
                .getCommitDetailsList()
                .observe(
                        getViewLifecycleOwner(),
                        commitDetailsArrayList -> {
                            if (commitDetailsArrayList != null) {
                                adapter.setItems(commitDetailsArrayList);
                            }
                        });

        binding.list.addOnScrollListener(
                new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                        super.onScrolled(recyclerView, dx, dy);
                        if (!recyclerView.canScrollVertically(1)) {
                            loadCommitData();
                        }
                    }
                });

        if (aboutAppData.getNextCommitPage() == 1) {
            loadCommitData();
        }
    }

    private void loadCommitData() {
        if (isLoading || !aboutAppData.hasMoreCommits()) return;

        isLoading = true;
        adapter.showLoading();
        int page = aboutAppData.getNextCommitPage();

        String commitsUrl =
                String.format(
                        Helper.getResString(R.string.link_github_commits_url),
                        COMMITS_PER_PAGE,
                        page);

        new Network()
                .get(
                        commitsUrl,
                        response -> {
                            adapter.hideLoading();

                            try {
                                var commits =
                                        new Gson()
                                                .fromJson(
                                                        response,
                                                        AboutResponseModel.CommitDetails[].class);
                                if (commits == null) {
                                    throw new JsonParseException("Missing commit list");
                                }
                                aboutAppData.appendCommitPage(page, COMMITS_PER_PAGE, commits);
                            } catch (JsonParseException e) {
                                SketchwareUtil.toastError(
                                        Helper.getResString(R.string.github_api_error_message));
                            } finally {
                                isLoading = false;
                            }
                        });
    }
}
