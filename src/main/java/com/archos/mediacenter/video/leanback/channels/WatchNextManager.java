// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.leanback.channels;

import android.annotation.SuppressLint;
import android.content.ContentResolver;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import androidx.preference.PreferenceManager;
import androidx.tvprovider.media.tv.TvContractCompat;
import androidx.tvprovider.media.tv.WatchNextProgram;

import com.archos.environment.ArchosFeatures;
import com.archos.mediacenter.utils.videodb.PlaybackWatched;
import com.archos.mediacenter.video.player.PlayerActivity;
import com.archos.mediaprovider.video.ScraperStore;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.BaseTags;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Synchronizes NOVA's partially watched videos and next unwatched TV episodes with the
 * Android TV / Google TV system Watch Next ("Continue Watching") row via
 * {@link TvContractCompat.WatchNextPrograms}.
 */
public final class WatchNextManager {

    private static final Logger log = LoggerFactory.getLogger(WatchNextManager.class);

    public static final String KEY_ENABLE_WATCH_NEXT = "enable_watch_next";
    public static final boolean ENABLE_WATCH_NEXT_DEFAULT = true;

    // Like VLC: any started video longer than this is eligible; shorter clips are not worth a card.
    static final int MIN_DURATION_MS = 20_000;
    static final long NEXT_EPISODE_MAX_AGE_SECONDS = 60L * 24 * 60 * 60;

    // No card cap: the launcher decides how many Watch Next programs to show. These limits only
    // bound the provider queries.
    private static final int IN_PROGRESS_QUERY_LIMIT = 30;
    private static final int RECENT_COMPLETED_SHOWS_LIMIT = 10;

