/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util.feed;

import com.dimonvideo.client.Config;
import com.dimonvideo.client.util.GetRazdelName;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Set;
import java.util.TreeSet;

/** Captures the section and filters once so requests and their stored pages share one identity. */
public final class FeedQuery {
    public static final String LATEST = "latest";
    public static final String DETAILS = "details";
    public static final String FAVORITES = "favorites";
    public static final int PAGE_SIZE = 10;
    public static final int READ_MARK_PAGES = 2;

    private final String sectionKey;
    private final String baseUrl;
    private final String story;
    private final String tabMode;
    private final String categories;
    private final String loginName;
    private final int categoryId;
    private final int memberId;
    private final boolean waiting;

    public FeedQuery(String section, int cid, String story, String tabMode, boolean waiting,
                     Set<String> selectedCategories, String loginName) {
        this(section, cid, story, tabMode, waiting, selectedCategories, loginName, 0);
    }

    /** Captures the verified account for feeds whose uploader rows depend on the session. */
    public FeedQuery(String section, int cid, String story, String tabMode, boolean waiting,
                     Set<String> selectedCategories, String loginName, int memberId) {
        if (tabMode == null) tabMode = LATEST;
        if (!LATEST.equals(tabMode) && !DETAILS.equals(tabMode) && !FAVORITES.equals(tabMode)) {
            throw new IllegalArgumentException("Unknown feed tab");
        }
        this.sectionKey = GetRazdelName.getRazdelName(section, 0);
        this.memberId = FAVORITES.equals(tabMode) || Config.UPLOADER_RAZDEL.equals(sectionKey)
                || Config.NEW_RAZDEL.equals(sectionKey)
                ? Math.max(0, memberId) : 0;
        this.story = story == null || FAVORITES.equals(tabMode) ? "" : story;
        this.tabMode = tabMode;
        this.waiting = waiting;
        this.categoryId = Math.max(0, cid);
        this.loginName = loginName == null ? "" : loginName;
        this.categories = categories(selectedCategories);
        this.baseUrl = GetRazdelName.getRazdelName(section, this.story.isEmpty() ? 2 : 1);
    }

    /** Builds a page URL without changing or re-encoding the original search text. */
    public String url(int page) {
        if (page < 1) throw new IllegalArgumentException("Feed page must be positive");
        if (isFavorites()) {
            return baseUrl + page + "&fav=1&login_name=" + encode(loginName);
        }
        String filter = !story.isEmpty() ? "&story=" + encode(story)
                : categoryId > 0 ? "&where=" + categoryId : "";
        return baseUrl + page + "&c=limit," + PAGE_SIZE + "," + categories + filter
                + (DETAILS.equals(tabMode) && waiting ? "&st=2" : "");
    }

    /** Keeps guest keys stable and isolates account-specific pages without storing credentials. */
    public String scopeKey() {
        try {
            String scope = tabMode + "\n" + url(1);
            if (memberId > 0) scope += "\nmember=" + memberId;
            byte[] hash = MessageDigest.getInstance("SHA-256")
                    .digest(scope.getBytes(StandardCharsets.UTF_8));
            StringBuilder value = new StringBuilder(hash.length * 2);
            for (byte part : hash) {
                value.append(Character.forDigit((part & 0xff) >>> 4, 16));
                value.append(Character.forDigit(part & 0x0f, 16));
            }
            return value.toString();
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    /** Returns the canonical API section used by the legacy index and read marks. */
    public String sectionKey() {
        return sectionKey;
    }

    public boolean isFavorites() {
        return FAVORITES.equals(tabMode);
    }

    /** Returns zero when this feed uses public visibility. */
    public int memberId() {
        return memberId;
    }

    /** Identifies the full-text presentation independently of translated tab captions. */
    public boolean isDetails() {
        return DETAILS.equals(tabMode);
    }

    /** Allows old rows only when their section-only index can actually identify the requested list. */
    public boolean isLegacyCacheEligible() {
        return memberId == 0 && LATEST.equals(tabMode) && categoryId == 0 && story.isEmpty()
                && "all".equals(categories) && !"new".equals(sectionKey);
    }

    /** Keeps filtered latest items available to read marking without indexing synthetic search results. */
    public boolean isLatestIndexEligible() {
        return memberId == 0 && LATEST.equals(tabMode) && story.isEmpty();
    }

    /** Normalizes missing selections and fixes iteration order before creating a cache identity. */
    private static String categories(Set<String> selectedCategories) {
        TreeSet<String> sorted = new TreeSet<>();
        if (selectedCategories != null) {
            for (String category : selectedCategories) {
                if (category != null && !category.isEmpty()) sorted.add(category);
            }
        }
        if (sorted.isEmpty()) return "all";
        StringBuilder result = new StringBuilder();
        for (String category : sorted) {
            if (result.length() > 0) result.append(',');
            result.append(encode(category));
        }
        return result.toString();
    }

    /** Encodes one raw query value using the API's UTF-8 form encoding. */
    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException exception) {
            throw new IllegalStateException("UTF-8 is unavailable", exception);
        }
    }
}
