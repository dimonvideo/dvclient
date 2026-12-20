/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.forum;

import android.annotation.SuppressLint;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ProgressBar;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.DefaultItemAnimator;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout;

import com.android.volley.toolbox.JsonArrayRequest;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.MainActivity;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.AdapterForum;
import com.dimonvideo.client.adater.AdapterForumPosts;
import com.dimonvideo.client.databinding.FragmentHomeBinding;
import com.dimonvideo.client.model.FeedForum;
import com.dimonvideo.client.util.AppController;
import com.dimonvideo.client.util.BookmarkChange;
import com.dimonvideo.client.util.MessageEvent;
import com.dimonvideo.client.util.NetworkUtils;
import com.dimonvideo.client.util.auth.SiteSession;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import org.greenrobot.eventbus.EventBus;
import org.greenrobot.eventbus.Subscribe;
import org.greenrobot.eventbus.ThreadMode;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

public class ForumFragmentTopics extends Fragment {

    private List<FeedForum> listFeed;
    private RecyclerView recyclerView;
    private RecyclerView.Adapter<?> adapter;
    private String bookmarkSection;
    private String owner;
    private int ownerId;
    private JsonArrayRequest activeRequest;
    private boolean endReached;

    /** Выбор вкладки закладок не зависит от языка интерфейса. */
    static ForumFragmentTopics bookmarks(String section) {
        Bundle args = new Bundle();
        args.putString("bookmarkSection", section);
        ForumFragmentTopics fragment = new ForumFragmentTopics();
        fragment.setArguments(args);
        return fragment;
    }

    private int requestCount = 1;
    private ProgressBar progressBar, ProgressBarBottom;
    private String story = null;
    private String tab_title;
    private int id = 0;
    private SwipeRefreshLayout swipLayout;
    private FragmentHomeBinding binding;
    private AppController controller;
    private final SharedPreferences.OnSharedPreferenceChangeListener accountListener = (prefs, key) -> {
        if (binding == null || !SiteSession.isSessionKey(key)) return;
        // Wait for SiteSession to invalidate requests made with the old credentials.
        binding.getRoot().post(() -> {
            if (binding == null) return;
            boolean changed = updateOwner();
            if (bookmarkSection != null && isResumed()
                    && (changed || (activeRequest != null && activeRequest.isCanceled()))) refresh();
        });
    };

    public ForumFragmentTopics() {
        // Required empty public constructor
    }

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {

        binding = FragmentHomeBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }


    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        Toolbar toolbar = MainActivity.binding.appBarMain.toolbar;

        controller = AppController.getInstance();

        if (this.getArguments() != null) {
            tab_title = getArguments().getString("tab");
            bookmarkSection = getArguments().getString("bookmarkSection");
            id = getArguments().getInt(Config.TAG_ID);
            story = (String) getArguments().getSerializable(Config.TAG_STORY);
            String f_name = getArguments().getString(Config.TAG_CATEGORY);
            if ((story == null) && (!(f_name != null && f_name.matches("\\d+(?:\\.\\d+)?")))) toolbar.setSubtitle(f_name);
            if (story != null) toolbar.setSubtitle(story);
        } else NetworkUtils.loadAvatar(requireContext(), toolbar);


        EventBus.getDefault().postSticky(new MessageEvent("8", story, null, null, null, null));


        listFeed = new ArrayList<>();

        progressBar = binding.progressbar;
        progressBar.setVisibility(View.VISIBLE);
        ProgressBarBottom = binding.ProgressBarBottom;
        ProgressBarBottom.setVisibility(View.GONE);
        requestCount = 1;
        endReached = false;
        adapter = BookmarkChange.POSTS.equals(bookmarkSection)
                ? new AdapterForumPosts(listFeed, null) : new AdapterForum(listFeed, requireContext());


        recyclerView = binding.recyclerView;

        RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(getContext());
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setDrawingCacheQuality(View.DRAWING_CACHE_QUALITY_HIGH);
        recyclerView.setItemAnimator(new DefaultItemAnimator());
        recyclerView.setItemViewCacheSize(10);
        recyclerView.setAdapter(adapter);
        controller.getSharedPreferences().registerOnSharedPreferenceChangeListener(accountListener);
        updateOwner();
        if (bookmarkSection == null) getData();


        // показ кнопки наверх
        FloatingActionButton fab = binding.fabTop;
        boolean is_top = controller.isOnTop();
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) { // down
                    fab.postDelayed(() -> fab.setVisibility(View.GONE), 6000);
                } else if (dy < 0) { // up
                    fab.setVisibility(View.VISIBLE);
                    if (!is_top) fab.setVisibility(View.GONE);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);

                // подгрузка ленты
                if (isLastItemDisplaying(recyclerView)) {
                    getData();
                }
            }
        });
        fab.setOnClickListener(views -> {
            recyclerView.post(() -> recyclerView.smoothScrollToPosition(0));
        });

        // обновление
        swipLayout = binding.swipeLayout;
        swipLayout.setOnRefreshListener(() -> {
            refresh();
            swipLayout.setRefreshing(false);
        });
    }


    @Override
    public void onResume() {
        super.onResume();
        updateOwner();
        if (bookmarkSection != null) refresh();
    }

    @SuppressLint("NotifyDataSetChanged")
    private boolean updateOwner() {
        int memberId = controller.siteSession().memberId();
        String login = memberId > 0 ? controller.userName("") : "";
        if (memberId == ownerId && login.equals(owner)) return false;
        ownerId = memberId;
        owner = login;
        if (bookmarkSection != null) {
            resetPaging();
            listFeed.clear();
            adapter.notifyDataSetChanged();
            progressBar.setVisibility(View.GONE);
            ProgressBarBottom.setVisibility(View.GONE);
        } else {
            for (int i = 0; i < listFeed.size(); i++) {
                if (listFeed.get(i).getFav() == 1) {
                    listFeed.get(i).setFav(0);
                    adapter.notifyItemChanged(i);
                }
            }
        }
        return true;
    }

    /** После записи перечитываем закладки с первой страницы, поскольку позиции остальных строк изменились. */
    @Subscribe(threadMode = ThreadMode.MAIN)
    public void onBookmarkChanged(BookmarkChange change) {
        if (binding == null || ownerId == 0 || ownerId != controller.siteSession().memberId()
                || !owner.equals(controller.userName(""))) return;
        if (bookmarkSection == null) {
            if (!change.matches(owner, BookmarkChange.TOPICS)) return;
            for (int i = 0; i < listFeed.size(); i++) {
                if (listFeed.get(i).getId() == change.id) {
                    listFeed.get(i).setFav(change.added ? 1 : 0);
                    adapter.notifyItemChanged(i);
                }
            }
            return;
        }
        if (!change.matches(owner, bookmarkSection)) return;
        if (!change.added) {
            for (int i = 0; i < listFeed.size(); i++) {
                if (listFeed.get(i).getId() == change.id) {
                    listFeed.remove(i);
                    adapter.notifyItemRemoved(i);
                    break;
                }
            }
        }
        if (isResumed()) refresh();
    }

    private void refresh() {
        resetPaging();
        getData();
    }

    private void resetPaging() {
        if (activeRequest != null) activeRequest.cancel();
        activeRequest = null;
        requestCount = 1;
        endReached = false;
    }

    // запрос к серверу апи
    @SuppressLint("NotifyDataSetChanged")
    private JsonArrayRequest getDataFromServer(int requestCount) {

        String s_url = id > 0 ? "&id=" + id
                : TextUtils.isEmpty(story) ? "" : "&story=" + Uri.encode(story);
        String url_final = Config.FORUM_FEED_URL + requestCount + s_url;
        if ((tab_title != null) && (tab_title.equalsIgnoreCase(requireContext().getString(R.string.tab_details)))) {
            url_final = Config.FORUM_FEED_NO_POSTS_URL + requestCount + s_url;
        }
        if (bookmarkSection != null) {
            url_final = BookmarkChange.forumUrl(bookmarkSection, requestCount, owner);
        }
        return controller.siteSession().read(url_final,
                response -> {
                    activeRequest = null;
                    if (bookmarkSection != null && updateOwner()) {
                        refresh();
                        return;
                    }
                    this.requestCount = requestCount + 1;
                    endReached = response.length() == 0;
                    progressBar.setVisibility(View.GONE);
                    ProgressBarBottom.setVisibility(View.GONE);
                    if (requestCount == 1) {
                        listFeed.clear();
                        recyclerView.post(() -> recyclerView.scrollToPosition(0));
                    }
                    for (int i = 0; i < response.length(); i++) {
                        FeedForum jsonFeed = new FeedForum();
                        JSONObject json;
                        try {
                            json = response.getJSONObject(i);
                            if (bookmarkSection != null && json.optInt(Config.TAG_FAV) != 1) continue;
                            if (BookmarkChange.POSTS.equals(bookmarkSection)) {
                                jsonFeed.setImageUrl(json.getString(Config.TAG_IMAGE_URL));
                                jsonFeed.setTopic_id(json.getInt(Config.TAG_TOPIC_ID));
                                jsonFeed.setNewtopic(json.getInt(Config.TAG_NEW_TOPIC));
                                jsonFeed.setMin(json.getInt(Config.TAG_MIN));
                            }
                            jsonFeed.setId(json.getInt(Config.TAG_ID));
                            jsonFeed.setLast_poster_name(json.getString(Config.TAG_LAST_POSTER_NAME));
                            jsonFeed.setUser(json.getString(Config.TAG_USER));
                            jsonFeed.setTitle(json.getString(Config.TAG_TITLE));
                            jsonFeed.setText(json.getString(Config.TAG_TEXT));
                            jsonFeed.setCategory(json.getString(Config.TAG_CATEGORY));
                            jsonFeed.setDate(json.getString(Config.TAG_DATE));
                            jsonFeed.setState(json.getString(Config.TAG_STATE));
                            jsonFeed.setPinned(json.getString(Config.TAG_PINNED));
                            jsonFeed.setComments(json.getInt(Config.TAG_COMMENTS));
                            jsonFeed.setTime(json.getLong(Config.TAG_TIME));
                            jsonFeed.setFav(json.optInt(Config.TAG_FAV));
                            jsonFeed.setHits(json.getInt(Config.TAG_HITS));
                        } catch (JSONException ignored) {
                            continue;
                        }
                        listFeed.add(jsonFeed);
                    }
                    adapter.notifyDataSetChanged();
                },
                error -> {
                    activeRequest = null;
                    progressBar.setVisibility(View.GONE);
                    ProgressBarBottom.setVisibility(View.GONE);
                });
    }

    // получение данных и увеличение номера страницы
    private void getData() {
        if (bookmarkSection != null) {
            updateOwner();
            if (ownerId == 0 || owner.trim().isEmpty()) return;
        }
        if (activeRequest != null || endReached) return;
        ProgressBarBottom.setVisibility(View.VISIBLE);
        activeRequest = getDataFromServer(requestCount);
        controller.addToRequestQueue(activeRequest);
    }

    // опредление последнего элемента
    private boolean isLastItemDisplaying(RecyclerView recyclerView) {
        if (Objects.requireNonNull(recyclerView.getAdapter()).getItemCount() != 0) {
            int lastVisibleItemPosition = ((LinearLayoutManager) Objects.requireNonNull(recyclerView.getLayoutManager())).findLastCompletelyVisibleItemPosition();
            return lastVisibleItemPosition != RecyclerView.NO_POSITION && lastVisibleItemPosition == recyclerView.getAdapter().getItemCount() - 1;
        }
        return false;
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
    public void onDetach() {
        super.onDetach();
    }

    @Override
    public void onDestroyView() {
        controller.getSharedPreferences().unregisterOnSharedPreferenceChangeListener(accountListener);
        if (activeRequest != null) activeRequest.cancel();
        activeRequest = null;
        recyclerView.setAdapter(null);
        binding = null;
        super.onDestroyView();
    }
}
