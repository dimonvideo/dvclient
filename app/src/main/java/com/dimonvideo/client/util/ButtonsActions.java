/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import android.annotation.SuppressLint;
import android.app.Dialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import android.widget.Toast;

import com.android.volley.DefaultRetryPolicy;
import com.android.volley.Request;
import com.android.volley.Response;
import com.android.volley.VolleyError;
import com.android.volley.toolbox.JsonArrayRequest;
import com.android.volley.toolbox.StringRequest;
import com.bumptech.glide.Glide;
import com.bumptech.glide.RequestManager;
import com.bumptech.glide.load.engine.DiskCacheStrategy;
import com.bumptech.glide.request.RequestOptions;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.R;
import com.dimonvideo.client.ui.video.VideoPlayerDialogFragment;

import org.greenrobot.eventbus.EventBus;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.Collections;
import java.util.Map;

public class ButtonsActions {

    // загрузить скриншот в окне
    public static void loadScreen(Context context, String image_url) {
        new Handler(Looper.getMainLooper()).post(() -> {

            final Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setContentView(R.layout.screen);
            ImageView image = dialog.findViewById(R.id.screenshot);
            dialog.findViewById(R.id.btn_close).setOnClickListener(v -> dialog.dismiss());
            RequestManager requests = Glide.with(context);
            dialog.setOnDismissListener(ignored -> requests.clear(image));
            requests
                    .load(image_url)
                    .diskCacheStrategy(DiskCacheStrategy.ALL)
                    .placeholder(R.drawable.cover_placeholder)
                    .dontTransform()
                    .into(image);

            Window window = dialog.getWindow();
            if (window != null) {
                window.setBackgroundDrawableResource(android.R.color.transparent);
                window.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            }
            dialog.show();
        });
    }

