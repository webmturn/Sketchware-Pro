package pro.sketchware.activities.editor.manage;

import android.view.ViewGroup;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentPagerAdapter;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;
import pro.sketchware.R;
import pro.sketchware.util.Helper;

public final class MediaPagerAdapter extends FragmentPagerAdapter {
    public static final int PROJECT = 0;

    private final List<Supplier<Fragment>> pages;
    private final Consumer<Fragment> onPageReady;

    public MediaPagerAdapter(
            FragmentManager manager,
            Supplier<Fragment> project,
            Supplier<Fragment> collection,
            Consumer<Fragment> onPageReady) {
        super(manager, BEHAVIOR_RESUME_ONLY_CURRENT_FRAGMENT);
        pages = List.of(project, collection);
        this.onPageReady = onPageReady;
    }

    @Override
    public int getCount() {
        return pages.size();
    }

    @Override
    @NonNull
    public Fragment getItem(int position) {
        return pages.get(position).get();
    }

    @Override
    @NonNull
    public Object instantiateItem(@NonNull ViewGroup container, int position) {
        // FragmentManager may have restored this page without calling getItem.
        Fragment page = (Fragment) super.instantiateItem(container, position);
        onPageReady.accept(page);
        return page;
    }

    @Override
    public CharSequence getPageTitle(int position) {
        return Helper.getResString(
                position == PROJECT
                        ? R.string.design_manager_tab_title_this_project
                        : R.string.design_manager_tab_title_my_collection);
    }
}
