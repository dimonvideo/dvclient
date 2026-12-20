/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import com.dimonvideo.client.Config;

/** Подтверждённое сервером изменение одной закладки аккаунта. */
public final class BookmarkChange {
    public static final String TOPICS = "forum";
    public static final String POSTS = "posts";
    public final String login;
    public final String section;
    public final int id;
    public final boolean added;

    public BookmarkChange(String login, String section, int id, boolean added) {
        this.login = login;
        this.section = section;
        this.id = id;
        this.added = added;
    }

    /** Сопоставляет адрес API и имя раздела в общей ленте с учётом пользователя. */
    public boolean matches(String owner, String key) {
        return login.equals(owner) && canonical(section).equals(canonical(key));
    }

    private static String canonical(String section) {
        if ("book".equals(section)) return "books";
        if ("comments".equals(section) || "main".equals(section)) return "news";
        return section;
    }

    /** Собирает запрос закладок без условий поиска и фильтра обычной вкладки форума. */
    public static String forumUrl(String section, int page, String login) {
        String base;
        if (TOPICS.equals(section)) base = Config.FORUM_FEED_URL;
        else if (POSTS.equals(section)) base = Config.FORUM_POSTS_URL;
        else throw new IllegalArgumentException("Неизвестный раздел форума");
        try {
            return base + page + "&fav=1&login_name=" + URLEncoder.encode(login, StandardCharsets.UTF_8.name());
        } catch (UnsupportedEncodingException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