    // оценка плюс или отмена плюса
    public static void like_file(Context context, String razdel, int id, int type){
        new Handler(Looper.getMainLooper()).post(() -> {

            @SuppressLint("HardwareIds") String android_id = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ANDROID_ID);

            android_id = "DVClient_" + android_id;
            final String is_name = AppController.getInstance().userName(android_id);
            StringRequest stringRequest = new StringRequest(Request.Method.GET, Config.LIKE_URL + razdel + "&id=" + id + "&u=" + is_name + "&t=" + type,
                    response -> {
                        Toast.makeText(context, context.getString(R.string.success), Toast.LENGTH_LONG).show();
                    }, error -> showErrorToast(context, error)
            );

            AppController.getInstance().addToRequestQueue(stringRequest);
        });
    }

    public static void like_member(Context context, int to_uid, String to_name, int type){
        new Handler(Looper.getMainLooper()).post(() -> {

            final String is_name = AppController.getInstance().userName("dvclient");
            final int from_id = AppController.getInstance().isUserId();
            StringRequest stringRequest = new StringRequest(Request.Method.GET, Config.LIKE_URL + "name" + "&id=" + to_uid + "&u=" + is_name + "&from_id=" + from_id + "&t=" + type,
                    response -> {
                        Toast.makeText(context, context.getString(R.string.success), Toast.LENGTH_LONG).show();
                    }, error -> showErrorToast(context, error)
            );
            AppController.getInstance().addToRequestQueue(stringRequest);
        });
    }

    // оценка плюс или отмена плюса
    public static void like_forum_post(Context context, int id, int type){
        new Handler(Looper.getMainLooper()).post(() -> {

            @SuppressLint("HardwareIds") String android_id = Settings.Secure.getString(context.getContentResolver(),
                    Settings.Secure.ANDROID_ID);
            android_id = "DVClient_" + android_id;
            final String is_name = AppController.getInstance().userName(android_id);
            StringRequest stringRequest = new StringRequest(Request.Method.GET, Config.LIKE_POST_URL + "&id=" + id + "&u=" + is_name + "&t=" + type,
                    response -> {
                        Toast.makeText(context, context.getString(R.string.success), Toast.LENGTH_LONG).show();
                    }, error -> showErrorToast(context, error)
            );
            AppController.getInstance().addToRequestQueue(stringRequest);
        });
    }

    /** Звезда меняет состояние только после успешной записи на сервере. */
    public static void bindBookmark(ImageView star, String section, int id, boolean saved) {
        star.setSelected(saved);
        star.setImageResource(saved ? R.drawable.favorite_24px_fill : R.drawable.favorite_24px);
        AppController controller = AppController.getInstance();
        String owner = controller.userName("");
        int ownerId = controller.siteSession().memberId();
        if (id <= 0 || section == null || section.isEmpty() || GetRazdelName.isLegacyAndroid(section)) {
            star.setEnabled(false);
            return;
        }
        // В обычной ленте fav обозначает режим выдачи. Проверяем состояние конкретной карточки.
        JsonArrayRequest lookup;
        if (!saved && ownerId > 0 && !owner.isEmpty()) {
            String url = Uri.parse(Config.READ_URL + "/dvclient.php?op=1&fav=1").buildUpon()
                    .appendQueryParameter("razdel", section)
                    .appendQueryParameter("lid", String.valueOf(id))
                    .appendQueryParameter("login_name", owner).build().toString();
            lookup = controller.siteSession().read(url, rows -> {
                if (ownerId != controller.siteSession().memberId() || !owner.equals(controller.userName(""))) return;
                JSONObject row = rows.optJSONObject(0);
                if (row != null && row.optInt(Config.TAG_ID) == id && row.optInt(Config.TAG_FAV) == 1) {
                    star.setSelected(true);
                    star.setImageResource(R.drawable.favorite_24px_fill);
                }
            }, error -> { /* Карточка остаётся доступной при ошибке чтения. */ });
            controller.addToRequestQueue(lookup);
        } else {
            lookup = null;
        }
        star.setOnClickListener(v -> {
            if (lookup != null) lookup.cancel();
            if (ownerId != controller.siteSession().memberId() || !owner.equals(controller.userName(""))) return;
            boolean add = !star.isSelected();
            star.setEnabled(false);
            changeBookmark(star.getContext(), section, id, add, success -> {
                star.setEnabled(true);
                if (success) {
                    star.setSelected(add);
                    star.setImageResource(add ? R.drawable.favorite_24px_fill : R.drawable.favorite_24px);
                }
            });
        });
    }

    public static void add_to_fav_file(Context context, String section, int id, int type) {
        changeBookmark(context, section, id, type == 1, success -> {});
    }

    /** auth.php expects query parameters even on POST. Keep the authenticated URL out of Volley logs. */
    static final class BookmarkRequest extends StringRequest {
        private BookmarkRequest(String url, Response.Listener<String> success, Response.ErrorListener failure) {
            super(Method.POST, url, success, failure);
            setShouldCache(false);
            setRetryPolicy(new DefaultRetryPolicy(12_000, 0, 1));
        }

        @Override public Map<String, String> getHeaders() {
            return Collections.singletonMap("Cache-Control", "no-cache, no-store");
        }

        @Override public String toString() { return "Site bookmark update"; }
    }

    /** Отправляет изменение для текущего аккаунта и оповещает открытые вкладки после подтверждения. */
    public static void changeBookmark(Context context, String section, int id, boolean add,
                                       java.util.function.Consumer<Boolean> done) {
        AppController controller = AppController.getInstance();
        String login = controller.userName("");
        int ownerId = controller.siteSession().memberId();
        if (ownerId == 0 || login.isEmpty() || id <= 0 || section == null || section.isEmpty()
                || GetRazdelName.isLegacyAndroid(section)) {
            Toast.makeText(context, R.string.nav_header_title, Toast.LENGTH_LONG).show();
            done.accept(false);
            return;
        }
        String url = Uri.parse(Config.CHECK_AUTH_URL).buildUpon()
                .appendQueryParameter("login_name", login)
                .appendQueryParameter("login_password", controller.userPassword())
                .appendQueryParameter("razdel", section)
                .appendQueryParameter("id", String.valueOf(id))
                .appendQueryParameter("addfav", add ? "1" : "2").build().toString();
        StringRequest request = new BookmarkRequest(url, response -> {
            boolean success;
            try {
                JSONObject result = new JSONObject(response);
                success = result.optInt(Config.TAG_STATE) == 1
                        && (!result.has(Config.TAG_UID) || result.optInt(Config.TAG_UID) == ownerId);
            } catch (JSONException invalidResponse) {
                success = false;
            }
            if (ownerId != controller.siteSession().memberId() || !login.equals(controller.userName(""))) {
                done.accept(false);
                return;
            }
            done.accept(success);
            if (success) {
                EventBus.getDefault().post(new BookmarkChange(login, section, id, add));
            }
            int message = success ? (add ? R.string.favorites_btn : R.string.unfavorites_btn)
                    : R.string.error_server;
            Toast.makeText(context, message, Toast.LENGTH_LONG).show();
        }, error -> {
            done.accept(false);
            Toast.makeText(context, R.string.error_network, Toast.LENGTH_LONG).show();
        });
        controller.addToRequestQueue(request);
    }

    // добавление или удаление user из избранного
    public static void add_to_fav_user(Context context, int id, int type){
        new Handler(Looper.getMainLooper()).post(() -> {

            String is_name = AppController.getInstance().userName("null");
            final String password = AppController.getInstance().userPassword();
            String pass = password;
            try {
                pass = URLEncoder.encode(password, "utf-8");
                is_name = URLEncoder.encode(is_name, "utf-8");
            } catch (UnsupportedEncodingException ignored) {

            }

            String url = Config.CHECK_AUTH_URL + "&login_name=" + is_name + "&login_password=" + pass + "&razdel=members&id=" + id + "&addfav=" + type;
            StringRequest stringRequest = new StringRequest(Request.Method.GET, url,
                    response -> {
                        try {
                            JSONObject jsonObject = new JSONObject(response);
                            int state = jsonObject.getInt(Config.TAG_STATE);

                            if (state == 1) {
                                Toast.makeText(context, context.getString(R.string.success), Toast.LENGTH_LONG).show();
                            } else
                                Toast.makeText(context, context.getString(R.string.nav_header_title), Toast.LENGTH_LONG).show();

                        } catch (JSONException ignored) {

                        }
                    }, error -> showErrorToast(context, error)
            );

            stringRequest.setShouldCache(false);
            AppController.getInstance().addToRequestQueue(stringRequest);
        });
    }


    /** Opens the selected external player or a restorable, orientation-independent in-app video window. */
    @androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
    public static void PlayVideo(Context context, String url) {
        new Handler(Looper.getMainLooper()).post(() -> {
            if (url == null || url.isEmpty()) return;
            String link = url.replaceFirst("^(http[s]?://www\\.|http[s]?://|www\\.)", "https://");
            if (AppController.getInstance().isExternalPlayer()) {
                Intent intent = new Intent(Intent.ACTION_VIEW);
                intent.setDataAndType(Uri.parse(link), "video/*");
                try {
                    context.startActivity(Intent.createChooser(intent, context.getString(R.string.open_video)));
                } catch (android.content.ActivityNotFoundException exception) {
                    Toast.makeText(context, R.string.video_player_unavailable, Toast.LENGTH_LONG).show();
                }
            } else if (!VideoPlayerDialogFragment.open(context, link, AppController.getInstance().isAspectRatio())) {
                Toast.makeText(context, R.string.video_player_unavailable, Toast.LENGTH_LONG).show();
            }
        });
    }
    public static void loadProfile(Context context, String login_name, String image_url) {
        new Handler(Looper.getMainLooper()).post(() -> {

            String rang = AppController.getInstance().isRang();
            String last_date = AppController.getInstance().isLastDate();
            String rep = AppController.getInstance().isReputation();
            String reg = AppController.getInstance().isRegDate();
            String rat = AppController.getInstance().isRating();
            String posts = AppController.getInstance().isPosts();

            Dialog dialog = new Dialog(context);
            dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);
            dialog.setContentView(R.layout.profile);
            ImageView image = dialog.findViewById(R.id.avatar);
            TextView login = dialog.findViewById(R.id.login_name);
            TextView status = dialog.findViewById(R.id.status);
            TextView last = dialog.findViewById(R.id.last_date);
            TextView reputation = dialog.findViewById(R.id.rep);
            TextView regdate = dialog.findViewById(R.id.reg);
            TextView rating = dialog.findViewById(R.id.rat);
            TextView post = dialog.findViewById(R.id.posts);
            status.setText(context.getString(R.string.user_rang));
            status.append(rang);
            login.setText(login_name);
            last.setText(context.getString(R.string.user_last));
            last.append(last_date);
            reputation.setText(context.getString(R.string.user_rep));
            reputation.append(rep);
            regdate.setText(context.getString(R.string.user_reg));
            regdate.append(reg);
            rating.setText(context.getString(R.string.user_rat));
            rating.append(rat);
            post.setText(context.getString(R.string.user_posts));
            post.append(posts);

            image.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
            Glide.with(context).load(image_url).diskCacheStrategy(DiskCacheStrategy.ALL).apply(RequestOptions.circleCropTransform()).into(image);

            dialog.show();

            Button bt_close = dialog.findViewById(R.id.btn_close);
            Button bt_go = dialog.findViewById(R.id.btn_go);
            Button bt_sett = dialog.findViewById(R.id.btn_setting);

            bt_close.setOnClickListener(v -> dialog.dismiss());

            // переход в профиль
            bt_go.setOnClickListener(view -> {
                String url = Config.WRITE_URL + "/0/name/" + login_name;

                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));

                try {
                    context.startActivity(browserIntent);
                } catch (Throwable ignored) {
                }
            });

            // переход в настройки сайта
            bt_sett.setOnClickListener(view -> {
                String url = Config.WRITE_URL + "/set";

                Intent browserIntent = new Intent(Intent.ACTION_VIEW, Uri.parse(url));

                try {
                    context.startActivity(browserIntent);
                } catch (Throwable ignored) {
                }
            });
        });
    }

    private static void showErrorToast(Context context, VolleyError error) {

        if (context != null) {
            Toast.makeText(context, context.getString(R.string.error_details, error), Toast.LENGTH_LONG).show();
        }
    }
}
