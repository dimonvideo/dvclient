/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import android.app.Application;
import android.content.SharedPreferences;
import android.os.SystemClock;
import android.util.Log;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.preference.PreferenceManager;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.RequestQueue;
import com.android.volley.toolbox.Volley;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.db.AppDatabase;
import com.dimonvideo.client.ui.pm.PmInbox;
import com.dimonvideo.client.util.auth.SiteSession;
import com.dimonvideo.client.util.pm.PmDeletionQueue;
import com.dimonvideo.client.util.pm.PmHttpTransport;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class AppController extends Application {

    private static AppController sInstance;
    private RequestQueue mRequestQueue;
    private PmInbox pmInbox;
    private SiteSession siteSession;
    private static SharedPreferences sharedPrefs;
    public static final String TAG = AppController.class.getSimpleName();
    private static final int FEED_CLEANUP_BATCH_SIZE = 256;
    /** Экземпляр базы данных приложения */
    private AppDatabase db;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private boolean feedCleanupScheduled;
    private long nextFeedCleanupAt;

    /** Initializes local services and recovers durable private-message deletion work. */
    @Override
    public void onCreate() {
        super.onCreate();
        sInstance = this;

        migrateSectionPreferences();
        applyTheme();
        PmDeletionQueue.resume(this);
    }

    public RequestQueue getRequestQueueV() {

        if (mRequestQueue == null) {
            mRequestQueue = Volley.newRequestQueue(this);
            mRequestQueue.getCache().clear();
        }

        return mRequestQueue;
    }

    @androidx.annotation.MainThread
    public PmInbox pmInbox() {
        if (pmInbox == null) pmInbox = new PmInbox(this);
        return pmInbox;
    }

    @androidx.annotation.MainThread
    public void invalidatePmInbox() {
        if (pmInbox != null) pmInbox.clear();
    }

    @androidx.annotation.MainThread
    public SiteSession siteSession() {
        if (siteSession == null) {
            siteSession = new SiteSession(getSharedPreferences(), request -> PmHttpTransport.queue(this).add(request));
        }
        return siteSession;
    }

    public <T> void addToRequestQueue(Request<T> req) {
        if (req instanceof ButtonsActions.BookmarkRequest) {
            PmHttpTransport.queue(this).add(req);
            return;
        }
        if (req instanceof SiteSession.MemberRead) {
            siteSession().enqueue((SiteSession.MemberRead) req);
            return;
        }
        req.setTag(Config.TAG);
        req.setRetryPolicy(new DefaultRetryPolicy(
                6000,
                3,
                DefaultRetryPolicy.DEFAULT_BACKOFF_MULT));

        req.setShouldCache(false);
        getRequestQueueV().add(req);
    }

    /**
     * Получить экземпляр базы данных приложения.
     * @return Экземпляр AppDatabase
     */
    public synchronized AppDatabase getDatabase() {
        if (db == null) {
            db = AppDatabase.getInstance(this);
            Log.w(Config.TAG, "Database initialized in getDatabase");
        }
        return db;
    }

    /** Returns the single application queue that orders feed reads and writes. */
    public ExecutorService getExecutor() {
        return executor;
    }

    /** Schedules maintenance at most daily while the application is in use. */
    public synchronized void scheduleFeedCacheCleanup() {
        ExecutorService worker = getExecutor();
        if (feedCleanupScheduled || SystemClock.elapsedRealtime() < nextFeedCleanupAt || worker.isShutdown()) {
            return;
        }
        feedCleanupScheduled = true;
        long cutoff = AppDatabase.feedCutoffSeconds();
        worker.execute(() -> pruneFeedCache(cutoff, true));
    }

    /** Yields the queue between batches so a large cache cannot block later feed work for the entire sweep. */
    private void pruneFeedCache(long cutoff, boolean firstBatch) {
        try {
            AppDatabase database = getDatabase();
            if (firstBatch) database.feedPageDao().deleteExpiredScopes(TimeUnit.SECONDS.toMillis(cutoff));
            int articles = database.feedDao().deleteExpired(cutoff, FEED_CLEANUP_BATCH_SIZE);
            int marks = database.readMarkDao().deleteExpired(cutoff, FEED_CLEANUP_BATCH_SIZE);
            if (articles == FEED_CLEANUP_BATCH_SIZE || marks == FEED_CLEANUP_BATCH_SIZE) {
                getExecutor().execute(() -> pruneFeedCache(cutoff, false));
                return;
            }
            finishFeedCacheCleanup(TimeUnit.DAYS.toMillis(1));
        } catch (RuntimeException error) {
            Log.w(TAG, "Feed cache cleanup failed", error);
            finishFeedCacheCleanup(TimeUnit.MINUTES.toMillis(5));
        }
    }

    private synchronized void finishFeedCacheCleanup(long delayMillis) {
        nextFeedCleanupAt = SystemClock.elapsedRealtime() + delayMillis;
        feedCleanupScheduled = false;
    }

    private synchronized void closeDatabase() {
        if (db != null && db.isOpen()) {
            db.close();
            Log.d(TAG, "Database closed");
            db = null; // Устанавливаем в null, чтобы избежать дальнейших обращений
        }
    }

    /**
     * Применить выбранную пользователем тему приложения (тёмная/светлая/системная).
     */
    public void applyTheme() {
        try {
            String darkMode = isDark();
            Log.d(Config.TAG, "Applying theme: " + darkMode);
            switch (darkMode) {
                case "yes":
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_YES);
                    break;
                case "no":
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_NO);
                    break;
                case "system":
                default:
                    AppCompatDelegate.setDefaultNightMode(AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM);
                    break;
            }
        } catch (Exception ignored) {}

    }

    // Получение всех настроек
    public Map<String, Object> getAllPreferences() {
        return new HashMap<>(getSharedPreferences().getAll());
    }

    /**
     * Получить глобальный экземпляр AppController.
     * @return Экземпляр AppController
     */
    public static synchronized AppController getInstance() {
        return sInstance;
    }

    /**
     * Получить объект SharedPreferences для хранения настроек приложения.
     * @return Экземпляр SharedPreferences
     */
    public SharedPreferences getSharedPreferences() {
        if (sharedPrefs == null) {
            sharedPrefs = PreferenceManager.getDefaultSharedPreferences(getApplicationContext());
        }
        return sharedPrefs;
    }

    /** Also runs after importing a backup created before the sections were merged. */
    void migrateSectionPreferences() {
        SharedPreferences prefs = getSharedPreferences();
        boolean oldStart = GetRazdelName.isLegacyAndroid(mainRazdel());
        if (!oldStart && !prefs.contains("dvc_android") && !prefs.contains("dvc_android_cat")) return;

        SharedPreferences.Editor editor = prefs.edit().remove("dvc_android").remove("dvc_android_cat");
        if (oldStart) editor.putString("dvc_main_razdel", "2");
        editor.apply();
    }

    /** Saves a preference without exposing credential or message values to logs. */
    public void putPreference(String key, Object value) {
        SharedPreferences.Editor editor = getSharedPreferences().edit();
        Log.d("AppController", "Saving preference: key=" + key);
        if (value.toString().contains("[")) {
            String[] clear = value.toString().replaceAll("[^A-Za-z0-9,]","").split(",");
            editor.putStringSet(key, Set.of(clear));
        } else if (value instanceof String) {
            editor.putString(key, (String) value);
        } else if (value instanceof Boolean) {
            editor.putBoolean(key, (Boolean) value);
        } else if (value instanceof Integer) {
            editor.putInt(key, (Integer) value);
        } else if (value instanceof Float) {
            editor.putFloat(key, (Float) value);
        } else if (value instanceof Long) {
            editor.putLong(key, (Long) value);
        }
        editor.apply();
    }

    // ===================================== preferences ========================================================= //
    public String isDark() {
        return getSharedPreferences().getString("dvc_theme_new", "yes");
    }

    public String mainRazdel() {
        return getSharedPreferences().getString("dvc_main_razdel", "10");
    }

    public String imageUrl() {
        return getSharedPreferences().getString("auth_foto", Config.WRITE_URL + "/images/noavatar.png");
    }

    public String userPassword() {
        return getSharedPreferences().getString("dvc_password", "null");
    }

    public String userName(String default_name) {
        return getSharedPreferences().getString("dvc_login", default_name);
    }

    public String isPm() {
        return getSharedPreferences().getString("dvc_pm", "off");
    }

    public String isRang() {
        return getSharedPreferences().getString("auth_rang", "---");
    }

    public String isLastDate() {
        return getSharedPreferences().getString("auth_last", "---");
    }

    public String isReputation() {
        return getSharedPreferences().getString("auth_rep", "0");
    }

    public String isRegDate() {
        return getSharedPreferences().getString("auth_reg", "0");
    }

    public String isRating() {
        return getSharedPreferences().getString("auth_rat", "0");
    }

    public String isPosts() {
        return getSharedPreferences().getString("auth_posts", "0");
    }

    public String isToken() {
        return getSharedPreferences().getString("current_token", "null");
    }

    public int isAuth() {
        return getSharedPreferences().getInt("auth_state", 0);
    }

    public int isUserId() {
        return getSharedPreferences().getInt("user_id", 0);
    }
    public int isUserGroup() {
        return getSharedPreferences().getInt("user_group", 4);
    }

    public int isPmUnread() {
        return getSharedPreferences().getInt("pm_unread", 0);
    }

    public int isVersionCode() {
        return getSharedPreferences().getInt("last_version_code", 1);
    }

    public boolean isUploader() {
        return getSharedPreferences().getBoolean("dvc_uploader", true);
    }

    public boolean isNewFiles() {
        return getSharedPreferences().getBoolean("dvc_new_files", false);
    }

    public boolean isVuploader() {
        return getSharedPreferences().getBoolean("dvc_vuploader", true);
    }

    public boolean isUsernews() {
        return getSharedPreferences().getBoolean("dvc_news", true);
    }

    public boolean isGallery() {
        return getSharedPreferences().getBoolean("dvc_gallery", true);
    }

    public boolean isMuzon() {
        return getSharedPreferences().getBoolean("dvc_muzon", true);
    }

    public boolean isBooks() {
        return getSharedPreferences().getBoolean("dvc_books", false);
    }

    public boolean isArticles() {
        return getSharedPreferences().getBoolean("dvc_articles", true);
    }

    public boolean isForum() {
        return getSharedPreferences().getBoolean("dvc_forum", true);
    }

    public boolean isTracker() {
        return getSharedPreferences().getBoolean("dvc_tracker", false);
    }

    public boolean isBlog() {
        return getSharedPreferences().getBoolean("dvc_blog", true);
    }

    public boolean isSuploader() {
        return getSharedPreferences().getBoolean("dvc_suploader", false);
    }

    public boolean isDevice() {
        return getSharedPreferences().getBoolean("dvc_device", false);
    }

    public boolean isAspectRatio() {
        return getSharedPreferences().getBoolean("dvc_vuploader_aspect", false);
    }

    public boolean isExternalPlayer() {
        return getSharedPreferences().getBoolean("dvc_external_video", false);
    }

    public boolean isDVGET() {
        return getSharedPreferences().getBoolean("dvc_dvget", false);
    }

    public boolean isIDM() {
        return getSharedPreferences().getBoolean("dvc_idm", false);
    }

    public boolean isPmNotify() {
        return getSharedPreferences().getBoolean("dvc_pm_notify", false);
    }

    public boolean isOpenLinks() {
        return getSharedPreferences().getBoolean("dvc_open_link", false);
    }

    public boolean isOnTop() {
        return getSharedPreferences().getBoolean("dvc_ontop", true);
    }

    public boolean isOnTopMark() {
        return getSharedPreferences().getBoolean("dvc_ontop_mark", false);
    }

    public boolean isVuploaderPlayListtext() {
        return getSharedPreferences().getBoolean("dvc_vuploader_play_listtext", false);
    }

    public boolean isVuploaderPlay() {
        return getSharedPreferences().getBoolean("dvc_vuploader_play", true);
    }

    public boolean isMuzonPlay() {
        return getSharedPreferences().getBoolean("dvc_muzon_play", true);
    }

    public boolean isShareBtn() {
        return getSharedPreferences().getBoolean("dvc_btn_share", false);
    }

    public boolean isTabsInline() {
        return getSharedPreferences().getBoolean("dvc_tab_inline", false);
    }

    public boolean isTopicsNoPosts() {
        return getSharedPreferences().getBoolean("dvc_tab_topics_no_posts", false);
    }

    public boolean isTabFavor() {
        return getSharedPreferences().getBoolean("dvc_favor", false);
    }

    public boolean isTabIcons() {
        return getSharedPreferences().getBoolean("dvc_tab_icons", true);
    }

    public boolean isMore() {
        return getSharedPreferences().getBoolean("dvc_more", false);
    }
    public boolean isMoreOdob() {
        return getSharedPreferences().getBoolean("dvc_more_odob", false);
    }

    public boolean isCommentTab() {
        return getSharedPreferences().getBoolean("dvc_comment", false);
    }

    public boolean isPmOutbox() {
        return getSharedPreferences().getBoolean("dvc_pm_outbox", true);
    }

    public boolean isPmThreads() {
        return getSharedPreferences().getBoolean("dvc_pm_threads", true);
    }

    public boolean isPmThreadTabs() {
        return getSharedPreferences().getBoolean("dvc_pm_thread_tabs", true);
    }

    public boolean isPmArchive() {
        return getSharedPreferences().getBoolean("dvc_pm_arc", false);
    }

    public boolean isAddFile() {
        return getSharedPreferences().getBoolean("dvc_add_file", true);
    }
    public boolean isOpros() {
        return getSharedPreferences().getBoolean("dvc_add_vote", true);
    }

    /** Базовый размер текста для классического списка и бесед в sp. */
    public float pmFontSize() {
        String size = isFontSize();
        if ("smallest".equals(size)) return 12;
        if ("small".equals(size)) return 13;
        if ("large".equals(size)) return 16;
        if ("largest".equals(size)) return 20;
        return 14;
    }

    /**
     * Получить выбранный размер шрифта.
     * @return Строка с размером ("normal", "small", "large" и т.д.)
     */
    public String isFontSize() {
        return getSharedPreferences().getString("font_size", "normal");
    }

    // =============================================== put preferences ================================================================== //


    public void putThemeLight() {
        getSharedPreferences().edit().putString("dvc_theme_new", "no").apply();
    }

    public void putThemeDark() {
        getSharedPreferences().edit().putString("dvc_theme_new", "yes").apply();
    }

    public void putToken(String token) {
        getSharedPreferences().edit().putString("current_token", token).apply();
    }

    public void putImage(String image) {
        getSharedPreferences().edit().putString("auth_foto", image).apply();
    }

    public void putRang(String status) {
        getSharedPreferences().edit().putString("auth_rang", status).apply();
    }

    public void putLastDate(String lastdate) {
        getSharedPreferences().edit().putString("auth_last", lastdate).apply();
    }

    public void putReputation(String rep) {
        getSharedPreferences().edit().putString("auth_rep", rep).apply();
    }

    public void putRegDate(String reg) {
        getSharedPreferences().edit().putString("auth_reg", reg).apply();
    }

    public void putRating(String rat) {
        getSharedPreferences().edit().putString("auth_rat", rat).apply();
    }

    public void putPosts(String posts) {
        getSharedPreferences().edit().putString("auth_posts", posts).apply();
    }

    public void putVersionCode(int versionCode) {
        getSharedPreferences().edit().putInt("last_version_code", versionCode).apply();
    }

    public void putAuthState(int state) {
        getSharedPreferences().edit().putInt("auth_state", state).apply();
    }

    public void putUserId(int uid) {
        getSharedPreferences().edit().putInt("user_id", uid).apply();
    }

    public void putUserGroup(int user_group) {
        getSharedPreferences().edit().putInt("user_group", user_group).apply();
    }

    public void putPmUnread(int pm_unread) {
        getSharedPreferences().edit().putInt("pm_unread", pm_unread).apply();
    }

    /** Stops the queue before closing its database. */
    @Override
    public void onTerminate() {
        super.onTerminate();
        synchronized (this) {
            executor.shutdown();
        }
        try {
            if (executor.awaitTermination(5, TimeUnit.SECONDS)) {
                closeDatabase();
            } else {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }

        Log.w(Config.TAG, "AppController terminated");
    }

}
