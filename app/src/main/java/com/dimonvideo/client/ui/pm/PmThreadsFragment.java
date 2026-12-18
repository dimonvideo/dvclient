package com.dimonvideo.client.ui.pm;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.PmComposerFragment;
import com.dimonvideo.client.databinding.FragmentPmThreadsBinding;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.ui.pm.PmThreadPage.Item;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.pm.PmDeletionEvent;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.dimonvideo.client.util.pm.PmThreadApi;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.json.JSONException;

import java.text.DateFormat;
import java.util.Collections;
import java.util.Date;
import java.util.Objects;
import java.util.Set;

/** Карточки листаются вниз, в истории более ранние сообщения догружаются сверху. */
public class PmThreadsFragment extends Fragment {
    private static final String[] TABS = {"all", "service", "users"};
    private final Object tag = new Object();
    private FragmentPmThreadsBinding binding;
    private PmThreadAdapter adapter;
    private Dialog confirmation;
    private LinearLayoutManager layout;
    private String account, thread, next;
    private int folder, filter, generation;
    private boolean history, loading, failed, removing;
    private Set<Integer> pending = Collections.emptySet();
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
        if (binding != null && !Objects.equals(account, PmDeletionQueue.currentAccountKey())) {
            clearRows();
            if (isResumed()) refresh();
        }
    };

    public PmThreadsFragment() { super(R.layout.fragment_pm_threads); }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        binding = FragmentPmThreadsBinding.bind(view);
        folder = requireArguments().getInt("folder");
        thread = requireArguments().getString("thread", "");
        history = !thread.isEmpty();
        if (state != null) filter = state.getInt("filter");
        layout = new LinearLayoutManager(requireContext(), RecyclerView.VERTICAL, history);
        binding.rows.setLayoutManager(layout);
        binding.rows.setItemAnimator(null);
        clearRows();
        binding.rows.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                loadNearEnd();
            }
        });
        binding.refresh.setOnRefreshListener(this::refresh);
        if (history) {
            binding.header.setVisibility(View.VISIBLE);
            binding.latest.setOnClickListener(v -> refresh());
            binding.back.setOnClickListener(v -> mailbox().closeHistory());
            binding.remove.setOnClickListener(v -> confirmRemoval(thread, 0));
        } else {
            TabLayout tabs = binding.filters;
            tabs.addTab(tabs.newTab().setText(R.string.pm_all_threads));
            tabs.addTab(tabs.newTab().setText(R.string.pm_service_threads));
            tabs.addTab(tabs.newTab().setText(R.string.pm_user_threads));
            tabs.selectTab(tabs.getTabAt(filter));
            tabs.addOnTabSelectedListener(new TabLayout.OnTabSelectedListener() {
                @Override public void onTabSelected(TabLayout.Tab tab) {
                    filter = tab.getPosition();
                    clearRows();
                    refresh();
                }
                @Override public void onTabUnselected(TabLayout.Tab tab) { }
                @Override public void onTabReselected(TabLayout.Tab tab) { refresh(); }
            });
        }
        AppController.getInstance().getSharedPreferences().registerOnSharedPreferenceChangeListener(listener);
        EventBus.getDefault().register(this);
    }

    private PmMailboxFragment mailbox() { return (PmMailboxFragment) requireParentFragment(); }

    @Override public void onSaveInstanceState(@NonNull Bundle out) {
        out.putInt("filter", filter);
        super.onSaveInstanceState(out);
    }

    @Override public void onResume() {
        super.onResume();
        AppController app = AppController.getInstance();
        if (!app.isPmThreads()) return;
        boolean showTabs = !history && app.isPmThreadTabs();
        binding.filters.setVisibility(showTabs ? View.VISIBLE : View.GONE);
        if (!history && !showTabs && filter != 0) {
            // Выбор «Все» очистит прежнюю выборку и вызовет refresh() через слушатель.
            binding.filters.selectTab(binding.filters.getTabAt(0));
            return;
        }
        refresh();
    }

    private void clearRows() {
        generation++;
        PmHttpTransport.queue(requireContext()).cancelAll(tag);
        binding.title.setText("");
        binding.action.setVisibility(View.GONE);
        binding.remove.setVisibility(View.GONE);
        adapter = new PmThreadAdapter(history, this::open,
                item -> confirmRemoval(history ? thread : item.key, item.id));
        binding.rows.setAdapter(adapter);
        pending = Collections.emptySet();
        loading = removing = false;
        next = "";
    }

    private void refresh() {
        if (binding == null || removing) return;
        String current = PmDeletionQueue.currentAccountKey();
        if (!Objects.equals(account, current)) clearRows();
        account = current;
        if (history && !Objects.equals(account, requireArguments().getString("account"))) {
            mailbox().closeHistory();
            return;
        }
        if (account == null) {
            binding.refresh.setRefreshing(false);
            binding.progress.setVisibility(View.GONE);
            binding.status.setText(R.string.unsuccess_auth);
            binding.status.setVisibility(View.VISIBLE);
            return;
        }
        if (history) binding.title.setText(requireArguments().getString("title"));
        int token = ++generation;
        PmHttpTransport.queue(requireContext()).cancelAll(tag);
        next = "";
        failed = false;
        loading = true;
        render();
        if (history && folder != 5) {
            PmDeletionQueue.getPendingIds(requireContext(), ids -> {
                if (!current(token)) return;
                pending = ids;
                load();
            });
        } else load();
    }

    private boolean current(int token) {
        return binding != null && generation == token && account != null
                && account.equals(PmDeletionQueue.currentAccountKey());
    }

    private void loadNearEnd() {
        if (binding == null || next.isEmpty() || loading || failed || removing) return;
        if (layout.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) load();
    }

    private void load() {
        int token = generation;
        String cursor = next;
        loading = true;
        failed = false;
        render();
        PmThreadApi.page(tag, account, folder, TABS[filter], thread, cursor, result -> {
            if (!current(token)) return;
            try {
                PmThreadPage page = new PmThreadPage(result, history);
                if (!cursor.isEmpty() && cursor.equals(page.next)) throw new JSONException("Повтор страницы");
                next = page.next;
                adapter.submit(page, cursor.isEmpty(), pending);
                if (cursor.isEmpty()) layout.scrollToPosition(0);
                binding.remove.setVisibility(history && page.writable && adapter.getItemCount() > 0
                        ? View.VISIBLE : View.GONE);
                loading = false;
                render();
                binding.rows.post(this::loadNearEnd);
            } catch (JSONException malformed) {
                fail(token);
            }
        }, () -> fail(token));
    }

    private void fail(int token) {
        if (!current(token)) return;
        failed = true;
        loading = false;
        render();
    }

    private void render() {
        boolean busy = loading || removing;
        binding.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (!loading) binding.refresh.setRefreshing(false);
        binding.refresh.setEnabled(!removing);
        binding.remove.setEnabled(!busy);
        binding.latest.setEnabled(!busy);
        binding.status.setVisibility(failed || (!busy && adapter.getItemCount() == 0) ? View.VISIBLE : View.GONE);
        binding.status.setText(!failed ? R.string.no_data_available
                : adapter.getItemCount() == 0 ? R.string.pm_load_threads_failed : R.string.pm_load_more_failed);
        Item target = history ? adapter.replyTarget() : null;
        binding.action.setVisibility(failed || target != null ? View.VISIBLE : View.GONE);
        if (failed) binding.action.setText(R.string.pm_retry);
        else if (target != null && target.reply) binding.action.setText(getString(R.string.pm_reply_author, target.author));
        else binding.action.setText(R.string.pm_send);
        binding.action.setEnabled(!removing);
        binding.action.setOnClickListener(v -> {
            if (failed) load();
            else if (target != null) open(target);
        });
    }

    private void open(Item item) {
        if (!isResumed() || removing || !current(generation)) return;
        if (!history) {
            mailbox().openHistory(item.key, PmThreadAdapter.title(requireContext(), item));
            return;
        }
        FeedPm feed = item.composer(folder, requireArguments().getString("title"),
                item.time == 0 ? "" : DateFormat.getDateTimeInstance().format(new Date(item.time)));
        if (feed != null) PmComposerFragment.openThread(requireContext(), feed, !item.reply);
    }

    private void confirmRemoval(String key, int messageId) {
        if (!isResumed() || loading || removing || !current(generation)) return;
        int token = generation;
        confirmation = new MaterialAlertDialogBuilder(requireContext())
                .setMessage(messageId == 0 ? R.string.pm_remove_thread : R.string.pm_remove_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.pm_delete, (dialog, which) -> {
                    if (!current(token) || removing || loading) return;
                    removing = true;
                    render();
                    PmThreadApi.remove(tag, account, folder, key, messageId, () -> {
                        if (!current(token)) return;
                        removing = false;
                        if (history && messageId == 0) mailbox().closeHistory();
                        else refresh();
                    }, () -> {
                        if (!current(token)) return;
                        removing = false;
                        render();
                        Toast.makeText(requireContext(), R.string.pm_remove_failed, Toast.LENGTH_LONG).show();
                    });
                }).show();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onSent(MessageEvent event) {
        if (isResumed() && "pmSent".equals(event.action)) refresh();
    }

    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onDeletion(PmDeletionEvent event) {
        if (isResumed() && event.accountKey.equals(account)) refresh();
    }

    @Override public void onDestroyView() {
        generation++;
        if (confirmation != null) confirmation.dismiss();
        confirmation = null;
        AppController.getInstance().getSharedPreferences().unregisterOnSharedPreferenceChangeListener(listener);
        EventBus.getDefault().unregister(this);
        PmHttpTransport.queue(requireContext()).cancelAll(tag);
        binding.rows.clearOnScrollListeners();
        binding.rows.setAdapter(null);
        binding = null;
        adapter = null;
        layout = null;
        super.onDestroyView();
    }
}
