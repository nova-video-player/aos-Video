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

import java.util.Locale;

import android.annotation.SuppressLint;
import com.archos.filecorelibrary.ProfileStorage;
import com.archos.mediacenter.video.Profiles;
import android.content.ContentUris;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.database.Cursor;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.tvprovider.media.tv.Channel;
import androidx.tvprovider.media.tv.ChannelLogoUtils;
import androidx.tvprovider.media.tv.PreviewProgram;
import androidx.tvprovider.media.tv.TvContractCompat;
import androidx.loader.content.CursorLoader;
import androidx.preference.PreferenceManager;
import android.util.ArrayMap;
import android.util.Log;

import com.archos.environment.ArchosFeatures;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.loader.AllTvshowsLoader;
import com.archos.mediacenter.video.browser.loader.AnimesLoader;
import com.archos.mediacenter.video.browser.loader.AnimesNShowsLoader;
import com.archos.mediacenter.video.browser.loader.LastAddedLoader;
import com.archos.mediacenter.video.browser.loader.LastPlayedLoader;
import com.archos.mediacenter.video.browser.loader.MoviesLoader;
import com.archos.mediacenter.video.browser.loader.WatchingUpNextLoader;
import com.archos.mediacenter.video.browser.loader.VideoLoader;
import com.archos.mediacenter.video.browser.loader.VideosByListLoader;
import com.archos.mediacenter.video.browser.loader.VideosSelectionLoader;
import com.archos.mediacenter.video.leanback.MainFragment;
import com.archos.mediacenter.video.leanback.details.VideoDetailsActivity;
import com.archos.mediacenter.video.leanback.details.VideoDetailsFragment;
import com.archos.mediacenter.video.leanback.tvshow.TvshowActivity;
import com.archos.mediacenter.video.leanback.tvshow.TvshowFragment;
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.BaseTags;

