package com.dimonvideo.client.util;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.content.res.Resources;

import com.dimonvideo.client.R;
import com.dimonvideo.client.ui.main.MainFragmentContentTest.TestApp;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, application = TestApp.class)
public class SectionPreferencesTest {
    @Test
    public void oldStartSectionMovesToUploaderWithoutOverwritingItsFilters() {
        AppController app = AppController.getInstance();
        SharedPreferences prefs = app.getSharedPreferences();
        prefs.edit().clear().putString("dvc_main_razdel", "11")
                .putBoolean("dvc_android", true)
                .putStringSet("dvc_android_cat", Collections.singleton("games"))
                .putStringSet("dvc_uploader_cat", Collections.singleton("pc")).commit();

        app.migrateSectionPreferences();
        assertEquals("2", app.mainRazdel());
        assertFalse(prefs.contains("dvc_android"));
        assertFalse(prefs.contains("dvc_android_cat"));
        assertEquals(Collections.singleton("pc"), prefs.getStringSet("dvc_uploader_cat", null));

        app.putPreference("dvc_main_razdel", "1");
        app.putPreference("dvc_android", false);
        app.migrateSectionPreferences();
        assertEquals("1", app.mainRazdel());
        assertFalse(prefs.contains("dvc_android"));
    }

    @Test
    public void androidRemainsAFilterButNotAStartSection() {
        Resources resources = AppController.getInstance().getResources();
        List<String> sections = Arrays.asList(resources.getStringArray(R.array.razdel_list_values));
        assertEquals(resources.getStringArray(R.array.razdel_list).length, sections.size());
        assertFalse(sections.contains("11"));
        assertEquals(resources.getString(R.string.uploader),
                resources.getStringArray(R.array.razdel_list)[sections.indexOf("2")]);
        assertTrue(Arrays.asList(resources.getStringArray(R.array.uploader_values))
                .containsAll(Arrays.asList("android", "androidgames", "androidsoft")));
    }
}
