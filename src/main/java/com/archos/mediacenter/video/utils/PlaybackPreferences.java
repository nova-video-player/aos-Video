// Copyright 2026 Nova Video Player
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.
package com.archos.mediacenter.video.utils;

import static com.archos.mediacenter.video.utils.VideoPreferencesCommon.*;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;

import com.archos.mediacenter.utils.ISO639codes;
import com.archos.mediacenter.video.R;
import com.archos.medialib.MediaFactory;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;

/** Shared playback rules. Reading choices must never change playback or persist defaults. */
public final class PlaybackPreferences {
    private PlaybackPreferences() {}

    public static final String OPENSUBTITLES_LANGUAGES = "ab|af|an|ar|as|at|az|be|bg|bn|br|bs|ca|cs|cy|da|de|ea|el|en|eo|es|et|eu|ex|fa|fi|fr|ga|gd|gl|he|hi|hr|hu|hy|ia|id|ig|is|it|ja|ka|kk|km|kn|ko|ku|lb|lt|lv|ma|me|mk|ml|mn|mr|ms|my|ne|nl|no|nv|oc|or|pl|pm|pr|ps|pt-br|pt-pt|ro|ru|sd|se|si|sk|sl|so|sp|sq|sr|sv|sw|sx|sy|ta|te|th|tk|tl|tp|tr|tt|uk|ur|uz|vi|ze|zh-cn|zh-tw|zh-ca";

    public static String defaultCodepageLabel(Context context) {
        int cp = MediaFactory.getCodepage();
        int id;
        switch (cp) {
            case 874: id = R.string.codepage_extra_874; break;
            case 932: id = R.string.codepage_extra_932; break;
            case 936: id = R.string.codepage_extra_936; break;
            case 949: id = R.string.codepage_extra_949; break;
            case 950: id = R.string.codepage_extra_950; break;
            case 1250: id = R.string.codepage_extra_1250; break;
            case 1251: id = R.string.codepage_extra_1251; break;
            case 1253: id = R.string.codepage_extra_1253; break;
            case 1254: id = R.string.codepage_extra_1254; break;
            case 1255: id = R.string.codepage_extra_1255; break;
            case 1256: id = R.string.codepage_extra_1256; break;
            case 1257: id = R.string.codepage_extra_1257; break;
            case 1258: id = R.string.codepage_extra_1258; break;
            default: id = R.string.codepage_extra_1252;
        }
        return context.getString(R.string.codepage_default, context.getString(id));
    }

    public static void buildLanguageList(Context context, String languages, List<String> languageEntries, List<String> languageEntryValues) {
        String[] languageCodeArray = languages.split("\\|"); // contains 2 letters language code

        Locale defaultLocale = Locale.getDefault();
        String defaultLocaleLanguage = defaultLocale.getDisplayLanguage();
        Locale englishLocale = Locale.forLanguageTag("en");
        String englishLocaleLanguage = englishLocale.getDisplayLanguage();

        // Add default system language first
        languageEntries.add(defaultLocaleLanguage);
        languageEntryValues.add(ISO639codes.normalizeLegacyLanguageCode(defaultLocale.getLanguage()));

        // If default system language is not English, add English second
        if (!defaultLocaleLanguage.equalsIgnoreCase(englishLocaleLanguage)) {
            languageEntries.add(englishLocaleLanguage);
            languageEntryValues.add(englishLocale.getLanguage());
        }

        // Use a TreeMap to keep the languages sorted as they are added
        TreeMap<String, String> sortedLanguages = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (String s : languageCodeArray) {
            String currentLocaleLanguage = com.archos.mediacenter.video.browser.subtitlesmanager.ISO639codes.getLanguageNameFor2LetterCode(context, s);
            if (currentLocaleLanguage.equalsIgnoreCase(defaultLocaleLanguage) || currentLocaleLanguage.equalsIgnoreCase(englishLocaleLanguage))
                continue;
            sortedLanguages.put(currentLocaleLanguage, s);
        }

        // Add the sorted languages to the listEntries and listEntryValues
        languageEntries.addAll(sortedLanguages.keySet());
        languageEntryValues.addAll(sortedLanguages.values());
    }

    public static final List<String> REFRESH_MODES =
            Collections.unmodifiableList(Arrays.asList("0", "1", "2", REFRESH_RATE_FILM_50HZ));

    public static boolean showRefreshMode(String mode, boolean tv) {
        if ("2".equals(mode)) return Build.VERSION.SDK_INT >= 31;
        return !REFRESH_RATE_FILM_50HZ.equals(mode) || tv;
    }

    public static boolean allowFilmMode(SharedPreferences prefs) {
        return supportsPcmSpeed(prefs) || canAdaptAc3Film(prefs);
    }

    /** Preserve Classic's eight quick presses on Force software decoding. */
    public static final class AdvancedClicks {
        private int count;
        private long lastTime;

        public boolean onClick(SharedPreferences prefs) {
            long now = SystemClock.elapsedRealtime();
            if (now - lastTime > 1000) count = 0;
            lastTime = now;
            if (++count < 8) return false;
            count = 0;
            prefs.edit().putBoolean(KEY_ADVANCED_VIDEO_ENABLED, true).remove(KEY_FORCE_SW).apply();
            return true;
        }
    }

    public static void leaveAdvanced(SharedPreferences prefs) {
        prefs.edit().putBoolean(KEY_ADVANCED_VIDEO_ENABLED, false)
                .remove(KEY_DEC_CHOICE).remove(KEY_AUDIO_INTERFACE_CHOICE).apply();
    }
}
