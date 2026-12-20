package org.schabi.newpipe.fragments.detail;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.lifecycle.Lifecycle;
import androidx.viewpager2.adapter.FragmentStateAdapter;

import java.util.ArrayList;
import java.util.List;

public class TabAdapter extends FragmentStateAdapter {
    private final List<Fragment> mFragmentList = new ArrayList<>();
    private final List<String> mFragmentTitleList = new ArrayList<>();
    private final List<Long> mFragmentIdList = new ArrayList<>();
    private long nextItemId = 1L;

    public TabAdapter(@NonNull final FragmentManager fragmentManager,
                      @NonNull final Lifecycle lifecycle) {
        super(fragmentManager, lifecycle);
    }

    @NonNull
    @Override
    public Fragment createFragment(final int position) {
        return mFragmentList.get(position);
    }

    @Nullable
    public Fragment getItem(final int position) {
        if (position < 0 || position >= mFragmentList.size()) {
            return null;
        }
        return mFragmentList.get(position);
    }

    @Override
    public int getItemCount() {
        return mFragmentList.size();
    }

    @Override
    public long getItemId(final int position) {
        return mFragmentIdList.get(position);
    }

    @Override
    public boolean containsItem(final long itemId) {
        return mFragmentIdList.contains(itemId);
    }

    public void addFragment(final Fragment fragment, final String title) {
        mFragmentList.add(fragment);
        mFragmentTitleList.add(title);
        mFragmentIdList.add(nextItemId++);
    }

    public void clearAllItems() {
        mFragmentList.clear();
        mFragmentTitleList.clear();
        mFragmentIdList.clear();
    }

    public void removeItem(final int position) {
        final int targetIndex = position == 0 ? 0 : position - 1;
        mFragmentList.remove(targetIndex);
        mFragmentTitleList.remove(targetIndex);
        mFragmentIdList.remove(targetIndex);
    }

    public void updateItem(final int position, final Fragment fragment) {
        mFragmentList.set(position, fragment);
        mFragmentIdList.set(position, nextItemId++);
    }

    public void updateItem(final String title, final Fragment fragment) {
        final int index = mFragmentTitleList.indexOf(title);
        if (index != -1) {
            updateItem(index, fragment);
        }
    }

    public int getItemPositionByTitle(final String title) {
        return mFragmentTitleList.indexOf(title);
    }

    @Nullable
    public String getItemTitle(final int position) {
        if (position < 0 || position >= mFragmentTitleList.size()) {
            return null;
        }
        return mFragmentTitleList.get(position);
    }

    public void notifyDataSetUpdate() {
        notifyDataSetChanged();
    }
}
