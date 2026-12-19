/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.SearchView;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.Navigation;
import androidx.viewpager2.widget.ViewPager2;

import com.dimonvideo.client.MainActivity;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.AdapterTabs;
import com.dimonvideo.client.databinding.FragmentTabsBinding;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.UpdatePm;
import com.dimonvideo.client.util.pm.PmNotifications;
import com.google.android.material.tabs.TabLayout;
import com.google.android.material.tabs.TabLayoutMediator;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.ArrayList;

public class PmFragmentTabs extends Fragment {

    private final ArrayList<String> tabTiles = new ArrayList<>();
    private final ArrayList<Integer> tabIcons = new ArrayList<>();
    private FragmentTabsBinding binding;
    private String razdel = "13";
    private boolean doubleBackToExitPressedOnce = false;
    private NavController navController;
    private static final long DOUBLE_BACK_PRESS_DELAY = 2000; // Задержка в мс

    public PmFragmentTabs() {
        // Required empty public constructor
    }
    @Subscribe(sticky = true, threadMode = ThreadMode.MAIN)
    public void onMessageEvent(MessageEvent event){
        razdel = event.razdel;
    }

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {

        binding = FragmentTabsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }


    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        PmNotifications.dismissAll(requireContext());

        final boolean is_outbox = AppController.getInstance().isPmOutbox();
        final boolean is_arc = AppController.getInstance().isPmArchive();
        final boolean dvc_tab_icons = AppController.getInstance().isTabIcons();

        TabLayout tabs = binding.tabLayout;
        ViewPager2 viewPager = binding.viewPager;
        AdapterTabs adapt = new AdapterTabs(getChildFragmentManager(), getLifecycle());

        // Инициализация NavController
        try {
            navController = Navigation.findNavController(view);
        } catch (IllegalStateException e) {
            Log.e("MainFragment", "Failed to find NavController", e);
        }

        tabTiles.clear();
        tabIcons.clear();
        tabTiles.add(getString(AppController.getInstance().isPmThreads() ? R.string.pm_threads : R.string.tab_inbox));
        tabIcons.add(R.drawable.outline_inbox_24);
        tabTiles.add(getString(R.string.tab_members));
        tabIcons.add(R.drawable.outline_people_24);
        tabTiles.add(getString(R.string.tab_friends));
        tabIcons.add(R.drawable.outline_group_add_24);
        tabTiles.add(getString(R.string.tab_ignore));
        tabIcons.add(R.drawable.outline_group_remove_24);
        tabTiles.add(getString(R.string.tab_trash));
        tabIcons.add(R.drawable.outline_delete_24);
        if (!is_outbox) {
            tabTiles.add(getString(R.string.tab_outbox));
            tabIcons.add(R.drawable.outline_outbox_24);
        }
        if (!is_outbox) {
            tabTiles.add(getString(R.string.tab_ish));
            tabIcons.add(R.drawable.outline_call_missed_outgoing_24);
        }
        if (!is_arc) {
            tabTiles.add(getString(R.string.tab_arhiv));
            tabIcons.add(R.drawable.outline_archive_24);
        }

        adapt.clearList();
        Bundle bundle = new Bundle();
        bundle.putString("tab",getString(R.string.tab_members));
        PmFragmentMembers fragment_members = new PmFragmentMembers();
        fragment_members.setArguments(bundle);

        bundle = new Bundle();
        bundle.putString("tab",getString(R.string.tab_friends));
        PmFragmentMembers fragment_friends = new PmFragmentMembers();
        fragment_friends.setArguments(bundle);

        bundle = new Bundle();
        bundle.putString("tab",getString(R.string.tab_ignore));
        PmFragmentMembers fragment_ignore = new PmFragmentMembers();
        fragment_ignore.setArguments(bundle);

        adapt.addFragment(PmMailboxFragment.create(0));
        adapt.addFragment(fragment_members);
        adapt.addFragment(fragment_friends);
        adapt.addFragment(fragment_ignore);
        adapt.addFragment(PmMailboxFragment.create(5));
        if (!is_outbox) adapt.addFragment(PmMailboxFragment.create(1));
        if (!is_outbox) adapt.addFragment(PmMailboxFragment.create(3));
        if (!is_arc) adapt.addFragment(PmMailboxFragment.create(2));