import java.net.URISyntaxException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class ChannelManager {

    private static final String TAG = "ChannelManager";
    private static final Boolean DBG = false;
    private static final int MAX_PROGRAM_COUNT = 20;

    private static ChannelManager mInstance;
    
    private final Context mContext;
    private final String mWatchingUpNext;
    private final String mRecentlyAdded;
    private final String mRecentlyPlayed;
    private final String mAllMovies;
    private final String mAllTvShows;
    private final String mAllAnimes;
    private LinkedHashMap<String, ChannelData> mChannels;
    private PrepareChannelsTask mPrepareChannelsTask;
    private ArrayMap<String, CreateChannelTask> mCreateChannelTasks = new ArrayMap<>();
    private ArrayMap<String, RefreshChannelTask> mRefreshChannelTasks = new ArrayMap<>();

    public static void refreshChannels(Context context) {
        if(!ArchosFeatures.isAndroidTV(context) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O)
            return;
        // harmony os for tv claims to be leanback but does not have support for channels: catch IllegalException see #460
        try {
            if (mInstance == null) {
                mInstance = new ChannelManager(context);
            }
            mInstance.prepareChannels();
        } catch (Exception e) {
            if (DBG) Log.e(TAG, "refreshChannels: caught exception (HarmonyOS?)", e);
        }
    }

    public ChannelManager(Context context) {
        mContext = context.getApplicationContext();
        mWatchingUpNext = mContext.getString(R.string.watching_up_next);
        mRecentlyAdded = mContext.getString(R.string.recently_added);
        mRecentlyPlayed = mContext.getString(R.string.recently_played);
        mAllMovies = mContext.getString(R.string.all_movies);
        mAllTvShows = mContext.getString(R.string.all_tvshows);
        mAllAnimes = mContext.getString(R.string.all_animes);
    }
    
    private void prepareChannels() {
        if (mPrepareChannelsTask != null)
            mPrepareChannelsTask.cancel();

        mPrepareChannelsTask = new PrepareChannelsTask();

        mPrepareChannelsTask.execute();
    }

    private void onChannelsPrepared() {
        try {
            mInstance.createChannels();
            mInstance.refreshChannels();
        } catch (Exception e) {
            if (DBG) Log.e(TAG, "onChannelsPrepared: caught exception (HarmonyOS?)", e);
        }
    }

    private void createChannels() {
        if (mChannels == null) return;
        for(ChannelData channel : mChannels.values()) {
            if (channel.getId() == -1)
                createChannel(channel);
        }
    }

    private void createChannel(ChannelData channel) {
        CreateChannelTask oldTask = mCreateChannelTasks.get(channel.getName());

        if (oldTask != null)
            oldTask.cancel();

        CreateChannelTask newTask = new CreateChannelTask();

        mCreateChannelTasks.put(channel.getName(), newTask);
        newTask.execute(channel);
    }

    private void refreshChannels() {
        if (mChannels == null) return;
        for(ChannelData channel : mChannels.values()) {
            if (channel.getId() != -1)
                refreshChannel(channel);
        }
    }

    private void refreshChannel(ChannelData channel) {
        RefreshChannelTask oldTask = mRefreshChannelTasks.get(channel.getName());

        if (oldTask != null)
            oldTask.cancel();

        RefreshChannelTask newTask = new RefreshChannelTask();

        mRefreshChannelTasks.put(channel.getName(), newTask);
        newTask.execute(channel);
    }

    private class PrepareChannelsTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        private VideosByListLoader mListLoader;

        void execute() {
            mListLoader = new VideosByListLoader(mContext); // onPreExecute equivalent
            executor.execute(() -> {
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    addInternalChannels();
                    deleteNotExistingChannels();
                } catch (Exception e) {
                    Log.e(TAG, "PrepareChannelsTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                handler.post(() -> {
                    if (isCancelled) return;
                    if (mChannels != null) {
                        initInternalChannels();
                        onChannelsPrepared();
                    }
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }

        private void addInternalChannels() {
            LinkedHashMap<String, ChannelData> newChannels = new LinkedHashMap<>();
            if (MainFragment.FEATURE_WATCH_UP_NEXT) addInternalChannel(newChannels, mWatchingUpNext);
            addInternalChannel(newChannels, mRecentlyAdded);
            addInternalChannel(newChannels, mRecentlyPlayed);
            addInternalChannel(newChannels, mAllMovies);
            addInternalChannel(newChannels, mAllTvShows);
            addInternalChannel(newChannels, mAllAnimes);

            Cursor listCursor = mListLoader.loadInBackground();
            if (listCursor != null) {
                try {
                    int subsetIdColumn = listCursor.getColumnIndex(VideosByListLoader.COLUMN_SUBSET_ID);
                    int subsetNameColumn = listCursor.getColumnIndex(VideosByListLoader.COLUMN_SUBSET_NAME);
                    int videoIdsColumn = listCursor.getColumnIndex(VideosByListLoader.COLUMN_LIST_OF_VIDEO_IDS);

                    while (listCursor.moveToNext())
                        addInternalChannel(newChannels, listCursor.getString(subsetNameColumn), listCursor.getLong(subsetIdColumn), listCursor.getString(videoIdsColumn));
                } finally {
                    listCursor.close();
                }
            }
            
            mChannels = newChannels;
        }

        private void addInternalChannel(LinkedHashMap<String, ChannelData> newChannels, String name) {
            addInternalChannel(newChannels, name, -1, null);
        }

        private void addInternalChannel(LinkedHashMap<String, ChannelData> newChannels, String name, long listId, String listVideoIds) {
            if (newChannels.containsKey(name))
                return;
            
            ChannelData channel;
            
            if (mChannels != null && mChannels.containsKey(name))
                channel = mChannels.get(name);
            else
                channel = new ChannelData(name);

            channel.setOrder(newChannels.size() + 1);
            channel.setListId(listId);
            channel.setListVideoIds(listVideoIds);
            newChannels.put(name, channel);
        }

        private void deleteNotExistingChannels() {
            Cursor cursor = mContext.getContentResolver().query(TvContractCompat.Channels.CONTENT_URI, new String[] { TvContractCompat.Channels._ID, TvContractCompat.Channels.COLUMN_DISPLAY_NAME }, null, null, null);

            if (cursor != null) {
                try {
                    while (cursor.moveToNext()) {
                        Channel channel = Channel.fromCursor(cursor);
    
                        if (!mChannels.containsKey(channel.getDisplayName()))
                            mContext.getContentResolver().delete(TvContractCompat.buildChannelUri(channel.getId()), null, null);
                        else {
                            ChannelData internalChannel = mChannels.get(channel.getDisplayName());
                            if (internalChannel != null)
                                internalChannel.setId(channel.getId());
                        }
                    }
                }
                finally {
                    cursor.close();
                }
            }
        }

        private void initInternalChannels() {
            if (mChannels == null) {
                Log.e(TAG, "initInternalChannels: mChannels is null");
                return;
            }
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(mContext);
            String allMoviesSortOrder = prefs.getString(VideoPreferencesCommon.KEY_MOVIE_SORT_ORDER, MoviesLoader.DEFAULT_SORT);
            String allTvShowsSortOrder = prefs.getString(VideoPreferencesCommon.KEY_TV_SHOW_SORT_ORDER, TvshowSortOrderEntries.DEFAULT_SORT);
            String allAnimesSortOrder = prefs.getString(VideoPreferencesCommon.KEY_ANIMES_SORT_ORDER, AnimesLoader.DEFAULT_SORT);

            if (MainFragment.FEATURE_WATCH_UP_NEXT && mChannels.get(mWatchingUpNext) != null) 
                mChannels.get(mWatchingUpNext).setLoader(new WatchingUpNextLoader(mContext));
            if (mChannels.get(mRecentlyAdded) != null)
                mChannels.get(mRecentlyAdded).setLoader(new LastAddedLoader(mContext));
            if (mChannels.get(mRecentlyPlayed) != null)
                mChannels.get(mRecentlyPlayed).setLoader(new LastPlayedLoader(mContext));
            if (mChannels.get(mAllMovies) != null)
                mChannels.get(mAllMovies).setLoader(new MoviesLoader(mContext, allMoviesSortOrder, true, true, VideoLoader.CHANNEL_THROTTLE, VideoLoader.CHANNEL_THROTTLE_DELAY));
            if (mChannels.get(mAllTvShows) != null)
                mChannels.get(mAllTvShows).setLoader(new AllTvshowsLoader(mContext, allTvShowsSortOrder, true, VideoLoader.CHANNEL_THROTTLE, VideoLoader.CHANNEL_THROTTLE_DELAY));
            if (mChannels.get(mAllAnimes) != null) {
                if (PreferenceManager.getDefaultSharedPreferences(mContext).getBoolean(VideoPreferencesCommon.KEY_SEPARATE_ANIME_MOVIE_SHOW, VideoPreferencesCommon.SEPARATE_ANIME_MOVIE_SHOW_DEFAULT))
                    mChannels.get(mAllAnimes).setLoader(new AnimesNShowsLoader(mContext, allAnimesSortOrder, true, VideoLoader.CHANNEL_THROTTLE, VideoLoader.CHANNEL_THROTTLE_DELAY));
                else
                    mChannels.get(mAllAnimes).setLoader(new AnimesLoader(mContext, allAnimesSortOrder, true, true, VideoLoader.CHANNEL_THROTTLE, VideoLoader.CHANNEL_THROTTLE_DELAY));
            }

            for(ChannelData channel : mChannels.values()) {
                if (channel != null && channel.getListVideoIds() != null)
                    channel.setLoader(new VideosSelectionLoader(mContext, channel.getListVideoIds(), VideoLoader.DEFAULT_SORT));
            }
        }
    }

    private class CreateChannelTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private volatile boolean isCancelled = false;

        void execute(ChannelData channel) {
            executor.execute(() -> {
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    long channelId = getChannelId(channel);
                    if (channelId == -1) {
                        try {
                            channelId = createChannel(channel);
                            channel.setId(channelId);
                        } catch (Exception e) {
                            if (DBG) Log.e(TAG, "CreateChannelTask: caught exception (HarmonyOS?)", e);
                        }
                    } else {
                        try {
                            channel.setId(channelId);
                            updateChannel(channel);
                        } catch (Exception e) {
                            if (DBG) Log.e(TAG, "CreateChannelTask: caught exception (HarmonyOS?)", e);
                        }
                    }
                    if (channel.getId() != -1 && !isCancelled && !Thread.currentThread().isInterrupted()) {
                        refreshChannel(channel);
                    }
                } catch (Exception e) {
                    Log.e(TAG, "CreateChannelTask failed", e);
                } finally {
                    executor.shutdown();
                }
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }

        private long getChannelId(ChannelData internalChannel) {
            Cursor cursor = mContext.getContentResolver().query(TvContractCompat.Channels.CONTENT_URI, new String[] { TvContractCompat.Channels._ID, TvContractCompat.Channels.COLUMN_DISPLAY_NAME }, null, null, null);

            if (cursor != null) {
                try {
                    while (cursor.moveToNext()) {
                        Channel channel = Channel.fromCursor(cursor);
    
                        if (channel.getDisplayName().equals(internalChannel.getName())) {
                            cursor.close();

                            return channel.getId();
                        }
                    }
                }
                finally {
                    cursor.close();
                }
            }

            return -1;
        }

        private long createChannel(ChannelData channel) {
            try {
                Uri uri = mContext.getContentResolver().insert(TvContractCompat.Channels.CONTENT_URI, buildChannel(channel).toContentValues());
                long id = ContentUris.parseId(uri);

                ChannelLogoUtils.storeChannelLogo(mContext, id, BitmapFactory.decodeResource(mContext.getResources(), R.mipmap.nova));
                TvContractCompat.requestChannelBrowsable(mContext, id);

                return id;
            } catch (Exception e) {
                if (DBG) Log.e(TAG, "refreshChannels: caught exception (HarmonyOS?)", e);
            }
            return -1;
        }

        private void updateChannel(ChannelData channel) {
            mContext.getContentResolver().update(TvContractCompat.buildChannelUri(channel.getId()), buildChannel(channel).toContentValues(), null, null);
        }

        private Channel buildChannel(ChannelData channel) {
            Channel.Builder builder = new Channel.Builder();
            builder.setType(TvContractCompat.Channels.TYPE_PREVIEW)
                    .setDisplayName(channel.getName())
                    .setConfigurationDisplayOrder(channel.getOrder())
                    .setAppLinkIntentUri(Uri.parse(mContext.getPackageManager().getLaunchIntentForPackage(mContext.getPackageName()).toUri(Intent.URI_INTENT_SCHEME)));

            return builder.build();
        }
    }

    private class RefreshChannelTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private volatile boolean isCancelled = false;

        void execute(ChannelData channel) {
            executor.execute(() -> {
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    doRefresh(channel);
                } catch (Exception e) {
                    Log.e(TAG, "RefreshChannelTask failed", e);
                } finally {
                    executor.shutdown();
                }
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }

        // PreviewProgram.Builder setters/getters are inherited from BaseProgram.Builder /
        // BasePreviewProgram.Builder which are marked @RestrictTo(LIBRARY_GROUP) in
        // androidx.tvprovider, but PreviewProgram.Builder is the only public, documented way
        // to build a TV "Channels" preview program (see Android TV Recommendations Channel
        // API docs/samples), so this is the sanctioned usage, not an internal-only call.
        @SuppressLint("RestrictedApi")
        private void doRefresh(ChannelData channel) {
            if (DBG) Log.d(TAG, "Refreshing " + channel.getName());

            if (channel.getLoader() == null)
                return;

            Cursor cursor = channel.getLoader().loadInBackground();
            if (cursor == null)
                return;

            try {
                ArrayList<PreviewProgram> existing = getPrograms(channel);
                if (existing == null) return;
                ArrayList<Long> existingIds = new ArrayList<>();
                for (PreviewProgram program : existing) {
                    existingIds.add(getVideoOrTvShowId(program));
                }
                boolean sameItems = existingIds.equals(getVideoOrTvShowIds(cursor));
                if (!sameItems) {
                    for (PreviewProgram program : existing) {
                        mContext.getContentResolver().delete(TvContractCompat.buildPreviewProgramUri(program.getId()),
                                null, null);
                    }
                }

                boolean isVideo = cursor.getColumnIndex(VideoLoader.COLUMN_NAME) != -1;

                int typeColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE) : -1;
                int posterIdColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_POSTER_ID) : cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_POSTER_ID);
                int titleColumn = isVideo ? cursor.getColumnIndex(VideoLoader.COLUMN_NAME) : cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_TITLE);
                int videoOrTvShowIdColumn = cursor.getColumnIndex(VideoStore.Video.VideoColumns._ID);
                int dateColumn = isVideo ? cursor.getColumnIndex(VideoLoader.COLUMN_DATE) : cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PREMIERED);
                int seasonNumberColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON) : -1;
                int episodeNumberColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE) : -1;
                int durationColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.DURATION) : -1;
                int ratingColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_RATING) : cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_RATING);
                int episodeTitleColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_NAME) : -1;
                int plotColumn = isVideo ? cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_PLOT) : cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_S_PLOT);

                int count = 0;

                while (cursor.moveToNext() && count < MAX_PROGRAM_COUNT) {
                    // type
                    int type = isVideo ? cursor.getInt(typeColumn) : -1;
                    boolean isEpisode = type == BaseTags.TV_SHOW;

                    long posterId = cursor.getLong(posterIdColumn);
                    Uri posterUri = TvArtworkProvider.posterUri(mContext, isEpisode || !isVideo, posterId);
                    if (sameItems && posterUri.equals(existing.get(count).getPosterArtUri())) {
                        count++;
                        continue;
                    }

                    // title
                    String title = cursor.getString(titleColumn);

                    // intent
                    long videoOrTvShowId = cursor.getLong(videoOrTvShowIdColumn);
                    Intent intent = null;

                    if (isVideo) {
                        intent = new Intent(mContext, VideoDetailsActivity.class);
                        intent.putExtra(VideoDetailsFragment.EXTRA_VIDEO_ID, videoOrTvShowId);

                        if (channel.getListId() != -1)
                            intent.putExtra(VideoDetailsFragment.EXTRA_LIST_ID, channel.getListId());
                    }
                    else {
                        intent = new Intent(mContext, TvshowActivity.class);
                        intent.putExtra(TvshowFragment.EXTRA_TV_SHOW_ID, videoOrTvShowId);
                    }

                    intent.setAction(Profiles.CHANNEL_CARD);
                    intent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP);
                    
                    PreviewProgram.Builder builder = new PreviewProgram.Builder();
                    builder.setChannelId(channel.getId())
                            .setType(isVideo ? (isEpisode ? TvContractCompat.PreviewPrograms.TYPE_TV_EPISODE : TvContractCompat.PreviewPrograms.TYPE_MOVIE) : TvContractCompat.PreviewPrograms.TYPE_TV_SERIES)
                            .setPosterArtAspectRatio(TvContractCompat.PreviewPrograms.ASPECT_RATIO_MOVIE_POSTER)
                            .setPosterArtUri(posterUri)
                            .setTitle(title)
                            .setIntent(ProfileStorage.tagCommand(intent));

                    // date
                    String date = null;

                    if (isVideo) {
                        if (isEpisode) {
                            long aired = cursor.getLong(dateColumn);

                            if (aired > 0)
                                date = new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date(aired));
                        }
                        else {
                            int year = cursor.getInt(dateColumn);

                            if (year > 0)
                                date = String.valueOf(year);
                        }
                    }
                    else {
                        long premiered = cursor.getLong(dateColumn);

                        if (premiered > 0)
                            date = new SimpleDateFormat("yyyy", Locale.US).format(new Date(premiered));
                    }

                    if (date != null && !date.isEmpty())
                        builder.setReleaseDate(date);

                    // season number
                    int seasonNumber = isEpisode ? cursor.getInt(seasonNumberColumn) : -1;

                    if (seasonNumber != -1)
                        builder.setSeasonNumber(seasonNumber);

                    // episode number
                    int episodeNumber = isEpisode ? cursor.getInt(episodeNumberColumn) : -1;

                    if (episodeNumber != -1)
                        builder.setEpisodeNumber(episodeNumber);

                    // duration
                    int duration = isVideo ? cursor.getInt(durationColumn) : -1;

                    if (duration > 0)
                        builder.setDurationMillis(duration);

                    // rating
                    float rating = cursor.getFloat(ratingColumn);

                    if (rating > 0) {
                        builder.setReviewRatingStyle(TvContractCompat.PreviewPrograms.REVIEW_RATING_STYLE_PERCENTAGE)
                                .setReviewRating(String.valueOf(rating * 10));
                    }

                    // episode title
                    String episodeTitle = isEpisode ? cursor.getString(episodeTitleColumn) : null;

                    if (episodeTitle != null && !episodeTitle.isEmpty())
                        builder.setEpisodeTitle(episodeTitle);

                    // plot
                    String plot = cursor.getString(plotColumn);

                    if (plot != null && !plot.isEmpty())
                        builder.setDescription(plot);
                    
                    if (sameItems) {
                        Uri programUri = TvContractCompat.buildPreviewProgramUri(existing.get(count).getId());
                        mContext.getContentResolver().update(programUri, builder.build().toContentValues(), null, null);
                    } else {
                        mContext.getContentResolver().insert(TvContractCompat.PreviewPrograms.CONTENT_URI,
                                builder.build().toContentValues());
                    }

                    count++;
                }
            }
            finally {
                cursor.close();
            }
        }

        @SuppressLint("RestrictedApi")
        private ArrayList<PreviewProgram> getPrograms(ChannelData channel) {
            Uri uri = TvContractCompat.buildPreviewProgramsUriForChannel(channel.getId());
            String[] projection = { TvContractCompat.PreviewPrograms._ID,
                    TvContractCompat.PreviewPrograms.COLUMN_INTENT_URI,
                    TvContractCompat.PreviewPrograms.COLUMN_POSTER_ART_URI };
            try (Cursor cursor = mContext.getContentResolver().query(uri, projection, null, null, null)) {
                if (cursor == null) return null;
                ArrayList<PreviewProgram> programs = new ArrayList<>();
                while (cursor.moveToNext()) {
                    programs.add(PreviewProgram.fromCursor(cursor));
                }
                return programs;
            }
        }

        @SuppressLint("RestrictedApi")
        private long getVideoOrTvShowId(PreviewProgram program) {
            try {
                Intent intent = program.getIntent();
                if (intent != null) {
                    return intent.getLongExtra(VideoDetailsFragment.EXTRA_VIDEO_ID,
                            intent.getLongExtra(TvshowFragment.EXTRA_TV_SHOW_ID, -1));
                }
            } catch (URISyntaxException ignored) {
                // A stale program will be replaced on this refresh.
            }
            return -1;
        }

        private ArrayList<Long> getVideoOrTvShowIds(Cursor cursor) {
            ArrayList<Long> videoOrTvShowIds = new ArrayList<>();
            int videoOrTvShowIdColumn = cursor.getColumnIndex(VideoStore.Video.VideoColumns._ID);
            int count = 0;

            while (cursor.moveToNext() && count < MAX_PROGRAM_COUNT) {
                long videoOrTvShowId = cursor.getLong(videoOrTvShowIdColumn);

                videoOrTvShowIds.add(videoOrTvShowId);
            
                count++;
            }

            cursor.moveToPosition(-1);

            return videoOrTvShowIds;
        }

    }

    private class ChannelData {
        private String mName;
        private int mOrder;
        private long mId = -1;

        private long mListId;
        private String mListVideoIds;
        private CursorLoader mLoader;

        public String getName() {
            return mName;
        }

        public void setOrder(int order) {
            mOrder = order;
        }

        public int getOrder() {
            return mOrder;
        }

        public void setId(long id) {
            mId = id;
        }

        public long getId() {
            return mId;
        }

        public void setListId(long listId) {
            mListId = listId;
        }

        public long getListId() {
            return mListId;
        }

        public void setListVideoIds(String listVideoIds) {
            mListVideoIds = listVideoIds;
        }

        public String getListVideoIds() {
            return mListVideoIds;
        }

        public void setLoader(CursorLoader loader) {
            mLoader = loader;
        }

        public CursorLoader getLoader() {
            return mLoader;
        }

        public ChannelData(String name) {
            mName = name;
        }
    }
}
