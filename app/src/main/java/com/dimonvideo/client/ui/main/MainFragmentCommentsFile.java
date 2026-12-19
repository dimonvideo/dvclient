/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.ui.main;

import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.Handler;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.ProgressBar;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.recyclerview.widget.DividerItemDecoration;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.SimpleItemAnimator;

import com.dimonvideo.client.Config;
import com.dimonvideo.client.R;
import com.dimonvideo.client.adater.DiscussionFooter;
import com.dimonvideo.client.databinding.CommentsListBinding;
import com.dimonvideo.client.ui.DiscussionComposer;
import com.dimonvideo.client.util.AppController;
import com.google.android.material.bottomsheet.BottomSheetDialogFragment;
import com.google.android.material.floatingactionbutton.FloatingActionButton;

import java.util.Objects;

public class MainFragmentCommentsFile extends BottomSheetDialogFragment {
    private CommentList comments;
    private String comm_url;
    private String file_title;
    private String razdel, lid;
    private int requestCount = 1;
    private ProgressBar progressBar;
    private CommentsListBinding binding;
    private RecyclerView recyclerView;
    private AppController controller;

    public MainFragmentCommentsFile(){
        // Required empty public constructor
    }

    public View onCreateView(@NonNull LayoutInflater inflater,
                             ViewGroup container, Bundle savedInstanceState) {
        binding = CommentsListBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {

        controller = AppController.getInstance();

        if (this.getArguments() != null) {
            file_title = getArguments().getString(Config.TAG_TITLE);
            comm_url = getArguments().getString(Config.TAG_LINK);
            razdel = getArguments().getString(Config.TAG_RAZDEL);
            lid = getArguments().getString(Config.TAG_ID);
        }

        recyclerView = binding.recyclerView;

        progressBar = binding.progressbar;
        progressBar.setVisibility(View.VISIBLE);
        binding.ProgressBarBottom.setVisibility(View.GONE);
        TextView title = binding.title;
        if (file_title != null) title.setText(file_title);
        ImageView search_icon = binding.searchIcon;
        search_icon.setVisibility(View.GONE);

        // разделитель позиций
        DividerItemDecoration horizontalDecoration = new DividerItemDecoration(recyclerView.getContext(), DividerItemDecoration.VERTICAL);
        Drawable horizontalDivider = ContextCompat.getDrawable(requireContext(), R.drawable.divider);
        assert horizontalDivider != null;
        horizontalDecoration.setDrawable(horizontalDivider);
        recyclerView.addItemDecoration(horizontalDecoration);
        RecyclerView.LayoutManager layoutManager = new LinearLayoutManager(requireContext());
        recyclerView.setLayoutManager(layoutManager);
        recyclerView.setDrawingCacheEnabled(true);
        recyclerView.setDrawingCacheQuality(View.DRAWING_CACHE_QUALITY_HIGH);
        recyclerView.setItemViewCacheSize(10);
        ((SimpleItemAnimator) Objects.requireNonNull(recyclerView.getItemAnimator())).setSupportsChangeAnimations(false);
        DiscussionComposer composer = razdel == null ? null
                : DiscussionComposer.attach(this, binding, lid, razdel, this::reload);
        comments = new CommentList(recyclerView, binding.emptyView, file_title,
                new DiscussionFooter(R.string.discussion_empty, composer != null),
                composer == null ? null : item -> composer.replyTo(item.getUser(), item.getText()), composer != null);
        reload();

        // показ кнопки наверх
        FloatingActionButton fab = binding.fabTop;
        boolean is_top = controller.isOnTop();
        recyclerView.addOnScrollListener(new RecyclerView.OnScrollListener() {
            @Override
            public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
                if (dy > 0) { // down
                    new Handler().postDelayed(() -> fab.setVisibility(View.GONE), 6000);
                } else if (dy < 0) { // up
                    fab.setVisibility(View.VISIBLE);
                    if (!is_top) fab.setVisibility(View.GONE);
                }
            }

            @Override
            public void onScrollStateChanged(@NonNull RecyclerView recyclerView, int newState) {
                super.onScrollStateChanged(recyclerView, newState);

                // подгрузка ленты
                if (comments.canLoadMore() && isLastItemDisplaying(recyclerView)) {
                    getData();
                }
            }
        });
        fab.setOnClickListener(views -> {
            recyclerView.post(() -> recyclerView.smoothScrollToPosition(0));
        });

        ImageView imageDismiss = binding.dismiss;
        imageDismiss.setOnClickListener(v -> {
            dismiss();
        });
    }

    private void reload() {
        requestCount = 1;
        getData();
    }

    private void getData() {
        progressBar.setVisibility(View.VISIBLE);
        int page = requestCount++;
        comments.load(comm_url + page, page == 1, () -> progressBar.setVisibility(View.GONE));
    }

    // определение последнего элемента
    private boolean isLastItemDisplaying(RecyclerView recyclerView) {
        if (Objects.requireNonNull(recyclerView.getAdapter()).getItemCount() != 0) {
            int lastVisibleItemPosition = ((LinearLayoutManager) Objects.requireNonNull(recyclerView.getLayoutManager())).findLastCompletelyVisibleItemPosition();
            return lastVisibleItemPosition != RecyclerView.NO_POSITION && lastVisibleItemPosition == recyclerView.getAdapter().getItemCount() - 1;
        }
        return false;
    }

    @Override
    public void onDestroyView() {
        comments.close();
        comments = null;
        binding = null;
        super.onDestroyView();
    }

}
