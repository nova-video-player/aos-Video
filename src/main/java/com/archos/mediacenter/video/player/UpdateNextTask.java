// Copyright 2017 Archos SA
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

package com.archos.mediacenter.video.player;

import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.provider.BaseColumns;

import com.archos.environment.ArchosUtils;
import com.archos.filecorelibrary.AuthenticationException;
import com.archos.filecorelibrary.FileComparator;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.ListingEngine;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.filecorelibrary.RawLister;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.loader.NextEpisodeLoader;
import com.archos.mediacenter.video.utils.VideoUtils;
import com.archos.mediaprovider.video.ListTables;
import com.archos.mediaprovider.video.LoaderUtils;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediascraper.BaseTags;
import com.archos.mediascraper.EpisodeTags;
import com.archos.mediascraper.MovieTags;
import com.archos.mediascraper.TagsFactory;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.SftpException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/**
 * Created by alexandre on 24/04/15.
 */
public class UpdateNextTask {

    private static final Logger log = LoggerFactory.getLogger(UpdateNextTask.class);

    private final ArrayList<String> mRemoteUrlsList;
    private final int mRemotePosition;
    private final ContentResolver mResolver;
    private final long mPlaylistId;
    private final Video mVideo;
    private Uri mUri;
    private Listener mListener;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private volatile boolean isCancelled = false;
    private Future<Result> mFuture;
    protected static class Result {
        public final Uri uri;
        public final long id;
        Result nextCopy;
        public Result(Uri uri, long id) {
            this.uri = uri;
            this.id = id;
        }
    }

    public static interface Listener {
        void onResult(Uri uri, long id);
    }

    public UpdateNextTask(ContentResolver resolver, Video video, Uri uri, ArrayList<String> remoteUrlsList, int remotePosition, long playlistId) {
        if (log.isDebugEnabled()) log.debug("UpdateNextTask: what is the next video after {}", uri);
        mResolver = resolver;
        mUri = uri;
        mRemoteUrlsList = remoteUrlsList;
        mRemotePosition = remotePosition;
        mListener = null;
        mPlaylistId = playlistId;
        mVideo = video;
    }

    public void setListener(Listener listener) {
        if (log.isDebugEnabled()) log.debug("setListener");
        mListener = listener;
    }

    // SELECT _id,_data
    private final static String[] QUERY_COLUMNS_ID_DATA = { BaseColumns._ID, VideoStore.MediaColumns.DATA };
    // FROM video
    private final static Uri QUERY_VIDEO_TABLE = VideoStore.Video.Media.EXTERNAL_CONTENT_URI;
    // WHERE bucket_id=? AND _data > ?
    private final static String QUERY_WHERE_NEXT_VIDEO_IN_FOLDER = VideoStore.Video.VideoColumns.BUCKET_ID + "=? AND " +
            VideoStore.MediaColumns.DATA + ">?";
    // WHERE bucket_id=?
    private final static String QUERY_WHERE_FIRST_VIDEO_IN_FOLDER = VideoStore.Video.VideoColumns.BUCKET_ID + "=?";
    // ORDER BY data LIMIT 1;  // XXX Limit added to Order since we only need 1 entry and query() does not have a place for Limit
    private final static String QUERY_ORDER_BY_DATA_LIMIT1 = VideoStore.MediaColumns.DATA + " LIMIT 1";

    private static Cursor getNextInBucket(ContentResolver cr, int bucketId, String fullPathOfVideo) {
        if (log.isDebugEnabled()) log.debug("getNextInBucket: bucketId {} for video {}", bucketId, fullPathOfVideo);
        return cr.query(
                QUERY_VIDEO_TABLE,
                QUERY_COLUMNS_ID_DATA,
                QUERY_WHERE_NEXT_VIDEO_IN_FOLDER,
                new String[] { String.valueOf(bucketId), fullPathOfVideo },
                QUERY_ORDER_BY_DATA_LIMIT1);
    }
    private static Cursor getFirstInBucket(ContentResolver cr, int bucketId) {
        if (log.isDebugEnabled()) log.debug("getFirstInBucket: {}", bucketId);
        return cr.query(
                QUERY_VIDEO_TABLE,
                QUERY_COLUMNS_ID_DATA,
                QUERY_WHERE_FIRST_VIDEO_IN_FOLDER,
                new String[] { String.valueOf(bucketId) },
                QUERY_ORDER_BY_DATA_LIMIT1);
    }
    private static final String SEASON = VideoStore.Video.VideoColumns.SCRAPER_E_SEASON;
    private static final String EPISODE = VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE;
    private static final String SHOW_ID = VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID;

