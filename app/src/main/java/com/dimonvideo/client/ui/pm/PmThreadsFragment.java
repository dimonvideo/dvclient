/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.pm;

import android.app.Dialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.PopupMenu;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.ItemTouchHelper;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.PmMessageDialog.RuntimeOperations;
import com.dimonvideo.client.databinding.FragmentPmThreadsBinding;
import com.dimonvideo.client.databinding.PmThreadComposerBinding;
import com.dimonvideo.client.model.FeedPm;
import com.dimonvideo.client.ui.pm.PmThreadPage.Item;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.pm.PmAttachmentOwner;
import com.dimonvideo.client.util.pm.PmDeletionEvent;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;
import com.dimonvideo.client.util.pm.PmThreadApi;
import com.google.android.material.appbar.AppBarLayout;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.tabs.TabLayout;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;

import java.util.Collections;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/** Карточки листаются вниз, в истории более ранние сообщения догружаются сверху. */
public class PmThreadsFragment extends Fragment {
    private static final String[] TABS = {"all", "service", "users"};
    private final Object tag = new Object();
    private FragmentPmThreadsBinding binding;
    private PmInbox inbox;
    private PmThreadAdapter adapter;
    private Dialog confirmation;
    private PmThreadDraft draft;
    private Item target;
    private LinearLayoutManager layout;
    private String account, thread, next;
    private int folder, filter, generation;
    private int toolbarScrollFlags;
    private boolean history, loading, failed, modifying, awaitingReadCount;
    private Set<Integer> pending = Collections.emptySet();
    private final SharedPreferences.OnSharedPreferenceChangeListener listener = (prefs, key) -> {
        if (binding != null && !Objects.equals(account, PmDeletionQueue.currentAccountKey())) {
            if (draft != null) draft.clear();
            clearRows();
            int token = generation;
            // A single login can update several keys. Wait for all session listeners to finish.
            binding.getRoot().post(() -> {
                if (generation == token && isResumed()) refresh();
            });
        }
    };

    public PmThreadsFragment() { super(R.layout.fragment_pm_threads); }

