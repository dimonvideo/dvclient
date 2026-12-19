/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.os.Bundle;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;

import com.dimonvideo.client.R;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.pm.PmDeletionQueue;

/** Вкладка хранит номер папки независимо от языка и меняет вид при возврате из настроек. */
public class PmMailboxFragment extends Fragment {
    private final OnBackPressedCallback back = new OnBackPressedCallback(false) {
        @Override public void handleOnBackPressed() { closeHistory(); }
    };

    public PmMailboxFragment() { super(R.layout.fragment_pm_mailbox); }

    static PmMailboxFragment create(int folder) {
        PmMailboxFragment fragment = new PmMailboxFragment();
        Bundle args = new Bundle();
        args.putInt("folder", folder);
        fragment.setArguments(args);
        return fragment;
    }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        requireActivity().getOnBackPressedDispatcher().addCallback(getViewLifecycleOwner(), back);
    }

    @Override public void onResume() {
        super.onResume();
        FragmentManager manager = getChildFragmentManager();
        boolean threads = AppController.getInstance().isPmThreads();
        Fragment current = manager.findFragmentById(R.id.pm_mailbox);
        if (current == null || threads != (current instanceof PmThreadsFragment)) {
            if (manager.getBackStackEntryCount() > 0) manager.popBackStackImmediate();
            Fragment page = threads ? new PmThreadsFragment() : new PmFragment();
            page.setArguments(new Bundle(requireArguments()));
            manager.beginTransaction().replace(R.id.pm_mailbox, page).commitNow();
        }
        back.setEnabled(manager.getBackStackEntryCount() > 0);
    }

    @Override public void onPause() {
        back.setEnabled(false);
        super.onPause();
    }

    void openHistory(String thread, String title) {
        FragmentManager manager = getChildFragmentManager();
        if (!isResumed() || back.isEnabled() || manager.isStateSaved()) return;
        PmThreadsFragment history = new PmThreadsFragment();
        Bundle args = new Bundle(requireArguments());
        args.putString("thread", thread);
        args.putString("title", title);
        args.putString("account", PmDeletionQueue.currentAccountKey());
        history.setArguments(args);
        back.setEnabled(true);
        manager.beginTransaction().replace(R.id.pm_mailbox, history).addToBackStack(null).commit();
    }

    void closeHistory() {
        if (getChildFragmentManager().isStateSaved()) return;
        back.setEnabled(false);
        getChildFragmentManager().popBackStack();
    }
}
