/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util.feed;

import com.dimonvideo.client.Config;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

/** Checks that a saved feed can only be selected by its matching section, filters and account. */
public class FeedQueryTest {
    /** Matches existing limits and category/cid parameters while canonicalizing section aliases. */
    @Test
    public void latestRequestUsesItsSectionAndCategory() {
        FeedQuery query = query("3", 17, null, FeedQuery.LATEST, false, null, "user");
        assertEquals(Config.VUPLOADER_URL + "1&c=limit,10,all&where=17", query.url(1));
        assertEquals(Config.VUPLOADER_URL + "2&c=limit,10,all&where=17", query.url(2));
        assertEquals("vuploader", query.sectionKey());
        assertEquals(query.scopeKey(), query("vuploader", 17, "", FeedQuery.LATEST,
                false, null, "other").scopeKey());
    }

    /** Separates sections, category IDs and tab modes even when two modes use the same server URL. */
    @Test
    public void scopesIsolateSectionCategoryAndPresentation() {
        FeedQuery latest = query("10", 0, null, FeedQuery.LATEST, false, null, null);
        FeedQuery details = query("10", 0, null, FeedQuery.DETAILS, false, null, null);
        assertEquals(latest.url(1), details.url(1));
        assertNotEquals(latest.scopeKey(), details.scopeKey());
        assertNotEquals(latest.scopeKey(), query("3", 0, null, FeedQuery.LATEST,
                false, null, null).scopeKey());
        assertNotEquals(latest.scopeKey(), query("10", 4, null, FeedQuery.LATEST,
                false, null, null).scopeKey());
        assertEquals(64, latest.scopeKey().length());
        assertTrue(latest.scopeKey().matches("[a-f0-9]{64}"));
    }

    /** Encodes raw Unicode, plus signs and percent signs once on every independently generated page. */
    @Test
    public void searchIsStableAndNeverMutatesEncodedStory() {
        FeedQuery search = query("2", 9, "Кот + 50% &", FeedQuery.LATEST, false, null, null);
        String suffix = "&c=limit,10,all&story=%D0%9A%D0%BE%D1%82+%2B+50%25+%26";
        assertEquals(Config.UPLOADER_SEARCH_URL + "1" + suffix, search.url(1));
        assertEquals(Config.UPLOADER_SEARCH_URL + "2" + suffix, search.url(2));
        assertEquals(Config.UPLOADER_SEARCH_URL + "1" + suffix, search.url(1));
        assertNotEquals(search.scopeKey(), query("2", 9, "Кот", FeedQuery.LATEST,
                false, null, null).scopeKey());
    }

    /** Captures preference selections and gives equal sets equal requests regardless of insertion order. */
    @Test
    public void selectedCategoriesAreSortedAndCopied() {
        Set<String> selections = new HashSet<>(Arrays.asList("androidsoft", "androidgames"));
        FeedQuery query = query("2", 0, null, FeedQuery.LATEST, false, selections, null);
        selections.clear();
        String expected = Config.UPLOADER_URL + "1&c=limit,10,androidgames,androidsoft";
        assertEquals(expected, query.url(1));
        assertEquals(query.scopeKey(), query("2", 0, null, FeedQuery.LATEST, false,
                new HashSet<>(Arrays.asList("androidgames", "androidsoft")), null).scopeKey());
        assertNotEquals(query.scopeKey(), query("2", 0, null, FeedQuery.LATEST,
                false, Collections.singleton("androidgames"), null).scopeKey());
        assertEquals(Config.UPLOADER_URL + "1&c=limit,10,all", query("2", 0, null,
                FeedQuery.LATEST, false, Collections.emptySet(), null).url(1));
    }

    @Test
    public void savedAndroidSectionUsesUploaderForFeedAndSearch() {
        for (String legacy : Arrays.asList("11", "android")) {
            FeedQuery feed = query(legacy, 0, null, FeedQuery.LATEST, false,
                    Collections.singleton("android"), null);
            assertEquals("uploader", feed.sectionKey());
            assertEquals(Config.UPLOADER_URL + "1&c=limit,10,android", feed.url(1));
            assertEquals(Config.UPLOADER_SEARCH_URL + "1&c=limit,10,all&story=test",
                    query(legacy, 0, "test", FeedQuery.LATEST, false, null, null).url(1));
        }
    }

    @Test
    public void memberFeedsAreIsolatedFromGuestsOtherMembersAndTheSharedIndex() {
        for (String section : Arrays.asList("2", "uploader", "11", "android", "18", "new")) {
            FeedQuery guest = query(section, 0, null, FeedQuery.LATEST, false, null, "user");
            FeedQuery first = new FeedQuery(section, 0, null, FeedQuery.LATEST, false, null, "user", 41);
            FeedQuery second = new FeedQuery(section, 0, null, FeedQuery.LATEST, false, null, "user", 42);
            assertEquals(0, guest.memberId());
            assertEquals(41, first.memberId());
            assertEquals(guest.url(1), first.url(1));
            assertNotEquals(guest.scopeKey(), first.scopeKey());
            assertNotEquals(first.scopeKey(), second.scopeKey());
            assertFalse(first.isLegacyCacheEligible());
            assertFalse(first.isLatestIndexEligible());
            assertTrue(guest.isLatestIndexEligible());
            assertEquals("uploader".equals(guest.sectionKey()), guest.isLegacyCacheEligible());
        }
    }

