// Copyright 2017 Archos SA
// Copyright 2020 Courville Software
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

package com.archos.mediacenter.video.leanback.details;

import android.annotation.SuppressLint;

import android.app.Activity;
import android.app.ActivityOptions;
import android.app.Dialog;
import android.content.ContentValues;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.drawable.BitmapDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.transition.Slide;
import android.transition.Transition;
import android.util.Pair;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.Toast;

import java.util.Locale;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.IntentSenderRequest;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AlertDialog;
import androidx.core.content.ContextCompat;
import androidx.core.os.BundleCompat;
import androidx.fragment.app.DialogFragment;
import androidx.leanback.app.DetailsFragmentWithLessTopOffset;
import androidx.leanback.widget.Action;
import androidx.leanback.widget.ArrayObjectAdapter;
import androidx.leanback.widget.ClassPresenterSelector;
import androidx.leanback.widget.DetailsOverviewRow;
import androidx.leanback.widget.FullWidthDetailsOverviewSharedElementHelper;
import androidx.leanback.widget.HeaderItem;
import androidx.leanback.widget.ListRow;
import androidx.leanback.widget.ListRowPresenter;
import androidx.leanback.widget.ObjectAdapter;
import androidx.leanback.widget.OnActionClickedListener;
import androidx.leanback.widget.OnItemViewClickedListener;
import androidx.leanback.widget.Presenter;
import androidx.leanback.widget.Row;
import androidx.leanback.widget.RowPresenter;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;
import androidx.palette.graphics.Palette;
import androidx.preference.PreferenceManager;

