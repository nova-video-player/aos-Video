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

import android.content.SharedPreferences;

import com.archos.mediaprovider.video.LoaderUtils;

/** Library preferences shared by the Classic adapters and the modern UI. */
public final class LibraryPreferences {
    private LibraryPreferences() {}

    public static final String KEY_HIDE_WATCHED = "hide_watched";
    public static final String KEY_SMART_RECENTLY_ROWS = "smart_recently_rows";
    public static final String KEY_SHOW_LAST_ADDED_ROW = "show_last_added_row";
    public static final String KEY_SHOW_LAST_PLAYED_ROW = "show_last_played_row";
    public static final String KEY_SHOW_WATCHING_UP_NEXT_ROW = "show_watching_up_next_row";
    public static final String KEY_SEPARATE_ANIME_MOVIE_SHOW = "separate_anime_movie_show";
    public static final String KEY_SORT_IGNORE_ARTICLES = "sort_ignore_articles";

    public static void setHideWatched(SharedPreferences prefs, boolean hide) {
        // Legacy loaders may run as soon as the preference listener invalidates the library.
        LoaderUtils.mMustHideWatchedVideo = hide;
        prefs.edit().putBoolean(KEY_HIDE_WATCHED, hide).apply();
    }
}