    @Test
    public void memberScopeAlsoAppliesToSearchAndFavoritesWithoutChangingPublicFeeds() {
        for (String mode : Arrays.asList(FeedQuery.LATEST, FeedQuery.DETAILS, FeedQuery.FAVORITES)) {
            FeedQuery guest = query("2", 0, "test", mode, false, null, "user");
            FeedQuery member = new FeedQuery("2", 0, "test", mode, false, null, "user", 41);
            assertNotEquals(guest.scopeKey(), member.scopeKey());
            assertEquals(member.scopeKey(),
                    new FeedQuery("uploader", 0, "test", mode, false, null, "user", 41).scopeKey());
        }
        FeedQuery publicFeed = new FeedQuery("3", 0, null, FeedQuery.LATEST, false, null, "user", 41);
        assertEquals(0, publicFeed.memberId());
        assertEquals(query("3", 0, null, FeedQuery.LATEST, false, null, null).scopeKey(), publicFeed.scopeKey());
        assertTrue(publicFeed.isLegacyCacheEligible());
        assertTrue(publicFeed.isLatestIndexEligible());
    }

    /** Includes the moderation selector only on the detailed tab and isolates its cache. */
    @Test
    public void waitingDetailsHaveADistinctScope() {
        FeedQuery waiting = query("4", 0, null, FeedQuery.DETAILS, true, null, null);
        assertEquals(Config.NEWS_URL + "1&c=limit,10,all&st=2", waiting.url(1));
        assertNotEquals(waiting.scopeKey(), query("4", 0, null, FeedQuery.DETAILS,
                false, null, null).scopeKey());
        assertEquals(Config.NEWS_URL + "1&c=limit,10,all", query("4", 0, null,
                FeedQuery.LATEST, true, null, null).url(1));
    }

    /** Uses the existing favorites format while encoding and isolating each account name. */
    @Test
    public void favoritesAreAccountScopedAndEncodedOnce() {
        FeedQuery favorite = query("3", 2, null, FeedQuery.FAVORITES, true,
                Collections.singleton("video"), "Анна +%&");
        assertEquals(Config.VUPLOADER_URL
                + "1&fav=1&login_name=%D0%90%D0%BD%D0%BD%D0%B0+%2B%25%26",
                favorite.url(1));
        assertNotEquals(favorite.scopeKey(), query("3", 2, null, FeedQuery.FAVORITES,
                true, Collections.singleton("video"), "other").scopeKey());
        assertEquals(favorite.scopeKey(), query("3", 0, "ignored", FeedQuery.FAVORITES,
                false, null, "Анна +%&").scopeKey());
        assertNotEquals(favorite.scopeKey(), new FeedQuery("3", 0, null, FeedQuery.FAVORITES,
                false, null, "Анна +%&", 7).scopeKey());
        assertFalse(favorite.url(1).contains("&c="));
        assertFalse(favorite.url(1).contains("&st="));
    }

    /** Restricts migration from the section-only table to an unfiltered latest list. */
    @Test
    public void legacyRowsAreUnsafeForOtherQueriesAndMixedNewSection() {
        assertTrue(query("10", 0, null, FeedQuery.LATEST, false, null, null).isLegacyCacheEligible());
        assertTrue(query("10", 0, "", FeedQuery.LATEST, false,
                Collections.singleton("all"), null).isLegacyCacheEligible());
        assertFalse(query("10", 1, null, FeedQuery.LATEST, false, null, null).isLegacyCacheEligible());
        assertFalse(query("10", 0, "search", FeedQuery.LATEST, false, null, null).isLegacyCacheEligible());
        assertFalse(query("10", 0, null, FeedQuery.DETAILS, false, null, null).isLegacyCacheEligible());
        assertFalse(query("10", 0, null, FeedQuery.FAVORITES, false, null, null).isLegacyCacheEligible());
        assertFalse(query("10", 0, null, FeedQuery.LATEST, false,
                Collections.singleton("games"), null).isLegacyCacheEligible());
        assertFalse(query("18", 0, null, FeedQuery.LATEST, false, null, null).isLegacyCacheEligible());
        assertFalse(query("new", 0, null, FeedQuery.LATEST, false, null, null).isLegacyCacheEligible());
    }

    /** Builds a query with the same raw inputs passed by the production section fragment. */
    private static FeedQuery query(String section, int cid, String story, String mode,
                                   boolean waiting, Set<String> selected, String login) {
        return new FeedQuery(section, cid, story, mode, waiting, selected, login);
    }
}
