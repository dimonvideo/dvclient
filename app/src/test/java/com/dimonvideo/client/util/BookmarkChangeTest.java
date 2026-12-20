/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import com.dimonvideo.client.Config;
import com.dimonvideo.client.util.feed.FeedQuery;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class BookmarkChangeTest {
    @Test
    public void forumListsUseDifferentIdsAndEncodeTheLoginOnce() {
        String suffix = "2&fav=1&login_name=%D0%AF+%2B%26%25";
        assertEquals(Config.FORUM_FEED_URL + suffix, BookmarkChange.forumUrl("forum", 2, "Я +&%"));
        assertEquals(Config.FORUM_POSTS_URL + suffix, BookmarkChange.forumUrl("posts", 2, "Я +&%"));
        BookmarkChange reply = new BookmarkChange("Я", "posts", 12, false);
        assertFalse(reply.matches("Я", "forum"));
        assertFalse(reply.matches("Другой", "posts"));
        assertTrue(reply.matches("Я", "posts"));
    }

    @Test
    public void siteAndFeedNamesReferToTheSameBookmark() {
        BookmarkChange news = new BookmarkChange("Я", "news", 12, true);
        assertTrue(news.matches("Я", "comments"));
        assertTrue(news.matches("Я", "main"));
        assertFalse(news.matches("Я", "usernews"));
        assertTrue(new BookmarkChange("Я", "book", 12, false).matches("Я", "books"));
    }

    @Test
    public void oldAndroidSettingsReadUploaderBookmarks() {
        for (String legacy : new String[]{"android", "11"}) {
            FeedQuery query = new FeedQuery(legacy, 0, null, FeedQuery.FAVORITES, false, null, "User");
            assertTrue(query.isFavorites());
            assertEquals("uploader", query.sectionKey());
            assertEquals(Config.UPLOADER_URL + "1&fav=1&login_name=User", query.url(1));
        }
    }
}