        viewPager.setAdapter(adapt);
        viewPager.setCurrentItem(0,false);
        viewPager.setOffscreenPageLimit(2);
        viewPager.setUserInputEnabled(false);
        Toolbar toolbar = MainActivity.binding.appBarMain.toolbar;
        toolbar.setTitle(R.string.tab_pm);

        SearchView searchView = toolbar.findViewById(R.id.action_search);
        if (searchView != null) searchView.setVisibility(View.INVISIBLE);

        // прячем поиск и кнопку где не используется
        tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
            @Override
            public void onTabSelected(TabLayout.Tab tab) {
                int pos = tab.getPosition();
                toolbar.setSubtitle(tabTiles.get(pos));
                if (pos == 1) {
                    if (searchView != null) searchView.setVisibility(View.VISIBLE);

                } else {
                    if (searchView != null) searchView.setVisibility(View.INVISIBLE);
                }
            }

            @Override
            public void onTabUnselected(TabLayout.Tab tab) {

            }

            @Override
            public void onTabReselected(TabLayout.Tab tab) {

            }
        });


        TabLayoutMediator tabLayoutMediator = new TabLayoutMediator(tabs, viewPager, (tab, position) -> {


            tab.setContentDescription(tabTiles.get(position));
            if (dvc_tab_icons) {
                tab.setIcon(tabIcons.get(position));
            } else {
                tab.setText(tabTiles.get(position));
            }
        });

        tabLayoutMediator.attach();

        // The conversation list returns pm_unread. Only the classic endpoint needs a separate count.
        if (AppController.getInstance().isPmThreads()) {
            UpdatePm.showCount(MainActivity.binding.getRoot());
        } else {
            UpdatePm.update(requireContext(), razdel, MainActivity.binding.getRoot());
        }


        // Регистрация OnBackPressedCallback
        OnBackPressedCallback callback = new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (viewPager.getCurrentItem() > 0) {
                    // Переключение на предыдущую вкладку
                    viewPager.setCurrentItem(viewPager.getCurrentItem() - 1, false);
                } else {
                    // Проверка, находимся ли мы на главном экране
                    if (navController.getCurrentDestination() != null &&
                            navController.getCurrentDestination().getId() != R.id.nav_home) {
                        navController.navigate(R.id.nav_home);
                    } else {
                        // Логика двойного нажатия для выхода
                        if (doubleBackToExitPressedOnce) {
                            requireActivity().finishAffinity();
                            return;
                        }
                        doubleBackToExitPressedOnce = true;
                        Toast.makeText(requireContext(), getString(R.string.press_twice), Toast.LENGTH_SHORT).show();
                        new Handler(Looper.getMainLooper()).postDelayed(() ->
                                doubleBackToExitPressedOnce = false, DOUBLE_BACK_PRESS_DELAY);
                    }
                }
            }
        };
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), callback);
    }

    @Override public void onResume() {
        super.onResume();
        String inbox = getString(AppController.getInstance().isPmThreads() ? R.string.pm_threads : R.string.tab_inbox);
        tabTiles.set(0, inbox);
        TabLayout.Tab tab = binding.tabLayout.getTabAt(0);
        if (tab != null) {
            tab.setContentDescription(inbox);
            if (tab.getIcon() == null) tab.setText(inbox);
            if (tab.isSelected()) MainActivity.binding.appBarMain.toolbar.setSubtitle(inbox);
        }
    }

    @Override
    public void onDestroy() {
        if (EventBus.getDefault().isRegistered(this)) EventBus.getDefault().unregister(this);
        super.onDestroy();
        binding = null;
    }

    @Override
    public void onStart() {
        super.onStart();
        if (!EventBus.getDefault().isRegistered(this)) {
            EventBus.getDefault().register(this);
        }
    }

    @Override
    public void onStop() {
        super.onStop();
        if (EventBus.getDefault().isRegistered(this)) EventBus.getDefault().unregister(this);
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
    }

}
