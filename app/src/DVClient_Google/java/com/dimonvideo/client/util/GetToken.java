/*
 * Copyright (c) 2026. Разработчик: Дмитрий Вороной.
 * Разработано для сайта dimonvideo.ru
 * При использовании кода ссылка на проект dimonvideo.ru обязательна.
 */

package com.dimonvideo.client.util;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;

import com.android.volley.Request;
import com.android.volley.toolbox.StringRequest;
import com.dimonvideo.client.Config;
import com.dimonvideo.client.R;
import com.google.firebase.messaging.FirebaseMessaging;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

public class GetToken {

    public static void getToken(Context context){




            new Handler(Looper.getMainLooper()).post(() -> {

                String is_name = AppController.getInstance().userName("null");
                String password = AppController.getInstance().userPassword();
                try {
                    password = URLEncoder.encode(password, "utf-8");
                    is_name = URLEncoder.encode(is_name, "utf-8");
                } catch (UnsupportedEncodingException ignored) {

                }

                try {

                    String finalIs_name = is_name;
                    String finalPassword = password;
                    FirebaseMessaging.getInstance().getToken()
                            .addOnCompleteListener(task -> {
                                if (!task.isSuccessful()) {
                                    Log.w("FCM", "Fetching FCM token failed", task.getException());
                                    Toast.makeText(context, context.getString(R.string.error_details, Objects.requireNonNull(task.getException()).getMessage()), Toast.LENGTH_LONG).show();
                                    return;
                                }
                                String token = task.getResult();
                                Log.w("---", "Fetching FCM registration token " + token);

                                AppController.getInstance().putToken(token);

                                StringRequest stringRequest = getStringRequest(finalIs_name, finalPassword, token);
                                AppController.getInstance().addToRequestQueue(stringRequest);
                            });

                } catch (Exception e) {
                    Log.e("---", "token"+e);

                }
                Log.e("---", "token");

            });

    }

    @NonNull
    private static StringRequest getStringRequest(String finalIs_name, String finalPassword, String token) {
        String url = Config.CHECK_AUTH_URL + "&login_name=" + finalIs_name + "&login_password=" + finalPassword;
        StringRequest stringRequest = new StringRequest(Request.Method.POST, url, response -> {
            try {
                JSONObject jsonObject = new JSONObject(response);
                String state = jsonObject.getString("state");
                Log.e("---", state);

            } catch (JSONException ignored) {

            }
        }, Throwable::printStackTrace) {

            @Override
            protected Map<String, String> getParams() {
                Map<String, String> postMap = new HashMap<>();
                postMap.put("token", token);
                return postMap;
            }
        };
        stringRequest.setShouldCache(false);
        return stringRequest;
    }
}
