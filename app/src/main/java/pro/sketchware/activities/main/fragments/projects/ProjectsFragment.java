package pro.sketchware.activities.main.fragments.projects;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.RadioButton;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SearchView;
import androidx.core.view.MenuProvider;
import androidx.core.view.WindowInsetsCompat;
import androidx.recyclerview.widget.RecyclerView;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;
import com.google.android.material.transition.MaterialFadeThrough;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import pro.sketchware.R;
import pro.sketchware.activities.base.PermissionFragment;
import pro.sketchware.activities.design.DesignActivity;
import pro.sketchware.activities.editor.manage.library.ProjectComparator;
import pro.sketchware.activities.main.activities.MainActivity;
import pro.sketchware.activities.projects.MyProjectSettingActivity;
import pro.sketchware.core.project.ProjectListManager;
import pro.sketchware.core.project.ProjectTracker;
import pro.sketchware.databinding.MyprojectsBinding;
import pro.sketchware.databinding.SortProjectDialogBinding;
import pro.sketchware.util.MapValueHelper;
import pro.sketchware.util.UI;
import pro.sketchware.util.io.SharedPrefsHelper;

public class ProjectsFragment extends PermissionFragment {
    private ExecutorService executorService;
    private final List<HashMap<String, Object>> projectsList = new ArrayList<>();
    private MyprojectsBinding binding;
    private ProjectsAdapter projectsAdapter;
    private int refreshGeneration;
    public final ActivityResultLauncher<Intent> openProjectSettings =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == Activity.RESULT_OK) {
                            Intent data = result.getData();
                            if (data != null) {
                                String sc_id = data.getStringExtra("sc_id");
                                if (data.getBooleanExtra("is_new", false)) {
                                    toDesignActivity(sc_id);
                                }
                                reloadProject(sc_id, data.getBooleanExtra("is_new", false));
                            }
                        }
                    });
    private SharedPrefsHelper preference;
    private SearchView projectsSearchView;
    private MenuProvider menuProvider;

    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setEnterTransition(new MaterialFadeThrough());
        setReturnTransition(new MaterialFadeThrough());
        setExitTransition(new MaterialFadeThrough());
        setReenterTransition(new MaterialFadeThrough());
    }

    @Override
    public void onPermissionGranted(int requestCode) {}

    public void toDesignActivity(String sc_id) {
        Intent intent = new Intent(requireContext(), DesignActivity.class);
        ProjectTracker.setScId(sc_id);
        intent.putExtra("sc_id", sc_id);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        requireActivity().startActivity(intent);
    }

    @Override
    public void openAppSettings(int requestCode) {
        Intent intent = new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
        intent.setData(Uri.parse("package:" + requireContext().getPackageName()));
        startActivity(intent);
    }

    @Override
    public void onPermissionDenied() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showStoragePermissionRequiredSnackbar();
        }
    }

    @Override
    public void onSettingsDenied() {
        if (getActivity() instanceof MainActivity) {
            ((MainActivity) getActivity()).showStoragePermissionRequiredSnackbar();
        }
    }

    public void toProjectSettingsActivity() {
        Intent intent = new Intent(getActivity(), MyProjectSettingActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
        openProjectSettings.launch(intent);
    }

    public void restoreProject() {
        new BackupRestoreManager(getActivity(), this).restore();
    }

    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater, ViewGroup parent, Bundle savedInstanceState) {
        binding = MyprojectsBinding.inflate(inflater, parent, false);
        return binding.getRoot();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        executorService.shutdownNow();
        if (menuProvider != null) requireActivity().removeMenuProvider(menuProvider);
        menuProvider = null;
        projectsSearchView = null;
        binding = null; // avoid memory leaks
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        executorService = Executors.newSingleThreadExecutor();
        preference = new SharedPrefsHelper(requireContext(), "project");

        ExtendedFloatingActionButton fab = requireActivity().findViewById(R.id.create_new_project);
        fab.setOnClickListener((v) -> toProjectSettingsActivity());
        UI.addWindowInsetToMargin(
                fab, WindowInsetsCompat.Type.navigationBars(), false, false, false, true);

        binding.swipeRefresh.setOnRefreshListener(this::refreshProjectsList);
        binding.swipeRefresh.setOnChildScrollUpCallback(
                (parent, child) -> binding.myprojects.canScrollVertically(-1));

        projectsAdapter = new ProjectsAdapter(this, projectsList);
        binding.myprojects.setAdapter(projectsAdapter);
        binding.myprojects.setHasFixedSize(true);

        binding.myprojects.post(this::refreshProjectsList); // wait for RecyclerView to be ready
        UI.addSystemWindowInsetToPadding(binding.specialActionContainer, true, false, true, false);
        UI.addSystemWindowInsetToPadding(binding.loadingContainer, true, false, true, true);
        UI.addSystemWindowInsetToPadding(binding.titleContainer, true, false, true, false);
        UI.addSystemWindowInsetToPadding(binding.myprojects, true, false, true, true);

        binding.myprojects.addOnScrollListener(
                new RecyclerView.OnScrollListener() {
                    @Override
                    public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                        if (dy > 0) {
                            fab.shrink();
                        } else if (dy < 0) {
                            fab.extend();
                        }
                    }
                });

        binding.iconSort.setOnClickListener(v -> showProjectSortingDialog());
        binding.specialAction.getRoot().setOnClickListener(v -> restoreProject());

        menuProvider =
                new MenuProvider() {
                    @Override
                    public void onCreateMenu(
                            @NonNull Menu menu, @NonNull MenuInflater menuInflater) {
                        menuInflater.inflate(R.menu.projects_fragment_menu, menu);
                        projectsSearchView =
                                (SearchView) menu.findItem(R.id.searchProjects).getActionView();
                        if (projectsSearchView != null) {
                            projectsSearchView.setOnQueryTextListener(
                                    new SearchView.OnQueryTextListener() {
                                        @Override
                                        public boolean onQueryTextChange(String s) {
                                            projectsAdapter.filterData(s);
                                            return false;
                                        }

                                        @Override
                                        public boolean onQueryTextSubmit(String s) {
                                            return false;
                                        }
                                    });
                        }
                    }

                    @Override
                    public boolean onMenuItemSelected(@NonNull MenuItem menuItem) {
                        return false;
                    }
                };

        requireActivity().addMenuProvider(menuProvider);
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (getActivity() == null || menuProvider == null) return;
        if (hidden) {
            requireActivity().removeMenuProvider(menuProvider);
        } else {
            requireActivity().addMenuProvider(menuProvider);
        }
    }

    public void refreshProjectsList() {
        MyprojectsBinding view = binding;
        Activity activity = getActivity();
        if (view == null || activity == null) return;
        int generation = ++refreshGeneration;

        // Don't load project list without having permissions
        if (!hasStoragePermission()) {
            if (binding.swipeRefresh.isRefreshing()) binding.swipeRefresh.setRefreshing(false);
            binding.loadingContainer.setVisibility(View.GONE);
            binding.myprojects.setVisibility(View.VISIBLE);
            ((MainActivity) requireActivity()).showStoragePermissionRequiredSnackbar();
            return;
        }

        var comparator =
                new ProjectComparator(
                        preference.getIntDefault("sortBy"),
                        preference.getString("pinnedProject", "-1"));
        executorService.execute(
                () -> {
                    List<HashMap<String, Object>> loadedProjects =
                            ProjectListManager.listProjects();
                    loadedProjects.sort(comparator);
                    activity.runOnUiThread(
                            () -> {
                                if (binding != view
                                        || generation != refreshGeneration
                                        || activity.isFinishing()
                                        || activity.isDestroyed()) return;
                                if (binding.swipeRefresh.isRefreshing())
                                    binding.swipeRefresh.setRefreshing(false);
                                if (binding.loadingContainer.getVisibility() == View.VISIBLE) {
                                    binding.loadingContainer.setVisibility(View.GONE);
                                    binding.myprojects.setVisibility(View.VISIBLE);
                                }
                                projectsList.clear();
                                projectsList.addAll(loadedProjects);
                                applyProjectFilter();
                            });
                });
    }

    private void reloadProject(String scId, boolean newlyCreated) {
        MyprojectsBinding view = binding;
        Activity activity = getActivity();
        if (view == null || activity == null || scId == null) return;
        executorService.execute(
                () -> {
                    HashMap<String, Object> project = ProjectListManager.getProjectById(scId);
                    if (project == null) return;
                    activity.runOnUiThread(
                            () -> {
                                if (binding != view
                                        || activity.isFinishing()
                                        || activity.isDestroyed()) return;
                                if (newlyCreated) {
                                    projectsList.removeIf(
                                            row ->
                                                    scId.equals(
                                                            MapValueHelper.getString(
                                                                    row, "sc_id")));
                                    projectsList.add(0, project);
                                    applyProjectFilter();
                                    if (projectsAdapter.getItemCount() > 0)
                                        view.myprojects.scrollToPosition(0);
                                    return;
                                }
                                for (int i = 0; i < projectsList.size(); i++) {
                                    if (scId.equals(
                                            MapValueHelper.getString(
                                                    projectsList.get(i), "sc_id"))) {
                                        projectsList.set(i, project);
                                        applyProjectFilter();
                                        return;
                                    }
                                }
                            });
                });
    }

    private void applyProjectFilter() {
        projectsAdapter.filterData(
                projectsSearchView == null ? "" : projectsSearchView.getQuery().toString());
    }

    private void showProjectSortingDialog() {
        MaterialAlertDialogBuilder dialog = new MaterialAlertDialogBuilder(requireActivity());
        dialog.setTitle(R.string.projects_sort_title);

        SortProjectDialogBinding dialogBinding =
                SortProjectDialogBinding.inflate(LayoutInflater.from(requireActivity()));
        RadioButton sortByName = dialogBinding.sortByName;
        RadioButton sortByID = dialogBinding.sortByID;
        RadioButton sortOrderAsc = dialogBinding.sortOrderAsc;
        RadioButton sortOrderDesc = dialogBinding.sortOrderDesc;

        int storedValue = preference.getInt("sortBy", ProjectComparator.DEFAULT);
        if ((storedValue & ProjectComparator.SORT_BY_NAME) == ProjectComparator.SORT_BY_NAME) {
            sortByName.setChecked(true);
        } else if ((storedValue & ProjectComparator.SORT_BY_ID) == ProjectComparator.SORT_BY_ID) {
            sortByID.setChecked(true);
        }
        if ((storedValue & ProjectComparator.SORT_ORDER_ASCENDING)
                == ProjectComparator.SORT_ORDER_ASCENDING) {
            sortOrderAsc.setChecked(true);
        } else if ((storedValue & ProjectComparator.SORT_ORDER_DESCENDING)
                == ProjectComparator.SORT_ORDER_DESCENDING) {
            sortOrderDesc.setChecked(true);
        }

        dialog.setView(dialogBinding.getRoot());
        dialog.setPositiveButton(
                R.string.common_word_save,
                (v, which) -> {
                    int sortValue = 0;
                    if (sortByName.isChecked()) {
                        sortValue |= ProjectComparator.SORT_BY_NAME;
                    }
                    if (sortByID.isChecked()) {
                        sortValue |= ProjectComparator.SORT_BY_ID;
                    }
                    if (sortOrderAsc.isChecked()) {
                        sortValue |= ProjectComparator.SORT_ORDER_ASCENDING;
                    }
                    if (sortOrderDesc.isChecked()) {
                        sortValue |= ProjectComparator.SORT_ORDER_DESCENDING;
                    }
                    preference.put("sortBy", sortValue, true);
                    v.dismiss();
                    refreshProjectsList();
                });
        dialog.setNegativeButton(R.string.common_word_cancel, null);
        dialog.show();
    }
}