    private static final ExecutorService sExecutor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "WatchNextManager");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicInteger sGeneration = new AtomicInteger(0);

    private static final String[] VIDEO_PROJECTION = {
            VideoStore.Video.VideoColumns._ID,
            VideoStore.Video.VideoColumns.TITLE,
            VideoStore.Video.VideoColumns.SCRAPER_TITLE,
            VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE,
            VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID,
            VideoStore.Video.VideoColumns.SCRAPER_POSTER_ID,
            VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_ID,
            VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID,
            VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID,
            VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE,
            VideoStore.Video.VideoColumns.SCRAPER_E_NAME,
            VideoStore.Video.VideoColumns.SCRAPER_E_SEASON,
            VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE,
            VideoStore.Video.VideoColumns.SCRAPER_E_AIRED,
            VideoStore.Video.VideoColumns.SCRAPER_M_YEAR,
            VideoStore.Video.VideoColumns.SCRAPER_RATING,
            VideoStore.Video.VideoColumns.SCRAPER_PLOT,
            VideoStore.Video.VideoColumns.BOOKMARK,
            VideoStore.Video.VideoColumns.DURATION,
            VideoStore.Video.VideoColumns.CREDITS_START_MS,
            VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED,
            VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN,
            VideoStore.MediaColumns.DATA
    };

    private static final String[] COMPLETED_SHOW_PROJECTION = {
            VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID,
            VideoStore.Video.VideoColumns.SCRAPER_E_SEASON,
            VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE,
            "MAX(" + VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED + ") AS "
                    + VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED
    };

    private WatchNextManager() {
    }

    public static boolean isEnabled(@NonNull Context context) {
        return PreferenceManager.getDefaultSharedPreferences(context.getApplicationContext())
                .getBoolean(KEY_ENABLE_WATCH_NEXT, ENABLE_WATCH_NEXT_DEFAULT);
    }

    public static void refreshWatchNext(@Nullable Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !ArchosFeatures.isAndroidTV(context)) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        if (!isEnabled(appContext)) {
            if (log.isDebugEnabled()) log.debug("refreshWatchNext: disabled by preference, clearing");
            clearAll(appContext);
            return;
        }
        final int gen = sGeneration.incrementAndGet();
        if (log.isDebugEnabled()) log.debug("refreshWatchNext: queued gen={}", gen);
        sExecutor.execute(() -> {
            if (sGeneration.get() != gen) {
                if (log.isDebugEnabled()) log.debug("refreshWatchNext: gen={} superseded by gen={}, skipped",
                        gen, sGeneration.get());
                return;
            }
            try {
                doRefresh(appContext, gen);
            } catch (Exception e) {
                // Fire OS, HarmonyOS, or stripped TV ROMs may claim leanback without Watch Next support.
                if (log.isDebugEnabled()) {
                    log.debug("refreshWatchNext: failed (unsupported TV provider?)", e);
                }
            }
        });
    }

    public static void clearAll(@Nullable Context context) {
        if (context == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.O
                || !ArchosFeatures.isAndroidTV(context)) {
            return;
        }
        final Context appContext = context.getApplicationContext();
        final int gen = sGeneration.incrementAndGet();
        if (log.isDebugEnabled()) log.debug("clearAll: queued gen={}", gen);
        sExecutor.execute(() -> {
            if (sGeneration.get() != gen) {
                if (log.isDebugEnabled()) log.debug("clearAll: gen={} superseded by gen={}, skipped",
                        gen, sGeneration.get());
                return;
            }
            try {
                int deleted = appContext.getContentResolver().delete(
                        TvContractCompat.WatchNextPrograms.CONTENT_URI, null, null);
                if (log.isDebugEnabled()) log.debug("clearAll: gen={} deleted {} programs", gen, deleted);
            } catch (Exception e) {
                if (log.isDebugEnabled()) {
                    log.debug("clearAll: failed (unsupported TV provider?)", e);
                }
            }
        });
    }

    // WatchNextProgram.Builder and WatchNextProgram.fromCursor() inherit getters/setters from
    // BaseProgram / BasePreviewProgram which carry @RestrictTo(LIBRARY_GROUP) in androidx.tvprovider,
    // even though WatchNextProgram is the public documented Android TV Watch Next API.
    @SuppressLint("RestrictedApi")
    private static void doRefresh(@NonNull Context context, int gen) {
        final long startMs = System.currentTimeMillis();
        List<WatchNextItem> desired = queryEligiblePrograms(context);
        List<ExistingProgram> existing = queryExistingPrograms(context.getContentResolver());
        DiffPlan plan = computeDiff(existing, desired);
        if (log.isDebugEnabled()) {
            log.debug("doRefresh: gen={} desired={} existing={} -> delete={} update={} insert={}",
                    gen, desired.size(), existing.size(),
                    plan.toDelete.size(), plan.toUpdate.size(), plan.toInsert.size());
            for (WatchNextItem item : desired) {
                log.debug("doRefresh: desired {} videoId={} type={} engagementMs={} positionMs={} artwork={}",
                        item.internalProviderId, item.videoId,
                        item.watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                                ? "CONTINUE" : "NEXT",
                        item.lastEngagementTimeUtcMillis, item.playbackPositionMs, item.artworkUri);
            }
            for (ExistingProgram program : existing) {
                log.debug("doRefresh: existing programId={} {} browsable={} engagementMs={} positionMs={}",
                        program.programId, program.internalProviderId, program.browsable,
                        program.lastEngagementTimeUtcMillis, program.lastPlaybackPositionMillis);
            }
        }

        ContentResolver resolver = context.getContentResolver();
        for (long programId : plan.toDelete) {
            int rows = resolver.delete(TvContractCompat.buildWatchNextProgramUri(programId), null, null);
            if (log.isDebugEnabled()) log.debug("doRefresh: deleted programId={} rows={}", programId, rows);
        }
        for (UpdateAction update : plan.toUpdate) {
            WatchNextProgram program = buildWatchNextProgram(context, update.item);
            int rows = resolver.update(TvContractCompat.buildWatchNextProgramUri(update.programId),
                    program.toContentValues(), null, null);
            if (log.isDebugEnabled()) log.debug("doRefresh: updated programId={} {} videoId={} rows={}",
                    update.programId, update.item.internalProviderId, update.item.videoId, rows);
        }
        for (WatchNextItem item : plan.toInsert) {
            WatchNextProgram program = buildWatchNextProgram(context, item);
            Uri uri = resolver.insert(TvContractCompat.WatchNextPrograms.CONTENT_URI, program.toContentValues());
            if (log.isDebugEnabled()) log.debug("doRefresh: inserted {} videoId={} uri={}",
                    item.internalProviderId, item.videoId, uri);
        }
        if (log.isDebugEnabled()) log.debug("doRefresh: gen={} done in {} ms",
                gen, System.currentTimeMillis() - startMs);
    }

    @NonNull
    private static List<WatchNextItem> queryEligiblePrograms(@NonNull Context context) {
        ContentResolver resolver = context.getContentResolver();
        LinkedHashMap<String, WatchNextItem> byProviderId = new LinkedHashMap<>();

        // 1. In-progress videos (movies, TV episodes, or unscraped videos)
        String inProgressSelection =
                VideoStore.Video.VideoColumns.BOOKMARK + " > 0"
                        + " AND " + VideoStore.Video.VideoColumns.BOOKMARK + " != " + PlayerActivity.LAST_POSITION_END
                        + " AND IFNULL(" + VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN + ", 0) != 1"
                        + " AND " + VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED + " > 0"
                        + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER + " = 0"
                        + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDE_FILE + " = 0";
        String inProgressSort = VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED
                + " DESC LIMIT " + IN_PROGRESS_QUERY_LIMIT;

        try (Cursor cursor = resolver.query(
                VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                VIDEO_PROJECTION,
                inProgressSelection,
                null,
                inProgressSort)) {
            if (cursor != null) {
                while (cursor.moveToNext()) {
                    WatchNextItem item = readVideoCursor(
                            context, cursor, TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE, -1L);
                    if (item == null) {
                        continue;
                    }
                    if (!isEligibleContinueWatching(
                            item.bookmarkMs, item.durationMs, item.creditsStartMs, item.traktSeen)) {
                        continue;
                    }
                    if (!byProviderId.containsKey(item.internalProviderId)) {
                        byProviderId.put(item.internalProviderId, item);
                    }
                }
            }
        }

        // 2. Next unwatched episodes for recently finished TV shows (grouped by show, aged out after 60 days)
        {
            long cutoffSeconds = computeNextEpisodeCutoffSeconds(System.currentTimeMillis() / 1000L);
            Uri completedShowsUri = VideoStore.Video.Media.EXTERNAL_CONTENT_URI.buildUpon()
                    .appendQueryParameter("group", VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID)
                    .build();
            String completedSelection =
                    VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " IS NOT NULL"
                            + " AND (" + VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN + " = 1 OR "
                            + VideoStore.Video.VideoColumns.BOOKMARK + " = " + PlayerActivity.LAST_POSITION_END + ")"
                            + " AND " + VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED + " >= ?"
                            + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER + " = 0"
                            + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDE_FILE + " = 0";
            String[] completedArgs = { Long.toString(cutoffSeconds) };
            String completedSort = "MAX(" + VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED
                    + ") DESC LIMIT " + RECENT_COMPLETED_SHOWS_LIMIT;

            Set<Long> checkedShowIds = new HashSet<>();
            try (Cursor completedCursor = resolver.query(
                    completedShowsUri,
                    COMPLETED_SHOW_PROJECTION,
                    completedSelection,
                    completedArgs,
                    completedSort)) {
                if (completedCursor != null) {
                    int showIdCol = completedCursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID);
                    int seasonCol = completedCursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON);
                    int episodeCol = completedCursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE);
                    int lastPlayedCol = completedCursor.getColumnIndex(VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED);
                    while (completedCursor.moveToNext()) {
                        long showId = completedCursor.getLong(showIdCol);
                        if (showId <= 0 || !checkedShowIds.add(showId)) {
                            continue;
                        }
                        String showProviderId = buildInternalProviderId(0, true, showId);
                        if (byProviderId.containsKey(showProviderId)) {
                            continue;
                        }
                        int season = completedCursor.getInt(seasonCol);
                        int episode = completedCursor.getInt(episodeCol);
                        long completedLastPlayedSec = completedCursor.getLong(lastPlayedCol);
                        WatchNextItem nextEpisode = queryNextUnwatchedEpisode(
                                context, resolver, showId, season, episode, completedLastPlayedSec);
                        if (nextEpisode != null) {
                            byProviderId.put(nextEpisode.internalProviderId, nextEpisode);
                        }
                    }
                }
            }
        }

        List<WatchNextItem> result = new ArrayList<>(byProviderId.values());
        Collections.sort(result, Comparator.comparingLong((WatchNextItem i) -> i.lastEngagementTimeUtcMillis).reversed());
        return result;
    }

    @Nullable
    private static WatchNextItem queryNextUnwatchedEpisode(
            @NonNull Context context,
            @NonNull ContentResolver resolver,
            long showId,
            int season,
            int episode,
            long engagementSeconds) {
        String selection =
                VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID + " = ?"
                        + " AND IFNULL(" + VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN + ", 0) != 1"
                        + " AND (" + VideoStore.Video.VideoColumns.BOOKMARK + " IS NULL OR "
                        + VideoStore.Video.VideoColumns.BOOKMARK + " <= 0)"
                        + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDDEN_BY_USER + " = 0"
                        + " AND " + VideoStore.Video.VideoColumns.ARCHOS_HIDE_FILE + " = 0"
                        + " AND ((" + VideoStore.Video.VideoColumns.SCRAPER_E_SEASON + " = ? AND "
                        + VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE + " = ?)"
                        + " OR (" + VideoStore.Video.VideoColumns.SCRAPER_E_SEASON + " = ? AND "
                        + VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE + " = 1))";
        String[] selectionArgs = {
                Long.toString(showId),
                Integer.toString(season),
                Integer.toString(episode + 1),
                Integer.toString(season + 1)
        };
        String sortOrder = VideoStore.Video.VideoColumns.SCRAPER_E_SEASON + " ASC, "
                + VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE + " ASC LIMIT 1";

        try (Cursor cursor = resolver.query(
                VideoStore.Video.Media.EXTERNAL_CONTENT_URI,
                VIDEO_PROJECTION,
                selection,
                selectionArgs,
                sortOrder)) {
            if (cursor != null && cursor.moveToFirst()) {
                return readVideoCursor(
                        context, cursor, TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_NEXT, engagementSeconds);
            }
        }
        return null;
    }

    @Nullable
    private static WatchNextItem readVideoCursor(
            @NonNull Context context,
            @NonNull Cursor cursor,
            int watchNextType,
            long overrideEngagementSeconds) {
        long videoId = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns._ID));
        int scraperType = cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE));
        boolean isEpisode = scraperType == BaseTags.TV_SHOW;
        boolean isMovie = scraperType == BaseTags.MOVIE;

        String scraperTitle = cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_TITLE));
        String fileTitle = cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.TITLE));
        String title = (scraperTitle != null && !scraperTitle.isEmpty()) ? scraperTitle : fileTitle;
        if (title == null || title.isEmpty()) {
            return null;
        }

        long onlineId = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID));
        long posterId = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_POSTER_ID));
        long backdropId = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_BACKDROP_ID));
        long showId = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID));
        long episodeId = isEpisode
                ? cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID))
                : -1L;
        String episodePicture = isEpisode
                ? cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_E_PICTURE))
                : null;
        boolean hasEpisodePicture = isEpisode && episodeId > 0 && hasExistingFile(episodePicture);

        String episodeTitle = isEpisode
                ? cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_E_NAME))
                : null;
        int seasonNumber = isEpisode
                ? cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON))
                : -1;
        int episodeNumber = isEpisode
                ? cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE))
                : -1;

        String releaseDate = null;
        if (isEpisode) {
            long aired = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_E_AIRED));
            if (aired > 0) {
                releaseDate = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(aired));
            }
        } else if (isMovie) {
            int year = cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_M_YEAR));
            if (year > 0) {
                releaseDate = String.valueOf(year);
            }
        }

        float rating = cursor.getFloat(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_RATING));
        String plot = cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.SCRAPER_PLOT));
        int bookmarkMs = cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.BOOKMARK));
        int durationMs = cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.DURATION));
        long creditsStartMs = cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.CREDITS_START_MS));
        long lastPlayedSec = overrideEngagementSeconds > 0
                ? overrideEngagementSeconds
                : cursor.getLong(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.ARCHOS_LAST_TIME_PLAYED));
        int traktSeen = cursor.getInt(cursor.getColumnIndexOrThrow(VideoStore.Video.VideoColumns.ARCHOS_TRAKT_SEEN));

        int programType;
        if (isEpisode) {
            programType = TvContractCompat.WatchNextPrograms.TYPE_TV_EPISODE;
        } else if (isMovie) {
            programType = TvContractCompat.WatchNextPrograms.TYPE_MOVIE;
        } else {
            programType = TvContractCompat.WatchNextPrograms.TYPE_CLIP;
        }

        long thumbnailId = -1L;
        if (!hasEpisodePicture && backdropId <= 0 && posterId <= 0) {
            thumbnailId = queryVideoThumbnailId(context.getContentResolver(), videoId);
        }
        Artwork artwork = resolveArtwork(
                isEpisode, episodeId, hasEpisodePicture, onlineId, posterId, backdropId, thumbnailId);
        String internalProviderId = buildInternalProviderId(videoId, isEpisode, showId);
        Intent launchIntent = buildLaunchIntent(context, videoId, watchNextType);
        String intentUri = launchIntent.toUri(Intent.URI_INTENT_SCHEME);
        int playbackPosMs = (watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                ? bookmarkMs : 0;

        return new WatchNextItem(
                videoId,
                internalProviderId,
                programType,
                watchNextType,
                title,
                episodeTitle,
                seasonNumber,
                episodeNumber,
                releaseDate,
                rating,
                plot,
                bookmarkMs,
                playbackPosMs,
                durationMs,
                creditsStartMs,
                secondsToUtcMillis(lastPlayedSec),
                traktSeen,
                artwork.uri,
                artwork.aspectRatio,
                intentUri,
                buildContentId(cursor.getString(cursor.getColumnIndexOrThrow(VideoStore.MediaColumns.DATA)))
        );
    }

    @SuppressLint("RestrictedApi")
    @NonNull
    private static List<ExistingProgram> queryExistingPrograms(@NonNull ContentResolver resolver) {
        List<ExistingProgram> result = new ArrayList<>();
        String[] projection = {
                TvContractCompat.WatchNextPrograms._ID,
                TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID,
                TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE,
                TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS,
                TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS,
                TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE,
                TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI,
                TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI,
                TvContractCompat.WatchNextPrograms.COLUMN_CONTENT_ID
        };
        try (Cursor cursor = resolver.query(
                TvContractCompat.WatchNextPrograms.CONTENT_URI,
                projection,
                null,
                null,
                null)) {
            if (cursor != null) {
                int idCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms._ID);
                int providerIdCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTERNAL_PROVIDER_ID);
                int browsableCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_BROWSABLE);
                int engagementCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_LAST_ENGAGEMENT_TIME_UTC_MILLIS);
                int positionCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_LAST_PLAYBACK_POSITION_MILLIS);
                int typeCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_WATCH_NEXT_TYPE);
                int intentUriCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_INTENT_URI);
                int posterArtUriCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_POSTER_ART_URI);
                int contentIdCol = cursor.getColumnIndex(TvContractCompat.WatchNextPrograms.COLUMN_CONTENT_ID);
                while (cursor.moveToNext()) {
                    long id = cursor.getLong(idCol);
                    String providerId = providerIdCol >= 0 ? cursor.getString(providerIdCol) : null;
                    boolean browsable = browsableCol < 0 || cursor.getInt(browsableCol) != 0;
                    long engagementMs = engagementCol >= 0 ? cursor.getLong(engagementCol) : 0L;
                    int positionMs = positionCol >= 0 ? cursor.getInt(positionCol) : 0;
                    int watchNextType = typeCol >= 0 ? cursor.getInt(typeCol) : -1;
                    String intentUri = intentUriCol >= 0 ? cursor.getString(intentUriCol) : null;
                    String posterArtUri = posterArtUriCol >= 0 ? cursor.getString(posterArtUriCol) : null;
                    String contentId = contentIdCol >= 0 ? cursor.getString(contentIdCol) : null;
                    result.add(new ExistingProgram(id, providerId, browsable, engagementMs, positionMs,
                            watchNextType, intentUri, posterArtUri, contentId));
                }
            }
        }
        return result;
    }

    @SuppressLint("RestrictedApi")
    @NonNull
    private static WatchNextProgram buildWatchNextProgram(@NonNull Context context, @NonNull WatchNextItem item) {
        WatchNextProgram.Builder builder = new WatchNextProgram.Builder()
                .setType(item.programType)
                .setWatchNextType(item.watchNextType)
                .setInternalProviderId(item.internalProviderId)
                .setLastEngagementTimeUtcMillis(item.lastEngagementTimeUtcMillis)
                .setTitle(item.title)
                .setPosterArtUri(item.artworkUri)
                .setPosterArtAspectRatio(item.artworkAspectRatio)
                .setIntentUri(Uri.parse(item.intentUri));

        if (item.contentId != null) {
            builder.setContentId(item.contentId);
        }
        if (item.durationMs > 0) {
            builder.setDurationMillis(item.durationMs);
        }
        if (item.watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE
                && item.playbackPositionMs > 0) {
            builder.setLastPlaybackPositionMillis(item.playbackPositionMs);
        }
        if (item.releaseDate != null && !item.releaseDate.isEmpty()) {
            builder.setReleaseDate(item.releaseDate);
        }
        if (item.seasonNumber != -1) {
            builder.setSeasonNumber(item.seasonNumber);
        }
        if (item.episodeNumber != -1) {
            builder.setEpisodeNumber(item.episodeNumber);
        }
        if (item.episodeTitle != null && !item.episodeTitle.isEmpty()) {
            builder.setEpisodeTitle(item.episodeTitle);
        }
        if (item.rating > 0) {
            builder.setReviewRatingStyle(TvContractCompat.PreviewPrograms.REVIEW_RATING_STYLE_PERCENTAGE)
                    .setReviewRating(String.valueOf(item.rating * 10));
        }
        if (item.plot != null && !item.plot.isEmpty()) {
            builder.setDescription(item.plot);
        }

        return builder.build();
    }

    @VisibleForTesting
    @NonNull
    static Intent buildLaunchIntent(@NonNull Context context, long videoId, int watchNextType) {
        Intent intent = new Intent(Intent.ACTION_VIEW);
        intent.setData(ContentUris.withAppendedId(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, videoId));
        int resumeMode = (watchNextType == TvContractCompat.WatchNextPrograms.WATCH_NEXT_TYPE_CONTINUE)
                ? PlayerActivity.RESUME_FROM_LAST_POS
                : PlayerActivity.RESUME_NO;
        intent.putExtra(PlayerActivity.RESUME, resumeMode);
        intent.setClass(context, PlayerActivity.class);
        intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return intent;
    }

    @VisibleForTesting
    static boolean isEligibleContinueWatching(int bookmarkMs, int durationMs, long creditsStartMs, int traktSeen) {
        if (traktSeen == 1) {
            return false;
        }
        if (bookmarkMs <= 0 || bookmarkMs == PlayerActivity.LAST_POSITION_END) {
            return false;
        }
        if (PlaybackWatched.reached(bookmarkMs, durationMs, creditsStartMs, false)) {
            return false;
        }
        // Unknown duration (0) stays eligible; only known short clips are skipped.
        return durationMs <= 0 || durationMs > MIN_DURATION_MS;
    }

    /**
     * Stable identifier of the media file, like VLC's media URI. User info (credentials) is stripped
     * since the launcher, not NOVA, owns what happens to this column.
     */
    @VisibleForTesting
    @Nullable
    static String buildContentId(@Nullable String data) {
        if (data == null || data.isEmpty()) {
            return null;
        }
        Uri uri = Uri.parse(data);
        if (uri.getEncodedUserInfo() == null || uri.getHost() == null) {
            return data;
        }
        String authority = uri.getPort() != -1 ? uri.getHost() + ":" + uri.getPort() : uri.getHost();
        return uri.buildUpon().encodedAuthority(authority).build().toString();
    }

    @VisibleForTesting
    static long secondsToUtcMillis(long epochSeconds) {
        return epochSeconds > 0 ? epochSeconds * 1000L : 0L;
    }

    @VisibleForTesting
    static long computeNextEpisodeCutoffSeconds(long nowEpochSeconds) {
        return Math.max(1L, nowEpochSeconds - NEXT_EPISODE_MAX_AGE_SECONDS);
    }

    @VisibleForTesting
    @NonNull
    static String buildInternalProviderId(long videoId, boolean isEpisode, long showId) {
        if (isEpisode && showId > 0) {
            return "show:" + showId;
        }
        return "video:" + videoId;
    }

    private static boolean hasExistingFile(@Nullable String path) {
        return path != null && !path.isEmpty() && new File(path).exists();
    }

    private static long queryVideoThumbnailId(@NonNull ContentResolver resolver, long videoId) {
        if (videoId <= 0) {
            return -1L;
        }
        Uri thumbQueryUri = VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI.buildUpon()
                .appendQueryParameter("orig_id", Long.toString(videoId))
                .build();
        try (Cursor cursor = resolver.query(
                thumbQueryUri,
                new String[] { VideoStore.Video.Thumbnails._ID, VideoStore.Video.Thumbnails.DATA },
                null,
                null,
                null)) {
            if (cursor != null && cursor.moveToFirst()) {
                long thumbId = cursor.getLong(0);
                String data = cursor.getString(1);
                if (thumbId > 0 && hasExistingFile(data)) {
                    return thumbId;
                }
            }
        } catch (Exception e) {
            if (log.isDebugEnabled()) {
                log.debug("queryVideoThumbnailId: failed for videoId {}", videoId, e);
            }
        }
        return -1L;
    }

    @VisibleForTesting
    @NonNull
    static Artwork resolveArtwork(boolean isEpisode, long episodeId, boolean hasEpisodePicture,
                                  long onlineId, long posterId, long backdropId, long thumbnailId) {
        if (isEpisode && episodeId > 0 && hasEpisodePicture) {
            return new Artwork(
                    ContentUris.withAppendedId(ScraperStore.Episode.URI.ID, episodeId),
                    TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9);
        }
        if (backdropId > 0) {
            Uri base = isEpisode ? ScraperStore.ShowBackdrops.URI.BASE : ScraperStore.MovieBackdrops.URI.BASE;
            return new Artwork(
                    Uri.parse(base.toString() + "/" + backdropId),
                    TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9);
        }
        if (posterId > 0) {
            Uri base = isEpisode ? ScraperStore.ShowPosters.URI.BASE : ScraperStore.MoviePosters.URI.BASE;
            return new Artwork(
                    Uri.parse(base.toString() + "/" + onlineId + "/" + posterId),
                    TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER);
        }
        if (thumbnailId > 0) {
            return new Artwork(
                    ContentUris.withAppendedId(VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI, thumbnailId),
                    TvContractCompat.PreviewPrograms.ASPECT_RATIO_16_9);
        }
        return new Artwork(
                Uri.parse(VideoStore.Video.Thumbnails.EXTERNAL_CONTENT_URI.toString() + "/0"),
                TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER);
    }

    @VisibleForTesting
    @NonNull
    static DiffPlan computeDiff(@NonNull List<ExistingProgram> existing, @NonNull List<WatchNextItem> desired) {
        DiffPlan plan = new DiffPlan();
        Map<String, WatchNextItem> desiredById = new LinkedHashMap<>();
        for (WatchNextItem item : desired) {
            desiredById.put(item.internalProviderId, item);
        }

        Map<String, ExistingProgram> keptExisting = new HashMap<>();
        for (ExistingProgram program : existing) {
            if (program.internalProviderId == null
                    || !desiredById.containsKey(program.internalProviderId)
                    || keptExisting.containsKey(program.internalProviderId)) {
                plan.toDelete.add(program.programId);
            } else {
                keptExisting.put(program.internalProviderId, program);
            }
        }

        for (WatchNextItem item : desired) {
            ExistingProgram current = keptExisting.get(item.internalProviderId);
            if (current == null) {
                plan.toInsert.add(item);
            } else if (!current.browsable) {
                // Respect user dismissal unless the user actively engaged again or advanced to a new item.
                boolean reEngaged = item.lastEngagementTimeUtcMillis > current.lastEngagementTimeUtcMillis
                        || !Objects.equals(item.intentUri, current.intentUri);
                if (reEngaged) {
                    plan.toDelete.add(current.programId);
                    plan.toInsert.add(item);
                }
            } else {
                boolean changed = current.lastEngagementTimeUtcMillis != item.lastEngagementTimeUtcMillis
                        || current.lastPlaybackPositionMillis != item.playbackPositionMs
                        || current.watchNextType != item.watchNextType
                        || !Objects.equals(current.intentUri, item.intentUri)
                        || !Objects.equals(current.posterArtUri, item.artworkUri.toString())
                        || !Objects.equals(current.contentId, item.contentId);
                if (changed) {
                    plan.toUpdate.add(new UpdateAction(current.programId, item));
                }
            }
        }

        return plan;
    }

    @VisibleForTesting
    static final class Artwork {
        final Uri uri;
        final int aspectRatio;

        Artwork(@NonNull Uri uri, int aspectRatio) {
            this.uri = uri;
            this.aspectRatio = aspectRatio;
        }
    }

    @VisibleForTesting
    static final class ExistingProgram {
        final long programId;
        final String internalProviderId;
        final boolean browsable;
        final long lastEngagementTimeUtcMillis;
        final int lastPlaybackPositionMillis;
        final int watchNextType;
        final String intentUri;
        final String posterArtUri;
        final String contentId;

        ExistingProgram(long programId, @Nullable String internalProviderId, boolean browsable,
                        long lastEngagementTimeUtcMillis, int lastPlaybackPositionMillis,
                        int watchNextType, @Nullable String intentUri, @Nullable String posterArtUri,
                        @Nullable String contentId) {
            this.programId = programId;
            this.internalProviderId = internalProviderId;
            this.browsable = browsable;
            this.lastEngagementTimeUtcMillis = lastEngagementTimeUtcMillis;
            this.lastPlaybackPositionMillis = lastPlaybackPositionMillis;
            this.watchNextType = watchNextType;
            this.intentUri = intentUri;
            this.posterArtUri = posterArtUri;
            this.contentId = contentId;
        }
    }

    @VisibleForTesting
    static final class WatchNextItem {
        final long videoId;
        final String internalProviderId;
        final int programType;
        final int watchNextType;
        final String title;
        final String episodeTitle;
        final int seasonNumber;
        final int episodeNumber;
        final String releaseDate;
        final float rating;
        final String plot;
        final int bookmarkMs;
        final int playbackPositionMs;
        final int durationMs;
        final long creditsStartMs;
        final long lastEngagementTimeUtcMillis;
        final int traktSeen;
        final Uri artworkUri;
        final int artworkAspectRatio;
        final String intentUri;
        final String contentId;

        WatchNextItem(long videoId, @NonNull String internalProviderId, int programType,
                      int watchNextType, @NonNull String title, @Nullable String episodeTitle,
                      int seasonNumber, int episodeNumber, @Nullable String releaseDate,
                      float rating, @Nullable String plot, int bookmarkMs, int playbackPositionMs,
                      int durationMs, long creditsStartMs, long lastEngagementTimeUtcMillis,
                      int traktSeen, @NonNull Uri artworkUri, int artworkAspectRatio,
                      @NonNull String intentUri, @Nullable String contentId) {
            this.videoId = videoId;
            this.internalProviderId = internalProviderId;
            this.programType = programType;
            this.watchNextType = watchNextType;
            this.title = title;
            this.episodeTitle = episodeTitle;
            this.seasonNumber = seasonNumber;
            this.episodeNumber = episodeNumber;
            this.releaseDate = releaseDate;
            this.rating = rating;
            this.plot = plot;
            this.bookmarkMs = bookmarkMs;
            this.playbackPositionMs = playbackPositionMs;
            this.durationMs = durationMs;
            this.creditsStartMs = creditsStartMs;
            this.lastEngagementTimeUtcMillis = lastEngagementTimeUtcMillis;
            this.traktSeen = traktSeen;
            this.artworkUri = artworkUri;
            this.artworkAspectRatio = artworkAspectRatio;
            this.intentUri = intentUri;
            this.contentId = contentId;
        }
    }

    @VisibleForTesting
    static final class UpdateAction {
        final long programId;
        final WatchNextItem item;

        UpdateAction(long programId, @NonNull WatchNextItem item) {
            this.programId = programId;
            this.item = item;
        }
    }

    @VisibleForTesting
    static final class DiffPlan {
        final List<Long> toDelete = new ArrayList<>();
        final List<UpdateAction> toUpdate = new ArrayList<>();
        final List<WatchNextItem> toInsert = new ArrayList<>();
    }
}