    @Override public void onViewCreated(@NonNull View view, Bundle state) {
        binding = FragmentPmThreadsBinding.bind(view);
        inbox = AppController.getInstance().pmInbox();
        folder = requireArguments().getInt("folder");
        thread = requireArguments().getString("thread", "");
        history = !thread.isEmpty();
        if (state != null) filter = state.getInt("filter");
        layout = new LinearLayoutManager(requireContext(), RecyclerView.VERTICAL, history);
        binding.rows.setLayoutManager(layout);
        // The list needs change animations to detach a swiped holder and clear its translation.
        if (history) binding.rows.setItemAnimator(null);
        clearRows();
        binding.rows.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override public void onScrolled(@NonNull RecyclerView recycler, int dx, int dy) {
                loadNearEnd();
            }
        });
        binding.refresh.setOnRefreshListener(this::refresh);
        binding.action.setOnClickListener(v -> load());
        if (history) {
            if (folder != 5) setupComposer();
            binding.header.setVisibility(View.VISIBLE);
            binding.latest.setOnClickListener(v -> refresh());
            binding.back.setOnClickListener(v -> mailbox().closeHistory());
            binding.threadActions.setOnClickListener(this::showThreadActions);
        } else {
            new ItemTouchHelper(new PmThreadSwipes(requireContext(),
                    () -> isResumed() && !loading && !modifying && current(generation),
                    this::markRead, item -> confirmRemoval(item.key, 0))).attachToRecyclerView(binding.rows);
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

    private void setHistoryActive(boolean active) {
        if (!history) return;
        View shortcut = requireActivity().findViewById(R.id.pmShortcut);
        if (shortcut != null) shortcut.setVisibility(active ? View.GONE : View.VISIBLE);

        // ScrollingViewBehavior прибавляет ход сворачивания панели к высоте экрана.
        // В истории нижний край списка и редактора должен оставаться внутри SafeWindowInsets.
        View toolbar = requireActivity().findViewById(R.id.toolbar);
        if (toolbar == null || !(toolbar.getParent() instanceof AppBarLayout)) return;
        AppBarLayout.LayoutParams params = (AppBarLayout.LayoutParams) toolbar.getLayoutParams();
        if (active) {
            toolbarScrollFlags = params.getScrollFlags();
            ((AppBarLayout) toolbar.getParent()).setExpanded(true, false);
        }
        params.setScrollFlags(active ? AppBarLayout.LayoutParams.SCROLL_FLAG_NO_SCROLL : toolbarScrollFlags);
        toolbar.setLayoutParams(params);
    }

    @Override public void onPause() {
        setHistoryActive(false);
        super.onPause();
    }

    @Override public void onResume() {
        super.onResume();
        setHistoryActive(true);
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
        inbox.detach(tag);
        PmHttpTransport.queue(requireContext()).cancelAll(tag);
        binding.title.setText("");
        binding.pmEmpty.getRoot().setVisibility(View.GONE);
        binding.status.setVisibility(View.GONE);
        binding.action.setVisibility(View.GONE);
        binding.composer.getRoot().setVisibility(View.GONE);
        target = null;
        binding.threadActions.setVisibility(View.GONE);
        adapter = new PmThreadAdapter(history, this::open,
                item -> confirmRemoval(history ? thread : item.key, item.id), this::markRead);
        binding.rows.setAdapter(adapter);
        pending = Collections.emptySet();
        loading = modifying = awaitingReadCount = false;
        next = "";
    }

    private void refresh() {
        if (binding == null || modifying) return;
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
        inbox.detach(tag);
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
        if (binding == null || next.isEmpty() || loading || failed || modifying) return;
        if (layout.findLastVisibleItemPosition() >= adapter.getItemCount() - 3) load();
    }

    private void load() {
        int token = generation;
        String cursor = next;
        loading = true;
        failed = false;
        render();
        String tab = TABS[filter];
        if (cursor.isEmpty() && adapter.getItemCount() == 0) {
            PmThreadPage saved = inbox.preview(account, folder, tab, thread);
            if (saved != null) adapter.showPreview(saved, pending);
        }
        inbox.loadThreads(tag, account, folder, tab, thread, cursor, page -> {
            if (!current(token)) return;
            if (awaitingReadCount) {
                awaitingReadCount = false;
                if (page == null || page.unreadCount < 0) NetworkUtils.refreshPmUnread(account);
            }
            if (page == null || (!cursor.isEmpty() && cursor.equals(page.next))) {
                fail(token);
                return;
            }
            next = page.next;
            adapter.submit(page, cursor.isEmpty(), pending);
            if (cursor.isEmpty()) layout.scrollToPosition(0);
            binding.threadActions.setVisibility(history && page.writable && adapter.getItemCount() > 0
                    ? View.VISIBLE : View.GONE);
            loading = false;
            render();
            binding.rows.post(this::loadNearEnd);
        });
    }

    private void fail(int token) {
        if (!current(token)) return;
        failed = true;
        loading = false;
        render();
    }

    private void render() {
        boolean busy = loading || modifying;
        binding.progress.setVisibility(busy ? View.VISIBLE : View.GONE);
        if (!loading) binding.refresh.setRefreshing(false);
        binding.refresh.setEnabled(!modifying);
        if (draft == null) binding.threadActions.setEnabled(!busy);
        binding.latest.setEnabled(!busy);
        if (!busy && !failed && adapter.getItemCount() == 0 && next.isEmpty()) {
            PmEmptyState.show(binding.pmEmpty, history ? -1 : folder, !history, filter);
        } else {
            binding.pmEmpty.getRoot().setVisibility(View.GONE);
        }
        binding.status.setVisibility(failed ? View.VISIBLE : View.GONE);
        if (failed) binding.status.setText(adapter.getItemCount() == 0
                ? R.string.pm_load_threads_failed : R.string.pm_load_more_failed);
        binding.action.setVisibility(failed && !busy ? View.VISIBLE : View.GONE);
        if (draft != null) renderComposer();
    }

    private void setupComposer() {
        draft = new ViewModelProvider(this).get(PmThreadDraft.class);
        PmThreadComposerBinding editor = binding.composer;
        String owner = requireArguments().getString("account");
        if (owner == null || !owner.equals(PmDeletionQueue.currentAccountKey())) {
            draft.clear();
            return;
        }
        editor.input.setText(draft.text);
        editor.input.setSelection(draft.text.length());
        editor.input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(Editable s) {
                draft.text = s.toString();
                if (target != null && s.length() > 0) draft.selected = target.id;
                updateSendState();
            }
        });
        editor.attach.setOnClickListener(v -> {
            if (target == null || draft.busy() || !current(generation)) return;
            draft.selected = target.id;
            draft.request = UUID.randomUUID().toString();
            if (!new RuntimeOperations(requireActivity()).pickImage(draft.request, account)) {
                draft.request = null;
                Toast.makeText(requireContext(), R.string.pm_attachment_unavailable, Toast.LENGTH_SHORT).show();
            }
            renderComposer();
        });
        editor.send.setOnClickListener(v -> submit());
        editor.publish.setOnClickListener(v -> chooseDestination(false));
        editor.privately.setOnClickListener(v -> chooseDestination(true));
        editor.quote.setOnClickListener(v -> {
            int position = adapter.positionOf(target);
            if (position >= 0) binding.rows.scrollToPosition(position);
        });
        editor.cancelReply.setOnClickListener(v -> {
            draft.selected = 0;
            draft.explicitReply = false;
            renderComposer();
        });
        editor.detach.setOnClickListener(v -> {
            draft.image = null;
            renderComposer();
        });
        draft.sending.observe(getViewLifecycleOwner(), sending -> {
            if (!sending && draft.text.isEmpty()) editor.input.getText().clear();
            renderComposer();
        });
        PmAttachmentOwner uploads = new ViewModelProvider(requireActivity()).get(PmAttachmentOwner.class);
        uploads.changes().observe(getViewLifecycleOwner(), ignored -> {
            draft.receive(uploads, owner);
            renderComposer();
        });
        draft.receive(uploads, owner);
    }

    private void chooseDestination(boolean privately) {
        if (target == null || draft.busy()) return;
        draft.selected = target.id;
        draft.privateReply = privately;
        renderComposer();
    }

    private void updateSendState() {
        boolean enabled = target != null && !loading && !modifying && !draft.busy()
                && (!draft.text.trim().isEmpty() || draft.image != null);
        binding.composer.send.setEnabled(enabled);
        binding.composer.send.setAlpha(enabled ? 1f : 0.45f);
    }

    private void renderComposer() {
        PmThreadComposerBinding editor = binding.composer;
        binding.threadActions.setEnabled(!loading && !modifying && !draft.busy());
        Item latest = adapter.replyTarget();
        if (latest == null) {
            target = null;
            editor.getRoot().setVisibility(View.GONE);
            return;
        }
        editor.getRoot().setVisibility(View.VISIBLE);
        target = draft.selected == 0 ? latest : adapter.replyTarget(draft.selected);
        // Если исходное сообщение исчезло, автоматически продолжить можно только с тем же собеседником.
        boolean personal = thread.startsWith("u-");
        boolean empty = draft.text.isEmpty() && draft.image == null && !draft.busy();
        if (target == null && (personal || empty)) {
            draft.selected = 0;
            draft.explicitReply = false;
            target = latest;
        }
        boolean missing = target == null;
        boolean forum = !missing && "forum".equals(target.target);
        boolean publish = forum || (!missing && "comment".equals(target.target));
        boolean sending = Boolean.TRUE.equals(draft.sending.getValue());
        boolean ready = !draft.busy() && !modifying && !loading && !missing;
        editor.input.setEnabled(!sending && !modifying);
        boolean context = missing || !personal || draft.explicitReply || publish;
        boolean image = draft.request != null || draft.image != null;
        editor.replyContext.setVisibility(context || image ? View.VISIBLE : View.GONE);
        editor.recipient.setVisibility(context ? View.VISIBLE : View.GONE);
        editor.cancelReply.setVisibility(personal && draft.explicitReply && !image ? View.VISIBLE : View.GONE);
        editor.cancelReply.setEnabled(ready);
        editor.quote.setEnabled(context && !missing);
        editor.preview.setVisibility(context && !missing && !image ? View.VISIBLE : View.GONE);
        if (missing) {
            editor.recipient.setText(R.string.pm_choose_reply);
        } else if (context) {
            String author = target.author.isEmpty() ? getString(R.string.pm_guest) : target.author;
            editor.recipient.setText(getString(R.string.pm_reply_author, author));
            if (!image) adapter.preview(editor.preview, target);
        }

        editor.destination.setVisibility(publish ? View.VISIBLE : View.GONE);
        editor.publish.setText(forum ? R.string.pm_forum_hint : R.string.pm_comment_hint);
        editor.privately.setContentDescription(publish && !target.author.isEmpty()
                ? getString(R.string.pm_private_author, target.author) : getString(R.string.pm_reply_privately));
        editor.publish.setEnabled(ready);
        editor.privately.setEnabled(ready);
        editor.destination.check(draft.privateReply ? R.id.privately : R.id.publish);
        boolean publishing = publish && !draft.privateReply;
        editor.input.setHint(context ? R.string.pm_reply_text : R.string.pm_message_text);
        editor.send.setContentDescription(getString(publishing
                ? (forum ? R.string.pm_forum_reply : R.string.pm_comment_reply)
                : publish ? R.string.pm_reply_privately : R.string.pm_send));
        editor.send.setTooltipText(editor.send.getContentDescription());
        editor.attachment.setVisibility(image ? View.VISIBLE : View.GONE);
        editor.attachment.setText(draft.request != null ? R.string.pm_image_uploading : R.string.success_image);
        editor.detach.setVisibility(draft.image != null && draft.request == null ? View.VISIBLE : View.GONE);
        editor.detach.setEnabled(!sending && !modifying);
        editor.attach.setEnabled(ready);
        updateSendState();
    }

    private void showThreadActions(View anchor) {
        PopupMenu menu = new PopupMenu(requireContext(), anchor);
        Item source = target;
        if (source != null) {
            menu.getMenu().add(0, R.string.pm_delete_source, 0, R.string.pm_delete_source).setOnMenuItemClickListener(action -> {
                if (source == target) confirmRemoval(thread, source.id);
                return true;
            });
        }
        menu.getMenu().add(0, R.string.pm_delete_thread, 0, R.string.pm_delete_thread).setOnMenuItemClickListener(action -> {
            confirmRemoval(thread, 0);
            return true;
        });
        menu.show();
    }

    private void open(Item item) {
        if (!isResumed() || modifying || !current(generation)) return;
        if (!history) {
            mailbox().openHistory(item.key, PmThreadAdapter.title(requireContext(), item));
        } else if (draft != null && !draft.busy() && adapter.replyTarget(item.id) == item) {
            draft.selected = item.id;
            draft.explicitReply = true;
            renderComposer();
            View input = binding.composer.input;
            input.requestFocus();
            requireContext().getSystemService(InputMethodManager.class).showSoftInput(input, 0);
        }
    }

    private void submit() {
        if (!isResumed() || target == null || loading || modifying || draft.busy() || !current(generation)) return;
        if (draft.text.trim().isEmpty() && draft.image == null) {
            binding.composer.input.setError(getString(R.string.pm_empty_reply));
            return;
        }
        Item source = target;
        FeedPm feed = source.composer(folder, requireArguments().getString("title"), "");
        if (feed == null) return;
        if (draft.privateReply || feed.getPublicTarget().isEmpty()) {
            draft.send(account, feed, !source.reply, false);
            return;
        }
        int token = generation;
        int label = "forum".equals(feed.getPublicTarget()) ? R.string.pm_forum_reply : R.string.pm_comment_reply;
        confirmation = new MaterialAlertDialogBuilder(requireContext(),
                R.style.ThemeOverlay_DVClient_FormDialog)
                .setTitle(label).setMessage(R.string.pm_public_confirm)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(label, (dialog, which) -> {
                    if (current(token) && target == source && !modifying) draft.send(account, feed, false, true);
                }).show();
    }

    private void markRead(Item conversation) {
        if (history || conversation.unread <= 0 || !isResumed() || loading || modifying
                || !current(generation) || adapter.positionOf(conversation) < 0) return;
        int token = generation;
        modifying = true;
        render();
        new PmThreadRead(tag, account, folder, TABS[filter], conversation,
                () -> finishRead(token, true), () -> finishRead(token, false)).load("");
    }

    private void finishRead(int token, boolean success) {
        if (!current(token)) return;
        modifying = false;
        inbox.clear();
        awaitingReadCount = true;
        if (!success) Toast.makeText(requireContext(), R.string.pm_read_failed, Toast.LENGTH_LONG).show();
        // On partial failure too, fetch the authoritative per-thread and total unread counts.
        refresh();
    }

    private void confirmRemoval(String key, int messageId) {
        if (!isResumed() || loading || modifying || (draft != null && draft.busy()) || !current(generation)) return;
        int token = generation;
        confirmation = new MaterialAlertDialogBuilder(requireContext(),
                R.style.ThemeOverlay_DVClient_FormDialog_PmRemoval)
                .setMessage(messageId == 0 ? R.string.pm_remove_thread : R.string.pm_remove_message)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.pm_delete, (dialog, which) -> {
                    if (!current(token) || modifying || loading) return;
                    modifying = true;
                    render();
                    PmThreadApi.remove(tag, account, folder, key, messageId, () -> {
                        if (!current(token)) return;
                        modifying = false;
                        if (history && messageId == 0) mailbox().closeHistory();
                        else refresh();
                    }, () -> {
                        if (!current(token)) return;
                        modifying = false;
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
        inbox.detach(tag);
        PmHttpTransport.queue(requireContext()).cancelAll(tag);
        binding.rows.clearOnScrollListeners();
        binding.rows.setAdapter(null);
        binding = null;
        adapter = null;
        target = null;
        layout = null;
        super.onDestroyView();
    }
}