    private Result findEpisode(int episode, int season, long show) {
        String selection = SHOW_ID + "=? AND " + SEASON + "=?";
        String[] args = {String.valueOf(show), String.valueOf(season)};
        if (episode >= 0) {
            selection += " AND " + EPISODE + ">=?";
            args = new String[]{args[0], args[1], String.valueOf(episode)};
        }
        return findEpisodeCopies(selection, args);
    }

    private Result findEpisodeCopies(String selection, String[] args) {
        String[] columns = {BaseColumns._ID, VideoStore.MediaColumns.DATA, SEASON, EPISODE};
        try (Cursor cursor = mResolver.query(QUERY_VIDEO_TABLE, columns, selection, args,
                SEASON + ", " + EPISODE + ", " + BaseColumns._ID)) {
            if (cursor == null || !cursor.moveToFirst()) return null;

            int season = cursor.getInt(2);
            int episode = cursor.getInt(3);
            Set<String> paths = new HashSet<>();
            // A playlist can identify the playing file by its library URI. Compare the
            // backing folders so that another release on the same share ranks correctly.
            Uri playingUri = mVideo != null && mVideo.getUri().equals(mUri) ? mVideo.getFileUri() : mUri;
            String playingPath = FileUtils.getMediaDbPath(playingUri);
            Uri playingFolder = playingPath == null ? null : FileUtils.getParentUrl(Uri.parse(playingPath));
            List<Result> sameFolder = new ArrayList<>();
            List<Result> otherFolders = new ArrayList<>();
            do {
                // Later rows can belong to the following episode or season. They are never retries.
                if (cursor.getInt(2) != season || cursor.getInt(3) != episode) break;
                String path = cursor.getString(1);
                if (path == null || path.isEmpty() || !paths.add(path)) continue;
                Result copy = new Result(Uri.parse(path), cursor.getLong(0));
                if (playingFolder != null && playingFolder.equals(FileUtils.getParentUrl(copy.uri))) {
                    sameFolder.add(copy);
                } else {
                    otherFolders.add(copy);
                }
            } while (cursor.moveToNext());
            // Prefer the folder that just played, keeping database ID order within each group.
            // Opening the selected copy establishes reachability without probing every share.
            sameFolder.addAll(otherFolders);
            for (int i = 1; i < sameFolder.size(); i++) {
                sameFolder.get(i - 1).nextCopy = sameFolder.get(i);
            }
            return sameFolder.isEmpty() ? null : sameFolder.get(0);
        }
    }

    private BaseTags getPlaylistTags(boolean binge) {
        // The playlist intent retains its original Video across episode transitions.
        if (binge && mVideo instanceof Episode && !mVideo.getUri().equals(mUri)
                && !mVideo.getFilePath().equals(FileUtils.getMediaDbPath(mUri))) {
            try (Cursor cursor = mResolver.query(QUERY_VIDEO_TABLE,
                    new String[]{VideoStore.Video.VideoColumns.SCRAPER_EPISODE_ID},
                    VideoStore.MediaColumns.DATA + "=?", new String[]{FileUtils.getMediaDbPath(mUri)}, null)) {
                if (cursor == null || !cursor.moveToFirst() || cursor.isNull(0)) return null;
                return TagsFactory.buildEpisodeTags(ArchosUtils.getGlobalContext(), cursor.getLong(0));
            }
        }
        return mVideo.getFullScraperTags(ArchosUtils.getGlobalContext());
    }

