// Copyright 2021 Courville Software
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

package com.archos.mediacenter.video.browser.loader;

import android.content.Context;
import android.provider.BaseColumns;

import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries;
import com.archos.mediascraper.GenreUtils;
import com.archos.mediaprovider.video.LoaderUtils;
import com.archos.mediaprovider.video.VideoStore;

public class AllTvshowsNoAnimeLoader extends VideoLoader {

    private static final String TAG = "AllTvshowsNoAnimeLoader";

    public final static String COLUMN_SEASON_COUNT = "season_count";
    public final static String COLUMN_EPISODE_COUNT = "episode_count";
    public final static String COLUMN_EPISODE_WATCHED_COUNT = "episode_watched_count";
    public final static String SORT_COUMN_LAST_ADDED = "max_date";
    private String mSortOrder;

    private boolean mShowWatched;

    /**
     * List all shows
     * @param context
     */
    public AllTvshowsNoAnimeLoader(Context context) {
        this(context, TvshowSortOrderEntries.DEFAULT_SORT, true, false, 0);
    }

    public AllTvshowsNoAnimeLoader(Context context, boolean applyThrottleDelay, int throttleDelay) {
        this(context, TvshowSortOrderEntries.DEFAULT_SORT, true, applyThrottleDelay, throttleDelay);
    }

    public AllTvshowsNoAnimeLoader(Context context, boolean groupbyOnlineId, boolean applyThrottleDelay, int throttleDelay) {
        this(context, TvshowSortOrderEntries.DEFAULT_SORT, true, applyThrottleDelay, throttleDelay);
    }

    public AllTvshowsNoAnimeLoader(Context context, String SortOrder, boolean showWatched, boolean applyThrottleDelay, int throttleDelay) {
        super(context);
        mSortOrder = SortOrder;
        mShowWatched = showWatched;
        if (applyThrottleDelay) setUpdateThrottle(throttleDelay);
        init();
    }

    @Override
    public String getSortOrder() {
        return com.archos.mediacenter.video.utils.SortUtils.resolveSortOrder(getContext(), com.archos.mediacenter.video.utils.SortUtils.SortScope.SHOW, mSortOrder);
    }

    @Override
    public String[] getProjection() {
        return new String[] {
                VideoStore.MediaColumns.DATA,
                VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " AS " + BaseColumns._ID,
                VideoStore.Video.VideoColumns.SCRAPER_TITLE,
                VideoStore.Video.VideoColumns.SCRAPER_S_ONLINE_ID,
                VideoStore.Video.VideoColumns.SCRAPER_S_COVER,
                VideoStore.Video.VideoColumns.SCRAPER_S_POSTER_ID,
                VideoStore.Video.VideoColumns.SCRAPER_E_SEASON,
                VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED,
                VideoStore.Video.VideoColumns.SCRAPER_S_STUDIOS,
                VideoStore.Video.VideoColumns.SCRAPER_S_PLOT,
                VideoStore.Video.VideoColumns.SCRAPER_E_ACTORS,
                VideoStore.Video.VideoColumns.SCRAPER_S_RATING,
                VideoStore.Video.VideoColumns.SCRAPER_S_CONTENT_RATING,
                "max(" + VideoStore.Video.VideoColumns.DATE_ADDED + ") AS " + SORT_COUMN_LAST_ADDED,
                "COUNT(DISTINCT " + VideoStore.Video.VideoColumns.SCRAPER_E_SEASON + ") AS " + COLUMN_SEASON_COUNT,
                LibraryCounts.total(LibraryCounts.EPISODE, COLUMN_EPISODE_COUNT),
                LibraryCounts.watched(LibraryCounts.EPISODE, COLUMN_EPISODE_WATCHED_COUNT),
                LibraryCounts.trakt(LibraryCounts.EPISODE, VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN),
                LibraryCounts.trakt(LibraryCounts.EPISODE, VideoStore.Video.VideoColumns.ARCHOS_TRAKT_LIBRARY),
                VideoStore.Video.VideoColumns.NOVA_PINNED
        };
    }
    @Override
    public String getSelection() {
        StringBuilder sb = new StringBuilder();
        sb.append(super.getSelection()); // get common selection from the parent

        if (sb.length()>0) { sb.append(" AND "); }
        sb.append( VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " > '0'");
        if (!mShowWatched) {
            sb.append(" AND ");
            sb.append(LoaderUtils.HIDE_WATCHED_FILTER);
        }
        sb.append(" AND ");
        sb.append(GenreUtils.getAnimeSelection(getContext(), true, false));
        sb.append(") GROUP BY (");
        sb.append(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID);
        return sb.toString();
    }

    @Override
    public String[] getSelectionArgs() {
        return null;
    }
}