import com.archos.environment.ArchosFeatures;
import com.archos.environment.ArchosUtils;
import com.archos.environment.NetworkState;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.FileUtilsQ;
import com.archos.filecorelibrary.NetworkInitialization;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.utils.trakt.TraktService;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;
import com.archos.mediacenter.utils.videodb.XmlDb;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.BootupRecommandationService;
import com.archos.mediacenter.video.browser.BrowserByIndexedVideos.lists.ListDialog;
import com.archos.mediacenter.video.browser.Delete;
import com.archos.mediacenter.video.browser.adapters.mappers.TvshowCursorMapper;
import com.archos.mediacenter.video.browser.adapters.mappers.VideoCursorMapper;
import com.archos.mediacenter.video.browser.adapters.object.Episode;
import com.archos.mediacenter.video.browser.adapters.object.Movie;
import com.archos.mediacenter.video.browser.adapters.object.NonIndexedVideo;
import com.archos.mediacenter.video.browser.adapters.object.Tvshow;
import com.archos.mediacenter.video.browser.adapters.object.Video;
import com.archos.mediacenter.video.browser.loader.EpisodesLoader;
import com.archos.mediacenter.video.browser.loader.MoviesLoader;
import com.archos.mediacenter.video.browser.loader.NextEpisodeLoader;
import com.archos.mediacenter.video.browser.loader.TvshowLoader;
import com.archos.mediacenter.video.browser.loader.VideoLoader;
import com.archos.mediacenter.video.browser.subtitlesmanager.SubtitleManager;
import com.archos.mediacenter.video.info.MultipleVideoLoader;
import com.archos.mediacenter.video.info.SortByFavoriteSources;
import com.archos.mediacenter.video.info.VideoIndexing;
import com.archos.mediacenter.video.info.VideoInfoActivity;
import com.archos.mediacenter.video.info.VideoInfoCommonClass;
import com.archos.mediacenter.video.leanback.CompatibleCursorMapperConverter;
import com.archos.mediacenter.video.leanback.DetailsBackdropController;
import com.archos.mediacenter.video.leanback.adapter.object.WebPageLink;
import com.archos.mediacenter.video.leanback.channels.ChannelManager;
import com.archos.mediacenter.video.leanback.channels.WatchNextManager;
import com.archos.mediacenter.video.leanback.filebrowsing.ListingActivity;
import com.archos.mediacenter.video.leanback.movies.AllMoviesGridFragment;
import com.archos.mediacenter.video.leanback.overlay.Overlay;
import com.archos.mediacenter.video.leanback.presenter.PresenterUtils;
import com.archos.mediacenter.video.leanback.presenter.ScraperImageBackdropPresenter;
import com.archos.mediacenter.video.leanback.presenter.ScraperImagePosterPresenter;
import com.archos.mediacenter.video.leanback.presenter.TrailerPresenter;
import com.archos.mediacenter.video.leanback.presenter.VideoBadgePresenter;
import com.archos.mediacenter.video.leanback.presenter.WebLinkPresenter;
import com.archos.mediacenter.video.leanback.scrapping.ManualVideoScrappingActivity;
import com.archos.mediacenter.video.leanback.tvshow.TvshowActivity;
import com.archos.mediacenter.video.leanback.tvshow.TvshowFragment;
import com.archos.mediacenter.video.leanback.wizard.SubtitlesWizardActivity;
import com.archos.mediacenter.video.picasso.ThumbnailRequestHandler;
import com.archos.mediacenter.video.player.PlaybackExitInfo;
import com.archos.mediacenter.video.player.PlaybackExitInfoCache;
import com.archos.mediacenter.video.player.PlaybackOriginCache;
import com.archos.mediacenter.video.player.PlayerActivity;
import com.archos.mediacenter.video.ui.NovaProgressDialog;
import com.archos.mediacenter.video.utils.DbUtils;
import com.archos.mediacenter.video.utils.ExternalPlayerResultListener;
import com.archos.mediacenter.video.utils.ExternalPlayerWithResultStarter;
import com.archos.mediacenter.video.utils.PlayUtils;
import com.archos.mediacenter.video.utils.SimplifiedModeManager;
import com.archos.mediacenter.video.utils.StoreRatingDialogBuilder;
import com.archos.mediacenter.video.utils.SubtitlesDownloaderActivity2;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.mediacenter.video.utils.ThemeManager;
import com.archos.mediacenter.video.utils.VideoPreferencesCommon;
import com.archos.mediacenter.video.utils.WebUtils;
import com.archos.mediaprovider.video.VideoStore;
import com.archos.mediaprovider.video.VideoStoreInternal;
import com.archos.mediascraper.BaseTags;
import com.archos.mediascraper.EpisodeTags;
import com.archos.mediascraper.MovieTags;
import com.archos.mediascraper.Scraper;
import com.archos.mediascraper.ScraperImage;
import com.archos.mediascraper.ScraperTrailer;
import com.archos.mediascraper.ShowTags;
import com.archos.mediascraper.VideoTags;
import com.squareup.picasso.Picasso;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class VideoDetailsFragment extends DetailsFragmentWithLessTopOffset implements LoaderManager.LoaderCallbacks<Cursor>, PlayUtils.SubtitleDownloadListener, SubtitleInterface, Delete.DeleteListener, XmlDb.ResumeChangeListener, ExternalPlayerWithResultStarter {

    private static final Logger log = LoggerFactory.getLogger(VideoDetailsFragment.class);

    /** A serialized com.archos.mediacenter.video.leanback.adapter.object.Video */
    public static final String EXTRA_VIDEO = "VIDEO";
    public static final String EXTRA_NEXT_EPISODE = VideoInfoActivity.EXTRA_NEXT_EPISODE;
    public static final String EXTRA_LIST_ID = "list_id";
    public static final String EXTRA_FORCE_VIDEO_SELECTION = "force_video_selection";
    /** The id of the video in the MediaDB (long) */
    public static final String EXTRA_VIDEO_ID = VideoInfoActivity.EXTRA_VIDEO_ID;

    public static final String EXTRA_LAUNCHED_FROM_PLAYER = VideoInfoActivity.EXTRA_LAUNCHED_FROM_PLAYER;

    public static final String EXTRA_SHOULD_LOAD_BACKDROP = "should_load_backdrop";
    public static final String EXTRA_DETAILS_LAUNCH_UPTIME_MS = "details_launch_uptime_ms";
    public static final String EXTRA_HAS_SHARED_ELEMENT = "has_shared_element";
    public static final String EXTRA_DETAILS_COLOR = "extra_details_color";


    public static final int REQUEST_CODE_LOCAL_RESUME_AFTER_ADS_ACTIVITY = 985;
    public static final int REQUEST_CODE_REMOTE_RESUME_AFTER_ADS_ACTIVITY = 986;
    public static final int REQUEST_CODE_SUBTITLES_ACTIVITY                 = 987;
    public static final int REQUEST_CODE_RESUME_AFTER_ADS_ACTIVITY          = 988;
    public static final int REQUEST_CODE_PLAY_FROM_BEGIN_AFTER_ADS_ACTIVITY = 989;
    public static final int PLAY_ACTIVITY_REQUEST_CODE = 990;

    private static final int INDEX_MAIN = 0;
    private static final int INDEX_FILELIST =1;
    private   int INDEX_SUBTITLES = 1;
    private   int INDEX_FILEDETAILS = 2;

    /** pre-play subtitle download dialog is displayed only in case the wait is long than DIALOG_LAUNCH_DELAY_MS */
    private static final int DIALOG_LAUNCH_DELAY_MS = 2000;

    /** The video for which we are displaying the details. This object is updated each time we have a DB update */
    private Video mVideo;
    private static boolean mIsVideoWatched = false; // TOFIX: adding internal state since trakt sync can occur much later

    /** DB id of the video to display (in case we do not get the video object directly)*/
    private long mVideoIdFromPlayer = -1;

    /** If we don't have the video object and we don't have the video ID, we must at least have the file path (non indexed case)*/
    private String mVideoPathFromPlayer;

    /** given by PlayerActivity when we are launched by it */
    private boolean mLaunchedFromPlayer;

    private boolean mRepeatModeDetected = false;

    /** given by PlayerActivity when we are launched by it */
    private VideoMetadata mVideoMetadataFromPlayer;

    /** given by PlayerActivity when we are launched by it */
    private int mPlayerType;

    private long mOnlineId = -1;

    /**
     * Flag to update all when back from player, because a lot of things may have been changed in the Video Details
     * launched from the player (VideoDetailsOverlayActivity)
     * In that case we did not get the update from the Loader because we were in background
     */
    private boolean mResumeFromPlayer;
    private final ViewTreeObserver.OnWindowFocusChangeListener mReturnFocusListener = hasFocus -> {
        if (hasFocus) mResumeFromPlayer = false;
    };

    /** Prefer the exact source that just played on the first loader pass after returning from the player. */
    private boolean mPreferPlaybackMatch;

    private boolean mFirstOnResume = true;

    /** Monotonic start time supplied by the clicked card; -1 for non-card entry points. */
    private long mDetailsLaunchUptimeMs = -1;

    private void traceDetails(String event) {
        if (log.isDebugEnabled()) {
            long now = SystemClock.elapsedRealtime();
            String elapsed = mDetailsLaunchUptimeMs >= 0 ? String.valueOf(now - mDetailsLaunchUptimeMs) : "n/a";
            log.debug("details-timing: event={}, sinceTapMs={}", event, elapsed);
        }
    }

    private Overlay mOverlay;

    private ArchosDetailsOverviewRowPresenter mOverviewRowPresenter;
    private VideoDetailsDescriptionPresenter mDescriptionPresenter;
    private ArrayObjectAdapter mAdapter;
    private FileDetailsRow mFileDetailsRow;
    private SubtitlesDetailsRow mSubtitlesDetailsRow;
    private Row mPlotAndGenresRow;
    private Row mCastRow;
    private Row mPostersRow;
    private Row mBackdropsRow;

    private DetailsOverviewRow mDetailsOverviewRow;

    private DetailRowBuilderTask mDetailRowBuilderTask;
    private DetailsBackdropController mBackdropController;

    public void setCurrentlyDisplayedBackdropFile(java.io.File file) {
        if (mBackdropController != null) {
            mBackdropController.setCurrentlyDisplayedFile(file);
        }
    }
    private VideoInfoTask mVideoInfoTask;
    private FullScraperTagsTask mFullScraperTagsTask;
    private NextEpisodeLookupTask mNextEpisodeLookupTask;
    private SubtitleFilesListerTask mSubtitleFilesListerTask;
    private PosterSaverTask mPosterSaverTask;
    private BackdropSaverTask mBackdropSaverTask;
    private DialogRetrieveSubtitles mDialogRetrieveSubtitles;
    private boolean mDownloadingSubs;

    List<SubtitleManager.SubtitleFile> mExternalSubtitles;

    /** the next episode, if there is one */
    Episode mNextEpisode;
    private PlaybackExitInfo mPlaybackExitInfo;
    private boolean mIsTvEpisode = false;
    private boolean mHasRetrievedDetails;
    private Handler mHandler;
    private ListRow mTrailersRow;
    private ThumbnailAsyncTask mThumbnailAsyncTask;
    private Bitmap mThumbnail;
    private boolean mAnimationIsRunning;
    private int mColor;
    private static int dominantColor = 0;
    private ArrayList<Video> mVideoList;
    private ArrayObjectAdapter mFileListAdapter;
    private SelectableListRow mFileListRow;
    private boolean giveOldVideo;
    private SelectableListRowPresenter mFileListRowPresenter;
    private boolean mSelectCurrentVideo;
    private Bitmap mPoster;
    private HashMap<Uri, List<SubtitleManager.SubtitleFile>> mSubtitleListCache;
    private HashMap<String, VideoMetadata> mVideoMetadateCache;
    private VideoBadgePresenter mVideoBadgePresenter;
    private boolean mShouldLoadBackdrop;
    private boolean mFirst = true;
    private VideoActionAdapter mVideoActionAdapter;
    private final VideoIndexing mVideoIndexing = new VideoIndexing();

    private boolean mShouldUpdateRemoteResume;
    private boolean mShouldDisplayRemoveFromList;
    private boolean mShouldDisplayConfirmDelete = false;

    private boolean isFilePlayable = true;

    private static final String SAVED_DELETE_URIS = "saved_delete_uris";
    private static final String SAVED_DELETE_OPERATION = "saved_delete_operation";
    private static final String SAVED_DELETE_FILE_SIZE = "saved_delete_file_size";

    private Delete delete;
    private List<Uri> deleteUrisList = null;
    private int deleteOperation = Delete.OP_SINGLE_FILE;
    private long deleteFileSize = 0L;

    private final ActivityResultLauncher<Intent> playLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> ExternalPlayerResultListener.getInstance().onActivityResult(
                    PLAY_ACTIVITY_REQUEST_CODE, result.getResultCode(), result.getData()));

    private final ActivityResultLauncher<Intent> subtitleLauncher = registerForActivityResult(
            new ActivityResultContracts.StartActivityForResult(),
            result -> {
                if (result.getResultCode() == Activity.RESULT_OK) {
                    if (log.isDebugEnabled()) log.debug("Get RESULT_OK from SubtitlesDownloaderActivity/SubtitlesWizardActivity");
                    if (mSubtitleFilesListerTask != null) {
                        mSubtitleFilesListerTask.cancel();
                    }
                    mSubtitleFilesListerTask = new SubtitleFilesListerTask(getActivity());
                    mSubtitleFilesListerTask.execute(mVideo);
                }
            });

    private final ActivityResultLauncher<IntentSenderRequest> deleteLauncher = registerForActivityResult(
            new ActivityResultContracts.StartIntentSenderForResult(),
            result -> { // result can be RESULT_OK, RESULT_CANCELED
                Context context = getActivity();
                if (log.isDebugEnabled()) log.debug("ActivityResultLauncher deleteLauncher: result {}", result.toString());
                if (delete == null && getActivity() != null) {
                    delete = new Delete(VideoDetailsFragment.this, getActivity());
                }
                if (delete != null && deleteUrisList != null && !deleteUrisList.isEmpty()) {
                    boolean isSuccess = result.getResultCode() == Activity.RESULT_OK;
                    delete.completeSystemDelete(deleteUrisList, isSuccess, deleteOperation, deleteFileSize);
                }
            });

    @SuppressWarnings("deprecation") // getSerializableExtra / getParcelableArrayList: API 33+ branch uses typed form; else branch suppressed
    @Override
    public void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                deleteUrisList = savedInstanceState.getParcelableArrayList(SAVED_DELETE_URIS, Uri.class);
            } else {
                deleteUrisList = savedInstanceState.getParcelableArrayList(SAVED_DELETE_URIS);
            }
            deleteOperation = savedInstanceState.getInt(SAVED_DELETE_OPERATION, Delete.OP_SINGLE_FILE);
            deleteFileSize = savedInstanceState.getLong(SAVED_DELETE_FILE_SIZE, 0L);
        }
        mDetailsLaunchUptimeMs = getActivity().getIntent()
                .getLongExtra(EXTRA_DETAILS_LAUNCH_UPTIME_MS, -1);
        traceDetails("fragment-onCreate");
        if (log.isDebugEnabled()) log.debug("onCreate");
        // pass the right deleteLauncher linked to activity
        FileUtilsQ.setDeleteLauncher(deleteLauncher);
        // Keep the player identity across a configuration/process recreation; only a fresh
        // details launch should discard it.
        if (savedInstanceState == null) {
            CustomApplication.resetLastVideoPlayed();
        }

        mSubtitleListCache = new HashMap<>();
        mVideoMetadateCache = new HashMap<>();
        mShouldDisplayRemoveFromList = getActivity().getIntent().getLongExtra(EXTRA_LIST_ID, -1) != -1;

        boolean hasSharedElement = getActivity().getIntent().getBooleanExtra(EXTRA_HAS_SHARED_ELEMENT, true);

        // minSdk is 23 (> 21), so Window.getSharedElementEnterTransition()/
        // Transition.addListener() - both public android.transition APIs - are always
        // available; no need for androidx.leanback's restricted TransitionHelper/
        // TransitionListener wrappers.
        Transition transition = getActivity().getWindow().getSharedElementEnterTransition();
        if(hasSharedElement && transition!=null) {
            mAnimationIsRunning = false;
            transition.addListener(new Transition.TransitionListener() {
                @Override
                public void onTransitionStart(Transition transition) {
                    traceDetails("enter-transition-start");
                    mAnimationIsRunning = true;
                    mOverlay.hide();
                }

                @Override
                public void onTransitionEnd(Transition transition) {
                    traceDetails("enter-transition-end");
                    mAnimationIsRunning = false;
                    if (mThumbnail != null) {
                        mDetailsOverviewRow.setImageBitmap(getActivity(), mThumbnail);
                        mDetailsOverviewRow.setImageScaleUpAllowed(true);

                    }
                    mOverlay.show();
                }

                @Override
                public void onTransitionCancel(Transition transition) {
                    mAnimationIsRunning = false;
                }

                @Override
                public void onTransitionPause(Transition transition) {
                }

                @Override
                public void onTransitionResume(Transition transition) {
                }
            });
        }

        mVideoList = new ArrayList<>();
        mHandler = new Handler(Looper.getMainLooper());
        setTopOffsetRatio(0.5f);
        XmlDb.getInstance().addResumeChangeListener(this);
        int defaultColor = ThemeManager.getInstance(getActivity()).getDetailsPrimaryColor();
        mColor = getActivity().getIntent() != null ? getActivity().getIntent().getIntExtra(EXTRA_DETAILS_COLOR, defaultColor) : defaultColor;
        dominantColor = mColor;
        mDescriptionPresenter = new VideoDetailsDescriptionPresenter();
        mOverviewRowPresenter = new ArchosDetailsOverviewRowPresenter(mDescriptionPresenter);
        if (hasSharedElement) {
            FullWidthDetailsOverviewSharedElementHelper helper = new FullWidthDetailsOverviewSharedElementHelper();
            // The overview row is now created from the intent before the DB reload, so a short
            // layout grace period is sufficient; the former 1s timeout visibly held every open.
            helper.setSharedElementEnterTransition(getActivity(), VideoDetailsActivity.SHARED_ELEMENT_NAME, 200);
            mOverviewRowPresenter.setListener(helper);
        }
        mOverviewRowPresenter.setBackgroundColor(mColor);
        mOverviewRowPresenter.setActionsBackgroundColor(getDarkerColor(mColor));
        mOverviewRowPresenter.setOnActionClickedListener(mOnActionClickedListener);
        mVideoBadgePresenter = new VideoBadgePresenter(getActivity());
        mVideoBadgePresenter.setSelectedBackgroundColor(mColor);
        mFileListAdapter = new ArrayObjectAdapter(mVideoBadgePresenter);
        mFileListRow = new SelectableListRow(new HeaderItem(getString(R.string.video_sources)),mFileListAdapter);

        // allow Video Badges Animation at end of enter transition to prevent a huge animation glitch when opening VideoDetails
        /*
        //getActivity().getWindow().getEnterTransition().addListener(new TransitionListener() {
        TransitionHelper.addTransitionListener(
                TransitionHelper.getEnterTransition(getActivity().getWindow()),
                new TransitionListener() {
                    public void onTransitionCancel(Transition transition) {}
                    public void onTransitionStart(Transition transition) {}
                    public void onTransitionPause(Transition transition) {}
                    public void onTransitionResume(Transition transition) {}
                    public void onTransitionEnd(Transition transition) {
                        if (mDescriptionPresenter != null) {
                            mDescriptionPresenter.allowVideoBadgesAnimation();
                        }
                    }
                }
        );
         */
        Intent intent = getActivity().getIntent();
        mSelectCurrentVideo = intent.getBooleanExtra(EXTRA_FORCE_VIDEO_SELECTION, false) ;

        // The user may have selected a different source or episode since the activity launched.
        mResumeFromPlayer = savedInstanceState != null && savedInstanceState.containsKey(EXTRA_VIDEO);
        Bundle videoExtras = mResumeFromPlayer ? savedInstanceState : intent.getExtras();
        mVideo = videoExtras == null ? null : BundleCompat.getSerializable(videoExtras, EXTRA_VIDEO, Video.class);

        mPlaybackExitInfo = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? intent.getSerializableExtra(PlaybackExitInfo.EXTRA, PlaybackExitInfo.class)
                : (PlaybackExitInfo) intent.getSerializableExtra(PlaybackExitInfo.EXTRA);
        mPreferPlaybackMatch = mPlaybackExitInfo != null;
        mNextEpisode = videoExtras == null ? null : BundleCompat.getSerializable(videoExtras, EXTRA_NEXT_EPISODE, Episode.class);

        // When called from the player we don't have the Video object, but we may have the video id if it is indexed
        if (mVideo==null) {
            mVideoIdFromPlayer = intent.getLongExtra(EXTRA_VIDEO_ID, -1);
            if (mVideoIdFromPlayer == -1) {
                mVideoPathFromPlayer = intent.getData().toString();
            }
        } else { // initialization of watched state
            mIsVideoWatched = mVideo.isWatched();
            applyPlaybackExitInfo(mVideo);
            if (log.isDebugEnabled()) log.debug("onCreate: init mIsVideoWatched={}", mIsVideoWatched);
        }

        mLaunchedFromPlayer = intent.getBooleanExtra(EXTRA_LAUNCHED_FROM_PLAYER, false);
        mShouldLoadBackdrop = intent.getBooleanExtra(EXTRA_SHOULD_LOAD_BACKDROP, true);
        mPlayerType = intent.getIntExtra(VideoInfoActivity.EXTRA_PLAYER_TYPE, -1);
        mVideoMetadataFromPlayer = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                ? intent.getSerializableExtra(VideoInfoActivity.EXTRA_USE_VIDEO_METADATA, VideoMetadata.class)
                : (VideoMetadata) intent.getSerializableExtra(VideoInfoActivity.EXTRA_USE_VIDEO_METADATA);
        
        mBackdropController = new DetailsBackdropController(getActivity(), R.id.details_backdrop,
                VideoInfoCommonClass.getDarkerColor(mColor));
        mBackdropController.attach();

        setOnItemViewClickedListener(new OnItemViewClickedListener() {
            @Override
            public void onItemClicked(Presenter.ViewHolder itemViewHolder, Object item, RowPresenter.ViewHolder rowViewHolder, Row row) {
                if(item instanceof ScraperTrailer){
                    // Breaks AndroidTV acceptance but needed to launch scraper in Youtube app instead of browser
                    Intent browserIntent = new Intent(Intent.ACTION_VIEW, ((ScraperTrailer)item).getUrl());
                    ActivityInfo activityInfo = browserIntent.resolveActivityInfo(getActivity().getPackageManager(), PackageManager.MATCH_DEFAULT_ONLY);
                    if (activityInfo == null) if (log.isDebugEnabled()) log.debug("onCreate.onItemClicked: activity identified null");
                    else if (log.isDebugEnabled()) log.debug("onCreate.onItemClicked: activity identified {}", activityInfo.processName);
                    if (activityInfo != null) {
                        // not used to exclude !activityInfo.processName.equals("com.google.android.tv.frameworkpackagestubs") but was preventing opening youtube on ADTV
                        if (log.isDebugEnabled()) log.debug("onCreate.onItemClicked: browserintent on {} with activityInfo {}", ((ScraperTrailer)item).getUrl(), activityInfo.processName);
                        startActivity(browserIntent);
                    }
                    else {
                        String url = ((ScraperTrailer)item).getUrl().toString().replace("https://www.youtube.com/watch", "https://www.youtube.com/tv#/watch");
                        if (log.isDebugEnabled()) log.debug("onCreate.onItemClicked: open url {}", url);
                        WebUtils.openWebLink(getActivity(), url);
                    }
                }
                else if (item instanceof ScraperImage) {
                    if (SimplifiedModeManager.shouldDisableEditAndScrape(getActivity())) {
                        return;
                    }
                    if (row == mPostersRow) {
                        int season = -1;
                        if (mVideo instanceof Episode) {
                            season = ((Episode) mVideo).getSeasonNumber();
                        }
                        mPosterSaverTask = new PosterSaverTask(getActivity(), season);
                        mPosterSaverTask.execute((ScraperImage) item);
                    } else if (row == mBackdropsRow) {
                        mBackdropSaverTask = new BackdropSaverTask(getActivity());
                        mBackdropSaverTask.execute((ScraperImage) item);
                    }
                }

                else if (item instanceof Video) {
                    if (row == mFileListRow) {
                        Video old = mVideo;
                        mVideo = (Video) item;
                        if (log.isDebugEnabled()) log.debug("Video selected");
                        mShouldUpdateRemoteResume = true;
                        if(!smoothUpdateVideo(mVideo, old)){
                            // Full update if this is not a smooth update case
                            if (mDetailRowBuilderTask != null) {
                                mDetailRowBuilderTask.cancel();
                            }

                            fullyReloadVideo(mVideo,mPoster);

                        }
                        LoaderManager.getInstance(VideoDetailsFragment.this).restartLoader(1, null, VideoDetailsFragment.this);

                    }
                }
                else if (item instanceof WebPageLink) {
                    // launch of web browser
                    WebPageLink link = (WebPageLink)item;
                    WebUtils.openWebLink(getActivity(), link.getUrl());
                }
            }
        });


    }

    private int getDarkerColor(int color) {
        float[] hsv = new float[3];
        Color.colorToHSV(color, hsv);
        hsv[2] *= 0.8f;
        return Color.HSVToColor(hsv);
    }

    @Override
    public void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mResumeFromPlayer) {
            outState.putSerializable(EXTRA_VIDEO, mVideo);
            outState.putSerializable(EXTRA_NEXT_EPISODE, mNextEpisode);
        }
        if (deleteUrisList != null) {
            if (delete != null && delete.getCurrentVideoFileToDeleteSize() > 0) {
                deleteFileSize = delete.getCurrentVideoFileToDeleteSize();
            }
            outState.putParcelableArrayList(SAVED_DELETE_URIS, (deleteUrisList instanceof ArrayList) ? (ArrayList<Uri>) deleteUrisList : new ArrayList<>(deleteUrisList));
            outState.putInt(SAVED_DELETE_OPERATION, deleteOperation);
            outState.putLong(SAVED_DELETE_FILE_SIZE, deleteFileSize);
        }
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        mHandler.removeCallbacksAndMessages(null);

        delete = null;
        deleteUrisList = null;

        // Invalidate subtitle cache when fragment is destroyed to ensure fresh enumeration on next browse
        if (mVideo != null) {
            SubtitleManager.invalidateCache(mVideo.getFileUri());
        }

        // Clear the static launcher to prevent memory leak
        FileUtilsQ.setDeleteLauncher(null);
    }

    @Override
    public void onViewCreated(View view, Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        mOverlay = new Overlay(this);

        // The clicked card already provides a Video.  Build a provisional overview immediately
        // so the shared-element helper has a destination hero view before the DB reload and
        // poster decode complete.  onLoadFinished remains the authoritative progressive update.
        if (mVideo != null && mAdapter == null) {
            traceDetails("initial-overview-from-intent");
            Bitmap transitionPoster = VideoDetailsTransitionPosterCache.take(mDetailsLaunchUptimeMs);
            if (transitionPoster != null) traceDetails("transition-poster-reused");
            fullyReloadVideo(mVideo, transitionPoster, false, transitionPoster != null);
        }
    }

    @Override
    public void onDestroyView() {
        mOverlay.destroy();
        delete = null;
        super.onDestroyView();
    }

    @Override
    public void onStop() {
        // Cancel all the async tasks
        // please be aware that even after stopping, the async task continues until background task has finished
        if (mDetailRowBuilderTask != null) mDetailRowBuilderTask.cancel();
        mBackdropController.onStop(!mLaunchedFromPlayer && mVideo != null, mVideo);
        if (mVideoInfoTask != null) mVideoInfoTask.cancel();
        if (mFullScraperTagsTask != null) mFullScraperTagsTask.cancel();
        if (mNextEpisodeLookupTask != null) mNextEpisodeLookupTask.cancel();
        if (mSubtitleFilesListerTask != null) mSubtitleFilesListerTask.cancel();
        if (mPosterSaverTask != null) mPosterSaverTask.cancel();
        if (mBackdropSaverTask != null) mBackdropSaverTask.cancel();
        if (mThumbnailAsyncTask != null) mThumbnailAsyncTask.cancel();
        //do not update remote resume
        if (log.isDebugEnabled()) log.debug("removeParseListener");
        XmlDb.getInstance().removeParseListener(mRemoteDbObserver);
        XmlDb.getInstance().removeResumeChangeListener(this);
        super.onStop();
    }


    @Override
    public void onResume() {
        super.onResume();
        traceDetails("fragment-onResume");
        if (log.isDebugEnabled()) log.debug("onResume");
        mShouldUpdateRemoteResume = true;
        mOverlay.resume();
        if(mResumeFromPlayer && ArchosUtils.isAmazonApk()) {
            mHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    StoreRatingDialogBuilder.displayStoreRatingDialogIfNeeded(getActivity());
                }
            },2000);
        }

        // update video in case of binge watching or repeat mode
        if (log.isDebugEnabled()) log.debug("onResume: mFirstOnResume {}, mResumeFromPlayer {}", mFirstOnResume, mResumeFromPlayer);
        long playerVideoId = CustomApplication.getLastVideoPlayedId();
        Uri playerVideoUri = CustomApplication.getLastVideoPlayedUri();
        // A fresh details launch must never let an old snapshot override a known player identity.
        // The displayed source is only a fallback for a return from playback when that identity
        // has been lost (for example after a fragment recreation).
        long fallbackVideoId = -1;
        Uri fallbackVideoUri = null;
        if (mResumeFromPlayer && playerVideoId < 0 && playerVideoUri == null) {
            fallbackVideoId = mVideo != null ? mVideo.getId() : mVideoIdFromPlayer;
            fallbackVideoUri = mVideo != null ? mVideo.getFileUri()
                    : (mVideoPathFromPlayer != null ? Uri.parse(mVideoPathFromPlayer) : null);
        }
        PlaybackExitInfo exitInfo = PlaybackExitInfoCache.take(playerVideoId, playerVideoUri,
                fallbackVideoId, fallbackVideoUri);
        if (exitInfo != null) {
            mPlaybackExitInfo = exitInfo;
            mPreferPlaybackMatch = true;
            applyPlaybackExitInfoToCurrentVideo();
        }
        if (mVideo != null) if (log.isDebugEnabled()) log.debug("onResume: current mVideo {}({}), playerVideo {}({}), mVideoIdFromPlayer {}, mVideoFromPlayer {}({})", mVideo.getFileUri(), mVideo.getId(), playerVideoUri, playerVideoId, mVideoIdFromPlayer, mVideoPathFromPlayer, mVideoIdFromPlayer);
        else if (log.isDebugEnabled()) log.debug("onResume: current mVideo is null");
        if (mVideo != null && ((playerVideoId >= 0 && mVideo.getId() != playerVideoId) ||
            (playerVideoUri != null && !mVideo.getFileUri().equals(playerVideoUri)))) {
            if (log.isDebugEnabled()) log.debug("onResume: different playerVideo and mVideo detected!");
            mVideoPathFromPlayer = playerVideoUri != null ? playerVideoUri.toString() : null;
            mVideoIdFromPlayer = playerVideoId;
            if (log.isDebugEnabled()) log.debug("onResume: not the same video than before (repeat mode?) target is {}", mVideoPathFromPlayer);
            // get mVideo set to new video
            CursorLoader loader = playerVideoUri != null
                    ? new MultipleVideoLoader(getActivity(), mVideoPathFromPlayer)
                    : new MultipleVideoLoader(getActivity(), playerVideoId);
            Cursor c = loader.loadInBackground();
            if (c != null && c.getCount()>0) {
                mVideo = findPlayedVideoInCursor(c, playerVideoId, playerVideoUri);
                if (mVideo != null) {
                    if (log.isDebugEnabled()) log.debug("onResume: yay we get a new video {}", mVideo.getFilePath());
                    // The successor belongs to the episode that was displayed before playback.
                    // Do not let Next reopen that episode while the new episode is loading.
                    mNextEpisode = null;
                    updateNextEpisodeActions();
                    mRepeatModeDetected = true; // to signal smoothUpdateVideo that it should all details since video is different from initial one
                }
            } else {
                if (log.isDebugEnabled()) log.debug("onResume: oops no video found");
            }
            if (c != null)
                c.close();
            mFirstOnResume = true; // trigger reload of the info
        }

        if (!mFirstOnResume && !mResumeFromPlayer && mVideo != null && mDetailsOverviewRow != null
                && mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
            ((VideoActionAdapter) mDetailsOverviewRow.getActionsAdapter()).update(
                    mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList,
                    mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
        }

        // Launch the first details task
        if (mFirstOnResume) {
            if (log.isDebugEnabled()) log.debug("onResume: mFirstOnResume");
            if (mVideo!=null) {
                if(mThumbnailAsyncTask!=null)
                    mThumbnailAsyncTask.cancel();
            }
            // We start the loader in all cases to get DB updates that will trigger details update if need be
            traceDetails("details-loader-restart-requested");
            LoaderManager.getInstance(this).restartLoader(1, null, this);
        }
        // Update the details when back from player (we may have miss some DB updates while in background)
        else if (mResumeFromPlayer) {
            if (log.isDebugEnabled()) log.debug("onResume: mResumeFromPlayer");
            LoaderManager.getInstance(this).restartLoader(1, null, this);

            if (mSubtitleFilesListerTask !=null) {
                mSubtitleFilesListerTask.cancel();
            }
            mSubtitleFilesListerTask = new SubtitleFilesListerTask(getActivity());
            mSubtitleFilesListerTask.execute(mVideo);
        }

        // reset flags
        // Android may briefly resume a recreated activity behind the still-playing video.
        if (mResumeFromPlayer && exitInfo == null && !requireView().hasWindowFocus()) {
            requireView().getViewTreeObserver().addOnWindowFocusChangeListener(mReturnFocusListener);
        } else {
            mResumeFromPlayer = false;
        }
        mFirstOnResume = false;

        // The details update below owns the initial backdrop request.  Starting one here as well
        // used to race the scraper-tag request and could replace the backdrop during the enter animation.
        if (!mLaunchedFromPlayer) mBackdropController.restoreIfNeeded();

    }

    private Video findPlayedVideoInCursor(Cursor cursor, long playerVideoId, Uri playerVideoUri) {
        if (cursor == null || !cursor.moveToFirst())
            return null;
        CompatibleCursorMapperConverter mapper = new CompatibleCursorMapperConverter(new VideoCursorMapper());
        Video fallback = null;
        do {
            Video video = (Video) mapper.convert(cursor);
            if (fallback == null)
                fallback = video;
            if (isPlayedVideo(video, playerVideoId, playerVideoUri))
                return video;
        } while (cursor.moveToNext());
        return fallback;
    }

    private boolean isPlayedVideo(Video video, long playerVideoId, Uri playerVideoUri) {
        if (video == null)
            return false;
        if (playerVideoId >= 0 && video.getId() == playerVideoId)
            return true;
        Uri videoUri = video.getFileUri();
        return playerVideoUri != null && videoUri != null
                && (playerVideoUri.equals(videoUri) || playerVideoUri.toString().equals(videoUri.toString()));
    }

    private boolean matchesPlaybackVideo(Video video) {
        if (mPlaybackExitInfo != null && mPlaybackExitInfo.matches(video)) {
            return true;
        }
        if (mVideoIdFromPlayer >= 0 && video.getId() == mVideoIdFromPlayer) {
            return true;
        }
        if (mVideoPathFromPlayer == null) {
            return false;
        }
        Uri playedUri = Uri.parse(mVideoPathFromPlayer);
        if (isPlayedVideo(video, -1, playedUri)) {
            return true;
        }
        Uri streamingUri = video.getStreamingUri();
        return streamingUri != null && mVideoPathFromPlayer.equals(streamingUri.toString());
    }

    private static boolean isSameVideo(Video first, Video second) {
        if (first == null || second == null) {
            return false;
        }
        if (first == second) {
            return true;
        }
        if (first.getId() >= 0 && first.getId() == second.getId()) {
            return true;
        }
        Uri firstUri = first.getFileUri();
        Uri secondUri = second.getFileUri();
        return firstUri != null && secondUri != null
                && firstUri.toString().equals(secondUri.toString());
    }

    @Override
    public void onPause() {
        requireView().getViewTreeObserver().removeOnWindowFocusChangeListener(mReturnFocusListener);
        super.onPause();
        if (log.isDebugEnabled()) log.debug("onPause");
        mOverlay.pause();
    }

    final OnActionClickedListener mOnActionClickedListener = new OnActionClickedListener() {
        @Override
        public void onActionClicked(Action action) {
            VideoMetadata mMetadata = mVideo.getMetadata();
            isFilePlayable = true;
            // test from FileDetailsRowPresenter to check if file is playable
            if (mMetadata != null) {
                if (mMetadata.getFileSize() == 0 && mMetadata.getVideoTrack() == null && mMetadata.getAudioTrackNb() == 0) {
                    // sometimes metadata are set to zero but the file is there, can be due to libavosjni not loaded
                    isFilePlayable = false;
                }
            }
            if(action.getId() == VideoActionAdapter.ACTION_LOCAL_RESUME){
                if (isFilePlayable) {
                    startAds(REQUEST_CODE_LOCAL_RESUME_AFTER_ADS_ACTIVITY);
                } else {
                    Toast.makeText(getActivity(), R.string.player_err_cantplayvideo, Toast.LENGTH_SHORT).show();
                }
            }
            if (action.getId() == VideoActionAdapter.ACTION_RESUME) {
                if (isFilePlayable) {
                    startAds(REQUEST_CODE_RESUME_AFTER_ADS_ACTIVITY);
                } else {
                    Toast.makeText(getActivity(), R.string.player_err_cantplayvideo, Toast.LENGTH_SHORT).show();
                }
            }
            if (action.getId() == VideoActionAdapter.ACTION_REMOTE_RESUME) {
                startAds(REQUEST_CODE_REMOTE_RESUME_AFTER_ADS_ACTIVITY);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_PLAY_FROM_BEGIN || action.getId() == VideoActionAdapter.ACTION_PLAY) {
                if (isFilePlayable) {
                    startAds(REQUEST_CODE_PLAY_FROM_BEGIN_AFTER_ADS_ACTIVITY);
                } else {
                    Toast.makeText(getActivity(), R.string.player_err_cantplayvideo, Toast.LENGTH_SHORT).show();
                }
            }
            else if (action.getId() == VideoActionAdapter.ACTION_LIST_EPISODES) {
                if (mVideo instanceof Episode) {
                    // In this case mVideo is a tvshow Episode
                    Episode mEpisode = (Episode) mVideo;
                    // ShowId is obtained via EpisodeTags
                    EpisodeTags tagsE = (EpisodeTags) mVideo.getFullScraperTags(getActivity());
                    long mShowId = tagsE.getShowId();
                    // TvshowLoader is a CursorLoader
                    TvshowLoader mTvshowLoader = new TvshowLoader(getActivity(), mShowId);
                    Cursor mCursor = mTvshowLoader.loadInBackground();
                    if (mCursor != null && mCursor.getCount() > 0) {
                        mCursor.moveToFirst();
                        TvshowCursorMapper mTvShowCursorMapper = new TvshowCursorMapper();
                        mTvShowCursorMapper.bindColumns(mCursor);
                        Tvshow mTvshow = (Tvshow) mTvShowCursorMapper.bind(mCursor);
                        final Intent intent = new Intent(getActivity(), TvshowActivity.class);
                        intent.putExtra(TvshowFragment.EXTRA_TVSHOW, mTvshow);
                        // Launch next activity with slide animation
                        // Starting from lollipop we need to give an empty "SceneTransitionAnimation" for this to work
                        mOverlay.hide(); // hide the top-right overlay else it slides across the screen!
                        startActivity(intent, ActivityOptions.makeSceneTransitionAnimation(getActivity()).toBundle());
                        // Delay the finish the "old" activity, else it breaks the animation
                        mHandler.postDelayed(new Runnable() {
                            public void run() {
                                Activity activity = getActivity();
                                if (activity != null) activity.finish(); // better safe than sorry
                            }
                        }, 1000);
                    }
                }
            }
            else if (action.getId() == VideoActionAdapter.ACTION_NEXT_EPISODE) {
                if (mNextEpisode != null) {
                    Video nextEp = mNextEpisode;
                    if (log.isDebugEnabled()) log.debug("ACTION_NEXT_EPISODE: in-place reload from {} to {}", mVideo, nextEp);
                    cancelPendingEpisodeTasks();
                    mVideo = nextEp;
                    mIsVideoWatched = nextEp.isWatched();
                    mShouldUpdateRemoteResume = true;
                    mNextEpisode = null;
                    mShouldLoadBackdrop = true;
                    fullyReloadVideo(nextEp, null, false);
                    // focus stayed on the "Next Episode" button since the row/views are reused
                    // (no new activity is created anymore), reset it to the first action
                    // (Play/Resume) like a freshly created details screen would.
                    mOverviewRowPresenter.setSelectedActionPosition(0);
                    if (isAdded()) {
                        LoaderManager.getInstance(VideoDetailsFragment.this).restartLoader(1, null, VideoDetailsFragment.this);
                    }
                }
            }
            else if (action.getId() == VideoActionAdapter.ACTION_INDEX) {
                if (SimplifiedModeManager.shouldDisableEditAndScrape(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                VideoStore.requestIndexing(mVideo.getFileUri(), getActivity());
            }
            else if (action.getId() == VideoActionAdapter.ACTION_UNINDEX) {
                if (SimplifiedModeManager.shouldDisableHide(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                DbUtils.markAsHiddenByUser(getActivity(), mVideo);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_DELETE) {
                if (SimplifiedModeManager.shouldDisableDelete(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                mShouldDisplayConfirmDelete = true;
                
                ((VideoActionAdapter)mDetailsOverviewRow.getActionsAdapter()).update(mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_CONFIRM_DELETE) {
                if (SimplifiedModeManager.shouldDisableDelete(getActivity())) {
                    mShouldDisplayConfirmDelete = false;
                    refreshVideoActions();
                    return;
                }
                deleteFile_async(mVideo);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_SCRAP) {
                if (SimplifiedModeManager.shouldDisableEditAndScrape(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                if (!NetworkState.isNetworkConnected(getActivity())) {
                    Toast.makeText(getActivity(), R.string.scrap_no_network, Toast.LENGTH_SHORT).show();
                } else {
                    Intent intent = new Intent(getActivity(), ManualVideoScrappingActivity.class);
                    intent.putExtra(ManualVideoScrappingActivity.EXTRA_VIDEO, mVideo);
                    mVideoIndexing.getInfo(VideoDetailsFragment.this, mVideo, intent);
                }
            } else if (action.getId() == VideoActionAdapter.ACTION_UNSCRAP) {
                if (SimplifiedModeManager.shouldDisableEditAndScrape(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                DbUtils.deleteScraperInfo(getActivity(),mVideo); // TODO should probably be in an async task
            }
            else if (action.getId() == VideoActionAdapter.ACTION_HIDE) {
                if (SimplifiedModeManager.shouldDisableHide(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                DbUtils.markAsHiddenByUser(getActivity(), mVideo);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_ADD_TO_LIST) {
                if (SimplifiedModeManager.shouldHideLists(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                Bundle bundle = new Bundle();
                bundle.putSerializable(ListDialog.EXTRA_VIDEO, mVideo);
                ListDialog dialog = new ListDialog();
                dialog.setArguments(bundle);
                dialog.show(getParentFragmentManager(), "list_dialog");
            }
            else if (action.getId() == VideoActionAdapter.ACTION_REMOVE_FROM_LIST) {
                if (SimplifiedModeManager.shouldHideLists(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                BaseTags metadata = mVideo.getFullScraperTags(getActivity());
                boolean isEpisode = metadata instanceof EpisodeTags;
                VideoStore.VideoList.VideoItem videoItem  = new VideoStore.VideoList.VideoItem(-1,!isEpisode?(int)metadata.getOnlineId():-1, isEpisode?(int)metadata.getOnlineId():-1, VideoStore.List.SyncStatus.STATUS_DELETED);
                getActivity().getContentResolver().update(VideoStore.List.getListUri(getActivity().getIntent().getLongExtra(EXTRA_LIST_ID,-1)), videoItem.toContentValues(),  videoItem.getDBWhereString(), videoItem.getDBWhereArgs());
                mShouldDisplayRemoveFromList = false;
                mDetailsOverviewRow.setActionsAdapter(new VideoActionAdapter(getActivity(), mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode));
                TraktService.sync(ArchosUtils.getGlobalContext(), TraktService.FLAG_SYNC_AUTO);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_UNHIDE) {
                if (SimplifiedModeManager.shouldDisableHide(getActivity())) {
                    refreshVideoActions();
                    return;
                }
                DbUtils.markAsNotHiddenByUser(getActivity(), mVideo);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_MARK_AS_WATCHED) {
                int offset = 0;

                if (mVideo.getResumeMs() > 0)
                    offset--;
                
                if (mVideo.getRemoteResumeMs() > 0 && mVideo.getRemoteResumeMs() != mVideo.getResumeMs())
                    offset--;

                mOverviewRowPresenter.moveSelectedPosition(offset);
                DbUtils.markAsRead(getActivity(), mVideo);
                getActivity().setResult(Activity.RESULT_OK);
            }
            else if (action.getId() == VideoActionAdapter.ACTION_MARK_AS_NOT_WATCHED) {
                int offset = 0;

                if (mVideo.getResumeMs() > 0)
                    offset--;
                
                if (mVideo.getRemoteResumeMs() > 0 && mVideo.getRemoteResumeMs() != mVideo.getResumeMs())
                    offset--;

                mOverviewRowPresenter.moveSelectedPosition(offset);
                DbUtils.markAsNotRead(getActivity(), mVideo);
                getActivity().setResult(Activity.RESULT_OK);
            }
        }
    };

    //--------------------------------------------------------------------
    // Implements LoaderCallbacks<Cursor>
    // We use a SingleVideoLoader to get updated from the DB using the Loader framework
    //--------------------------------------------------------------------
    @Override
    public Loader<Cursor> onCreateLoader(int i, Bundle bundle) {
        traceDetails("details-loader-created");
        // If we don't have the video object
        if (mVideo==null) {
            if (mVideoIdFromPlayer >=0) {
                if (log.isDebugEnabled()) log.debug("onCreateLoader: mVideo is null, working from mVideoIdFromPlayer {}", mVideoIdFromPlayer);
                return new MultipleVideoLoader(getActivity(), mVideoIdFromPlayer);
            } else {
                if (log.isDebugEnabled()) log.debug("onCreateLoader: mVideo is null, working from mVideoPathFromPlayer {}", mVideoPathFromPlayer);
                return new MultipleVideoLoader(getActivity(), mVideoPathFromPlayer);
            }
        }
        // If we already have the Video object
        else if (mVideo.isIndexed()) {
            if (log.isDebugEnabled()) log.debug("onCreateLoader: mVideo is known and indexed with id {}", mVideo.getId());
            return new MultipleVideoLoader(getActivity(), mVideo.getId());
        } else {
            if (log.isDebugEnabled()) log.debug("onCreateLoader: mVideo is known not indexed with path {}", mVideo.getFilePath());
            return new MultipleVideoLoader(getActivity(), mVideo.getFilePath());
        }
    }

    private XmlDb.ParseListener mRemoteDbObserver = new XmlDb.ParseListener(){

        @Override
        public void onParseFail(XmlDb.ParseResult parseResult) {
            XmlDb.getInstance().removeParseListener(this);
        }

        @Override
        public void onParseOk(XmlDb.ParseResult result) {

            if (log.isDebugEnabled()) log.debug("onParseOk");
            XmlDb xmlDb = XmlDb.getInstance();
            //xmlDb.removeParseListener(this);
            if(getActivity()==null) { //too late

                if (log.isDebugEnabled()) log.debug("getActivity is null, leaving");
                return;
            }
            VideoDbInfo videoInfo = null;
            if (result.success) {
                if (log.isDebugEnabled()) log.debug("result.success");
                videoInfo = xmlDb.getEntry(mVideo.getFileUri());
                if(videoInfo!=null){
                    if (log.isDebugEnabled()) log.debug("videoInfo!=null {}", videoInfo.resume);
                    mVideo.setRemoteResumeMs(videoInfo.resume);
                    // Update the action adapter if there is a network resume
                    if (mDetailsOverviewRow!=null) {
                        ObjectAdapter mAdapter = mDetailsOverviewRow.getActionsAdapter();
                        if (mAdapter instanceof VideoActionAdapter) {
                            ((VideoActionAdapter) mAdapter).updateRemoteResume(getActivity(), mVideo);
                        } else {
                            log.warn("onParseOk: mAdapter is not a VideoActionAdapter it is a {}", mAdapter.getClass().getName());
                        }
                    }
                }
            }

        }

    };
    @Override
    public void onLoadFinished(Loader<Cursor> cursorLoader, Cursor cursor) {
        if (getActivity() == null) return;
        traceDetails("details-loader-finished");
        long start = System.currentTimeMillis();
        Video oldVideoObject = mVideo;
        List<Video> oldVideoList = new ArrayList<>(mVideoList);
        mVideoList.clear();

        // Getting an empty cursor here means that the video is not indexed
        if (cursor.getCount()<1) {
            if (log.isDebugEnabled()) log.debug("onLoadFinished: cursor is empty, video is not indexed");
            // we're changing from indexed case to non-indexed case (user probably unindexed file some milliseconds ago)
            if (oldVideoObject!=null) {
                // building a new unindexed video object using the Uri and name we had in the previous video object
                mVideo = new NonIndexedVideo( oldVideoObject.getStreamingUri(),oldVideoObject.getFileUri(), oldVideoObject.getName(), oldVideoObject.getPosterUri() );

                // If the video was indexed we did a query based on its ID.
                // It is not indexed anymore hence we need to change our query and have it based on the path now
                // (else a new indexing would need to no cursor loader update callback)
                if (oldVideoObject.isIndexed()) {
                    LoaderManager.getInstance(this).restartLoader(1, null, this);
                }
            }
            // If we have no Video object (case it's launched from player with path only)
            else {
                mVideo = new NonIndexedVideo(mVideoPathFromPlayer); // TODO corner case BUG: gte only cryptic name from url for non-indexed UPnP when Details are opened from player
            }

            mPreferPlaybackMatch = false;
            //TODO remove sources list
        }
        else {
            if (log.isDebugEnabled()) log.debug("onLoadFinished: found {} videos", cursor.getCount());
            // Build video objects from the new cursor data

            mVideoBadgePresenter.setDisplay3dBadge(false);
            cursor.moveToFirst();
            mVideo = null;
            Video playbackMatch = null;
            VideoCursorMapper cursorMapper = new VideoCursorMapper();
            cursorMapper.publicBindColumns(cursor);
            do {

                Video video =  (Video) cursorMapper.publicBind(cursor);
                if(video.is3D())
                    mVideoBadgePresenter.setDisplay3dBadge(true);
                int onlineIdColumn = cursor.getColumnIndex(VideoStore.Video.VideoColumns.SCRAPER_ONLINE_ID);
                mOnlineId = onlineIdColumn >= 0 ? cursor.getLong(onlineIdColumn) : -1;
                if (log.isDebugEnabled()) log.debug("onLoadFinished: online id {}", mOnlineId);
                mVideoList.add(video);
                if (log.isDebugEnabled()) log.debug("onLoadFinished: found video : {}", video.getFileUri());
                if (playbackMatch == null && matchesPlaybackVideo(video)) {
                    playbackMatch = video;
                }
                if(!mSelectCurrentVideo){ // get most advanced video
                    if(video.getLastPlayed()>0&&mVideo==null||mVideo!=null&&video.getLastPlayed()>mVideo.getLastPlayed()){
                        mVideo = video;
                    }
                }
                else if(oldVideoObject!=null&&video.getFileUri().equals(oldVideoObject.getFileUri())){
                    mVideo = video;
                }
            }while (cursor.moveToNext());
            Collections.sort(mVideoList, new SortByFavoriteSources(oldVideoList));

            if (playbackMatch != null && (!mSelectCurrentVideo || mPreferPlaybackMatch)) {
                mVideo = playbackMatch;
            }
            mPreferPlaybackMatch = false;
            mSelectCurrentVideo = true;
            if(mVideo == null)
                mVideo = mVideoList.get(0);
            if(mVideoList.size()>1){
                int i = 0;
                for(Video video : mVideoList) {
                    if(mFileListAdapter.size()>i)
                        mFileListAdapter.replace(i, video);
                    else
                        mFileListAdapter.add(i, video);
                    i++;
                }
                if(i<mFileListAdapter.size()){
                    mFileListAdapter.removeItems(i,mFileListAdapter.size() -i);
                }
            }


        }

        applyPlaybackExitInfo(mVideo);
        mPlaybackExitInfo = null;

        // Keep the video decoder metadata if we already have it (we don't want to compute it again, it can be long)
        VideoMetadata alreadyComputedVideoMetadata = mVideoMetadateCache.get(mVideo.getFilePath());

        // Keep the video decoder metadata if we already have it
        if(alreadyComputedVideoMetadata!=null)
            mVideo.setMetadata(alreadyComputedVideoMetadata);
        mVideoBadgePresenter.setSelectedUri(mVideo.getFileUri());

        if(!smoothUpdateVideo(mVideo, giveOldVideo ? oldVideoObject : null)||mVideoList.size()>1&&mAdapter!=null&&mAdapter.indexOf(mFileListRow)==-1) {

            if (mDetailRowBuilderTask != null) {
                mDetailRowBuilderTask.cancel();
            }
            if (mThumbnailAsyncTask != null)
                mThumbnailAsyncTask.cancel();
            mDetailRowBuilderTask = new DetailRowBuilderTask();
            traceDetails("detail-row-builder-queued");
            mDetailRowBuilderTask.execute(mVideo);
        }

        giveOldVideo = true;
        refreshNextEpisode(mVideo);
    }


    private void refreshNextEpisode(Video video) {
        if (mNextEpisodeLookupTask != null) {
            mNextEpisodeLookupTask.cancel();
            mNextEpisodeLookupTask = null;
        }
        if (!(video instanceof Episode)) {
            mNextEpisode = null;
            updateNextEpisodeActions();
            return;
        }
        mNextEpisodeLookupTask = new NextEpisodeLookupTask();
        mNextEpisodeLookupTask.execute(video);
    }

    private void updateNextEpisodeActions() {
        if (mDetailsOverviewRow != null
                && mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
            VideoActionAdapter actionAdapter = (VideoActionAdapter) mDetailsOverviewRow.getActionsAdapter();
            actionAdapter.setNextEpisodeStatus(mNextEpisode != null);
            actionAdapter.setListEpisodesStatus(mVideo instanceof Episode);
        }
    }


    /**
     * display current video and returns whether we should or shouldn't rebuild full rows
     * @param currentVideo
     * @param oldVideoObject
     * @return
     */
    private boolean smoothUpdateVideo(Video currentVideo, Video oldVideoObject) {
        if (log.isDebugEnabled()) log.debug("smoothUpdateVideo");
        mVideoIndexing.onOpen(this, currentVideo);
        boolean smoothUpdate = false;
        // Check if we really need to update the fragment
        boolean needToUpdateDetailsOverview;
        if ((mDetailsOverviewRow==null && mDetailRowBuilderTask==null) || mRepeatModeDetected) { // if no row yet and no async task building it yet
            needToUpdateDetailsOverview = true; // first time or repeat mode detected requiring full update
            mRepeatModeDetected = false;
        } else {
            needToUpdateDetailsOverview = foundDifferencesRequiringDetailsUpdate(oldVideoObject, currentVideo); // update
            if (log.isDebugEnabled()) log.debug("smoothUpdateVideo: needToUpdateDetailsOverview {}", needToUpdateDetailsOverview);
        }

        // Update if needed
        if (needToUpdateDetailsOverview) {
            // mDetailsOverviewRow can be null and need to be initialized but perhaps should call fullyReloadVideo instead
            if (mDetailsOverviewRow == null) mDetailsOverviewRow = new DetailsOverviewRow(currentVideo);
            // First check if we can do a smooth/smart update (when unscrapping and/or unindexing)
            // smooth update when unscrapping
            if (oldVideoObject!=null && oldVideoObject.hasScraperData() && !currentVideo.hasScraperData()) {
                if (mAdapter != null) { // mAdapter can be null (seen on sentry)
                    // remove scraper related rows
                    if (mAdapter.indexOf(mFileListRow) >= 0) {
                        mAdapter.remove(mFileListRow);
                        INDEX_SUBTITLES--;
                        INDEX_FILEDETAILS--;
                    }
                    mAdapter.remove(mPlotAndGenresRow);
                    mAdapter.remove(mCastRow);
                    mAdapter.remove(mTrailersRow);
                    mAdapter.remove(mPostersRow);
                    mAdapter.remove(mBackdropsRow);
                }
                // update details presenter and actions
                mDescriptionPresenter.update(currentVideo);
                if(mDetailsOverviewRow.getActionsAdapter()==null)
                    mDetailsOverviewRow.setActionsAdapter(new VideoActionAdapter(getActivity(), currentVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode));
                else {
                    if (mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
                        ((VideoActionAdapter)mDetailsOverviewRow.getActionsAdapter()).update(currentVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
                    } else {
                        // seen on sentry
                        log.error("smoothUpdateVideo: cannot cast ArrayObjectAdapter to VideoActionAdapter!");
                    }
                }

                // update poster
                mDetailsOverviewRow.setImageDrawable(ContextCompat.getDrawable(getActivity(), R.drawable.filetype_new_video));
                mDetailsOverviewRow.setImageScaleUpAllowed(false);
                smoothUpdate = true;
            }
            // smooth update when unindexing
            if (oldVideoObject!=null && oldVideoObject.isIndexed() && !currentVideo.isIndexed()) {
                // update details presenter and actions
                mDescriptionPresenter.update(currentVideo);
                if(mDetailsOverviewRow.getActionsAdapter()==null)
                    mDetailsOverviewRow.setActionsAdapter(new VideoActionAdapter(getActivity(), currentVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode));
                else {
                    if (mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
                        ((VideoActionAdapter)mDetailsOverviewRow.getActionsAdapter()).update(currentVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
                    } else {
                        log.error("smoothUpdateVideo: cannot cast ArrayObjectAdapter to VideoActionAdapter!");
                    }
                }

                // update poster
                mDetailsOverviewRow.setImageDrawable(ContextCompat.getDrawable(getActivity(), R.drawable.filetype_new_video));
                mDetailsOverviewRow.setImageScaleUpAllowed(false);
                smoothUpdate = true;
            }

            if (smoothUpdate) {
                mColor = ThemeManager.getInstance(getActivity()).getDetailsPrimaryColor();
                
                mVideoBadgePresenter.setSelectedBackgroundColor(mColor);
                mOverviewRowPresenter.updateBackgroundColor(mColor);
                mOverviewRowPresenter.updateActionsBackgroundColor(getDarkerColor(mColor));
                if (mAdapter != null) {
                    for (Presenter pres : mAdapter.getPresenterSelector().getPresenters()) {
                        if (pres instanceof BackgroundColorPresenter)
                            ((BackgroundColorPresenter) pres).setBackgroundColor(mColor);
                    }
                }
                // this is required to remove backdrop after removal of description
                if (needToUpdateDetailsOverview) mBackdropController.replace(currentVideo);

            }
        }else {
            smoothUpdate = true;
        }
        if(mShouldUpdateRemoteResume) {
            //before that, we couldn't be sure to have the right file uri. Now that we are, try to get remote resume
            currentVideo.setRemoteResumeMs(-1);//reset remote resume
            if (!mLaunchedFromPlayer && !FileUtils.isLocal(currentVideo.getFileUri()) && UriUtils.isCompatibleWithRemoteDB(currentVideo.getFileUri())) {
                if (log.isDebugEnabled()) log.debug("addParseListener");
                XmlDb.getInstance().addParseListener(mRemoteDbObserver);
                XmlDb.getInstance().parseXmlLocation(currentVideo.getFileUri());
            }
            mShouldUpdateRemoteResume = false;
        }else if(oldVideoObject!=null) {
            // should not set the currentVideo remoteResumeMs to oldVideoObject one otherwise we inherit old network resume and get two buttons
            //currentVideo.setRemoteResumeMs(oldVideoObject.getRemoteResumeMs());
        }
        mHasRetrievedDetails = true;
        return smoothUpdate;
    }

    private boolean foundDifferencesRequiringDetailsUpdate(Video v1, Video v2) {
        if (v1==null || v2==null) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate null"); mShouldLoadBackdrop = true; return true;}
        if (v1.getClass() != v2.getClass()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate class"); mShouldLoadBackdrop = true; return true;}
        if (v1.getId() != v2.getId()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate id"); mShouldLoadBackdrop = true; return true;}
        if (v1.hasScraperData() != v2.hasScraperData()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate hasScraperData"); mShouldLoadBackdrop = true; return true;}
        if (v1.getResumeMs() != v2.getResumeMs()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate resumeMs"); return true;}
        if (v1.isWatched() != v2.isWatched()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate isWatched"); return true;}
        if (v1.isUserHidden() != v2.isUserHidden()) { if (log.isDebugEnabled()) log.debug("foundDifferencesRequiringDetailsUpdate isUserHidden"); return true;}
        //if (v1.subtitleCount() != v2.subtitleCount()) {log.debug("foundDifferencesRequiringDetailsUpdate subtitleCount"); return true;}
        //if (v1.externalSubtitleCount() != v2.externalSubtitleCount()) {log.debug("foundDifferencesRequiringDetailsUpdate externalSubtitleCount"); return true;}
        return false;
    }

    @Override
    public void onLoaderReset(Loader<Cursor> cursorLoader) {}

    @Override
    public void onResumeChange(Uri videoFile, int resumePercent) {
        if (log.isDebugEnabled()) log.debug("onResumeChange()");
        if(mHasRetrievedDetails&&isAdded()&&!isDetached()&&videoFile.equals(mVideo.getFileUri())){
            VideoDbInfo info = XmlDb.getEntry(videoFile);
            if(info!=null) {
                mVideo.setRemoteResumeMs(info.resume);
                // Update the action adapter if there is a network resume
                if (mDetailsOverviewRow != null) {
                    mHandler.post(new Runnable() {
                        @Override
                        public void run() {
                            if(mDetailsOverviewRow.getActionsAdapter()==null) {
                                mDetailsOverviewRow.setActionsAdapter(new VideoActionAdapter(getActivity(), mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode));
                            } else {
                                if (mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
                                    ((VideoActionAdapter) mDetailsOverviewRow.getActionsAdapter()).update(mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
                                } else {
                                    log.error("onResumeChange: cannot cast ArrayObjectAdapter to VideoActionAdapter!");
                                }
                            }
                        }
                    });

                }
            }
        }
    }

    @Override
    public void startActivityWithResultListener(Intent intent) {
        if (isAdded()) {
            playLauncher.launch(intent);
        } else {
            log.error("startActivityWithResultListener: fragment not added");
        }
    }

    private void cancelPendingEpisodeTasks() {
        if (mDetailRowBuilderTask != null) {
            mDetailRowBuilderTask.cancel();
            mDetailRowBuilderTask = null;
        }
        if (mThumbnailAsyncTask != null) {
            mThumbnailAsyncTask.cancel();
            mThumbnailAsyncTask = null;
        }
        if (mSubtitleFilesListerTask != null) {
            mSubtitleFilesListerTask.cancel();
            mSubtitleFilesListerTask = null;
        }
        if (mVideoInfoTask != null) {
            mVideoInfoTask.cancel();
            mVideoInfoTask = null;
        }
        if (mFullScraperTagsTask != null) {
            mFullScraperTagsTask.cancel();
            mFullScraperTagsTask = null;
        }
        if (mNextEpisodeLookupTask != null) {
            mNextEpisodeLookupTask.cancel();
            mNextEpisodeLookupTask = null;
        }
    }

    //putting in thread to avoid async tasks to be locked

    private class ThumbnailAsyncTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        void execute(Video video) {
            executor.execute(() -> {
                Pair<Bitmap, Video> result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    Bitmap bitmap = null;
                    Uri imageUri = null;
                    if (video.isIndexed()) {
                        // First try to get poster
                        if (video.hasScraperData() && video.getPosterUri() != null) {
                            imageUri = video.getPosterUri();
                        } else {
                            // Only create thumbnail if no poster available
                            imageUri = ThumbnailRequestHandler.buildUri(video.getId()); // Thumbnail
                        }
                    }
                    if (imageUri!=null) {
                        bitmap = Picasso.get()
                                .load(imageUri)
                                .config(Bitmap.Config.ARGB_8888)
                                .transform(new com.archos.mediacenter.video.picasso.FidelityTransformation(
                                        getResources().getDimensionPixelSize(R.dimen.details_poster_width),
                                        getResources().getDimensionPixelSize(R.dimen.details_poster_height)))
                                .noFade()
                                .get();
                    }
                    result = new Pair<>(bitmap, video);
                } catch (IOException e) {
                    log.error("DetailsOverviewRow Picasso load exception", e);
                } catch (Exception e) {
                    log.error("ThumbnailAsyncTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final Pair<Bitmap, Video> finalResult = result;
                handler.post(() -> {
                    if (isCancelled) return;
                    if (finalResult == null) return;
                    if(mVideo.getPosterUri()==null||mVideo.getPosterUri().equals(finalResult.second.getPosterUri())) {
                        Bitmap bitmap = finalResult.first;
                        if (finalResult.first != null) {
                            if (mVideo.isWatched() || mIsVideoWatched)
                                bitmap = PresenterUtils.addWatchedMark(bitmap, getContext());
                            if(!mAnimationIsRunning) {
                                mDetailsOverviewRow.setImageBitmap(getActivity(), bitmap);
                                mDetailsOverviewRow.setImageScaleUpAllowed(true);
                            }
                            else
                                mThumbnail = bitmap;
                        } else {
                            mDetailsOverviewRow.setImageDrawable(ContextCompat.getDrawable(getActivity(), R.drawable.filetype_new_video));
                            mDetailsOverviewRow.setImageScaleUpAllowed(false);
                        }
                    }
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }

    /**
     * will reload every row with video params EXCEPT poster
     * @param video
     */

    private void applyPlaybackExitInfo(Video video) {
        if (mPlaybackExitInfo == null || !mPlaybackExitInfo.matches(video)) {
            return;
        }
        if (mPlaybackExitInfo.getDurationMs() > 0) {
            video.setDuration(mPlaybackExitInfo.getDurationMs());
        }
        video.setCreditsStartMs(mPlaybackExitInfo.getCreditsStartMs());
        if (mPlaybackExitInfo.isWatched()) {
            video.markPlaybackWatched();
            mIsVideoWatched = true;
        }
        if (mPlaybackExitInfo.isCompleted()) {
            video.setResumeMs(PlayerActivity.LAST_POSITION_END);
            mIsVideoWatched = true;
        } else if (mPlaybackExitInfo.getPositionMs() > 0) {
            video.setResumeMs(mPlaybackExitInfo.getPositionMs());
        }
    }

    private void applyPlaybackExitInfoToCurrentVideo() {
        if (mVideo == null || mPlaybackExitInfo == null || !mPlaybackExitInfo.matches(mVideo)) {
            return;
        }
        applyPlaybackExitInfo(mVideo);
        if (mDetailsOverviewRow != null
                && mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
            ((VideoActionAdapter) mDetailsOverviewRow.getActionsAdapter()).update(
                    mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList,
                    mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
        }
    }

    private void fullyReloadVideo(Video video, Bitmap poster) {
        fullyReloadVideo(video, poster, true);
    }

    /**
     * @param showFallbackPoster whether a missing poster should show the generic file icon.
     *                          The provisional shared-element row must stay empty so Android can
     *                          carry the clicked card's poster into it without a visible icon flash.
     */
    private void fullyReloadVideo(Video video, Bitmap poster, boolean showFallbackPoster) {
        fullyReloadVideo(video, poster, showFallbackPoster, false);
    }

    /**
     * @param useDetailsPosterSize makes a reused source-card bitmap report the dimensions of the
     *                              details poster.  The shared-element target is then laid out at
     *                              its final size from the first frame, without copying or scaling
     *                              the bitmap on the UI thread.
     */
    private void fullyReloadVideo(Video video, Bitmap poster, boolean showFallbackPoster, boolean useDetailsPosterSize) {
        traceDetails("details-row-build-start");
        if (log.isDebugEnabled()) log.debug("fullyReloadVideo: mShouldLoadBackdrop={}", mShouldLoadBackdrop);
        if(mShouldLoadBackdrop)
            mBackdropController.setFallbackColor(VideoInfoCommonClass.getDarkerColor(mColor));
        mSubtitlesDetailsRow = new SubtitlesDetailsRow(getActivity(), video, null);
        mFileDetailsRow = new FileDetailsRow(getActivity(), video, mPlayerType);
        if(mDetailsOverviewRow==null)
            mDetailsOverviewRow = new DetailsOverviewRow(video);
        else
            mDetailsOverviewRow.setItem(video);
        if(mAdapter == null) {
            mFileListRowPresenter = new SelectableListRowPresenter();

            ClassPresenterSelector ps = new ClassPresenterSelector();
            ps.addClassPresenter(DetailsOverviewRow.class, mOverviewRowPresenter);
            ps.addClassPresenter(SubtitlesDetailsRow.class, new SubtitlesDetailsRowPresenter(VideoDetailsFragment.this, mColor));
            ps.addClassPresenter(FileDetailsRow.class,  new FileDetailsRowPresenter(mColor));
            ps.addClassPresenter(ListRow.class, new ListRowPresenter());
            ps.addClassPresenter(SelectableListRow.class, mFileListRowPresenter);
            ps.addClassPresenter(PlotAndGenresRow.class, new PlotAndGenresRowPresenter(14,mColor)); // 14 lines max to fit on screen
            ps.addClassPresenter(CastRow.class, new CastRowPresenter(14,mColor)); // 14 lines max to fit on screen
            mAdapter = new ArrayObjectAdapter(ps);
            setAdapter(mAdapter);
            traceDetails("details-adapter-set");
            // Buttons

            mAdapter.add(INDEX_MAIN, mDetailsOverviewRow);
            traceDetails("details-overview-row-added");
            if(mVideoList.size()>1) {
                mAdapter.add(INDEX_FILELIST, mFileListRow);
                INDEX_SUBTITLES ++;
                INDEX_FILEDETAILS ++;
            }
            mAdapter.add(INDEX_SUBTITLES, mSubtitlesDetailsRow);
            mAdapter.add(INDEX_FILEDETAILS, mFileDetailsRow);
        }
        else{
           // mAdapter.replace(INDEX_MAIN, mDetailsOverviewRow);
            if(mVideoList.size()>1) {

                if(mAdapter.indexOf(mFileListRow)==-1) {
                    mAdapter.replace(INDEX_FILELIST, mFileListRow);
                    INDEX_SUBTITLES ++;
                    INDEX_FILEDETAILS ++;
                }
            }
            if(mAdapter.size()>INDEX_SUBTITLES)
                mAdapter.replace(INDEX_SUBTITLES, mSubtitlesDetailsRow);
            else
                mAdapter.add(INDEX_SUBTITLES, mSubtitlesDetailsRow);

            if(mAdapter.size()>INDEX_FILEDETAILS)
                mAdapter.replace(INDEX_FILEDETAILS, mFileDetailsRow);
            else
                mAdapter.add(INDEX_FILEDETAILS, mFileDetailsRow);
            if(mAdapter.size()>INDEX_FILEDETAILS+1)
                mAdapter.removeItems(INDEX_FILEDETAILS+1, mAdapter.size()-INDEX_FILEDETAILS-1);
        }

        mVideoBadgePresenter.setSelectedBackgroundColor(mColor);
        mOverviewRowPresenter.updateBackgroundColor(mColor);
        mOverviewRowPresenter.updateActionsBackgroundColor(getDarkerColor(mColor));

        //set background color :
        for(Presenter pres : mAdapter.getPresenterSelector().getPresenters()){
            if(pres instanceof BackgroundColorPresenter)
                ((BackgroundColorPresenter) pres).setBackgroundColor(mColor);
        }

        if(mVideoList.size()>1) {
            //selectItem
            mFileListRow.setStartingSelectedPosition(mVideoList.indexOf(video));
        }

        mIsTvEpisode = video instanceof Episode;

        if(mDetailsOverviewRow.getActionsAdapter()==null || !(mDetailsOverviewRow.getActionsAdapter() instanceof  VideoActionAdapter))
            mDetailsOverviewRow.setActionsAdapter(new VideoActionAdapter(getActivity(), video, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode));
        else{
            ((VideoActionAdapter)mDetailsOverviewRow.getActionsAdapter()).update(video, mLaunchedFromPlayer, mShouldDisplayRemoveFromList, mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
        }

        // Plot, Cast, Posters, Backdrops, Links rows will be added after, once we get the Scraper Tags

        // Start the scraper related task (backdrop, poster list, backdrop list, web links)

        if (video.hasScraperData()) {
            if (mFullScraperTagsTask != null)
                mFullScraperTagsTask.cancel();
            mFullScraperTagsTask = new FullScraperTagsTask(getActivity());
            mFullScraperTagsTask.execute(video);
        }
        else {
            // Backdrop must be done in non-scrap case because there may be a backdrop remaining from previous scrap data than need to be removed (when removing scrap data)
            mBackdropController.replace(video);
        }

        // Check subtitles. Better to do it before VideoInfoTask because it should be quicker and it is displayed higher in the Fragment
        if(mSubtitleListCache.get(video.getFileUri())==null) {
            if (mSubtitleFilesListerTask == null || !mSubtitleFilesListerTask.isLoading(video)) {
                if (mSubtitleFilesListerTask != null) mSubtitleFilesListerTask.cancel();
                mSubtitleFilesListerTask = new SubtitleFilesListerTask(getActivity());
                mSubtitleFilesListerTask.execute(video);
            }
        } else {
            updateSubtitleRowWhenReady();
        }

        // Start the video info task only now that the DB UI is ready to setup
        // special case : for upnp:// we need the streaming uri (http)
        String path = video.getFilePath();
        if(mVideoMetadateCache.containsKey(path)){
            video.setMetadata(mVideoMetadateCache.get(path));
            updateMetadataWhenReady();
            updateSubtitleRowWhenReady();

        }
        // A DB/poster reload for the same URI can reuse the provisional overview's work.
        if (mVideoInfoTask == null || !mVideoInfoTask.isLoading(video)) {
            if (mVideoInfoTask != null) mVideoInfoTask.cancel();
            // Do not execute file info task when torrent file.
            if (video.getFileUri() == null || mLaunchedFromPlayer
                    || !FileUtils.getName(video.getFileUri()).endsWith("torrent")) {
                mVideoInfoTask = new VideoInfoTask();
                mVideoInfoTask.execute(video);
            }
        }

        if (poster == null) {
            if (log.isDebugEnabled()) log.debug("fullyReloadVideo: no poster, generate it");

            if (showFallbackPoster) {
                mDetailsOverviewRow.setImageDrawable(ContextCompat.getDrawable(getActivity(), R.drawable.filetype_new_video));
                mDetailsOverviewRow.setImageScaleUpAllowed(false);
            }
            mThumbnailAsyncTask = new ThumbnailAsyncTask();
            mThumbnailAsyncTask.execute(mVideo);
        }else{
            if (log.isDebugEnabled()) log.debug("fullyReloadVideo: should put watched mark on poster {}", (mVideo.isWatched() || mIsVideoWatched));
            if (mVideo.isWatched() || mIsVideoWatched)
                poster = PresenterUtils.addWatchedMark(poster, getContext());
            if (useDetailsPosterSize) {
                int width = getResources().getDimensionPixelSize(R.dimen.details_poster_width);
                int height = getResources().getDimensionPixelSize(R.dimen.details_poster_height);
                traceDetails("transition-poster-details-size");
                mDetailsOverviewRow.setImageDrawable(new DetailsPosterSizedBitmapDrawable(getResources(), poster, width, height));
            } else {
                mDetailsOverviewRow.setImageBitmap(getActivity(), poster);
            }
            mDetailsOverviewRow.setImageScaleUpAllowed(true);
        }

    }

    /**
     * Draws the original bitmap normally while reporting the dimensions used by the details row.
     * BitmapDrawable draws to its bounds, so this avoids allocating a scaled bitmap just for the
     * provisional shared-element target.
     */
    private static final class DetailsPosterSizedBitmapDrawable extends BitmapDrawable {
        private final int mIntrinsicWidth;
        private final int mIntrinsicHeight;

        DetailsPosterSizedBitmapDrawable(Resources resources, Bitmap bitmap, int intrinsicWidth, int intrinsicHeight) {
            super(resources, bitmap);
            mIntrinsicWidth = intrinsicWidth;
            mIntrinsicHeight = intrinsicHeight;
        }

        @Override
        public int getIntrinsicWidth() {
            return mIntrinsicWidth;
        }

        @Override
        public int getIntrinsicHeight() {
            return mIntrinsicHeight;
        }
    }

    //--------- ------------------------------------------
    private class DetailRowBuilderTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        void execute(Video video) {
            executor.execute(() -> {
                traceDetails("detail-row-builder-started");
                Bitmap result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;

                    Uri imageUri = null;
                    if (video.getPosterUri()!=null) {
                        imageUri = video.getPosterUri();
                    }
                    else if (video.isIndexed()) {
                        imageUri = ThumbnailRequestHandler.buildUriNoThumbCreation(video.getId()); // Thumbnail
                    }
                    if(imageUri != null){
                        int width = getResources().getDimensionPixelSize(R.dimen.details_poster_width);
                        int height = getResources().getDimensionPixelSize(R.dimen.details_poster_height);
                        try {
                            traceDetails("details-poster-decode-start");
                            Bitmap bitmap = Picasso.get().load(imageUri)
                                    .noFade() // no fade since we are using activity transition anyway
                                    .config(Bitmap.Config.ARGB_8888)
                                    .resize((int)(width * 2.0f), (int)(height * 2.0f))
                                    .centerCrop()
                                    .onlyScaleDown()
                                    .transform(new com.archos.mediacenter.video.picasso.FidelityTransformation(width, height))
                                    .get();
                            traceDetails("details-poster-decode-finished");
                            if(bitmap!=null) {
                                result = bitmap;
                            }
                        } catch (IOException e) {
                            log.error("DetailRowBuilderTask Picasso load exception", e);
                        }
                    }
                } catch (Exception e) {
                    log.error("DetailRowBuilderTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final Bitmap finalResult = result;
                handler.post(() -> {
                    if (isCancelled) return;
                    traceDetails("detail-row-builder-main-thread");
                    mPoster = finalResult;
                    if(finalResult!=null) {
                        Palette palette = Palette.from(finalResult).generate();
                        if (palette.getDarkVibrantSwatch() != null)
                            mColor = palette.getDarkVibrantSwatch().getRgb();
                        else if (palette.getDarkMutedSwatch() != null)
                            mColor = palette.getDarkMutedSwatch().getRgb();
                        dominantColor = mColor;
                        mVideoBadgePresenter.setSelectedBackgroundColor(mColor);
                        mOverviewRowPresenter.updateBackgroundColor(mColor);
                        mOverviewRowPresenter.updateActionsBackgroundColor(getDarkerColor(mColor));
                    }
                    fullyReloadVideo(mVideo, finalResult);
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }

    private class VideoInfoTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;
        // Accessed only on the main thread, including the completion callback.
        private String startingPath;
        private boolean isFinished;

        boolean isLoading(Video video) {
            return !isCancelled && !isFinished && Objects.equals(startingPath, video.getFilePath());
        }

        void execute(Video video) {
            startingPath = video.getFilePath();
            final Activity activity = getActivity();
            if (activity == null) {
                cancel();
                return;
            }
            final Context context = activity.getApplicationContext();
            // Keep fragment cache access on the main thread.
            final VideoMetadata cachedMetadata = mVideoMetadateCache.get(startingPath);
            final VideoMetadata playerMetadata = mLaunchedFromPlayer ? mVideoMetadataFromPlayer : null;
            final android.os.Bundle headersBundle = activity.getIntent().getBundleExtra("headers");
            executor.execute(() -> {
                VideoMetadata result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    if(playerMetadata != null && playerMetadata.getVideoTrack() != null)
                        result = playerMetadata;
                    else if(cachedMetadata != null){
                        if (log.isDebugEnabled()) log.debug("metadata retrieved from cache {}", startingPath);
                        result = cachedMetadata;
                    }
                    else {
                        // Pick up any HTTP headers forwarded from the external player intent (e.g. Stremio/debrid)
                        java.util.Map<String, String> headers = null;
                        if (headersBundle != null && !headersBundle.isEmpty()) {
                            headers = new java.util.HashMap<>();
                            for (String key : headersBundle.keySet()) {
                                String val = headersBundle.getString(key);
                                if (val != null) headers.put(key, val);
                            }
                            if (log.isDebugEnabled()) log.debug("VideoInfoTask: using {} HTTP headers from intent", headers.size());
                        } else {
                            if (log.isDebugEnabled()) log.debug("VideoInfoTask: no HTTP headers in activity intent");
                        }
                        NetworkInitialization.awaitReadyForSmb(video.getFileUri(), context);
                        if (isCancelled || Thread.currentThread().isInterrupted()) return;
                        VideoMetadata videoMetaData = VideoInfoCommonClass.retrieveMetadata(video, context, headers);
                        // Cancellation may have happened during SMB I/O. Discard its result
                        // before writing metadata back to the database or the fragment cache.
                        if (isCancelled || Thread.currentThread().isInterrupted()) return;
                        if(videoMetaData != null && video.isIndexed())
                            videoMetaData.save(context, startingPath);
                        result = videoMetaData;
                    }
                } catch (Exception e) {
                    log.error("VideoInfoTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final VideoMetadata finalResult = result;
                handler.post(() -> {
                    isFinished = true;
                    if (isCancelled || mVideoInfoTask != this || mVideo == null
                            || !Objects.equals(startingPath, mVideo.getFilePath())) return;
                    if (finalResult != null) mVideoMetadateCache.put(startingPath, finalResult);
                    // Update the video object with the computed metadata
                    // An initialization failure is retryable: show the existing file error,
                    // but do not cache or persist empty metadata as a successful result.
                    mVideo.setMetadata(finalResult != null ? finalResult : new VideoMetadata());

                    // Integrated subtitle list is in the metadata
                    updateSubtitleRowWhenReady();
                    updateMetadataWhenReady();
                });
            });
        }

        void cancel() {
            isCancelled = true;
            // SMB transports are shared. Let in-flight I/O finish and discard its result.
            executor.shutdown();
        }
    }

    private void updateMetadataWhenReady(){
        if(mVideo.getMetadata()!=null) {
            // Tell presenter to update the badges according to the metadata
            mDescriptionPresenter.displayActualVideoBadges(mVideo);

            // update the details row and replace it in the adapter
            mFileDetailsRow = new FileDetailsRow(getActivity(), mVideo, mPlayerType);
            mAdapter.replace(INDEX_FILEDETAILS, mFileDetailsRow);
        }
    }

    private class NextEpisodeLookupTask {
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        void execute(Video video) {
            final Video taskVideo = video;
            executor.execute(() -> {
                Episode nextEpisode = null;
                boolean lookupCompleted = false;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    BaseTags tags = taskVideo.getFullScraperTags(getActivity());
                    if (tags instanceof EpisodeTags) {
                        // Using a CursorLoader outside of the LoaderManager: make sure the Looper is ready.
                        if (Looper.myLooper() == null) Looper.prepare();
                        CursorLoader loader = new NextEpisodeLoader(getActivity(), (EpisodeTags) tags);
                        Cursor c = loader.loadInBackground();
                        if (c != null) {
                            if (c.getCount() > 0) {
                                c.moveToFirst();
                                nextEpisode = (Episode) new CompatibleCursorMapperConverter(new VideoCursorMapper()).convert(c);
                            }
                            c.close();
                            lookupCompleted = true;
                        }
                    } else {
                        lookupCompleted = true;
                    }
                } catch (Exception e) {
                    log.error("NextEpisodeLookupTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final Episode finalNextEpisode = nextEpisode;
                final boolean finalLookupCompleted = lookupCompleted;
                handler.post(() -> {
                    if (isCancelled) return;
                    if (getActivity() == null || getActivity().isDestroyed()) return;
                    if (!isSameVideo(mVideo, taskVideo)) {
                        if (log.isDebugEnabled()) log.debug("NextEpisodeLookupTask: ignoring result for a previous video");
                        return;
                    }
                    if (finalLookupCompleted) {
                        mNextEpisode = finalNextEpisode;
                    }
                    updateNextEpisodeActions();
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }

    private class FullScraperTagsTask {
        private final Activity mActivity;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;
        private List<ScraperImage> mPosters;
        private List<ScraperImage> mBackdrops;
        private List<ScraperTrailer> mTrailers;

        public FullScraperTagsTask(Activity activity){
            mActivity = activity;
        }
        private Activity getActivity(){
            return mActivity;
        }

        void execute(Video video) {
            final Video taskVideo = video;
            executor.execute(() -> {
                BaseTags result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    BaseTags tags = taskVideo.getFullScraperTags(getActivity());

                    // Posters
                    if (tags!=null && !isCancelled) {
                        mPosters = tags.getAllPostersInDb(getActivity());
                    } else {
                        mPosters = null;
                    }
                    // Backdrops
                    if (tags!=null && !isCancelled) {
                        mBackdrops = tags.getAllBackdropsInDb(getActivity());
                    } else {
                        mBackdrops = null;
                    }
                    if (tags!=null && !isCancelled)
                        mTrailers = tags.getAllTrailersInDb(getActivity());
                    else
                        mTrailers = null;
                    result = tags;
                } catch (Exception e) {
                    log.error("FullScraperTagsTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final BaseTags finalTags = result;
                final List<ScraperImage> finalPosters = mPosters;
                final List<ScraperImage> finalBackdrops = mBackdrops;
                final List<ScraperTrailer> finalTrailers = mTrailers;
                handler.post(() -> {
                    if (isCancelled) return;
                    if (log.isDebugEnabled()) log.debug("onPostExecute");
                    if(getActivity()==null || getActivity().isDestroyed())
                        return;
                    if (!isSameVideo(mVideo, taskVideo)) {
                        if (log.isDebugEnabled()) log.debug("onPostExecute: ignoring result for a previous video");
                        return;
                    }
                    updateNextEpisodeActions();
                    // Launch backdrop task in BaseTags-as-arguments mode.  A later scraper callback
                    // may decide that the backdrop is already loading; it must not cancel that
                    // in-flight request and then leave the details screen without a backdrop.
                    if (finalTags!=null && !mLaunchedFromPlayer) { // in player case the player is displayed in the background, not the backdrop
                        if(mShouldLoadBackdrop) {
                            if (log.isDebugEnabled()) log.debug("onPostExecute: loading backdrop");
                            mBackdropController.replaceIfDifferent(finalTags);
                            mShouldLoadBackdrop = false;
                        } else {
                            if (log.isDebugEnabled()) log.debug("onPostExecute: should not load backdrop");
                        }
                    }
                    if (finalTags!=null) {
                        // Plot & Genres
                        final String plot = finalTags.getPlot();
                        String genres = null;
                        if (finalTags instanceof VideoTags) {
                            genres = ((VideoTags) finalTags).getGenresFormatted(getActivity());
                        }
                        // Keep it simple: we do not display the row if plot==null && genres!=null (very unlikely and not a big deal)
                        if (plot != null && !plot.isEmpty()) {
                            if(mPlotAndGenresRow!=null&&mAdapter.indexOf(mPlotAndGenresRow)!=-1)
                                mAdapter.remove(mPlotAndGenresRow);

                            mPlotAndGenresRow = new PlotAndGenresRow(getString(R.string.scrap_plot), plot, genres);
                            mAdapter.add(mPlotAndGenresRow);
                        }

                        // Cast
                        BaseTags castTags = finalTags;
                        // If cast is null and this is an episode, get the cast of the Show
                        if (finalTags.getActorsFormatted() == null && finalTags instanceof EpisodeTags) {
                            ShowTags showTags = ((EpisodeTags) finalTags).getShowTags();
                            if (showTags != null && showTags.getActorsFormatted() != null)
                                castTags = showTags;
                        }
                        // Keep it simple: we do not display the row if cast==null && directors!=null (very unlikely and not a big deal)
                        if (castTags.getActorsFormatted() != null && !castTags.getActorsFormatted().isEmpty()) {
                            if(mCastRow!=null&&mAdapter.indexOf(mCastRow)!=-1)
                                mAdapter.remove(mCastRow);
                            mCastRow = new CastRow(getString(R.string.scrap_cast), castTags, finalTags.getDirectorsFormatted());
                            mAdapter.add(mCastRow);
                        }
                    }

                    SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getActivity());
                    boolean hideTrailerRow = prefs.getBoolean(VideoPreferencesCommon.KEY_HIDE_TRAILER_ROW, VideoPreferencesCommon.HIDE_TRAILER_ROW_DEFAULT);

                    if(finalTrailers!=null&&finalTrailers.size()>0 && !hideTrailerRow){
                        ArrayObjectAdapter postersRowAdapter = new ArrayObjectAdapter(new TrailerPresenter(getActivity()));
                        postersRowAdapter.addAll(0, finalTrailers);

                        if(mTrailersRow!=null&&mAdapter.indexOf(mTrailersRow)!=-1)
                            mAdapter.remove(mTrailersRow);
                        mTrailersRow = new ListRow(
                                new HeaderItem(getString(R.string.scrap_trailer)),
                                postersRowAdapter);
                        mAdapter.add(mTrailersRow);
                    }
                    // Posters
                    if (finalPosters!=null && !finalPosters.isEmpty()) {
                        ArrayObjectAdapter postersRowAdapter = new ArrayObjectAdapter(new ScraperImagePosterPresenter());
                        postersRowAdapter.addAll(0, finalPosters);
                        if(mPostersRow!=null&&mAdapter.indexOf(mPostersRow)!=-1)
                            mAdapter.remove(mPostersRow);
                        mPostersRow = new ListRow(
                                new HeaderItem(getString(!mIsTvEpisode ? R.string.leanback_posters_header : R.string.leanback_season_posters_header)),
                                postersRowAdapter);
                        mAdapter.add(mPostersRow);
                    }

                    // Backdrops
                    if (finalBackdrops!=null && !finalBackdrops.isEmpty()) {
                        ArrayObjectAdapter backdropsRowAdapter = new ArrayObjectAdapter(new ScraperImageBackdropPresenter());
                        backdropsRowAdapter.addAll(0, finalBackdrops);
                        if(mBackdropsRow!=null&&mAdapter.indexOf(mBackdropsRow)!=-1)
                            mAdapter.remove(mBackdropsRow);
                        mBackdropsRow = new ListRow(
                                new HeaderItem(getString(!mIsTvEpisode ? R.string.leanback_backdrops_header : R.string.leanback_tvshow_backdrops_header)),
                                backdropsRowAdapter);
                        mAdapter.add(mBackdropsRow);
                    }

                    // Web links
                    List<String> links = getWebLinks(finalTags);
                    if (links.size()>0) {
                        // less bling bling
                        //ArrayObjectAdapter rowAdapter = new ArrayObjectAdapter(new WebPageLinkPresenter());
                        ArrayObjectAdapter rowAdapter = new ArrayObjectAdapter(new WebLinkPresenter(mColor));
                        for (String link : links) {
                            rowAdapter.add(new WebPageLink(link));
                        }
                        mAdapter.add(new ListRow( new HeaderItem(getString(R.string.leanback_weblinks_header)), rowAdapter));
                    }
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }

    private class SubtitleFilesListerTask {
        private final Activity mActivity;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;
        private Uri fileUri;
        private boolean isFinished;

        boolean isLoading(Video video) {
            return !isCancelled && !isFinished && Objects.equals(fileUri, video.getFileUri());
        }

        public SubtitleFilesListerTask(Activity activity){
            mActivity = activity;
        }

        private Activity getActivity(){
            return mActivity;
        }

        void execute(Video video) {
            fileUri = video.getFileUri();
            executor.execute(() -> {
                List<SubtitleManager.SubtitleFile> result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask:doInBackground starting for: {}", video.getFileUri());
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask:doInBackground file name: {}", FileUtils.getName(video.getFileUri()));
                    NetworkInitialization.awaitReadyForSmb(fileUri, mActivity.getApplicationContext());
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    SubtitleManager lister = new SubtitleManager(getActivity(), null);
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask:doInBackground calling listLocalAndRemotesSubtitles");
                    List<SubtitleManager.SubtitleFile> list = lister.listLocalAndRemotesSubtitles(video.getFileUri(), true);
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask:doInBackground completed, found {} subtitles", (list != null ? list.size() : 0));
                    result = list;
                } catch (Exception e) {
                    log.error("SubtitleFilesListerTask:doInBackground exception", e);
                    result = new ArrayList<>();
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) {
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask: cancelled before post");
                    return;
                }
                final List<SubtitleManager.SubtitleFile> finalResult = result;
                handler.post(() -> {
                    isFinished = true;
                    if (isCancelled || mSubtitleFilesListerTask != this || mVideo == null
                            || !Objects.equals(fileUri, mVideo.getFileUri())) return;
                    mSubtitleListCache.put(fileUri, finalResult);
                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask: onPostExecute with {} subtitles", (finalResult != null ? finalResult.size() : 0));
                    mExternalSubtitles = finalResult;

                    // Only local files can reuse processed metadata. SubtitleManager
                    // keeps remote matches separately so playback still copies the files.
                    if (finalResult != null && mVideo != null && FileUtils.isLocal(mVideo.getFileUri())) {
                        SubtitleManager.cacheSubtitleFiles(mVideo.getFileUri(), finalResult);
                        if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask: cached {} subtitles for local file {}", finalResult.size(), mVideo.getFileUri());
                    }

                    if (log.isDebugEnabled()) log.debug("SubtitleFilesListerTask: onPostExecute calling updateSubtitleRowWhenReady");
                    updateSubtitleRowWhenReady();
                });
            });
        }

        void cancel() {
            isCancelled = true;
            // Listing may be using the same SMB connection as metadata or playback.
            executor.shutdown();
        }
    }

    /**
     * Update subtitles details when both metadata (for integrated subs) and external sub checking is done
     */
    private void updateSubtitleRowWhenReady() {
        if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: called");
        if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: metadata={}", (mVideo.getMetadata() != null));
        if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: cache entry={}", (mSubtitleListCache.get(mVideo.getFileUri()) != null));

        if ((mVideo.getMetadata()!=null) && (mSubtitleListCache.get(mVideo.getFileUri())!=null)) {
            if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: updating row");
            try {
                mSubtitlesDetailsRow = new SubtitlesDetailsRow(getActivity(), mVideo, mSubtitleListCache.get(mVideo.getFileUri()));
                mAdapter.replace(INDEX_SUBTITLES, mSubtitlesDetailsRow);
                if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: row updated successfully");
            } catch (Exception e) {
                log.error("updateSubtitleRowWhenReady: error updating row", e);
            }
        } else {
            if (log.isDebugEnabled()) log.debug("updateSubtitleRowWhenReady: not ready - metadata={}, cache={}", (mVideo.getMetadata() != null), (mSubtitleListCache.get(mVideo.getFileUri()) != null));
        }
    }

    /** Implements SubtitleInterface */
    @Override
    public void performSubtitleDownload() {
        Intent intent = new Intent(Intent.ACTION_MAIN);
        intent.setClass(getActivity(), SubtitlesDownloaderActivity2.class);
        intent.putExtra(SubtitlesDownloaderActivity2.FILE_URL, mVideo.getFilePath());
        if (mVideo != null && mVideo.getName() != null) {
            intent.putExtra(SubtitlesDownloaderActivity2.FILE_NAME, mVideo.getName());
        }
        subtitleLauncher.launch(intent);
    }

    /** Implements SubtitleInterface */
    @Override
    public void performSubtitleChoose() {
        Intent intent = new Intent(Intent.ACTION_MAIN);

        intent.setClass(getActivity(), SubtitlesWizardActivity.class);
        intent.setData(mVideo.getFileUri());
        subtitleLauncher.launch(intent);
    }

    private void startAds(int requestCode) {
        int resume = PlayerActivity.RESUME_FROM_LAST_POS;
        int resumePos = -1;
        switch (requestCode){
            case REQUEST_CODE_LOCAL_RESUME_AFTER_ADS_ACTIVITY:
                resume = PlayerActivity.RESUME_FROM_LOCAL_POS;
                resumePos = mVideo.getResumeMs();
                break;
            case REQUEST_CODE_RESUME_AFTER_ADS_ACTIVITY:
                resume = PlayerActivity.RESUME_FROM_LAST_POS;
                resumePos = mVideo.getResumeMs();
                break;
            case REQUEST_CODE_REMOTE_RESUME_AFTER_ADS_ACTIVITY:
                resume = PlayerActivity.RESUME_FROM_REMOTE_POS;
                resumePos = mVideo.getRemoteResumeMs();
                break;
            case REQUEST_CODE_PLAY_FROM_BEGIN_AFTER_ADS_ACTIVITY:
                resume =  PlayerActivity.RESUME_NO;
                break;
        }
        mResumeFromPlayer = true;
        PlaybackOriginCache.put(mVideo, mNextEpisode);
        PlayUtils.startVideo(getActivity(), mVideo, resume, false,resumePos, this, getActivity().getIntent().getLongExtra(EXTRA_LIST_ID, -1));
    }

    /** Saves a Poster as default poster for a video and update the current poster */
    private class PosterSaverTask {
        private final int mSeason;
        private final Activity mActivity;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        public PosterSaverTask(Activity activity, int season){
            mActivity = activity;
            mSeason = season;
        }

        private Activity getActivity(){
            return mActivity;
        }

        void execute(ScraperImage poster) {
            executor.execute(() -> {
                Bitmap result = null;
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    if(mVideo instanceof Movie) {
                        poster.setOnlineId(((Movie)mVideo).getOnlineId());
                    }
                    else if(mVideo instanceof Episode){
                        poster.setOnlineId(((Episode)mVideo).getOnlineId());
                    }
                    // Save in DB and download
                    if (poster.download(getActivity())) {
                        poster.setAsDefault(getActivity(), mSeason);
                    }
                    // Update the bitmap
                    try {
                        result = Picasso.get()
                                .load(poster.getLargeFileF())
                                .noFade()
                                .resize(getResources().getDimensionPixelSize(R.dimen.poster_width), getResources().getDimensionPixelSize(R.dimen.poster_height))
                                .centerCrop()
                                .get();
                    } catch (IOException e) {
                        log.error("PosterSaverTask Picasso load exception", e);
                    }
                } catch (Exception e) {
                    log.error("PosterSaverTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                final Bitmap finalResult = result;
                handler.post(() -> {
                    if (isCancelled) return;
                    if (finalResult != null) {
                        mPoster = finalResult;

                        Palette palette = Palette.from(finalResult).generate();
                        int color;

                        Bitmap displayBitmap = finalResult;
                        if (mVideo.isWatched() || mIsVideoWatched)
                            displayBitmap = PresenterUtils.addWatchedMark(finalResult, getContext());
                        mDetailsOverviewRow.setImageBitmap(getActivity(), displayBitmap);
                        mDetailsOverviewRow.setImageScaleUpAllowed(true);

                        if (palette.getDarkVibrantSwatch() != null)
                            color = palette.getDarkVibrantSwatch().getRgb();
                        else if (palette.getDarkMutedSwatch() != null)
                            color = palette.getDarkMutedSwatch().getRgb();
                        else
                            color = ThemeManager.getInstance(getActivity()).getDetailsPrimaryColor();

                        if (color != mColor) {
                            mColor = color;

                            mVideoBadgePresenter.setSelectedBackgroundColor(color);
                            mOverviewRowPresenter.updateBackgroundColor(color);
                            mOverviewRowPresenter.updateActionsBackgroundColor(getDarkerColor(color));

                            for (Presenter pres : mAdapter.getPresenterSelector().getPresenters()){
                                if (pres instanceof BackgroundColorPresenter)
                                    ((BackgroundColorPresenter) pres).setBackgroundColor(color);
                            }
                        }

                        Toast.makeText(getActivity(), R.string.leanback_poster_changed, Toast.LENGTH_SHORT).show();
                    } else {
                        Toast.makeText(getActivity(), R.string.error, Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }

    /** Saves a Backdrop as default for a video and update the current backdrop */
    private class BackdropSaverTask {
        private final Activity mActivity;
        private final ExecutorService executor = Executors.newSingleThreadExecutor();
        private final Handler handler = new Handler(Looper.getMainLooper());
        private volatile boolean isCancelled = false;

        public BackdropSaverTask(Activity activity){
            mActivity = activity;
        }

        private Activity getActivity(){
            return mActivity;
        }

        void execute(ScraperImage backdrop) {
            executor.execute(() -> {
                try {
                    if (isCancelled || Thread.currentThread().isInterrupted()) return;
                    // Save in DB and download
                    if (backdrop.setAsDefault(getActivity())) {
                        backdrop.download(getActivity());
                    }
                } catch (Exception e) {
                    log.error("BackdropSaverTask failed", e);
                } finally {
                    executor.shutdown();
                }
                if (isCancelled) return;
                handler.post(() -> {
                    if (isCancelled) return;
                    // Update backdrop
                    if (!mLaunchedFromPlayer) { // in player case the player is displayed in the background, not the backdrop
                        mBackdropController.replace(mVideo);
                    }
                    Toast.makeText(getActivity(), R.string.leanback_backdrop_changed, Toast.LENGTH_SHORT).show();
                    getActivity().setResult(Activity.RESULT_OK);
                });
            });
        }

        void cancel() {
            isCancelled = true;
            executor.shutdownNow();
        }
    }


    //---------------------------------------------------

    /**
     * Implements PlayUtils.SubtitleDownloadListener
     */
    @Override
    public void onDownloadStart(final SubtitleManager downloader) {
        mDownloadingSubs=true;
        mHandler.postDelayed(new Runnable() {
            @Override
            public void run() {
                if(mDownloadingSubs)
                    showSubtitleDialog(downloader);
            }
        }, DIALOG_LAUNCH_DELAY_MS);
    }

    /**
     * Implements PlayUtils.SubtitleDownloadListener
     */
    @Override
    public void onDownloadEnd() {
        mDownloadingSubs=false;
        if(mDialogRetrieveSubtitles!=null)
            mDialogRetrieveSubtitles.dismiss();
    }

    public void showSubtitleDialog(SubtitleManager downloader){
        mDialogRetrieveSubtitles = new DialogRetrieveSubtitles();
        mDialogRetrieveSubtitles.show(getParentFragmentManager(), null);
        mDialogRetrieveSubtitles.setDownloader(downloader);
    }

    public static class DialogRetrieveSubtitles extends DialogFragment {
        private SubtitleManager mDownloader;

        @Override
        public Dialog onCreateDialog(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            /*
            AlertDialog.Builder builder = new AlertDialog.Builder(getContext());
            builder.setCancelable(false);
            View dialogView = inflater.inflate(R.layout.dialog_signin, null);
            builder.setView(R.layout.spinner_dialog);
            final AlertDialog mProgressBarAlertDialog = builder.create();
             */
            NovaProgressDialog npd = new NovaProgressDialog(getActivity());
            npd.setMessage(getString(R.string.dialog_subloader_copying));
            npd.setIndeterminate(true);
            npd.setCancelable(true);
            npd.setCanceledOnTouchOutside(false);
            return npd;
        }

        @Override
        public void onCancel(DialogInterface dialog) {
            mDownloader.abort();
        }

        public void setDownloader(SubtitleManager downloader) {
            mDownloader = downloader;
        }
    }

    @Override
    public void onVideoFileRemoved(final Uri videoFile,boolean askForFolderRemoval, final Uri folder) {
        if (log.isDebugEnabled()) log.debug("onVideoFileRemoved: {}", videoFile);
        if (getActivity() != null) {
            WatchNextManager.refreshWatchNext(getActivity());
            Toast.makeText(getActivity(), R.string.delete_done, Toast.LENGTH_SHORT).show();
            if (askForFolderRemoval) {
                AlertDialog.Builder b = new AlertDialog.Builder(getActivity()).setTitle("");
                b.setIcon(R.drawable.filetype_new_folder);
                b.setMessage(R.string.confirm_delete_parent_folder);
                b.setNegativeButton(R.string.no, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialogInterface, int i) {
                                sendDeleteResult(videoFile);
                            }
                        })
                        .setPositiveButton(R.string.yes, new DialogInterface.OnClickListener() {
                            @Override
                            public void onClick(DialogInterface dialogInterface, int i) {
                                delete = new Delete(VideoDetailsFragment.this, getActivity());
                                deleteOperation = Delete.OP_FOLDER;
                                deleteUrisList = Collections.singletonList(folder);
                                delete.deleteFolder(folder);
                            }
                        });
                b.setOnCancelListener(new DialogInterface.OnCancelListener() {
                    @Override
                    public void onCancel(DialogInterface dialogInterface) {
                        sendDeleteResult(videoFile);
                    }
                });
                b.create().show();
            } else {
                sendDeleteResult(videoFile);
            }
        } else {
            sendDeleteResult(videoFile);
        }

    }

    private void sendDeleteResult(Uri file){
        if (log.isDebugEnabled()) log.debug("sendDeleteResult: {}", file);
        Intent intent = new Intent();
        intent.setData(file);
        if (getActivity() != null) getActivity().setResult(ListingActivity.RESULT_FILE_DELETED, intent);
        // TODO: do not finish if there are multiple videos under same name check counter
        // TODO: do the same for phoneUI
        slightlyDelayedFinish();
    }

    @Override
    public void onDeleteVideoFailed(Uri videoFile) {
        if (log.isDebugEnabled()) log.debug("onDeleteVideoFailed: {}", videoFile);
        if (getActivity() != null) Toast.makeText(getActivity(),R.string.delete_error, Toast.LENGTH_SHORT).show();

        // close the fragment anyway because the un-indexing may work even if the actual delete fails
        slightlyDelayedFinish();
    }

    @Override
    public void onFolderRemoved(Uri folder) {
        if (log.isDebugEnabled()) log.debug("onFolderRemoved: {}", folder);
        if (getActivity() != null) Toast.makeText(getActivity(), R.string.delete_done, Toast.LENGTH_SHORT).show();
        sendDeleteResult(folder);
    }

    @Override
    public void onDeleteSuccess() {
        if (log.isDebugEnabled()) log.debug("onDeleteSuccess");
    }
    //---------------------------------------------------

    private void refreshVideoActions() {
        if (mVideo != null && mDetailsOverviewRow != null
                && mDetailsOverviewRow.getActionsAdapter() instanceof VideoActionAdapter) {
            ((VideoActionAdapter) mDetailsOverviewRow.getActionsAdapter()).update(
                    mVideo, mLaunchedFromPlayer, mShouldDisplayRemoveFromList,
                    mShouldDisplayConfirmDelete, mNextEpisode, mIsTvEpisode);
        }
    }

    private void deleteFile_async(Video video) {
        if (log.isDebugEnabled()) log.debug("deleteFile_async: {}", video.getFileUri());
        delete = new Delete(this, getActivity());
        deleteOperation = Delete.OP_SINGLE_FILE;
        deleteFileSize = video != null ? video.getSize() : 0L;
        if (deleteFileSize > 0) {
            delete.setCurrentVideoFileToDeleteSize(deleteFileSize);
        }
        deleteUrisList = new ArrayList<>(Arrays.asList(video.getFileUri()));
        delete.startDeleteProcess(video.getFileUri());
    }

    private void deleteScraperInfo(Video video) {
        if (log.isDebugEnabled()) log.debug("deleteScraperInfo: {}", video.getFileUri());
        // Reset the scraper fields for this item in the medialib
        // (set them to -1 because there is no need to search it again when running the automated task)
        // this also deletes the scraper data
        ContentValues values = new ContentValues(2);
        values.put(VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_ID, "-1");
        values.put(VideoStore.Video.VideoColumns.ARCHOS_MEDIA_SCRAPER_TYPE, "-1");
        final String selection = VideoStore.MediaColumns._ID + "=?";
        final String[] selectionArgs =new String[]{Long.toString(video.getId())};

        getActivity().getContentResolver().update(VideoStore.Video.Media.EXTERNAL_CONTENT_URI, values, selection, selectionArgs);
        /*delete nfo files and posters*/
        delete = new Delete(null,getActivity());
        deleteUrisList = Collections.singletonList(video.getFileUri());
        delete.deleteAssociatedNfoFiles(video.getFileUri());
    }

    private void unindexRemoteVideo(Video video) {
        int numberDeleted = getActivity().getContentResolver().delete(VideoStoreInternal.FILES_SCANNED,
                VideoStore.MediaColumns.DATA + " = ?",
                new String[]{FileUtils.getMediaDbPath(Uri.parse(mVideo.getFilePath()))});
        // BootupRecommendationService is for before Android O otherwise TV channels are used
        if (ArchosFeatures.isAndroidTV(getContext()))
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                Intent intent = new Intent(BootupRecommandationService.UPDATE_ACTION);
                intent.setPackage(ArchosUtils.getGlobalContext().getPackageName());
                getActivity().sendBroadcast(intent);
            } else {
                ChannelManager.refreshChannels(getContext());
                WatchNextManager.refreshWatchNext(getContext());
            }
        if (numberDeleted!=1) {
            if (getActivity() != null) Toast.makeText(getActivity(), R.string.error, Toast.LENGTH_SHORT).show();
        }
    }

    private List<String> getWebLinks(BaseTags tags) {
        List<String> list = new LinkedList<String>();

        // TMDB
        if (tags instanceof MovieTags) {
            final long onlineId = tags.getOnlineId();
            //log.debug("tags.getOnlineId() = {}", onlineId);
            if (onlineId > 0) {
                final String language = Scraper.getLanguage(getActivity());
                list.add(String.format(Locale.ROOT, getResources().getString(R.string.tmdb_movie_title_url), Long.toString(onlineId), language));
            }
        } else if (tags instanceof EpisodeTags) {
            if (mOnlineId >0) {
                final String language = Scraper.getLanguage(getActivity());
                list.add(String.format(Locale.ROOT, getResources().getString(R.string.tmdb_tvshow_title_url), Long.toString(mOnlineId), language));
            }
        }

        // IMDB (valid for both movies and episodes)
        String imdbId = null;
        if (tags != null) imdbId = tags.getImdbId();
        //log.debug("tags.getImdbId() = {}", imdbId);
        if ((imdbId!=null) && (!imdbId.isEmpty())) {
            list.add(getResources().getString(R.string.imdb_title_url) + imdbId);
        }

        return list;
    }

    private void slightlyDelayedFinish() {
        if (log.isDebugEnabled()) log.debug("slightlyDelayedFinish");
        if (getActivity() != null)
            mHandler.postDelayed(new Runnable() {
                @Override
                public void run() {
                    getActivity().finish();
                }
            }, 200);
    }

    public void onKeyDown(int keyCode) {
        int direction = -1;

        switch (keyCode) {
            case KeyEvent.KEYCODE_MENU:
                setSelectedPosition(0);
                break;
            case KeyEvent.KEYCODE_MEDIA_PLAY:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
                VideoMetadata mMetadata = mVideo.getMetadata();
                isFilePlayable = true;
                // test from FileDetailsRowPresenter to check if file is playable
                if (mMetadata != null) {
                    if (mMetadata.getFileSize() == 0 && mMetadata.getVideoTrack() == null && mMetadata.getAudioTrackNb() == 0) {
                        // sometimes metadata are set to zero but the file is there, can be due to libavosjni not loaded
                        isFilePlayable = false;
                    }
                }
                if (isFilePlayable) {
                    startAds(REQUEST_CODE_RESUME_AFTER_ADS_ACTIVITY);
                } else {
                    Toast.makeText(getActivity(), R.string.player_err_cantplayvideo, Toast.LENGTH_SHORT).show();
                }
                break;
            case KeyEvent.KEYCODE_MEDIA_FAST_FORWARD:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                direction = Gravity.END;
                break;
            case KeyEvent.KEYCODE_MEDIA_REWIND:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                direction = Gravity.START;
                break;
        }

        if (direction != -1) {
            CursorLoader loader = null;
            if (mVideo instanceof Movie) {
                SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(getActivity());
                String sortOrder = prefs.getString(AllMoviesGridFragment.SORT_PARAM_KEY, MoviesLoader.DEFAULT_SORT);
                boolean showWatched = prefs.getBoolean(AllMoviesGridFragment.SHOW_WATCHED_KEY, true);
                loader = new MoviesLoader(getActivity(), sortOrder, showWatched, true, VideoLoader.GRIDVIDEO_THROTTLE, VideoLoader.GRIDVIDEO_THROTTLE_DELAY);
            }
            else if (mVideo instanceof Episode) {
                EpisodeTags tags = (EpisodeTags)mVideo.getFullScraperTags(getActivity());
                loader = new EpisodesLoader(getActivity(), tags.getShowId(), -1, true);
            }
            if (loader != null) {
                // Using a CursorLoader but outside of the LoaderManager : need to make sure the Looper is ready
                if (Looper.myLooper()==null) Looper.prepare();
                Cursor c = loader.loadInBackground();
                Video video = null;
                for (int i = 0; i < c.getCount(); i++) {
                    c.moveToPosition(i);
                    Video v = (Video)new CompatibleCursorMapperConverter(new VideoCursorMapper()).convert(c);
                    if (v.getId() == mVideo.getId()) {
                        if (direction == Gravity.START) {
                            if (i - 1 >= 0)
                                c.moveToPosition(i - 1);
                            else
                                c.moveToPosition(c.getCount() - 1);
                        }
                        else if (direction == Gravity.END) {
                            if (i + 1 <= c.getCount() - 1)
                                c.moveToPosition(i + 1);
                            else
                                c.moveToPosition(0);
                        }
                        Video nv = (Video)new CompatibleCursorMapperConverter(new VideoCursorMapper()).convert(c);
                        if (nv.getId() != v.getId())
                            video = nv;
                        break;
                    }
                }
                c.close();
                if (video != null) {
                    if (direction == Gravity.START)
                        getActivity().getWindow().setExitTransition(new Slide(Gravity.END));
                    else if (direction == Gravity.END)
                        getActivity().getWindow().setExitTransition(new Slide(Gravity.START));
                    final Intent intent = new Intent(getActivity(), VideoDetailsActivity.class);
                    intent.putExtra(VideoDetailsFragment.EXTRA_VIDEO, video);
                    intent.putExtra(VideoDetailsActivity.SLIDE_TRANSITION_EXTRA, true);
                    intent.putExtra(VideoDetailsActivity.SLIDE_DIRECTION_EXTRA, direction);
                    // Launch next activity with slide animation
                    // Starting from lollipop we need to give an empty "SceneTransitionAnimation" for this to work
                    mOverlay.hide(); // hide the top-right overlay else it slides across the screen!
                    startActivity(intent, ActivityOptions.makeSceneTransitionAnimation(getActivity()).toBundle());
                    // Delay the finish the "old" activity, else it breaks the animation
                    mHandler.postDelayed(new Runnable() {
                        public void run() {
                            if (getActivity()!=null) // better safe than sorry
                                getActivity().finish();
                        }
                    }, 1000);
                }
            }
        }
    }

    public static void setWatchState(Boolean isVideoWatched) {
        if (log.isDebugEnabled()) log.debug("setWatchState to {}", isVideoWatched);
        mIsVideoWatched = isVideoWatched;
    }

    public static int getDominantColor() {
        return dominantColor;
    }
}