    public UpdateNextTask.Result run(boolean repeatFolder, boolean binge) {
        if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: repeatFolder {}, binge {}", repeatFolder, binge);
        // reset to nothing
        Uri nextUri = null;
        long nextId = -1;

        if (mRemoteUrlsList != null) {
            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: mRemoteUrlsList not null");
            int nextPos = mRemotePosition + 1;
            if ((nextPos == mRemoteUrlsList.size()) && !repeatFolder) {
                if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: updateNextVideo({}) - using remote list, no next since last in list.", repeatFolder);
                return null;
            }
            nextUri = Uri.parse(mRemoteUrlsList.get(nextPos % mRemoteUrlsList.size()));
            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: updateNextVideo({}) - using remote list, next is {}", repeatFolder, nextUri);
            return new Result(nextUri, nextId);
        } else {
            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: mRemoteUrlsList null, mPlaylistId {}, mVideo {}", mPlaylistId, ((mVideo == null) ? "null" : mVideo.getFilePath()));
            if (mPlaylistId != -1 && mVideo != null) { //next in playlist
                BaseTags tags = getPlaylistTags(binge);
                long currentEpisodeId = tags instanceof EpisodeTags ? tags.getOnlineId() : -1;
                long currentMovieId = tags instanceof MovieTags ? tags.getOnlineId() : -1;

                // binge watch mode to find next episode
                if (binge && currentEpisodeId != -1) {
                    NextEpisodeLoader loader = new NextEpisodeLoader(ArchosUtils.getGlobalContext(), (EpisodeTags) tags);
                    return findEpisodeCopies(loader.getSelection(), loader.getSelectionArgs());
                }

                boolean useNextVideo = false;
                String selection = "Select \n" +
                        "   v._id as _id,\n" +
                        "   v." + VideoStore.MediaColumns.DATA + " as " + VideoStore.MediaColumns.DATA + ", \n" +
                        "   vl." + VideoStore.VideoList.Columns.M_ONLINE_ID + " as " + VideoStore.VideoList.Columns.M_ONLINE_ID + ", \n" +
                        "   vl." + VideoStore.VideoList.Columns.E_ONLINE_ID + " as " + VideoStore.VideoList.Columns.E_ONLINE_ID +
                        "   from \n" +
                        "   video v,\n" +
                        "   " + ListTables.VIDEO_LIST_TABLE + " vl \n" +
                        "WHERE\n" +
                        "        (" +
                        "(" +
                        "v." + VideoStore.Video.VideoColumns.SCRAPER_M_ONLINE_ID + " = vl." + VideoStore.VideoList.Columns.M_ONLINE_ID + " " +
                        " AND v." + VideoStore.Video.VideoColumns.SCRAPER_M_ONLINE_ID + " NOT NULL" +
                        " OR v." + VideoStore.Video.VideoColumns.SCRAPER_E_ONLINE_ID + " = vl." + VideoStore.VideoList.Columns.E_ONLINE_ID + " " +
                        " AND v." + VideoStore.Video.VideoColumns.SCRAPER_E_ONLINE_ID + " NOT NULL) " +
                        " AND " + LoaderUtils.HIDE_USER_HIDDEN_FILTER +
                        " AND vl." + VideoStore.List.Columns.SYNC_STATUS + " != " + VideoStore.List.SyncStatus.STATUS_DELETED +
                        " AND vl." + VideoStore.VideoList.Columns.LIST_ID + " = ?)";
                try (Cursor cursor = mResolver.query(VideoStore.RAW_QUERY, null, selection, new String[]{mPlaylistId + ""}, null)) {
                    if (cursor != null && cursor.getCount() > 0) {
                        if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: cursor not null");
                        int movieIdColumn = cursor.getColumnIndex(VideoStore.VideoList.Columns.M_ONLINE_ID);
                        int episodeIdColumn = cursor.getColumnIndex(VideoStore.VideoList.Columns.E_ONLINE_ID);
                        while (cursor.moveToNext()) {
                            long episodeId = cursor.getLong(episodeIdColumn);
                            long movieId = cursor.getLong(movieIdColumn);
                            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: episodeId {}, movieId {}", episodeId, movieId);
                            if (currentEpisodeId != -1 && currentEpisodeId == episodeId) {
                                useNextVideo = true;
                            } else if (currentMovieId != -1 && currentMovieId == movieId) {
                                useNextVideo = true;
                            } else if (useNextVideo) { //previous was our video, this one is different, use Uri
                                int dataColumn = cursor.getColumnIndex(VideoStore.MediaColumns.DATA);
                                if (dataColumn >= 0) {
                                    nextUri = Uri.parse(cursor.getString(dataColumn));
                                    return new Result(nextUri, nextId);
                                }
                            }
                        }
                    } else {
                        if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: cursor null");
                    }
                }
                if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: found nothing");
                return null;
            }
        }
        if (!UriUtils.isImplementedByFileCore(mUri)) {// when we can't list folder
            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: scheme for {} not supported -> cannot list folder thus no next...", mUri);
            return null;
        }
        /*
            If we don't have a list of files set by arguments, we need to create one
         */
        if (mUri != null) {
            if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: trying to find next for mUri {}", mUri);

            // Only use episode logic for binge mode, not for folder modes
            if (binge) {
                String[] projection1 = new String[]{VideoStore.MediaColumns.DATA, VideoStore.Files.FileColumns._ID, VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE, VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID, VideoStore.Video.VideoColumns.SCRAPER_E_SEASON};
                String[] args1 = new String[]{FileUtils.getMediaDbPath(mUri)};
                String selection1 = VideoStore.MediaColumns.DATA + "=?";
                //retrieve episode number
                Cursor cursor1 = mResolver.query(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, projection1, selection1, args1, VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE);
                if (cursor1 != null && cursor1.getCount() > 0) {
                    if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: found next episodes");

                    int episodeColumn = cursor1.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_EPISODE);
                    int seasonColumn = cursor1.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_E_SEASON);
                    int showColumn = cursor1.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_SHOW_ID);

                    cursor1.moveToFirst();
                    int episode = cursor1.getInt(episodeColumn);
                    int season = cursor1.getInt(seasonColumn);
                    long show = cursor1.getLong(showColumn);
                    if (cursor1 != null) cursor1.close();
                    if (show > 0 && season >= 0 && episode >= 0) {
                        if (log.isDebugEnabled()) log.debug("current episode : {} {}", episode, mUri);
                        Result result = findEpisode(episode + 1, season, show);
                        if (result != null)
                            return result;
                        else {
                            result = findEpisode(-1, season + 1, show);
                            if (result != null)
                                return result;
                        }

                    }
                }
                if (cursor1 != null) cursor1.close();
            }
            if (! binge) {
                int bucketId = FileUtils.getBucketId(mUri);
                if (log.isDebugEnabled()) log.debug("UpdateNextTask.Result: trying to find for bucketId {}", bucketId);
                Cursor cursor;
                // 1. Try to find the next video in the database
                cursor = getNextInBucket(mResolver, bucketId, mUri.toString());
                if (cursor != null) {
                    try {
                        if (cursor.moveToFirst()) {
                            int dataColumn = cursor.getColumnIndex(VideoStore.Files.FileColumns.DATA);
                            int idColumn = cursor.getColumnIndex(VideoStore.Files.FileColumns._ID);
                            if (dataColumn >= 0) nextUri = Uri.parse(cursor.getString(dataColumn));
                            if (idColumn >= 0) nextId = cursor.getInt(idColumn);
                            if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - next via getNextInBucket(DB):{}", repeatFolder, nextUri);
                            return new Result(nextUri, nextId);
                        } else {
                            if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - getNextInBucket empty cursor, will try filesystem", repeatFolder);
                        }
                    } finally {
                        cursor.close();
                    }
                } else {
                    if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - getNextInBucket null cursor, will try filesystem", repeatFolder);
                }

                if (repeatFolder) {
                    // 2. Try to find the first video in that folder in the database
                    cursor = getFirstInBucket(mResolver, bucketId);
                    if (cursor != null) {
                        try {
                            if (cursor.moveToFirst()) {
                                int dataColumn = cursor.getColumnIndex(VideoStore.Files.FileColumns.DATA);
                                int idColumn = cursor.getColumnIndex(VideoStore.Files.FileColumns._ID);
                                if (dataColumn >= 0) nextUri = Uri.parse(cursor.getString(dataColumn));
                                if (idColumn >= 0) nextId = cursor.getInt(idColumn);
                                if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - next via getFirstInBucket(DB):{}", repeatFolder, nextUri);
                                return new Result(nextUri, nextId);
                            } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - getNextInBucket empty cursor!?", repeatFolder);
                        } finally {
                            cursor.close();
                        }
                    } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - getFirstInBucket null cursor!?", repeatFolder);
                }
                // 3. try to find the next file within the filesystem
                if (mUri.getScheme() == null)
                    mUri = VideoUtils.getFileUriFromMediaLibPath(mUri.toString());
                Uri parentUri = FileUtils.getParentUrl(mUri);
                if (parentUri != null) {
                    RawLister lister = RawListerFactoryWithUpnp.getRawListerForUrl(parentUri);

                    try {
                        List<MetaFile2> files = lister.getFileList();
                        if (files != null && files.size() > 0) {
                            List<MetaFile2> filteredList = new ArrayList<MetaFile2>();
                            //filter folder
                            for (int i = 0; i < files.size(); i++) {
                                if (files.get(i).isFile()) {
                                    String mimeType = files.get(i).getMimeType();
                                    if (mimeType != null && mimeType.startsWith("video/"))
                                        filteredList.add(files.get(i));
                                }
                            }
                            final Comparator<? super MetaFile2> comparator = new FileComparator().selectFileComparator(ListingEngine.SortOrder.SORT_BY_NAME_ASC);
                            Collections.sort(filteredList, comparator);
                            int total = filteredList.size();
                            int current = -1;
                            // try to find the current video in the list
                            for (int i = 0; i < filteredList.size(); i++) {
                                if (FileUtils.getMediaDbPath(mUri).equals(FileUtils.getMediaDbPath(filteredList.get(i).getUri()))) {
                                    current = i;
                                    break;
                                }
                            }
                            // if it is found
                            if (current != -1) {
                                int next = current + 1;
                                // when repeat folder, just modulo
                                if (repeatFolder) {
                                    nextUri = filteredList.get(next % total).getUri();
                                    if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - next via filesystem:{}", repeatFolder, nextUri);
                                    return new Result(nextUri, nextId);
                                } else if (next < total) {
                                    // in no repeat more, check that next still in list
                                    nextUri = filteredList.get(next).getUri();
                                    if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - next via filesystem:{}", repeatFolder, nextUri);
                                    return new Result(nextUri, nextId);
                                } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - no next in filesystem, it's the last:{}", repeatFolder, mUri);
                            } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - could not find video in list:{}", repeatFolder, mUri);
                        } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - could not list files / empty dir:{}", repeatFolder, mUri);
                    } catch (IOException e) {
                        log.error("UpdateNextTask.Result: caught IOException ", e);
                    } catch (AuthenticationException e) {
                        log.error("UpdateNextTask.Result: caught AuthenticationException ", e);
                    } catch (SftpException e) {
                        log.error("UpdateNextTask.Result: caught SftpException ", e);
                    } catch (JSchException e) {
                        log.error("UpdateNextTask.Result: caught JSchException ", e);
                    }
                } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - no parent file:{}", repeatFolder, mUri);
            }
        } else if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - not a local file:{}", repeatFolder, mUri);

        if (log.isDebugEnabled()) log.debug("updateNextVideo({}) - No next found", repeatFolder);
        return null;
    }

    public void execute(boolean repeatFolder, boolean binge) {
        mFuture = executor.submit(() -> run(repeatFolder, binge));
        executor.execute(() -> {
            try {
                Result result = mFuture.get();
                if (!isCancelled) {
                    handler.post(() -> {
                        if (isCancelled) return;
                        if (log.isDebugEnabled()) log.debug("onPostExecute: result={}, mListener={}", (result != null ? result.uri : "null"), (mListener != null ? "set" : "null"));
                        if (mListener != null) {
                            if (result != null) {
                                if (log.isDebugEnabled()) log.debug("onPostExecute: calling mListener.onResult with uri={}, id={}", result.uri, result.id);
                                mListener.onResult(result.uri, result.id);
                            } else {
                                if (log.isDebugEnabled()) log.debug("onPostExecute: calling mListener.onResult with null uri");
                                mListener.onResult(null, -1);
                            }
                        } else {
                            if (log.isDebugEnabled()) log.debug("onPostExecute: mListener is null, cannot call onResult");
                        }
                    });
                }
            } catch (ExecutionException | InterruptedException | CancellationException e) {
                if (!isCancelled) log.error("UpdateNextTask error", e);
            } finally {
                executor.shutdown();
            }
        });
    }

    public void cancel(boolean mayInterruptIfRunning) {
        isCancelled = true;
        if (mFuture != null) mFuture.cancel(mayInterruptIfRunning);
        if (mayInterruptIfRunning) executor.shutdownNow();
        else executor.shutdown();
    }

    public Result get() throws ExecutionException, InterruptedException {
        try {
            return mFuture != null ? mFuture.get() : null;
        } catch (CancellationException e) {
            return null;
        }
    }
}
