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
package com.archos.mediacenter.video.utils;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.ContentResolver;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.media.MediaScannerConnection;

import androidx.activity.result.ActivityResult;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import android.content.SharedPreferences;
import android.content.SharedPreferences.Editor;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.content.pm.PackageManager;
import android.content.res.Resources;
import android.database.Cursor;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentManager;
import androidx.preference.CheckBoxPreference;
import androidx.preference.EditTextPreference;
import androidx.preference.ListPreference;
import androidx.preference.MultiSelectListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceCategory;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceScreen;

import com.archos.environment.ArchosFeatures;
import com.archos.environment.ArchosUtils;
import com.archos.filecorelibrary.ExtStorageManager;
import com.archos.filecorelibrary.jcifs.JcifsUtils;
import com.archos.filecorelibrary.samba.SambaDiscovery;
import com.archos.mediacenter.utils.simkl.Simkl;
import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.utils.trakt.TraktService;
import com.archos.mediacenter.video.BuildConfig;
import com.archos.mediacenter.video.CustomApplication;
import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.UiChoiceDialog;
import com.archos.mediacenter.video.browser.loader.MoviesLoader;
import com.archos.mediacenter.video.leanback.LeanbackActivity;
import com.archos.mediacenter.video.leanback.MainFragment;
import com.archos.mediacenter.video.leanback.channels.WatchNextManager;
import com.archos.mediacenter.video.leanback.animes.AllAnimesGridFragment;
import com.archos.mediacenter.video.leanback.animes.AnimesSortOrderEntry;
import com.archos.mediacenter.video.leanback.movies.AllMoviesGridFragment;
import com.archos.mediacenter.video.leanback.movies.MoviesSortOrderEntry;
import com.archos.mediacenter.video.leanback.settings.VideoSettingsLicencesActivity;
import com.archos.mediacenter.video.leanback.settings.VideoSettingsMoreLeanbackActivity;
import com.archos.mediacenter.video.leanback.tvshow.AllTvshowsGridFragment;
import com.archos.mediacenter.video.leanback.tvshow.TvshowsSortOrderEntry;
import com.archos.mediacenter.video.tvshow.AnimeShowSortOrderEntries;
import com.archos.mediacenter.video.tvshow.TvshowSortOrderEntries;
import com.archos.mediacenter.video.utils.credentialsmanager.CredentialsManagerPreferenceActivity;
import com.archos.medialib.MediaFactory;
import com.archos.mediaprovider.video.VideoProvider;
import com.archos.mediascraper.AllCollectionScrapeService;
import com.archos.mediascraper.AutoScrapeService;
import com.archos.mediaprovider.video.LoaderUtils;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;

import static com.archos.filecorelibrary.FileUtils.backupDatabase;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class VideoPreferencesCommon implements OnSharedPreferenceChangeListener {

    private static final Logger log = LoggerFactory.getLogger(VideoPreferencesCommon.class);

    // update with: `curl --request GET --url https://api.opensubtitles.com/api/v1/infos/languages | jq -r '.data[].language_code' | sort -u | gpaste -sd "|"`
    // list exceptions via `| grep -E '.{3,}' | gpaste -sd "|"` "zh-cn|pt-pt|pt-br|zh-tw"
    private static final String OPENSUBTITLES_LANGUAGES = "ab|af|an|ar|as|at|az|be|bg|bn|br|bs|ca|cs|cy|da|de|ea|el|en|eo|es|et|eu|ex|fa|fi|fr|ga|gd|gl|he|hi|hr|hu|hy|ia|id|ig|is|it|ja|ka|kk|km|kn|ko|ku|lb|lt|lv|ma|me|mk|ml|mn|mr|ms|my|ne|nl|no|nv|oc|or|pl|pm|pr|ps|pt-br|pt-pt|ro|ru|sd|se|si|sk|sl|so|sp|sq|sr|sv|sw|sx|sy|ta|te|th|tk|tl|tp|tr|tt|uk|ur|uz|vi|ze|zh-cn|zh-tw|zh-ca";

    // see https://developer.themoviedb.org/docs/languages
    // curl --request GET --url 'https://api.themoviedb.org/3/configuration/languages?api_key=APIKEY' | jq '.[] | .iso_639_1' | sed 's/"\([^"]*\)"/\1/g' | grep -v mo | grep -v xx | sort -u | paste -sd "|" -
    // to do after: add manually pt-br and substitute cn=zh-tw and zh=zh-cn
    // zh = Mandarin -> Chinese Simplified (zh-cn) or Chinese
    // cn = Cantonese -> Chinese Traditional (zh-tw)
    public final static String TMDB_LANGUAGES = "aa|ab|ae|af|ak|am|an|ar|as|av|ay|az|ba|be|bg|bi|bm|bn|bo|br|bs|ca|ce|ch|zh-tw|co|cr|cs|cu|cv|cy|da|de|dv|dz|ee|el|en|eo|es|et|eu|fa|ff|fi|fj|fo|fr|fy|ga|gd|gl|gn|gu|gv|ha|he|hi|ho|hr|ht|hu|hy|hz|ia|id|ie|ig|ii|ik|io|is|it|iu|ja|jv|ka|kg|ki|kj|kk|kl|km|kn|ko|kr|ks|ku|kv|kw|ky|la|lb|lg|li|ln|lo|lt|lu|lv|mg|mh|mi|mk|ml|mn|mr|ms|mt|my|na|nb|nd|ne|ng|nl|nn|no|nr|nv|ny|oc|oj|om|or|os|pa|pi|pl|ps|pt|pt-br|qu|rm|rn|ro|ru|rw|sa|sc|sd|se|sg|sh|si|sk|sl|sm|sn|so|sq|sr|ss|st|su|sv|sw|ta|te|tg|th|ti|tk|tl|tn|to|tr|ts|tt|tw|ty|ug|uk|ur|uz|ve|vi|vo|wa|wo|xh|yi|yo|za|zh-cn|zh-hk|zu";

    // basic Chinese howto
    // zh-cn Chinese (Mainland China): Mandarin (mostly in Simplified charset)
    // zh-tw Chinese (Taiwan): Min (mostly in Traditional charset)
    // zh-hk Chinese (Hong Kong): Cantonese
    // Character set = Simplified or Traditional
    // opensubtitles
    // zh-ca = Chinese (Cantonese) -> zh-hk Chinese (Hong Kong),
    // zh-cn = Chinese (simplified) -> zh-cn Chinese (Mainland China),
    // zh-tw = Chinese (traditional) -> zh-tw Chinese (Taiwan)
    // ze = Chinese bilingual -> Chinese Cantonese + English
    // tmdb (proposed by Yu)
    // do not use zh Mandarin = zh-cn, Chinese (Mainland China)
    // do not use cn Cantonese = zh-hk, Chinese (Hong Kong)
    // add zh-tw, Chinese (Taiwan)

    // crowdin nova translation languages
    // cd Video/res; (ls -d values-* | grep -Ev '(-w|-sw).*dp' | grep -Ev '(notouch|land)' | sed -E 's/values-//; s/-r/-/' | sort && echo "en") | sort | gpaste -sd "|"
    public final static String UI_LANGUAGES = "ar|cs-CZ|de|el-GR|en|es|fa-IR|fr|hu-HU|it|iw|kaa|kmr-TR|ko|lt-LT|nl|or-IN|pl|pt-BR|pt-PT|ru|sk-SK|sv-SE|ta-IN|tr-TR|uk-UA|vi-VN|zh-CN|zh-TW";

    // should we provide adaptive refresh rate for all (not only on TV)
    private static final boolean REFRESHRATE_FORALL = true;

    // Compressed media budget in MiB (demuxed packet queues on the FFmpeg path).
    public static final int DEFAULT_STREAM_BUFFER_SIZE = 24;
    // Compressed video access-unit capacity in MiB; CBE backing storage is twice this.
    public static final int DEFAULT_MAX_IFRAME_SIZE = 6;

    public static final String KEY_ADVANCED_VIDEO_ENABLED = "preferences_advanced_video_enabled";
    public static final String KEY_ADVANCED_VIDEO_CATEGORY = "preferences_category_advanced_video";
    public static final String KEY_VIDEO_CATEGORY = "preferences_category_video";
    public static final String KEY_AUDIO_CATEGORY = "preferences_category_audio";
    public static final String KEY_SUBTITLES_CATEGORY = "category_subtitles";
    public static final String KEY_USER_INTERFACE_CATEGORY = "category_user_interface";
    public static final String KEY_LEANBACK_UI_CATEGORY = "category_leanback_user_interface";
    public static final String KEY_STORAGE_CATEGORY = "storage_category";
    public static final String KEY_TORRENT_CATEGORY = "torrent_category";
    public static final String KEY_ABOUT_CATEGORY = "about_category";
    public static final String KEY_NETSHARE_CATEGORY = "netshare_category";
    public static final String KEY_ADVANCED_3D_TV_SWITCH_SUPPORTED = "preferences_tv_switch_supported";
    public static final String KEY_ADVANCED_VIDEO_QUIT = "preferences_video_advanced_quit";
    public static final String KEY_TORRENT_BLOCKLIST = "preferences_torrent_blocklist";
    public static final String KEY_TORRENT_PATH = "preferences_torrent_path";
    public static final String KEY_SHARED_FOLDERS= "share_folders";
    public static final String KEY_SUBTITILES_CREDENTIALS= "subtitles_credentials";
    public static final String KEY_FORCE_SW = "force_software_decoding";
    public static final String KEY_FORCE_AUDIO_PASSTHROUGH = "force_passthrough";
    public static final String KEY_PARSER_SYNC_MODE = "parser_sync_mode";
    public static final String KEY_DOLBY_VISION_MODE = "dolby_vision_mode";
    public static final String KEY_DISABLE_DOLBY_VISION = "disable_dolby_vision";
    public static final String KEY_STREAM_BUFFER_SIZE = "stream_buffer_size";
    public static final String KEY_STREAM_MAX_IFRAME_SIZE = "stream_max_iframe_size";
    public static final String KEY_AUDIO_SPEED_MODE = "audio_speed_mode";
    public static final String AUDIO_SPEED_MODE_DISABLED = "0";
    public static final String AUDIO_SPEED_MODE_AUDIOTRACK = "1";
    public static final String AUDIO_SPEED_MODE_ATEMPO = "2";
    public static final String AUDIO_SPEED_MODE_SONIC = "3";
    public static final String KEY_ENABLE_DYNAMIC_AUDIO_DELAY = "enable_dynamic_audio_delay";
    public static final String REFRESH_RATE_FILM_50HZ = "3";
    public static final String KEY_ACTIVATE_REFRESHRATE_SWITCH = "enable_tv_refreshrate_switch_mode";
    public static final String KEY_ACTIVATE_3D_SWITCH = "activate_tv_switch";
    public static final String KEY_ADULT_SCRAPE = "enable_adult_scrap_key";

    public static final String KEY_SEPARATE_ANIME_MOVIE_SHOW = "separate_anime_movie_show";
    public static final String KEY_SHOW_WATCHING_UP_NEXT_ROW = "show_watching_up_next_row";
    public static final String KEY_SHOW_LAST_ADDED_ROW = "show_last_added_row";
    public static final String KEY_SHOW_LAST_PLAYED_ROW = "show_last_played_row";
    public static final String KEY_SHOW_ALL_MOVIES_ROW = "show_all_movies_row";
    public static final String KEY_MOVIE_SORT_ORDER ="preferences_movie_sort_order";
    public static final String KEY_SHOW_ALL_TV_SHOWS_ROW = "show_all_tv_shows_row";
    public static final String KEY_TV_SHOW_SORT_ORDER ="preferences_tv_show_sort_order";
    public static final String KEY_SHOW_ALL_ANIMES_ROW = "show_all_animes_row";
    public static final String KEY_ANIMES_SORT_ORDER ="preferences_animes_sort_order";

    public static final String KEY_MAKE_TIME_NEGATIVE = "make_time_negative";
    public static final String KEY_HIDE_TRAILER_ROW = "hide_trailer_row";
    public static final String KEY_SHOW_BY_RATING = "show_by_rating";

    public static final String KEY_VIDEO_OS = "preferences_video_os";
    public static final String KEY_TMDB = "preferences_video_tmdb";
    public static final String KEY_TRAKT = "preferences_video_trakt";
    public static final String KEY_TRAKT_SYNC_PROGRESS = "trakt_sync_resume";
    public static final String KEY_LICENCES = "preferences_video_licences";

    public static final String KEY_UI_LANG = "ui_lang";
    public static final String KEY_UI_LANG_SYSTEM = "syst";
    public static final String KEY_DEC_CHOICE = "dec_choice";
    public static final String KEY_AUDIO_INTERFACE_CHOICE = "audio_interface_choice";
    public static final String KEY_AUDIO_DECODER_CHOICE = "audio_decoder_choice";
    public static final String KEY_SUBTITLES_HIDE = "subtitles_hide_default";
    public static final String KEY_SUBTITLES_SHOW_FULL_FOR_LOCAL_AUDIO = "subtitles_show_full_for_local_audio";
    // KEY_SUBTITLE_FONTS_FOLDER stores a plain filesystem path to this app's private
    // fonts store dir (SubtitleFontsFolderSync.getFontsStoreDir(), under getFilesDir())
    // that native code reads directly -- NOT the user-facing folder they picked. That's
    // KEY_SUBTITLE_FONTS_FOLDER_URI below (the durable SAF content:// tree URI), which
    // Settings uses to re-sync the store dir and render the preference summary. This
    // pref is only refreshed here in Settings; Player.java reads the store dir via
    // SubtitleFontsFolderSync.getFontsStorePath() instead of this pref directly.
    public static final String KEY_SUBTITLE_FONTS_FOLDER = "subtitle_fonts_folder";
    public static final String KEY_SUBTITLE_FONTS_FOLDER_URI = "subtitle_fonts_folder_uri";
    public static final String KEY_SUBTITLE_DEFAULT_FONT = "subtitle_default_font";
    public static final String KEY_SUBTITLES_FAV_LANG = "favSubLang";
    public static final String KEY_AUDIO_TRACK_FAV_LANG = "favAudioLang";
    public static final String KEY_PREFER_ORIGINAL_AUDIO_TRACK = "prefer_original_audio_track";
    public static final String KEY_SCRAPER_FAV_LANG = "favScraperLang";
    public static final String KEY_TRAKT_CATEGORY = "trakt_category";
    public static final String KEY_TRAKT_GETFULL = "trakt_getfull";
    public static final String KEY_TRAKT_SIGNIN = "trakt_signin";
    public static final String KEY_TRAKT_WIPE = "trakt_wipe";
    public static final String KEY_TRAKT_LIVE_SCROBBLING = "trakt_live_scrobbling";
    public static final String KEY_TRAKT_SYNC_COLLECTION = "trakt_sync_collection";
    public static final String KEY_SIMKL_CATEGORY = "simkl_category";
    public static final String KEY_SIMKL_SIGNIN = "simkl_signin";
    public static final String KEY_SIMKL_WIPE = "simkl_wipe";
    public static final String KEY_SIMKL_LIVE_SCROBBLING = "simkl_live_scrobbling";
    public static final String KEY_SIMKL_PUSH_WATCHED = "simkl_push_watched";
    public static final String KEY_HIDE_WATCHED = "hide_watched";
    public static final String KEY_SORT_IGNORE_ARTICLES = "sort_ignore_articles";
    public static final String KEY_CREATE_REMOTE_THUMBS = VideoProvider.PREFERENCE_CREATE_REMOTE_THUMBS;
    public static final String KEY_ENABLE_SPONSOR = "enable_sponsor";
    public static final String KEY_ABOUT_PREFERENCES = "preferences_about";

    public static final String KEY_SMB2 = "pref_smbv2";
    public static final String KEY_SMB_RESOLV = "pref_smb_resolv";
    public static final String KEY_SMB_DISABLE_TCP_DISCOVERY = "pref_smb_disable_tcp_discovery";
    public static final String KEY_SMB_DISABLE_UDP_DISCOVERY = "pref_smb_disable_udp_discovery";
    public static final String KEY_SMB_DISABLE_MDNS_DISCOVERY = "pref_smb_disable_mdns_discovery";
    public static final String KEY_SMBJ = "pref_smbj";
    public static final String KEY_APP_THEME = "app_theme";

    public static final boolean SORT_IGNORE_ARTICLES_DEFAULT = false;
    public static final boolean SEPARATE_ANIME_MOVIE_SHOW_DEFAULT = true;
    // TODO: disabled until issue #186 is fixed
    public static final boolean SHOW_WATCHING_UP_NEXT_ROW_DEFAULT = true;
    public static final boolean SHOW_LAST_ADDED_ROW_DEFAULT = true;
    public static final boolean SHOW_LAST_PLAYED_ROW_DEFAULT = true;
    public static final boolean SHOW_ALL_MOVIES_ROW_DEFAULT = false;
    public static final boolean SHOW_ALL_TV_SHOWS_ROW_DEFAULT = false;
    public static final boolean SHOW_ALL_ANIMES_ROW_DEFAULT = false;

    public static final boolean MAKE_TIME_NEGATIVE_DEFAULT = false;
    public static final boolean HIDE_TRAILER_ROW_DEFAULT = false;
    public static final boolean SHOW_BY_RATING_DEFAULT = false;

    public static final boolean TRAKT_SYNC_COLLECTION_DEFAULT = false;
    public static final boolean TRAKT_LIVE_SCROBBLING_DEFAULT = true;
    public static final boolean ENABLE_SPONSOR_DEFAULT = false;

    private static final boolean ACTIVATE_EMAIL_MEDIA_DB = true;
    private static final String KEY_RESCAN_STORAGE = "rescan_storage" ;
    private static final String KEY_DISPLAY_ALL_FILE = "preference_display_all_files" ;
    public static final String KEY_SCRAPER_CATEGORY = "scraper_category";

    private SharedPreferences mSharedPreferences = null;
    private String mRootKey = null;
    private int mAdvancedPrefsClickCount = 0;
    private long mAdvancedPrefsClickLastTime = 0;
    private int mEmailMediaDBPrefsClickCount = 0;
    private long mEmailMediaDBPrefsClickLastTime = 0;
    private int mMoreLeanbackPrefsClickCount = 0;
    private long mMoreLeanbackPrefsClickLastTime = 0;
    private ListPreference mDecChoicePreferences = null;
    private ListPreference mParserSyncMode = null;
    private ListPreference mAudioInterfaceChoicePreferences = null;
    private ListPreference mAudioDecoderChoicePreferences = null;
    private CheckBoxPreference mForceSwDecPreferences = null;
    private CheckBoxPreference mForceAudioPassthrough = null;
    private ListPreference mAudioSpeedMode = null;
    private CheckBoxPreference mEnableDynamicAudioDelay = null;
    private CheckBoxPreference mEnableSpatialization = null;
    private CheckBoxPreference mDisableDownmix = null;
    private CheckBoxPreference mEnableDownmixATV = null;
    private CheckBoxPreference mEnableCutoutModeShortEdge = null;
    private CheckBoxPreference mEnableCutBothSidesX = null;
    private CheckBoxPreference mActivate3DTVSwitch = null;
    private Preference mAdvancedQuitPreference = null;
    private Preference mLeanbackUiScreen = null;
    private ListPreference mSubtitlesFavLangPreferences = null;
    private CheckBoxPreference mSubtitlesShowFullForLocalAudioPreference = null;
    private ListPreference mUiLang = null;
    private MultiSelectListPreference mSubtitlesDownloadLanguagePreferences = null;
    private ListPreference mTMDbScraperLanguagePreferences = null;
    private ListPreference mAudioTrackFavoriteLanguage = null;
    private CheckBoxPreference mEnableSponsor = null;
    private CheckBoxPreference mWatchingUpNext = null;
    private Preference mVersionPreference = null;
    private CheckBoxPreference mAdultScrape = null;
    private EditTextPreference mStreamBufferSize = null;
    private EditTextPreference mStreamMaxIFrameSize = null;
    private boolean mTraktSignedIn;
    private Trakt.Status mTraktStatus = Trakt.Status.SUCCESS;
    private TraktSigninDialogPreference mTraktSigninPreference = null;
    private Preference mTraktWipePreference = null;
    private CheckBoxPreference mTraktLiveScrobblingPreference = null;
    private SimklSigninDialogPreference mSimklSigninPreference = null;
    private Preference mSimklWipePreference = null;
    private CheckBoxPreference mSimklLiveScrobblingPreference = null;
    private Preference mSimklPushWatchedPreference = null;
    private boolean mSimklUploading = false;
    private CheckBoxPreference mTraktSyncCollectionPreference = null;
    private CheckBoxPreference mTraktSyncProgressPreference = null;
    private Preference mTraktForcePushPreference = null;
    private Preference mTraktForcePullPreference = null;
    private CheckBoxPreference mAutoScrapPreference = null;

    private Preference mSubtitlesCredentialsPreference = null;
    private SharedPreferences mOsPreferences = null;
    private SharedPreferences.OnSharedPreferenceChangeListener mOsPrefsListener = null;

    private CheckBoxPreference mSeparateAnimeMoviePreference = null;
    private CheckBoxPreference mShowAllAnimesRowPreference = null;
    private ListPreference mAnimesSortOrderPreference = null;

    private Handler mHanlder = null;

    private CheckBoxPreference mSmb2 = null;
    private CheckBoxPreference mSmbResolver = null;
    private CheckBoxPreference mSmbDisableTcpDiscovery = null;
    private CheckBoxPreference mSmbDisableUdpDiscovery = null;
    private CheckBoxPreference mSmbDisableMdnsDiscovery = null;
    private CheckBoxPreference mSmbj = null;

    final public static int ACTIVITY_RESULT_UI_MODE_CHANGED = 665;
    final public static int ACTIVITY_RESULT_UI_ZOOM_CHANGED = 667;
    final public static int ACTIVITY_RESULT_THEME_CHANGED = 668;
    private Preference mExportManualPreference;
    private Preference mDbExportManualPreference = null;

    private PreferenceFragmentCompat mPreferencesFragment;

    List<String> OpensubtitlesLanguageListEntries = new ArrayList<>();
    List<String> OpensubtitlesLanguageListEntryValues = new ArrayList<>();
    int OpensubtitlesSystemLanguageIndex = -1;
    int systemAudioLanguageIndex = -1;
    List<String> TMDbLanguageListEntries = new ArrayList<>();
    List<String> TMDbLanguageListEntryValues = new ArrayList<>();
    int TMDbSystemLanguageIndex = -1;

    int UiSystemLanguageIndex =  -1;
    List<String> UiLanguageListEntries = new ArrayList<>();
    List<String> UiLanguageListEntryValues = new ArrayList<>();

    private final ActivityResultLauncher<Intent> mFolderPickerLauncher;
    private final ActivityResultLauncher<Intent> mFontsFolderTreeLauncher;
    private final ActivityResultLauncher<Intent> mTraktAuthLauncher;
    private final ActivityResultLauncher<Intent> mSimklAuthLauncher;

    public VideoPreferencesCommon(PreferenceFragmentCompat preferencesFragment) {
        mPreferencesFragment = preferencesFragment;
        mFolderPickerLauncher = preferencesFragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::onFolderPickerResult);
        mFontsFolderTreeLauncher = preferencesFragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::onFontsFolderTreeResult);
        mTraktAuthLauncher = preferencesFragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::onTraktAuthResult);
        mSimklAuthLauncher = preferencesFragment.registerForActivityResult(
                new ActivityResultContracts.StartActivityForResult(),
                this::onSimklAuthResult);
    }

    private void onFolderPickerResult(ActivityResult result) {
        if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
            String newPath = result.getData().getStringExtra(FolderPicker.EXTRA_SELECTED_FOLDER);
            if (newPath != null) {
                java.io.File f = new java.io.File(newPath);
                if (f.isDirectory() && f.exists()) {
                    PreferenceManager.getDefaultSharedPreferences(getActivity())
                            .edit().putString(KEY_TORRENT_PATH, f.getAbsolutePath()).apply();
                    TorrentPathDialogPreference pref =
                            (TorrentPathDialogPreference) findPreference(KEY_TORRENT_PATH);
                    if (pref != null) pref.notifyChanged();
                }
            }
        }
    }

    // Handles the result of FontsFolderSafPreference's ACTION_OPEN_DOCUMENT_TREE launch.
    // Separate from onFolderPickerResult() above both because it's a structurally different
    // result shape (a content:// tree URI, not a plain path string) and because
    // registerForActivityResult() callbacks are matched by request code under the hood --
    // routing two different pickers through one shared callback isn't workable here anyway.
    //
    // Why SAF instead of the old FolderPicker-based flow: this app only holds the granular
    // "Photos and videos" media permissions, not MANAGE_EXTERNAL_STORAGE. Under scoped
    // storage, a plain filesystem folder listing only shows files the OS classifies as
    // photo/video/audio, or files the app created -- confirmed by direct logcat testing that
    // a .ttf placed in a folder doesn't appear even in the RAW unfiltered File.listFiles()
    // result for that directory. ACTION_OPEN_DOCUMENT_TREE is a separate access path,
    // unaffected by that media-only permission scope: the user grants access to one specific
    // folder via the system Files app, and the resulting content:// tree URI can be
    // persisted indefinitely via takePersistableUriPermission().
    @SuppressLint("WrongConstant") // lint can't reduce Intent.getFlags() & (READ|WRITE) to @Intent.AccessUriMode, see https://developer.android.com/training/data-storage/shared/documents-files#persist-permissions
    private void onFontsFolderTreeResult(ActivityResult result) {
        if (result.getResultCode() != Activity.RESULT_OK || result.getData() == null) return;
        Uri treeUri = result.getData().getData();
        if (treeUri == null) return;

        Context context = getActivity();
        if (context == null) return;

        // Persist the grant so it survives app restarts/reboots -- without this, the
        // content:// URI stops being readable the next time the process starts, since SAF
        // grants are otherwise scoped to the lifetime of this specific result callback.
        try {
            context.getContentResolver().takePersistableUriPermission(treeUri,
                    result.getData().getFlags() & (Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION));
        } catch (SecurityException e) {
            log.warn("onFontsFolderTreeResult: failed to persist URI permission for '{}': {}", treeUri, e.getMessage());
            return;
        }

        PreferenceManager.getDefaultSharedPreferences(context)
                .edit().putString(KEY_SUBTITLE_FONTS_FOLDER_URI, treeUri.toString()).apply();

        FontsFolderSafPreference pref =
                (FontsFolderSafPreference) findPreference(KEY_SUBTITLE_FONTS_FOLDER_URI);
        if (pref != null) pref.notifyChanged();

        // The actual copy-into-cache-dir work does file I/O (reads every font file via
        // ContentResolver) -- must not run on the UI thread this callback fires on.
        syncFontsFolderAndRefreshList(context, treeUri);
    }

    // Shared "given a sync/check result count, update prefs + refresh the ListPreference"
    // tail -- called from both entry points below (picker-result and Settings-reopened) so
    // this UI-thread bookkeeping isn't duplicated between them. Must be called on the UI
    // thread; both callers post to it via Handler(Looper.getMainLooper()) after their
    // background-thread SubtitleFontsFolderSync call returns.
    private void onFontsFolderSynced(Context context, Uri treeUri, int resultCount) {
        java.io.File storeDir = SubtitleFontsFolderSync.getFontsStoreDir(context);
        if (resultCount >= 0) {
            // Only the store path (not the SAF URI) is what Player.java/native code
            // ever reads -- see the KEY_SUBTITLE_FONTS_FOLDER comment at its
            // declaration above.
            PreferenceManager.getDefaultSharedPreferences(context)
                    .edit().putString(KEY_SUBTITLE_FONTS_FOLDER, storeDir.getAbsolutePath()).apply();
        } else {
            log.warn("onFontsFolderSynced: sync failed for '{}', leaving previous store dir contents in place", treeUri);
        }
        refreshSubtitleDefaultFontList(storeDir);
    }

    // Entry point for the picker-result path (onFontsFolderTreeResult): a resync is always
    // needed here (the user just picked/changed the folder), so this goes straight to
    // SubtitleFontsFolderSync.syncFromTree() on a background thread -- no signature check
    // first, since we already know one would come back stale.
    private void syncFontsFolderAndRefreshList(Context context, Uri treeUri) {
        new Thread(() -> {
            int copied = SubtitleFontsFolderSync.syncFromTree(context, treeUri);
            new Handler(Looper.getMainLooper()).post(() -> onFontsFolderSynced(context, treeUri, copied));
        }, "SubtitleFontsFolderSync").start();
    }

    // Entry point for the Settings-screen-(re)opened path (onCreatePreferences): unlike the
    // picker-result path above, here we don't yet know whether a resync is even needed.
    // SubtitleFontsFolderSync.syncIfNeeded() does exactly ONE SAF query total to both decide
    // AND (if needed) perform the resync, run on a background thread -- both the check
    // itself and, in the "already up to date" case, refreshSubtitleDefaultFontList() (which
    // calls the native FreeType-based FontNameParser.parse() once per cached font file) used
    // to run directly on the UI thread here, which was a real source of jank opening Settings
    // whenever a fonts folder was configured.
    private void refreshFontsFolderAsync(Context context, Uri treeUri) {
        new Thread(() -> {
            int count = SubtitleFontsFolderSync.syncIfNeeded(context, treeUri);
            new Handler(Looper.getMainLooper()).post(() -> onFontsFolderSynced(context, treeUri, count));
        }, "SubtitleFontsFolderCheck").start();
    }

    // Populates the "default font" ListPreference from whatever's currently in the app's
    // private fonts store dir (see SubtitleFontsFolderSync) -- unlike an earlier revision of
    // this method, this now lists EVERY selectable (family, style) combination each font file
    // actually contains, not just one entry per file. A single font file can legitimately
    // contain many: a .ttc collection bundles several distinct fonts, and a variable font
    // (e.g. bahnschrift.ttf) reports many named instances ("Bahnschrift Bold",
    // "Bahnschrift SemiCondensed", ...) all under one file -- confirmed via fc-scan showing
    // bahnschrift.ttf alone has 15 distinct (family, style) combinations.
    //
    // Real names come from FontNameParser (JNI -> font_name_parser.c, FreeType-based),
    // reading each file's actual name table -- NOT guessed from the filename, which was
    // confirmed wrong for real fonts (bahnschrift.ttf's family is "Bahnschrift", unrelated to
    // its filename by any string transform; Roboto-Medium.ttf's real family is
    // "Roboto"/"Roboto Medium", not "Roboto-Medium").
    //
    // Stored preference value format: "filename" for a file's default/only entry (face 0,
    // instance 0 -- the overwhelmingly common case), or "filename#faceIndex.namedInstance" for
    // a SPECIFIC entry when a file yields more than one (matches
    // FontNameParser.Entry.encodeSelector()). Native code's resolve_real_family_name()
    // decodes this suffix to select the exact same face/instance FreeType reported here,
    // rather than only ever resolving a file's default state.
    //
    // `dir` here is ALWAYS this app's own private store directory (getFontsStoreDir()-based),
    // never a user-picked path -- so there's no permission concern to check.
    private void refreshSubtitleDefaultFontList(java.io.File dir) {
        ListPreference defaultFontPref = (ListPreference) findPreference(KEY_SUBTITLE_DEFAULT_FONT);
        if (defaultFontPref == null) return;

        java.io.File[] files = dir.listFiles();
        if (files == null) files = new java.io.File[0];
        Arrays.sort(files, (a, b) -> a.getName().compareToIgnoreCase(b.getName()));

        log.debug("refreshSubtitleDefaultFontList: scanning {} font file(s) in '{}'", files.length, dir.getAbsolutePath());

        // Each entry pairs a display label (shown in the list) with the stored value
        // (filename + optional selector suffix) -- built up across all files/entries before
        // handing off to the ListPreference, since the final count isn't known until every
        // file has been parsed (one file can yield 0, 1, or many entries).
        java.util.List<CharSequence> entryLabels = new java.util.ArrayList<>();
        java.util.List<CharSequence> entryValues = new java.util.ArrayList<>();
        java.util.Set<String> seenLabels = new java.util.HashSet<>();

        for (java.io.File file : files) {
            FontNameParser.Entry[] parsed = FontNameParser.parse(file.getAbsolutePath());
            if (parsed.length == 0) {
                log.warn("refreshSubtitleDefaultFontList: '{}' could not be parsed as a font, skipping", file.getName());
                continue;
            }
            for (FontNameParser.Entry entry : parsed) {
                String label = entry.displayLabel();
                if (seenLabels.add(label)) {
                    entryLabels.add(label);
                    entryValues.add(file.getName() + entry.encodeSelector());
                }
            }
        }

        log.debug("refreshSubtitleDefaultFontList: found {} selectable font entries across {} file(s)",
                entryLabels.size(), files.length);

        if (entryLabels.isEmpty()) {
            defaultFontPref.setEntries(new CharSequence[0]);
            defaultFontPref.setEntryValues(new CharSequence[0]);
            defaultFontPref.setEnabled(false);
            // No explicit summary needed here: the preference's
            // app:useSimpleSummaryProvider="true" (see preferences_video.xml)
            // already renders "Not set" on its own once getEntry() has
            // nothing to resolve the current value against (empty
            // entries/entryValues -> findIndexOfValue() returns -1 ->
            // getEntry() returns null).
            return;
        }

        CharSequence[] entries = entryLabels.toArray(new CharSequence[0]);
        CharSequence[] entryValuesArr = entryValues.toArray(new CharSequence[0]);

        defaultFontPref.setEntries(entries);
        defaultFontPref.setEntryValues(entryValuesArr);
        defaultFontPref.setEnabled(true);

        // Keep the current selection only if it still exists in the (possibly changed) set of
        // entries; otherwise fall back to the first one found rather than pointing at nothing.
        String currentValue = mSharedPreferences.getString(KEY_SUBTITLE_DEFAULT_FONT, null);
        boolean stillValid = false;
        for (CharSequence v : entryValuesArr) {
            if (v.toString().equals(currentValue)) { stillValid = true; break; }
        }
        if (!stillValid) {
            String fallback = entryValuesArr[0].toString();
            defaultFontPref.setValue(fallback);
            PreferenceManager.getDefaultSharedPreferences(getActivity())
                    .edit().putString(KEY_SUBTITLE_DEFAULT_FONT, fallback).apply();
        }
    }

    private void onTraktAuthResult(ActivityResult result) {
        if (mTraktSigninPreference != null)
            mTraktSigninPreference.onAuthCompleted(result.getResultCode() == Activity.RESULT_OK);
    }

    private void onSimklAuthResult(ActivityResult result) {
        if (mSimklSigninPreference != null)
            mSimklSigninPreference.onAuthCompleted(result.getResultCode() == Activity.RESULT_OK);
    }

    private Activity getActivity() {
        return mPreferencesFragment.getActivity();
    }

    private Context getContext() {
        return mPreferencesFragment.getContext();
    }

    private FragmentManager getParentFragmentManager() {
        return mPreferencesFragment.getParentFragmentManager();
    }

    private Resources getResources() {
        return mPreferencesFragment.getResources();
    }

    private String getString(int resId) {
        return mPreferencesFragment.getString(resId);
    }

    private boolean isVisible() {
        return mPreferencesFragment.isVisible();
    }

    private void startActivity(Intent intent) {
        mPreferencesFragment.startActivity(intent);
    }

    private void setPreferencesFromResource(int preferencesResId, String key) {
        mPreferencesFragment.setPreferencesFromResource(preferencesResId, key);
    }

    private Preference findPreference(CharSequence key) {
        return mPreferencesFragment.findPreference(key);
    }

    private PreferenceManager getPreferenceManager() {
        return mPreferencesFragment.getPreferenceManager();
    }

    private PreferenceScreen getPreferenceScreen() {
        return mPreferencesFragment.getPreferenceScreen();
    }

    private boolean isAdvancedEnabled() {
        return mSharedPreferences != null && mSharedPreferences.getBoolean(KEY_ADVANCED_VIDEO_ENABLED, false);
    }

    private void updateRootDynamicVisibility() {
        if (mLeanbackUiScreen != null && getActivity() != null) {
            mLeanbackUiScreen.setVisible(UiChoiceDialog.applicationIsInLeanbackMode(getActivity()));
        }
        if (mAdvancedQuitPreference != null) {
            mAdvancedQuitPreference.setVisible(isAdvancedEnabled());
        }
    }

    private void updateVideoAdvancedPreferences() {
        boolean advanced = isAdvancedEnabled();
        if (advanced) {
            Editor editor = mSharedPreferences.edit();
            editor.remove(KEY_FORCE_SW);
            editor.apply();
        }
        if (mForceSwDecPreferences != null) mForceSwDecPreferences.setVisible(!advanced);
        if (mDecChoicePreferences != null) mDecChoicePreferences.setVisible(advanced);
        if (mStreamBufferSize != null) mStreamBufferSize.setVisible(advanced);
        if (mStreamMaxIFrameSize != null) mStreamMaxIFrameSize.setVisible(advanced);
    }

    public static void resetPassthroughPref(SharedPreferences preferences){
        if(Integer.parseInt(preferences.getString("force_audio_passthrough_multiple","-1"))==-1&&preferences.getBoolean("force_audio_passthrough",false)){ //has never been set
            //has never been set with new mode but was set with old mode
            preferences.edit().putString("force_audio_passthrough_multiple","1").apply(); //set pref
        }
        if (Integer.parseInt(preferences.getString("force_audio_passthrough_multiple", "-1")) > 0
                && !isAutomaticFilmSpeedSelected(preferences)) {
            // if passthrough is set audio_speed is reset to 1.0f
            if (log.isDebugEnabled()) log.debug("resetPassthroughPref: audio_speed to 1.0f since passthrough is {}", Integer.parseInt(preferences.getString("force_audio_passthrough_multiple","-1")));
            preferences.edit().putFloat("save_audio_speed_setting_pref_key", 1.0f).apply();
        }
    }

    /**
     * Update the enabled and selectable state of dynamic audio delay preference
     * based on passthrough settings. When passthrough is enabled, dynamic audio delay
     * is automatically turned off as it's not compatible with passthrough mode.
     *
     * @param passthroughEnabled true if audio passthrough is enabled
     * @param frameTimingEnabled true if Android frame timing is enabled (unused but kept for compatibility)
     */
    private void updateDynamicAudioDelayState(boolean passthroughEnabled, boolean frameTimingEnabled) {
        if (mEnableDynamicAudioDelay == null) {
            return;
        }
        if (passthroughEnabled) {
            // Passthrough takes precedence - disable dynamic audio delay in UI
            // but keep its state so it's restored when passthrough is disabled
            mEnableDynamicAudioDelay.setEnabled(false);
            mEnableDynamicAudioDelay.setSelectable(false);
        } else {
            // Normal state - user can control dynamic audio delay
            mEnableDynamicAudioDelay.setEnabled(true);
            mEnableDynamicAudioDelay.setSelectable(true);
        }
    }

    /**
     * Update the enabled and selectable state of the platform spatialization preference.
     * Mirrors PlayerActivity.isSpatializationToggleAvailable(): the toggle is only
     * meaningful when the platform supports it and audio passthrough is not forced.
     * Selectable is kept in sync with enabled so the preference is skipped by dpad
     * navigation (leanback) when greyed out.
     *
     * @param platformSupported true if the device/platform supports the Spatializer
     * @param passthroughEnabled true if audio passthrough is currently forced
     */
    private void updateSpatializationPreferenceState(boolean platformSupported, boolean passthroughEnabled) {
        if (mEnableSpatialization == null) {
            return;
        }
        boolean toggleAvailable = platformSupported && !passthroughEnabled;
        mEnableSpatialization.setEnabled(toggleAvailable);
        mEnableSpatialization.setSelectable(toggleAvailable);
    }

    /**
     * Update the enabled and selectable state of the downmix preferences
     * (disable_downmix on phone/tablet, enable_downmix_androidtv on TV) based on
     * whether something else already forces the downmix decision: audio passthrough
     * or platform spatialization being enabled both make these preferences moot
     * (see PlayerActivity.applyDownmixPreferenceToAvos()).
     *
     * @param overridden true if passthrough or spatialization already dictates the downmix behavior
     */
    private void updateDownmixPreferencesState(boolean overridden) {
        if (mDisableDownmix != null) {
            mDisableDownmix.setEnabled(!overridden);
            mDisableDownmix.setSelectable(!overridden);
        }
        if (mEnableDownmixATV != null) {
            mEnableDownmixATV.setEnabled(!overridden);
            mEnableDownmixATV.setSelectable(!overridden);
        }
    }

    public static boolean isAudioSpeedEnabled(SharedPreferences preferences) {
        return preferences != null
                && !AUDIO_SPEED_MODE_DISABLED.equals(preferences.getString(KEY_AUDIO_SPEED_MODE, AUDIO_SPEED_MODE_ATEMPO))
                && supportsPcmSpeed(preferences);
    }

    // Film adaptation can use decoded PCM even with the manual speed control off.
    public static boolean supportsPcmSpeed(SharedPreferences preferences) {
        try {
            if (Integer.parseInt(preferences.getString("force_audio_passthrough_multiple", "0")) > 0) return false;
        } catch (NumberFormatException e) {}
        if ("2".equals(preferences.getString(KEY_AUDIO_DECODER_CHOICE, "1"))) return false;
        return true;
    }

    public static boolean isAudioSpeedEnabled(Context context) {
        if (context == null) return false;
        return isAudioSpeedEnabled(PreferenceManager.getDefaultSharedPreferences(context));
    }

    // Recoding has decoded PCM available before the encoder. Only film adaptation
    // may use it, independently of the user's manual speed and backend.
    public static boolean canAdaptAc3Film(SharedPreferences preferences) {
        return "3".equals(preferences.getString("force_audio_passthrough_multiple", "0"))
                && !"2".equals(preferences.getString(KEY_AUDIO_DECODER_CHOICE, "1"));
    }

    public static boolean isAutomaticFilmSpeedSelected(SharedPreferences preferences) {
        if (!REFRESH_RATE_FILM_50HZ.equals(preferences.getString(KEY_ACTIVATE_REFRESHRATE_SWITCH, "0")))
            return false;
        return canAdaptAc3Film(preferences) || (supportsPcmSpeed(preferences)
                && AUDIO_SPEED_MODE_DISABLED.equals(preferences.getString(KEY_AUDIO_SPEED_MODE, AUDIO_SPEED_MODE_ATEMPO)));
    }

    private void updateAudioDecoderChoiceState(boolean passthroughEnabled) {
        if (mAudioDecoderChoicePreferences == null) {
            return;
        }
        mAudioDecoderChoicePreferences.setEnabled(!passthroughEnabled);
        mAudioDecoderChoicePreferences.setSelectable(!passthroughEnabled);
    }

    /**
     * Update the enabled and selectable state of the audio speed mode preference
     * based on passthrough settings and software audio decoder choice. When passthrough
     * is enabled or MediaCodec is used as the audio decoder (instead of FFmpeg), audio
     * speed controls are disabled, greyed out and skipeable.
     *
     * @param passthroughEnabled true if audio passthrough is enabled
     */
    private void updateAudioSpeedState(boolean passthroughEnabled) {
        boolean mediaCodecAudioDecoder = "2".equals(mSharedPreferences.getString(KEY_AUDIO_DECODER_CHOICE, "1"));
        boolean speedAllowed = !passthroughEnabled && !mediaCodecAudioDecoder;
        if (mAudioSpeedMode != null) {
            mAudioSpeedMode.setEnabled(speedAllowed);
            mAudioSpeedMode.setSelectable(speedAllowed);
        }
    }

    /**
     * Remove an unsupported mode while retaining the original values of other modes.
     */
    private void removePassthroughModeFromOptions(ListPreference preference, String mode, boolean resetUnsupportedMode) {
        CharSequence[] entries = preference.getEntries();
        CharSequence[] values = preference.getEntryValues();
        if (entries == null || values == null) {
            return;
        }

        // Find and remove the unsupported mode entry
        int modeIndex = -1;
        for (int i = 0; i < values.length; i++) {
            if (mode.equals(values[i].toString())) {
                modeIndex = i;
                break;
            }
        }

        if (modeIndex < 0) {
            return;  // the unsupported mode not found
        }

        // Create new arrays without the unsupported mode
        CharSequence[] newEntries = new CharSequence[entries.length - 1];
        CharSequence[] newValues = new CharSequence[values.length - 1];

        int newIndex = 0;
        for (int i = 0; i < entries.length; i++) {
            if (i != modeIndex) {
                newEntries[newIndex] = entries[i];
                newValues[newIndex] = values[i];
                newIndex++;
            }
        }

        // Retain the original values of the remaining modes.
        preference.setEntries(newEntries);
        preference.setEntryValues(newValues);

        // If the unsupported mode is currently selected, reset to Mode 0
        String currentValue = preference.getValue();
        if (resetUnsupportedMode && mode.equals(currentValue)) {
            preference.setValue("0");
            preference.setSummary(preference.getEntry());  // Update summary to reflect new selection
            mSharedPreferences.edit().putString("force_audio_passthrough_multiple", "0").apply();
            log.info("Passthrough mode {} unsupported, resetting to mode 0", mode);
        } else {
            if (log.isDebugEnabled()) log.debug("Removed unsupported passthrough mode {}", mode);
        }
    }

    /**
     * Enables or disables the custom fonts folder row according to whether a real
     * ACTION_OPEN_DOCUMENT_TREE handler is currently installed. Called both when the
     * preferences are created and on resume, so installing/removing a picker while
     * Settings stays in the background updates the row in either direction.
     */
    private void refreshFontsFolderPickerAvailability() {
        FontsFolderSafPreference fontsFolderPref =
                (FontsFolderSafPreference) findPreference(KEY_SUBTITLE_FONTS_FOLDER_URI);
        if (fontsFolderPref == null) return;
        Context context = getActivity();
        if (context == null) return;
        boolean available = FontsFolderSafPreference.isFolderPickerAvailable(context);
        if (fontsFolderPref.isEnabled() != available) {
            fontsFolderPref.setEnabled(available);
            if (log.isDebugEnabled()) log.debug("refreshFontsFolderPickerAvailability: {} custom fonts folder (picker {})",
                    available ? "enabling" : "disabling", available ? "available" : "missing");
        }
    }

    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        mRootKey = rootKey;
        CustomApplication.loadLocale(getResources());
        mSharedPreferences = getPreferenceManager().getSharedPreferences();
        // Load the preferences for the requested rootKey (null = top-level screen)
        setPreferencesFromResource(R.xml.preferences_video, rootKey);

        mSharedPreferences = getPreferenceManager().getSharedPreferences();
        mSharedPreferences.registerOnSharedPreferenceChangeListener(this);

        if (rootKey == null) {
            setupRootPreferences();
        } else if (KEY_VIDEO_CATEGORY.equals(rootKey)) {
            setupVideoPreferences();
        } else if (KEY_ACTIVATE_REFRESHRATE_SWITCH.equals(rootKey)) {
            setupRefreshRatePreferences();
        } else if (KEY_AUDIO_CATEGORY.equals(rootKey)) {
            setupAudioPreferences();
        } else if (KEY_SUBTITLES_CATEGORY.equals(rootKey)) {
            setupSubtitlesPreferences();
        } else if (KEY_USER_INTERFACE_CATEGORY.equals(rootKey)) {
            setupUserInterfacePreferences();
        } else if (KEY_LEANBACK_UI_CATEGORY.equals(rootKey)) {
            setupLeanbackUiPreferences();
        } else if (KEY_TRAKT_CATEGORY.equals(rootKey)) {
            setupTraktPreferences();
        } else if (KEY_SIMKL_CATEGORY.equals(rootKey)) {
            setupSimklPreferences();
        } else if (KEY_NETSHARE_CATEGORY.equals(rootKey)) {
            setupNetSharePreferences();
        } else if (KEY_SCRAPER_CATEGORY.equals(rootKey)) {
            setupScraperPreferences();
        } else if (KEY_STORAGE_CATEGORY.equals(rootKey)) {
            setupStoragePreferences();
        } else if (KEY_TORRENT_CATEGORY.equals(rootKey)) {
            setupTorrentPreferences();
        } else if (KEY_ABOUT_CATEGORY.equals(rootKey)) {
            setupAboutPreferences();
        }
    }

    private void setupRootPreferences() {
        resetPassthroughPref(mSharedPreferences);
        migrateDolbyVisionPreference(mSharedPreferences);

        mVersionPreference = findPreference("preferences_version");
        if (mVersionPreference != null) {
            mVersionPreference.setTitle(mSharedPreferences.getString("nova_version", "@string/APP_INFO"));
            mVersionPreference.setSummary(R.string.version_open_store_summary);
            mVersionPreference.setSelectable(true);
            mVersionPreference.setOnPreferenceClickListener(preference -> {
                openStoreListing();
                return true;
            });
        }

        mUiLang = (ListPreference) findPreference(KEY_UI_LANG);
        if (mUiLang != null) {
            UiLanguageListEntries.clear();
            UiLanguageListEntryValues.clear();
            buildUILanguageList(UI_LANGUAGES, UiLanguageListEntries, UiLanguageListEntryValues);
            mUiLang.setEntries(UiLanguageListEntries.toArray(new CharSequence[0]));
            mUiLang.setEntryValues(UiLanguageListEntryValues.toArray(new CharSequence[0]));

            UiSystemLanguageIndex = findLanguageIndex(UiLanguageListEntryValues,
                    mSharedPreferences.getString(KEY_UI_LANG, KEY_UI_LANG_SYSTEM));
            if (UiSystemLanguageIndex >= 0) mUiLang.setValueIndex(UiSystemLanguageIndex);
            if (log.isDebugEnabled()) log.debug("setupRootPreferences: mUiLang UiSystemLanguageIndex {}", UiSystemLanguageIndex);

            String selectedLocale = mSharedPreferences.getString(KEY_UI_LANG, KEY_UI_LANG_SYSTEM);
            if (log.isDebugEnabled()) log.debug("setupRootPreferences: mUiLang selectedLocale {}", selectedLocale);
            mUiLang.setSummary(getLocaleDisplayName(selectedLocale));
            mUiLang.setOnPreferenceChangeListener((preference, newValue) -> {
                String newLocale = (String) newValue;
                mUiLang.setSummary(getLocaleDisplayName(newLocale));
                if (log.isDebugEnabled()) log.debug("setupRootPreferences: mUiLang newLocale {}", newLocale);
                CustomApplication.setLocale(newLocale, getResources());
                SharedPreferences.Editor editor = PreferenceManager.getDefaultSharedPreferences(getContext()).edit();
                editor.putString(KEY_UI_LANG, newLocale);
                editor.apply();
                restartActivity();
                return true;
            });
        }

        mLeanbackUiScreen = findPreference(KEY_LEANBACK_UI_CATEGORY);
        mAdvancedQuitPreference = findPreference(KEY_ADVANCED_VIDEO_QUIT);
        if (mAdvancedQuitPreference != null) {
            mAdvancedQuitPreference.setOnPreferenceClickListener(preference -> {
                Editor editor = mSharedPreferences.edit();
                editor.putBoolean(KEY_ADVANCED_VIDEO_ENABLED, false);
                editor.remove(KEY_DEC_CHOICE);
                editor.remove(KEY_AUDIO_INTERFACE_CHOICE);
                editor.apply();
                mAdvancedQuitPreference.setVisible(false);
                return true;
            });
        }

        updateRootDynamicVisibility();
    }

    private void setupRefreshRatePreferences() {
        bindRefreshRateOption("0", true);
        bindRefreshRateOption("1", true);
        bindRefreshRateOption("2", Build.VERSION.SDK_INT >= 31);
        bindRefreshRateOption(REFRESH_RATE_FILM_50HZ, ArchosFeatures.isAndroidTV(getActivity()));
        updateRefreshRateOptions();
    }

    private void bindRefreshRateOption(String mode, boolean visible) {
        Preference option = findPreference("refresh_rate_mode_" + mode);
        option.setVisible(visible);
        option.setOnPreferenceChangeListener((pref, ignored) -> {
            mSharedPreferences.edit().putString(KEY_ACTIVATE_REFRESHRATE_SWITCH, mode).apply();
            mPreferencesFragment.getParentFragmentManager().popBackStack();
            return false; // The stored mode controls which radio button is checked.
        });
    }

    private void updateRefreshRateOptions() {
        PreferenceScreen screen = getPreferenceScreen();
        String selectedKey = "refresh_rate_mode_" + mSharedPreferences.getString(KEY_ACTIVATE_REFRESHRATE_SWITCH, "0");
        for (int i = 0; i < screen.getPreferenceCount(); i++) {
            CheckBoxPreference option = (CheckBoxPreference) screen.getPreference(i);
            option.setChecked(selectedKey.equals(option.getKey()));
        }
        Preference film = screen.findPreference("refresh_rate_mode_" + REFRESH_RATE_FILM_50HZ);
        boolean available = supportsPcmSpeed(mSharedPreferences) || canAdaptAc3Film(mSharedPreferences);
        film.setEnabled(available);
        film.setSummary(available ? null : getString(R.string.film_50hz_requires_audio_speed));
    }

    private void setupVideoPreferences() {
        migrateDolbyVisionPreference(mSharedPreferences);

        mDecChoicePreferences = (ListPreference) findPreference(KEY_DEC_CHOICE);
        mForceSwDecPreferences = (CheckBoxPreference) findPreference(KEY_FORCE_SW);
        mStreamBufferSize = (EditTextPreference) findPreference(KEY_STREAM_BUFFER_SIZE);
        mStreamMaxIFrameSize = (EditTextPreference) findPreference(KEY_STREAM_MAX_IFRAME_SIZE);
        mActivate3DTVSwitch = (CheckBoxPreference) findPreference(KEY_ACTIVATE_3D_SWITCH);
        mEnableCutoutModeShortEdge = (CheckBoxPreference) findPreference("enable_cutout_mode_short_edges");
        mEnableCutBothSidesX = (CheckBoxPreference) findPreference("enable_cutout_both_sidesx");
        boolean isTv = ArchosFeatures.isAndroidTV(getActivity());
        Preference refreshRate = findPreference(KEY_ACTIVATE_REFRESHRATE_SWITCH);
        if (refreshRate != null) refreshRate.setVisible(isTv || REFRESHRATE_FORALL);
        if (mActivate3DTVSwitch != null) mActivate3DTVSwitch.setVisible(isTv);
        boolean showCutout = !isTv && MiscUtils.hasCutout;
        if (mEnableCutoutModeShortEdge != null) mEnableCutoutModeShortEdge.setVisible(showCutout);
        if (mEnableCutBothSidesX != null) mEnableCutBothSidesX.setVisible(showCutout);

        if (mForceSwDecPreferences != null) {
            mForceSwDecPreferences.setOnPreferenceClickListener(preference -> {
                long currentTime = System.currentTimeMillis();
                if (currentTime - mAdvancedPrefsClickLastTime > 1000)
                    mAdvancedPrefsClickCount = 1;

                mAdvancedPrefsClickCount++;

                mAdvancedPrefsClickLastTime = currentTime;

                if (mAdvancedPrefsClickCount > 8) {
                    Editor editor = mSharedPreferences.edit();
                    editor.putBoolean(KEY_ADVANCED_VIDEO_ENABLED, true);
                    editor.apply();
                    updateVideoAdvancedPreferences();
                    if (getActivity() != null) {
                        Toast.makeText(getActivity(), R.string.preferences_video_advanced, Toast.LENGTH_SHORT).show();
                    }
                    return true;
                }
                return false;
            });
        }

        updateVideoAdvancedPreferences();
    }

    private void ensureOpensubtitlesLanguageList() {
        if (OpensubtitlesLanguageListEntries.isEmpty()) {
            buildLanguageList(OPENSUBTITLES_LANGUAGES, OpensubtitlesLanguageListEntries, OpensubtitlesLanguageListEntryValues);
        }
    }

    private void setupAudioPreferences() {
        resetPassthroughPref(mSharedPreferences);

        mAudioInterfaceChoicePreferences = (ListPreference) findPreference(KEY_AUDIO_INTERFACE_CHOICE);
        mAudioDecoderChoicePreferences = (ListPreference) findPreference(KEY_AUDIO_DECODER_CHOICE);
        mParserSyncMode = (ListPreference) findPreference(KEY_PARSER_SYNC_MODE);
        mForceAudioPassthrough = (CheckBoxPreference) findPreference(KEY_FORCE_AUDIO_PASSTHROUGH);
        mAudioSpeedMode = (ListPreference) findPreference(KEY_AUDIO_SPEED_MODE);
        mEnableDynamicAudioDelay = (CheckBoxPreference) findPreference(KEY_ENABLE_DYNAMIC_AUDIO_DELAY);
        mEnableSpatialization = (CheckBoxPreference) findPreference("player_spatialization_enabled");
        mDisableDownmix = (CheckBoxPreference) findPreference("disable_downmix");
        mEnableDownmixATV = (CheckBoxPreference) findPreference("enable_downmix_androidtv");

        boolean isTv = ArchosFeatures.isAndroidTV(getActivity());
        if (!isTv) {
            if (mEnableDownmixATV != null) mEnableDownmixATV.setVisible(false);
            if (mDisableDownmix != null) mDisableDownmix.setVisible(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N);
        } else {
            // note enable_downmix_androidtv and disable_downmix are the opposite same settings but only one applies to androidTV
            // this is done on purpose to respect logic of presentation and default value
            // on huawei harmonyOS seems that you need downmix otherwise you loose front channels
            if (mDisableDownmix != null) mDisableDownmix.setVisible(false);
            if (mEnableDownmixATV != null) mEnableDownmixATV.setVisible(true);
        }

        boolean advanced = isAdvancedEnabled();
        if (mAudioInterfaceChoicePreferences != null) mAudioInterfaceChoicePreferences.setVisible(advanced);
        if (mParserSyncMode != null) mParserSyncMode.setVisible(advanced);

        CustomApplication application = CustomApplication.getApplication();
        if (application != null && Build.VERSION.SDK_INT == Build.VERSION_CODES.M) {
            application.refreshLegacyPassthroughCapabilities();
            application.addAudioOutputListener(mAudioOutputListener);
        }
        updateAudioOutputPreferences(true);

        if (mAudioDecoderChoicePreferences != null) {
            mAudioDecoderChoicePreferences.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean passthroughEnabled = CustomApplication.isPassthroughSupported()
                        && !"0".equals(mSharedPreferences.getString("force_audio_passthrough_multiple", "0"));
                boolean newMediaCodecAudioDecoder = "2".equals(newValue.toString());
                boolean speedAllowed = !passthroughEnabled && !newMediaCodecAudioDecoder;
                if (mAudioSpeedMode != null) {
                    mAudioSpeedMode.setEnabled(speedAllowed);
                    mAudioSpeedMode.setSelectable(speedAllowed);
                }
                return true;
            });
        }

        mAudioTrackFavoriteLanguage = (ListPreference) findPreference(KEY_AUDIO_TRACK_FAV_LANG);
        if (mAudioTrackFavoriteLanguage != null) {
            ensureOpensubtitlesLanguageList();
            CharSequence[] listEntries = OpensubtitlesLanguageListEntries.toArray(new CharSequence[0]);
            CharSequence[] listEntriesValues = OpensubtitlesLanguageListEntryValues.toArray(new CharSequence[0]);
            mAudioTrackFavoriteLanguage.setEntries(listEntries);
            mAudioTrackFavoriteLanguage.setEntryValues(listEntriesValues);
            systemAudioLanguageIndex = findLanguageIndex(OpensubtitlesLanguageListEntryValues,
                    mSharedPreferences.getString(KEY_AUDIO_TRACK_FAV_LANG, Locale.getDefault().getLanguage()));
            if (systemAudioLanguageIndex >= 0) mAudioTrackFavoriteLanguage.setValueIndex(systemAudioLanguageIndex);
        }
    }

    private void setupSubtitlesPreferences() {
        FontsFolderSafPreference fontsFolderPref =
                (FontsFolderSafPreference) findPreference(KEY_SUBTITLE_FONTS_FOLDER_URI);
        if (fontsFolderPref != null) {
            fontsFolderPref.setTreePickerLauncher(mFontsFolderTreeLauncher);
            Context context = getActivity();
            // Some Android TV / Google TV builds expose no real ACTION_OPEN_DOCUMENT_TREE
            // handler (only the FrameworkPackageStubs placeholder), so tapping the option
            // only produced "You don't have an app that can do this". Gray it out with an
            // explanatory summary instead of letting the launch fail. Re-checked on resume
            // so that installing a picker while Settings stays in the background re-enables it.
            refreshFontsFolderPickerAvailability();
            String savedUriString = mSharedPreferences.getString(KEY_SUBTITLE_FONTS_FOLDER_URI, null);
            if (savedUriString != null) {
                Uri savedTreeUri = Uri.parse(savedUriString);
                if (context != null) {
                    refreshFontsFolderAsync(context, savedTreeUri);
                }
            }
        }

        Preference subtitlesCredentialsButton = findPreference(KEY_SUBTITILES_CREDENTIALS);
        if (subtitlesCredentialsButton != null) {
            subtitlesCredentialsButton.setOnPreferenceClickListener(preference -> {
                String tag = OpenSubtitlesCredentialsDialog.class.getCanonicalName();
                OpenSubtitlesCredentialsDialog dialog = (OpenSubtitlesCredentialsDialog) getParentFragmentManager().findFragmentByTag(tag);
                if (dialog == null) {
                    dialog = new OpenSubtitlesCredentialsDialog();
                    dialog.show(getParentFragmentManager(), tag);
                }
                return true;
            });
            mSubtitlesCredentialsPreference = subtitlesCredentialsButton;
            mOsPreferences = getActivity().getApplicationContext()
                    .getSharedPreferences(OpenSubtitlesApiHelper.OS_PREFS_NAME, Context.MODE_PRIVATE);
            mOsPrefsListener = (sharedPreferences, key) -> updateOsStatus();
            mOsPreferences.registerOnSharedPreferenceChangeListener(mOsPrefsListener);
            updateOsStatus();
        }

        boolean doHide = mSharedPreferences.getBoolean(KEY_SUBTITLES_HIDE, false);
        mSubtitlesFavLangPreferences = (ListPreference) findPreference(KEY_SUBTITLES_FAV_LANG);
        if (mSubtitlesFavLangPreferences != null) {
            mSubtitlesFavLangPreferences.setEnabled(!doHide);
            mSubtitlesFavLangPreferences.setSelectable(!doHide);
        }

        mSubtitlesShowFullForLocalAudioPreference = (CheckBoxPreference) findPreference(KEY_SUBTITLES_SHOW_FULL_FOR_LOCAL_AUDIO);
        if (mSubtitlesShowFullForLocalAudioPreference != null) {
            mSubtitlesShowFullForLocalAudioPreference.setEnabled(!doHide);
            mSubtitlesShowFullForLocalAudioPreference.setSelectable(!doHide);
        }

        CheckBoxPreference cbp = (CheckBoxPreference) findPreference(KEY_SUBTITLES_HIDE);
        if (cbp != null) {
            cbp.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean hide = ((Boolean) newValue);
                if (mSubtitlesFavLangPreferences != null) {
                    mSubtitlesFavLangPreferences.setEnabled(!hide);
                    mSubtitlesFavLangPreferences.setSelectable(!hide);
                }
                // has no effect while subtitles are hidden by default: the hide policy is evaluated first
                if (mSubtitlesShowFullForLocalAudioPreference != null) {
                    mSubtitlesShowFullForLocalAudioPreference.setEnabled(!hide);
                    mSubtitlesShowFullForLocalAudioPreference.setSelectable(!hide);
                }
                return true;
            });
        }

        ensureOpensubtitlesLanguageList();
        CharSequence[] listEntries = OpensubtitlesLanguageListEntries.toArray(new CharSequence[0]);
        CharSequence[] listEntriesValues = OpensubtitlesLanguageListEntryValues.toArray(new CharSequence[0]);

        mSubtitlesDownloadLanguagePreferences = (MultiSelectListPreference) findPreference("languages_list");
        if (mSubtitlesDownloadLanguagePreferences != null) {
            mSubtitlesDownloadLanguagePreferences.setEntries(listEntries);
            mSubtitlesDownloadLanguagePreferences.setEntryValues(listEntriesValues);
            mSubtitlesDownloadLanguagePreferences.setDefaultValue(new HashSet<>(List.of(Locale.getDefault().getLanguage())));
            Set<String> currentValues = mSubtitlesDownloadLanguagePreferences.getValues();
            if (currentValues.isEmpty()) { // enforce at least locale on subtitles download
                Set<String> newValues = new HashSet<>(currentValues);
                newValues.add(Locale.getDefault().getLanguage());
                mSubtitlesDownloadLanguagePreferences.setValues(newValues);
                if (log.isDebugEnabled()) log.debug("setupSubtitlesPreferences: getValues {}", mSubtitlesDownloadLanguagePreferences.getValues());
            }
        }

        if (mSubtitlesFavLangPreferences != null) {
            mSubtitlesFavLangPreferences.setEntries(listEntries);
            mSubtitlesFavLangPreferences.setEntryValues(listEntriesValues);
            OpensubtitlesSystemLanguageIndex = findLanguageIndex(OpensubtitlesLanguageListEntryValues,
                    mSharedPreferences.getString(KEY_SUBTITLES_FAV_LANG, Locale.getDefault().getLanguage()));
            if (OpensubtitlesSystemLanguageIndex >= 0) mSubtitlesFavLangPreferences.setValueIndex(OpensubtitlesSystemLanguageIndex);
        }

        ListPreference lp = (ListPreference) findPreference("codepage");
        if (lp != null) {
            int cp = MediaFactory.getCodepage();
            int cpStringID = getCodepageStringId(cp);
            CharSequence[] entryArray = lp.getEntries();
            if (entryArray != null && entryArray.length > 0) {
                entryArray[0] = getResources().getString(R.string.codepage_default, getResources().getString(cpStringID));
                lp.setEntries(entryArray);
            }
        }
    }

    private void setupUserInterfacePreferences() {
        Preference hideWatchedPref = findPreference("hide_watched");
        if (hideWatchedPref != null) {
            hideWatchedPref.setOnPreferenceChangeListener((preference, newValue) -> {
                LoaderUtils.mMustHideWatchedVideo = (boolean) newValue;
                getActivity().setResult(ACTIVITY_RESULT_UI_MODE_CHANGED);
                getActivity().finish();
                return true;
            });
        }

        Preference uimodeLeanbackPref = findPreference("uimode_leanback");
        Preference uiZoomPref = findPreference("ui_zoom");
        Preference displayResumeBoxPref = findPreference("display_resume_box");
        Preference resetBrightnessPref = findPreference(getString(R.string.reset_brightness_on_start_key));

        if (getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
            // Leanback device case: keep category but hide phone-specific UI preferences
            if (uimodeLeanbackPref != null) {
                if (UiChoiceDialog.applicationIsInLeanbackMode(getActivity())) {
                    // In TV mode: hide the selector, user can use "Always Start in TV Interface" instead
                    uimodeLeanbackPref.setVisible(false);
                } else {
                    // In Classic mode: show selector so user can switch back to TV mode
                    uimodeLeanbackPref.setOnPreferenceChangeListener((preference, newValue) -> {
                        String uiMode = (String) newValue;
                        boolean isLeanbackMode = UiChoiceDialog.UI_CHOICE_LEANBACK_TV_VALUE.equals(uiMode);
                        String uimodeValue = isLeanbackMode ? "2" : "1";
                        mSharedPreferences.edit()
                                .putBoolean("always_leanback_on_tv_key", isLeanbackMode)
                                .putString("uimode", uimodeValue)
                                .apply();
                        getActivity().setResult(ACTIVITY_RESULT_UI_MODE_CHANGED);
                        getActivity().finish();
                        return true;
                    });
                }
            }
            if (uiZoomPref != null) uiZoomPref.setVisible(false);
            if (displayResumeBoxPref != null) displayResumeBoxPref.setVisible(false);
            if (resetBrightnessPref != null) resetBrightnessPref.setVisible(false);
        } else {
            // Not a leanback device, user can choose TV or Tablet/Phone UI
            if (uimodeLeanbackPref != null) {
                uimodeLeanbackPref.setOnPreferenceChangeListener((preference, newValue) -> {
                    String uiMode = (String) newValue;
                    boolean isLeanbackMode = UiChoiceDialog.UI_CHOICE_LEANBACK_TV_VALUE.equals(uiMode);
                    String uimodeValue = isLeanbackMode ? "2" : "1";
                    mSharedPreferences.edit()
                            .putString("uimode", uimodeValue)
                            .apply();
                    getActivity().setResult(ACTIVITY_RESULT_UI_MODE_CHANGED);
                    getActivity().finish();
                    return true;
                });
            }
            if (uiZoomPref != null) {
                uiZoomPref.setOnPreferenceClickListener(preference -> {
                    getActivity().setResult(ACTIVITY_RESULT_UI_ZOOM_CHANGED);
                    getActivity().finish();
                    return true;
                });
                // Do not show the zoom preference if user is not in TV mode UI
                String currentUiMode = mSharedPreferences.getString(UiChoiceDialog.UI_CHOICE_LEANBACK_KEY, "-");
                if (!currentUiMode.equals(UiChoiceDialog.UI_CHOICE_LEANBACK_TV_VALUE)) {
                    uiZoomPref.setVisible(false);
                }
            }
        }
    }

    private void setupLeanbackUiPreferences() {
        mWatchingUpNext = (CheckBoxPreference) findPreference(KEY_SHOW_WATCHING_UP_NEXT_ROW);
        mSeparateAnimeMoviePreference = (CheckBoxPreference) findPreference(KEY_SEPARATE_ANIME_MOVIE_SHOW);
        mShowAllAnimesRowPreference = (CheckBoxPreference) findPreference(KEY_SHOW_ALL_ANIMES_ROW);
        mAnimesSortOrderPreference = (ListPreference) findPreference(KEY_ANIMES_SORT_ORDER);

        // Hide "Always Start in TV Interface" on non-TV devices (it's only relevant on Android TV)
        Preference alwaysLeanbackPref = findPreference("always_leanback_on_tv_key");
        if (alwaysLeanbackPref != null) {
            if (!getActivity().getPackageManager().hasSystemFeature(PackageManager.FEATURE_LEANBACK)) {
                alwaysLeanbackPref.setVisible(false);
            } else {
                alwaysLeanbackPref.setOnPreferenceChangeListener((preference, newValue) -> {
                    boolean enabled = (Boolean) newValue;
                    String modeValue = enabled ? UiChoiceDialog.UI_CHOICE_LEANBACK_TV_VALUE : UiChoiceDialog.UI_CHOICE_LEANBACK_TABLET_VALUE;
                    String uimodeValue = enabled ? "2" : "1";
                    mSharedPreferences.edit()
                            .putString(UiChoiceDialog.UI_CHOICE_LEANBACK_KEY, modeValue)
                            .putString("uimode", uimodeValue)
                            .apply();
                    return true;
                });
            }
        }

        // Hide "Continue Watching on home screen" on non-TV devices or pre-Android O
        Preference watchNextPref = findPreference(WatchNextManager.KEY_ENABLE_WATCH_NEXT);
        if (watchNextPref != null) {
            if (!ArchosFeatures.isAndroidTV(getActivity()) || Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
                watchNextPref.setVisible(false);
            } else {
                watchNextPref.setOnPreferenceChangeListener((preference, newValue) -> {
                    boolean enabled = (Boolean) newValue;
                    if (enabled) {
                        mSharedPreferences.edit().putBoolean(WatchNextManager.KEY_ENABLE_WATCH_NEXT, true).apply();
                        WatchNextManager.refreshWatchNext(getActivity());
                    } else {
                        mSharedPreferences.edit().putBoolean(WatchNextManager.KEY_ENABLE_WATCH_NEXT, false).apply();
                        WatchNextManager.clearAll(getActivity());
                    }
                    return true;
                });
            }
        }

        boolean separateAnime = mSharedPreferences.getBoolean(KEY_SEPARATE_ANIME_MOVIE_SHOW, SEPARATE_ANIME_MOVIE_SHOW_DEFAULT);
        if (mShowAllAnimesRowPreference != null) mShowAllAnimesRowPreference.setVisible(separateAnime);
        if (mAnimesSortOrderPreference != null) mAnimesSortOrderPreference.setVisible(separateAnime);

        if (mSeparateAnimeMoviePreference != null) {
            mSeparateAnimeMoviePreference.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean separate = (Boolean) newValue;
                if (mShowAllAnimesRowPreference != null) mShowAllAnimesRowPreference.setVisible(separate);
                if (mAnimesSortOrderPreference != null) mAnimesSortOrderPreference.setVisible(separate);
                return true;
            });
        }

        Preference resetLastPlayedRowPref = findPreference("reset_last_played_row");
        if (resetLastPlayedRowPref != null) {
            resetLastPlayedRowPref.setOnPreferenceClickListener(preference -> {
                Toast.makeText(getActivity(), R.string.reset_last_played_row_in_progress, Toast.LENGTH_SHORT).show();
                DbUtils.markAsNotRead(getActivity());
                return true;
            });
        }

        // FIXME: for now feature watch up next is disabled because makes the interface crash
        if (mWatchingUpNext != null && !MainFragment.FEATURE_WATCH_UP_NEXT) {
            mWatchingUpNext.setVisible(false);
        }

        ListPreference movieSortOrderPref = (ListPreference) findPreference(KEY_MOVIE_SORT_ORDER);
        if (movieSortOrderPref != null) {
            movieSortOrderPref.setEntries(MoviesSortOrderEntry.getSortOrderEntries(getActivity(), AllMoviesGridFragment.sortOrderIndexer));
            movieSortOrderPref.setEntryValues(MoviesSortOrderEntry.getSortOrderEntryValues(getActivity(), AllMoviesGridFragment.sortOrderIndexer));
            if (movieSortOrderPref.getValue() == null)
                movieSortOrderPref.setValue(MoviesLoader.DEFAULT_SORT);
        }

        ListPreference tvshowSortOrderPref = (ListPreference) findPreference(KEY_TV_SHOW_SORT_ORDER);
        if (tvshowSortOrderPref != null) {
            tvshowSortOrderPref.setEntries(TvshowsSortOrderEntry.getSortOrderEntries(getActivity(), AllTvshowsGridFragment.sortOrderIndexer));
            tvshowSortOrderPref.setEntryValues(TvshowsSortOrderEntry.getSortOrderEntryValues(getActivity(), AllTvshowsGridFragment.sortOrderIndexer));
            if (tvshowSortOrderPref.getValue() == null)
                tvshowSortOrderPref.setValue(TvshowSortOrderEntries.DEFAULT_SORT);
        }

        if (mAnimesSortOrderPreference != null) {
            mAnimesSortOrderPreference.setEntries(AnimesSortOrderEntry.getSortOrderEntries(getActivity(), AllAnimesGridFragment.sortOrderIndexer));
            mAnimesSortOrderPreference.setEntryValues(AnimesSortOrderEntry.getSortOrderEntryValues(getActivity(), AllAnimesGridFragment.sortOrderIndexer));
            if (mAnimesSortOrderPreference.getValue() == null)
                mAnimesSortOrderPreference.setValue(AnimeShowSortOrderEntries.DEFAULT_SORT);
        }

        Preference showAllTvShowsPref = findPreference(KEY_SHOW_ALL_TV_SHOWS_ROW);
        if (showAllTvShowsPref != null) {
            showAllTvShowsPref.setOnPreferenceClickListener(preference -> {
                long currentTime = System.currentTimeMillis();
                if (currentTime - mMoreLeanbackPrefsClickLastTime < 1000) {
                    mMoreLeanbackPrefsClickCount++;
                } else {
                    mMoreLeanbackPrefsClickCount = 0;
                }
                mMoreLeanbackPrefsClickLastTime = currentTime;

                if (mMoreLeanbackPrefsClickCount > 4) {
                    if (UiChoiceDialog.applicationIsInLeanbackMode(getActivity()))
                        startActivity(new Intent(getActivity(), VideoSettingsMoreLeanbackActivity.class));
                    mMoreLeanbackPrefsClickCount = 0;
                }
                return false;
            });
        }
    }

    private void setupTraktPreferences() {
        mHanlder = new Handler(Looper.getMainLooper());
        mTraktSigninPreference = (TraktSigninDialogPreference) findPreference(KEY_TRAKT_SIGNIN);
        if (mTraktSigninPreference != null) {
            mTraktSigninPreference.setLauncher(mTraktAuthLauncher);
            mTraktSigninPreference.setEnabled(true);
        }
        mTraktWipePreference = findPreference(KEY_TRAKT_WIPE);
        mTraktLiveScrobblingPreference = (CheckBoxPreference) findPreference(KEY_TRAKT_LIVE_SCROBBLING);
        mTraktSyncProgressPreference = (CheckBoxPreference) findPreference(KEY_TRAKT_SYNC_PROGRESS);
        if (mTraktSyncProgressPreference != null && mTraktLiveScrobblingPreference != null) {
            // trakt resume must be disabled when no scrobbling
            boolean enabled = mTraktLiveScrobblingPreference.isChecked() && mTraktLiveScrobblingPreference.isEnabled();
            mTraktSyncProgressPreference.setEnabled(enabled);
            mTraktSyncProgressPreference.setSelectable(enabled);
            mTraktLiveScrobblingPreference.setOnPreferenceChangeListener((preference, o) -> {
                boolean isEnabled = (Boolean) o && mTraktLiveScrobblingPreference.isEnabled();
                mTraktSyncProgressPreference.setEnabled(isEnabled);
                mTraktSyncProgressPreference.setSelectable(isEnabled);
                if (!(Boolean) o)
                    mTraktSyncProgressPreference.setChecked(false);
                return true;
            });
        }
        mTraktSyncCollectionPreference = (CheckBoxPreference) findPreference(KEY_TRAKT_SYNC_COLLECTION);
        mTraktForcePushPreference = findPreference("trakt_force_push");
        mTraktForcePullPreference = findPreference("trakt_force_pull");
        if (mTraktForcePushPreference != null) {
            mTraktForcePushPreference.setOnPreferenceClickListener(preference -> {
                if (Trakt.getAccessTokenFromPreferences(mSharedPreferences) == null) return false;
                new TraktService.Client(getActivity(), null, false).forcePush();
                Toast.makeText(getActivity(), R.string.trakt_toast_syncing, Toast.LENGTH_SHORT).show();
                return true;
            });
        }
        if (mTraktForcePullPreference != null) {
            mTraktForcePullPreference.setOnPreferenceClickListener(preference -> {
                if (Trakt.getAccessTokenFromPreferences(mSharedPreferences) == null) return false;
                new TraktService.Client(getActivity(), null, false).forcePull();
                Toast.makeText(getActivity(), R.string.trakt_toast_syncing, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        mTraktStatus = Trakt.Status.SUCCESS;

        if (updateTraktSignInState()) {
            Trakt trakt = new Trakt(getActivity());
            trakt.setListener(result -> {
                mTraktStatus = result.status;
                mHanlder.post(() -> {
                    if (isVisible())
                        updateTraktSignInState();
                });
            });
        }
    }

    private void setupNetSharePreferences() {
        Preference sharedFoldersPref = findPreference(KEY_SHARED_FOLDERS);
        if (sharedFoldersPref != null) {
            sharedFoldersPref.setOnPreferenceClickListener(preference -> {
                startActivity(new Intent(getActivity(), CredentialsManagerPreferenceActivity.class));
                return true;
            });
        }

        mSmb2 = (CheckBoxPreference) findPreference(KEY_SMB2);
        mSmbResolver = (CheckBoxPreference) findPreference(KEY_SMB_RESOLV);
        mSmbDisableTcpDiscovery = (CheckBoxPreference) findPreference(KEY_SMB_DISABLE_TCP_DISCOVERY);
        mSmbDisableUdpDiscovery = (CheckBoxPreference) findPreference(KEY_SMB_DISABLE_UDP_DISCOVERY);
        mSmbDisableMdnsDiscovery = (CheckBoxPreference) findPreference(KEY_SMB_DISABLE_MDNS_DISCOVERY);
        mSmbj = (CheckBoxPreference) findPreference(KEY_SMBJ);

        boolean advanced = isAdvancedEnabled();
        if (mSmbDisableTcpDiscovery != null) mSmbDisableTcpDiscovery.setVisible(advanced);
        if (mSmbDisableMdnsDiscovery != null) mSmbDisableMdnsDiscovery.setVisible(advanced);

        // recreate contexts in case of smb pref change
        if (mSmb2 != null) {
            mSmb2.setOnPreferenceChangeListener((preference, newValue) -> {
                Toast.makeText(getActivity(), preference.getKey() + "=" + newValue.toString(), Toast.LENGTH_SHORT).show();
                JcifsUtils.notifyPrefChange();
                return true;
            });
        }
        if (mSmbResolver != null) {
            mSmbResolver.setOnPreferenceChangeListener((preference, newValue) -> {
                Toast.makeText(getActivity(), preference.getKey() + "=" + newValue.toString(), Toast.LENGTH_SHORT).show();
                JcifsUtils.notifyPrefChange();
                return true;
            });
        }
        if (mSmbDisableTcpDiscovery != null) {
            mSmbDisableTcpDiscovery.setOnPreferenceChangeListener((preference, newValue) -> {
                Toast.makeText(getActivity(), preference.getKey() + "=" + newValue.toString(), Toast.LENGTH_SHORT).show();
                SambaDiscovery sambaDiscovery = CustomApplication.getSambaDiscovery();
                if (sambaDiscovery != null) sambaDiscovery.notifyPrefChange();
                return true;
            });
        }
        if (mSmbDisableUdpDiscovery != null) {
            mSmbDisableUdpDiscovery.setOnPreferenceChangeListener((preference, newValue) -> {
                Toast.makeText(getActivity(), preference.getKey() + "=" + newValue.toString(), Toast.LENGTH_SHORT).show();
                SambaDiscovery sambaDiscovery = CustomApplication.getSambaDiscovery();
                if (sambaDiscovery != null) sambaDiscovery.notifyPrefChange();
                return true;
            });
        }
        if (mSmbDisableMdnsDiscovery != null) {
            mSmbDisableMdnsDiscovery.setOnPreferenceChangeListener((preference, newValue) -> {
                Toast.makeText(getActivity(), preference.getKey() + "=" + newValue.toString(), Toast.LENGTH_SHORT).show();
                SambaDiscovery sambaDiscovery = CustomApplication.getSambaDiscovery();
                if (sambaDiscovery != null) sambaDiscovery.notifyPrefChange();
                return true;
            });
        }

        // disable jcifs-ng options if smbj SMB implementation is selected
        if (mSmbj != null && mSmb2 != null) {
            boolean smbjChecked = mSmbj.isChecked();
            mSmb2.setEnabled(!smbjChecked);
            mSmb2.setSelectable(!smbjChecked);
            mSmbj.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean newSmbjChecked = (boolean) newValue;
                mSmb2.setEnabled(!newSmbjChecked);
                mSmb2.setSelectable(!newSmbjChecked);
                return true;
            });
        }
    }

    private void setupScraperPreferences() {
        TMDbLanguageListEntries.clear();
        TMDbLanguageListEntryValues.clear();
        buildLanguageList(TMDB_LANGUAGES, TMDbLanguageListEntries, TMDbLanguageListEntryValues);
        mTMDbScraperLanguagePreferences = (ListPreference) findPreference(KEY_SCRAPER_FAV_LANG);
        if (mTMDbScraperLanguagePreferences != null) {
            mTMDbScraperLanguagePreferences.setEntries(TMDbLanguageListEntries.toArray(new CharSequence[0]));
            mTMDbScraperLanguagePreferences.setEntryValues(TMDbLanguageListEntryValues.toArray(new CharSequence[0]));
            TMDbSystemLanguageIndex = findLanguageIndex(TMDbLanguageListEntryValues,
                    mSharedPreferences.getString(KEY_SCRAPER_FAV_LANG, Locale.getDefault().getLanguage()));
            if (TMDbSystemLanguageIndex >= 0) mTMDbScraperLanguagePreferences.setValueIndex(TMDbSystemLanguageIndex);
        }

        mAutoScrapPreference = (CheckBoxPreference) findPreference(AutoScrapeService.KEY_ENABLE_AUTO_SCRAP);
        if (mAutoScrapPreference != null) {
            // manage change manually to set pref before starting service
            mAutoScrapPreference.setOnPreferenceChangeListener((preference, newValue) -> {
                boolean oldValue = mSharedPreferences.getBoolean(AutoScrapeService.KEY_ENABLE_AUTO_SCRAP, true);
                mSharedPreferences.edit().putBoolean(AutoScrapeService.KEY_ENABLE_AUTO_SCRAP, !oldValue).apply();

                mAutoScrapPreference.setChecked(!oldValue);
                if (!oldValue)
                    AutoScrapeService.startService(getActivity());
                return false;
            });
        }

        boolean advanced = isAdvancedEnabled();
        mAdultScrape = (CheckBoxPreference) findPreference(KEY_ADULT_SCRAPE);
        if (mAdultScrape != null) {
            mAdultScrape.setVisible(advanced && BuildConfig.ADULT_SCRAPE);
        }

        CheckBoxPreference nfoExportAutoPreferences = (CheckBoxPreference) findPreference("nfo_export_auto");
        if (nfoExportAutoPreferences != null) {
            nfoExportAutoPreferences.setOnPreferenceClickListener(preference -> {
                if (!ACTIVATE_EMAIL_MEDIA_DB) {
                    return false;
                }
                long currentTime = System.currentTimeMillis();
                if (currentTime - mEmailMediaDBPrefsClickLastTime < 1000) {
                    mEmailMediaDBPrefsClickCount++;
                } else {
                    mEmailMediaDBPrefsClickCount = 0;
                }
                mEmailMediaDBPrefsClickLastTime = currentTime;

                if (mEmailMediaDBPrefsClickCount > 4) {
                    new AlertDialog.Builder(getActivity())
                            .setMessage(R.string.ask_to_mail_media_DB)
                            .setPositiveButton(android.R.string.ok, (dialog, which) ->
                                    new DebugDbExportDialogFragment()
                                            .show(getParentFragmentManager(), "DebugDbExportDialogFragment"))
                            .setNegativeButton(android.R.string.cancel, null)
                            .create().show();
                    mEmailMediaDBPrefsClickCount = 0;
                    return true;
                }
                return false;
            });
        }

        mExportManualPreference = findPreference(getString(R.string.nfo_export_manual_prefkey));
        if (mExportManualPreference != null) {
            mExportManualPreference.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(AutoScrapeService.EXPORT_EVERYTHING, null, getActivity(), AutoScrapeService.class);
                getContext().startService(intent);
                Toast.makeText(getActivity(), R.string.nfo_export_in_progress, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference rescrapeAllPref = findPreference(getString(R.string.rescrap_all_prefkey));
        if (rescrapeAllPref != null) {
            rescrapeAllPref.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(AutoScrapeService.RESCAN_EVERYTHING, null, getActivity(), AutoScrapeService.class);
                intent.putExtra(AutoScrapeService.RESCAN_EVERYTHING, true);
                intent.putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, false);
                getContext().startService(intent);
                Toast.makeText(getActivity(), R.string.rescrap_in_progress, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference rescrapeMoviesPref = findPreference(getString(R.string.rescrap_all_movies_prefkey));
        if (rescrapeMoviesPref != null) {
            rescrapeMoviesPref.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(AutoScrapeService.RESCAN_MOVIES, null, getActivity(), AutoScrapeService.class);
                intent.putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, false);
                getContext().startService(intent);
                Toast.makeText(getActivity(), R.string.rescrap_movies_in_progress, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference rescrapeCollectionsPref = findPreference(getString(R.string.rescrap_all_collections_prefkey));
        if (rescrapeCollectionsPref != null) {
            rescrapeCollectionsPref.setOnPreferenceClickListener(preference -> {
                Intent intent = new Intent(AllCollectionScrapeService.INTENT_RESCRAPE_ALL_COLLECTIONS, null, getActivity(), AllCollectionScrapeService.class);
                getContext().startService(intent);
                Toast.makeText(getActivity(), R.string.rescrap_collections_in_progress, Toast.LENGTH_SHORT).show();
                return true;
            });
        }

        Preference recreateSortTitlesPref = findPreference(getString(R.string.recreate_sort_titles_prefkey));
        if (recreateSortTitlesPref != null) {
            recreateSortTitlesPref.setOnPreferenceClickListener(preference -> {
                Toast.makeText(getActivity(), R.string.recreate_sort_titles_in_progress, Toast.LENGTH_SHORT).show();
                new Thread(() -> {
                    try {
                        android.database.sqlite.SQLiteDatabase db = com.archos.mediaprovider.VideoDb.get(getContext());
                        com.archos.mediaprovider.video.ScraperTables.recreateSortNames(db);
                        if (getActivity() != null) {
                            getActivity().runOnUiThread(() -> {
                                if (getActivity() != null) {
                                    Toast.makeText(getActivity(), R.string.recreate_sort_titles_done, Toast.LENGTH_SHORT).show();
                                }
                            });
                        }
                    } catch (Exception e) {
                        log.error("recreateSortNames failed", e);
                    }
                }).start();
                return true;
            });
        }

        Preference exportLibraryPreference = findPreference(getString(R.string.media_library_export_prefkey));
        if (exportLibraryPreference != null) {
            exportLibraryPreference.setOnPreferenceClickListener(preference -> {
                if (LoaderUtils.getScrapeInProgress()) {
                    LoaderUtils.setScrapeInProgress(false);
                }
                Toast.makeText(getActivity(), R.string.media_library_export_in_progress, Toast.LENGTH_SHORT).show();
                Intent intent = new Intent(MediaLibraryBackupService.ACTION_EXPORT, null, getActivity(), MediaLibraryBackupService.class);
                getContext().startService(intent);
                return true;
            });
        }

        Preference importLibraryPreference = findPreference(getString(R.string.media_library_import_prefkey));
        if (importLibraryPreference != null) {
            importLibraryPreference.setOnPreferenceClickListener(preference -> {
                showImportDialog();
                return true;
            });
        }

        mDbExportManualPreference = findPreference(getString(R.string.db_export_manual_prefkey));
        if (mDbExportManualPreference != null) {
            mDbExportManualPreference.setVisible(advanced);
            mDbExportManualPreference.setOnPreferenceClickListener(preference -> {
                if (LoaderUtils.getScrapeInProgress()) {
                    LoaderUtils.setScrapeInProgress(false);
                }
                backupDatabase(getContext(), "media.db");
                Toast.makeText(getActivity(), R.string.db_export_in_progress, Toast.LENGTH_SHORT).show();
                return true;
            });
        }
    }

    private void setupStoragePreferences() {
        Preference rescanStoragePref = findPreference(KEY_RESCAN_STORAGE);
        if (rescanStoragePref != null) {
            rescanStoragePref.setOnPreferenceClickListener(preference -> {
                if (LoaderUtils.getScrapeInProgress()) {
                    LoaderUtils.setScrapeInProgress(false);
                }

                rescanPath(Environment.getExternalStorageDirectory().getAbsolutePath());
                ExtStorageManager storageManager = ExtStorageManager.getExtStorageManager();
                final boolean hasExternal = storageManager.hasExtStorage();
                if (hasExternal) {
                    for (String s : storageManager.getExtSdcards()) {
                        rescanPath(s);
                    }
                    for (String s : storageManager.getExtUsbStorages()) {
                        rescanPath(s);
                    }
                    for (String s : storageManager.getExtOtherStorages()) {
                        rescanPath(s);
                    }
                }
                // Explicitly also retry files the auto-scraper previously could not match (but not
                // already-matched content), unlike the generic incremental scrape that scanFile() above
                // triggers via the ContentObserver, which only looks at never-scraped files. Scoped to
                // this user-triggered action so permanently-unmatchable content isn't retried on every
                // silent automatic trigger.
                Intent rescanNotFoundIntent = new Intent(AutoScrapeService.RESCAN_EVERYTHING, null, getActivity(), AutoScrapeService.class);
                rescanNotFoundIntent.putExtra(AutoScrapeService.RESCAN_EVERYTHING, false);
                rescanNotFoundIntent.putExtra(AutoScrapeService.RESCAN_ONLY_DESC_NOT_FOUND, true);
                getContext().startService(rescanNotFoundIntent);
                Toast.makeText(getActivity(), R.string.rescanning, Toast.LENGTH_SHORT).show();
                return true;
            });
        }
    }

    private void setupTorrentPreferences() {
        TorrentPathDialogPreference torrentPref =
                (TorrentPathDialogPreference) findPreference(KEY_TORRENT_PATH);
        if (torrentPref != null) {
            torrentPref.setFolderPickerLauncher(mFolderPickerLauncher);
            torrentPref.setOnPreferenceClickListener(null);
        }
        Preference blocklistPref = findPreference(KEY_TORRENT_BLOCKLIST);
        if (blocklistPref != null) {
            blocklistPref.setOnPreferenceClickListener(null);
        }
    }

    private void setupAboutPreferences() {
        mEnableSponsor = (CheckBoxPreference) findPreference(KEY_ENABLE_SPONSOR);
        if (mEnableSponsor != null) {
            boolean showSponsor = isAdvancedEnabled()
                    && ArchosUtils.isInstalledfromPlayStore(getContext())
                    && BuildConfig.ENABLE_SPONSOR;
            mEnableSponsor.setVisible(showSponsor);
        }

        Preference osPref = findPreference(KEY_VIDEO_OS);
        if (osPref != null) {
            osPref.setEnabled(true);
            osPref.setOnPreferenceClickListener(preference -> {
                videoPreferenceOsClick();
                return false;
            });
        }

        Preference tmdbPref = findPreference(KEY_TMDB);
        if (tmdbPref != null) {
            tmdbPref.setOnPreferenceClickListener(preference -> {
                videoPreferenceTmdbClick();
                return false;
            });
        }

        Preference traktPref = findPreference(KEY_TRAKT);
        if (traktPref != null) {
            traktPref.setOnPreferenceClickListener(preference -> {
                videoPreferenceTraktClick();
                return false;
            });
        }

        Preference licencesPref = findPreference(KEY_LICENCES);
        if (licencesPref != null) {
            licencesPref.setOnPreferenceClickListener(preference -> {
                if (!UiChoiceDialog.applicationIsInLeanbackMode(getActivity()))
                    startActivity(new Intent(getActivity(), VideoPreferencesLicencesActivity.class));
                else
                    startActivity(new Intent(getActivity(), VideoSettingsLicencesActivity.class));
                return true;
            });
        }
    }

    private void setupSimklPreferences() {
        mSimklSigninPreference = (SimklSigninDialogPreference) findPreference(KEY_SIMKL_SIGNIN);
        if (mSimklSigninPreference != null) mSimklSigninPreference.setLauncher(mSimklAuthLauncher);
        mSimklWipePreference = findPreference(KEY_SIMKL_WIPE);
        mSimklLiveScrobblingPreference = (CheckBoxPreference) findPreference(KEY_SIMKL_LIVE_SCROBBLING);
        mSimklPushWatchedPreference = findPreference(KEY_SIMKL_PUSH_WATCHED);
        if (mSimklPushWatchedPreference != null) {
            mSimklPushWatchedPreference.setOnPreferenceClickListener(preference -> {
                if (mSimklUploading) return true;
                String token = Simkl.getAccessToken(mSharedPreferences);
                if (token == null || token.trim().isEmpty()) return false;
                final Context appContext = getActivity() != null ? getActivity().getApplicationContext() : null;
                if (appContext == null) return false;
                mSimklUploading = true;
                mSimklPushWatchedPreference.setEnabled(false);
                Toast.makeText(getActivity(), R.string.simkl_toast_uploading, Toast.LENGTH_SHORT).show();
                final Handler mainHandler = new Handler(Looper.getMainLooper());
                new Thread(() -> {
                    List<Simkl.WatchedItem> items = DbUtils.collectLocallyWatchedForSimkl(appContext);
                    if (items.isEmpty()) {
                        mainHandler.post(() -> {
                            mSimklUploading = false;
                            if (mSimklPushWatchedPreference != null) mSimklPushWatchedPreference.setEnabled(onSimklUserChange());
                            if (getActivity() != null) {
                                Toast.makeText(getActivity(), R.string.simkl_toast_upload_empty, Toast.LENGTH_SHORT).show();
                            }
                        });
                        return;
                    }
                    Simkl.uploadWatchedHistory(items, mSharedPreferences, (status, uploadedCount) -> mainHandler.post(() -> {
                        mSimklUploading = false;
                        if (mSimklPushWatchedPreference != null) {
                            String currentToken = Simkl.getAccessToken(mSharedPreferences);
                            boolean loggedIn = currentToken != null && !currentToken.trim().isEmpty();
                            mSimklPushWatchedPreference.setEnabled(loggedIn);
                            mSimklPushWatchedPreference.setSelectable(loggedIn);
                        }
                        if (getActivity() == null) return;
                        String msg;
                        if (status == Simkl.SYNC_SUCCESS) {
                            msg = getResources().getString(R.string.simkl_toast_upload_done, uploadedCount);
                        } else if (status == Simkl.SYNC_PARTIAL_NOT_FOUND) {
                            msg = getResources().getString(R.string.simkl_toast_upload_partial, uploadedCount);
                        } else {
                            msg = getString(R.string.simkl_toast_upload_error);
                        }
                        Toast.makeText(getActivity(), msg, Toast.LENGTH_LONG).show();
                    }));
                }, "SimklPushWatched").start();
                return true;
            });
        }
        onSimklUserChange();
    }

    @SuppressLint("DiscouragedApi")
    private int getCodepageStringId(int cp) {
        int cpStringID = getResources().getIdentifier("codepage_extra_" + cp, "string", getActivity().getPackageName());
        if (cpStringID == 0)
            cpStringID = R.string.codepage_extra_1252;
        return cpStringID;
    }

    private static String getDolbyVisionModeValue(boolean isDisabled) {
        return isDisabled ? "off" : "auto";
    }

    private void migrateDolbyVisionPreference(SharedPreferences sharedPreferences) {
        if (sharedPreferences.contains(KEY_DOLBY_VISION_MODE) || !sharedPreferences.contains(KEY_DISABLE_DOLBY_VISION)) {
            return;
        }

        String doViModeValue = getDolbyVisionModeValue(sharedPreferences.getBoolean(KEY_DISABLE_DOLBY_VISION, false));
        sharedPreferences.edit().putString(KEY_DOLBY_VISION_MODE, doViModeValue).apply();
    }

    private int findLanguageIndex(List<String> languageEntryValues, String language) {
        for (int i = 0; i < languageEntryValues.size(); i++) {
            if (languageEntryValues.get(i).equalsIgnoreCase(language)) {
                return i;
            }
        }
        return -1;
    }

    private void buildLanguageList(String languages, List<String> languageEntries, List<String> languageEntryValues) {
        String[] languageCodeArray = languages.split("\\|"); // contains 2 letters language code

        Locale defaultLocale = Locale.getDefault();
        String defaultLocaleLanguage = defaultLocale.getDisplayLanguage();
        Locale englishLocale = Locale.forLanguageTag("en");
        String englishLocaleLanguage = englishLocale.getDisplayLanguage();

        // Add default system language first
        languageEntries.add(defaultLocaleLanguage);
        languageEntryValues.add(defaultLocale.getLanguage());

        // If default system language is not English, add English second
        if (!defaultLocaleLanguage.equalsIgnoreCase(englishLocaleLanguage)) {
            languageEntries.add(englishLocaleLanguage);
            languageEntryValues.add(englishLocale.getLanguage());
        }

        // Use a TreeMap to keep the languages sorted as they are added
        TreeMap<String, String> sortedLanguages = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (String s : languageCodeArray) {
            String currentLocaleLanguage = com.archos.mediacenter.video.browser.subtitlesmanager.ISO639codes.getLanguageNameFor2LetterCode(getActivity(), s);
            if (currentLocaleLanguage.equalsIgnoreCase(defaultLocaleLanguage) || currentLocaleLanguage.equalsIgnoreCase(englishLocaleLanguage))
                continue;
            sortedLanguages.put(currentLocaleLanguage, s);
        }

        // Add the sorted languages to the listEntries and listEntryValues
        languageEntries.addAll(sortedLanguages.keySet());
        languageEntryValues.addAll(sortedLanguages.values());
    }

    private void buildUILanguageList(String languages, List<String> languageEntries, List<String> languageEntryValues) {
        String[] languageCodeArray = languages.split("\\|");

        // Add "System" entry first
        languageEntries.add(getResources().getString(R.string.system));
        languageEntryValues.add(KEY_UI_LANG_SYSTEM);

        // Use a TreeMap to keep the languages sorted as they are added
        TreeMap<String, String> sortedLanguages = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);

        for (String s : languageCodeArray) {
            Locale locale = getLocaleFromCode(s);
            String currentLocaleLanguage = locale.getDisplayName(locale);
            sortedLanguages.put(currentLocaleLanguage, s);
        }

        // Add the sorted languages to the listEntries and listEntryValues
        languageEntries.addAll(sortedLanguages.keySet());
        languageEntryValues.addAll(sortedLanguages.values());
    }

    public static Locale getLocaleFromCode(String code) {
        //log.trace("getLocaleFromCode: code {}", code);
        if (code == null || code.isEmpty()) return Locale.getDefault();
        // forLanguageTag requires BCP-47 format with '-' separator; stored values may use '_'
        Locale locale = Locale.forLanguageTag(code.replace('_', '-'));
        // forLanguageTag returns an empty Locale (not null) for unrecognised tags
        if (locale.toLanguageTag().equals("und")) return Locale.getDefault();
        return locale;
    }

    private String getLocaleDisplayName(String localeCode) {
        if (localeCode.equalsIgnoreCase(KEY_UI_LANG_SYSTEM)) {
            return getResources().getString(R.string.system);
        }
        Locale locale = getLocaleFromCode(localeCode);
        return locale.getDisplayName(locale);
    }

    // TODO MARC remove unused

    private void restartActivity() {
        //Intent intent = getActivity().getIntent();
        //getActivity().finish();
        //startActivity(intent);
        getActivity().recreate(); // other way
    }

    private void restartApplication() {
        Intent intent = new Intent(getActivity(), getActivity().getClass());
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        getActivity().startActivity(intent);
        getActivity().finishAffinity(); // Use finishAffinity to finish this and all activities below it in the stack.
        System.exit(0); // Optionally use this to ensure the app process is fully restarted.
    }

    private static boolean DBG = false;

    private void rescanPath(String s) {
        isMediaScannerScanning(getActivity().getContentResolver());
        Uri toIndex = Uri.parse(s);
        if (toIndex.getScheme() == null)
            toIndex = Uri.parse("file://" + toIndex.toString());
        MediaScannerConnection.scanFile(getActivity(), new String[]{toIndex.getPath()}, null, null);
    }

    public static boolean isMediaScannerScanning(ContentResolver cr) {
        boolean result = false;
        Cursor cursor  = cr.query(MediaStore.getMediaScannerUri(),
                new String[]{MediaStore.MEDIA_SCANNER_VOLUME},
                null, null, null);
        if (cursor != null) {
            if (cursor.getCount() == 1) {
                cursor.moveToFirst();
                result = "external".equals(cursor.getString(0));
            }
            cursor.close();
        }
        return result;
    }

    public void videoPreferenceOsClick() {
        // Breaks AndroidTV acceptance: inappropriate content TV-AA rating on opensubtitles web site
        //WebUtils.openWebLink(getActivity(), "https://www.opensubtitles.org/support");
    }
    public void videoPreferenceTmdbClick() {
        // Breaks AndroidTV acceptance: text is cut on edges
        //WebUtils.openWebLink(getActivity(), "https://www.themoviedb.org/faq/general");
    }
    public void videoPreferenceTraktClick() {
        //WebUtils.openWebLink(getActivity(), "https://trakt.tv/about");
    }

    public void onDestroy() {
        CustomApplication application = CustomApplication.getApplication();
        if (application != null) application.removeAudioOutputListener(mAudioOutputListener);
        if (mSharedPreferences != null)
            mSharedPreferences.unregisterOnSharedPreferenceChangeListener(this);
        if (mOsPreferences != null && mOsPrefsListener != null)
            mOsPreferences.unregisterOnSharedPreferenceChangeListener(mOsPrefsListener);
    }

    private void setTraktPreferencesEnabled(boolean enabled) {
        if (mTraktWipePreference != null) {
            mTraktWipePreference.setEnabled(enabled);
            mTraktWipePreference.setSelectable(enabled);
        }
        if (mTraktLiveScrobblingPreference != null) {
            mTraktLiveScrobblingPreference.setEnabled(enabled);
            mTraktLiveScrobblingPreference.setSelectable(enabled);
        }
        if (mTraktSyncCollectionPreference != null) {
            mTraktSyncCollectionPreference.setEnabled(false);
            mTraktSyncCollectionPreference.setSelectable(false);
            mTraktSyncCollectionPreference.setVisible(false);
        }
        if (mTraktSyncProgressPreference != null) {
            // Keep bookmark/resume sync available even if live scrobbling is disabled
            mTraktSyncProgressPreference.setEnabled(enabled);
            mTraktSyncProgressPreference.setSelectable(enabled);
        }
        if (mTraktForcePushPreference != null) {
            mTraktForcePushPreference.setEnabled(enabled);
            mTraktForcePushPreference.setSelectable(enabled);
        }
        if (mTraktForcePullPreference != null) {
            mTraktForcePullPreference.setEnabled(enabled);
            mTraktForcePullPreference.setSelectable(enabled);
        }
        if (mTraktSigninPreference != null) {
            mTraktSigninPreference.setEnabled(!enabled);
            mTraktSigninPreference.setSelectable(!enabled);
        }
    }

    private void updateTraktSyncStatus() {
        if (mTraktSigninPreference == null) return;
        // Guard: if not signed in, reset to the default unsigned summary and stop.
        if (Trakt.getAccessTokenFromPreferences(mSharedPreferences) == null) {
            mTraktSigninPreference.setSummary(R.string.trakt_signin_summary);
            return;
        }
        // Guard: if the sign-in flow itself reported an auth error, leave that summary untouched.
        if (mTraktStatus == Trakt.Status.ERROR_AUTH) return;
        Resources res = getResources();
        long lastSync = mSharedPreferences.getLong("trakt_last_sync", 0);
        int status = mSharedPreferences.getInt(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS, -1);
        int skippedDuration = mSharedPreferences.getInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_DURATION, 0);
        int skippedMeta = mSharedPreferences.getInt(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_METADATA, 0);

        // Build the status portion of the summary
        final String statusPart;
        if (status == TraktService.SYNC_STATUS_ERROR_AUTH) {
            statusPart = res.getString(R.string.trakt_sync_status_error_auth);
        } else if (status == TraktService.SYNC_STATUS_ERROR_ACCOUNT_LOCKED) {
            statusPart = res.getString(R.string.trakt_sync_status_error_locked);
        } else if (status == TraktService.SYNC_STATUS_ERROR_NETWORK) {
            statusPart = res.getString(R.string.trakt_sync_status_error_network);
        } else if (status == TraktService.SYNC_STATUS_ERROR) {
            statusPart = res.getString(com.archos.medialib.R.string.trakt_toast_syncing_error);
        } else if (lastSync == 0) {
            statusPart = res.getString(R.string.trakt_sync_status_never);
        } else {
            // Format elapsed time
            long elapsedSeconds = System.currentTimeMillis() / 1000L - lastSync;
            final String elapsed;
            if (elapsedSeconds < 120) {
                elapsed = "1 min";
            } else if (elapsedSeconds < 3600) {
                elapsed = TimeUnit.SECONDS.toMinutes(elapsedSeconds) + " min";
            } else if (elapsedSeconds < 86400) {
                elapsed = TimeUnit.SECONDS.toHours(elapsedSeconds) + " hr";
            } else {
                elapsed = TimeUnit.SECONDS.toDays(elapsedSeconds) + " day(s)";
            }
            if (skippedDuration > 0 && skippedMeta > 0) {
                statusPart = res.getString(R.string.trakt_sync_status_ok_both_skipped, elapsed, skippedDuration, skippedMeta);
            } else if (skippedDuration > 0) {
                statusPart = res.getString(R.string.trakt_sync_status_ok_skipped, elapsed, skippedDuration);
            } else if (skippedMeta > 0) {
                statusPart = res.getString(R.string.trakt_sync_status_ok_meta_skipped, elapsed, skippedMeta);
            } else {
                statusPart = res.getString(R.string.trakt_sync_status_ok, elapsed);
            }
        }
        mTraktSigninPreference.setSummary(res.getString(R.string.trakt_signin_summary_logged_sync, statusPart));
    }

    private void updateOsStatus() {
        if (mSubtitlesCredentialsPreference == null || mOsPreferences == null) return;
        String username = mOsPreferences.getString(
                OpenSubtitlesCredentialsDialog.OPENSUBTITLES_USERNAME, "");
        Resources res = getResources();
        String identity = username.isEmpty()
                ? res.getString(R.string.opensubtitles_summary_anonymous)
                : res.getString(R.string.opensubtitles_summary_user_account);
        int status = mOsPreferences.getInt(
                OpenSubtitlesApiHelper.PREF_LAST_STATUS, OpenSubtitlesApiHelper.OS_STATUS_NONE);
        int remaining = mOsPreferences.getInt(OpenSubtitlesApiHelper.PREF_LAST_REMAINING_DOWNLOADS, -1);
        int allowed = mOsPreferences.getInt(OpenSubtitlesApiHelper.PREF_LAST_ALLOWED_DOWNLOADS, -1);
        String resetTimeUtc = mOsPreferences.getString(OpenSubtitlesApiHelper.PREF_LAST_RESET_TIME_UTC, "");
        final String summary;
        if (username.isEmpty()) {
            if (status == OpenSubtitlesApiHelper.OS_STATUS_BAD_CREDENTIALS) {
                // Credentials were cleared after a failed validation — still surface the failure.
                summary = res.getString(R.string.opensubtitles_summary_login_failed);
            } else if (remaining >= 0 && allowed > 0) {
                summary = res.getString(R.string.opensubtitles_summary_status, identity,
                        res.getString(R.string.opensubtitles_quota_download_remaining, remaining, allowed));
            } else {
                summary = res.getString(R.string.subtitles_credentials_summary);
            }
        } else {
            switch (status) {
                case OpenSubtitlesApiHelper.OS_STATUS_OK:
                    if (remaining >= 0 && allowed > 0) {
                        summary = res.getString(R.string.opensubtitles_summary_status, identity,
                                res.getString(R.string.opensubtitles_quota_download_remaining, remaining, allowed));
                    } else {
                        summary = res.getString(R.string.opensubtitles_summary_status, identity,
                                res.getString(R.string.opensubtitles_summary_credentials_verified));
                    }
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_QUOTA_EXCEEDED:
                    String timeLeft = OpenSubtitlesApiHelper.getTimeRemainingFromUtc(resetTimeUtc);
                    String resetStr = timeLeft.isEmpty()
                            ? res.getString(R.string.opensubtitles_summary_quota_exhausted)
                            : res.getString(R.string.opensubtitles_quota_reset_time_remaining, timeLeft);
                    summary = res.getString(R.string.opensubtitles_summary_status, identity, resetStr);
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_BAD_CREDENTIALS:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_login_failed));
                    break;
                case OpenSubtitlesApiHelper.OS_STATUS_NETWORK_ERROR:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_service_unavailable));
                    break;
                default:
                    summary = res.getString(R.string.opensubtitles_summary_status, identity,
                            res.getString(R.string.opensubtitles_summary_not_checked));
                    break;
            }
        }
        mSubtitlesCredentialsPreference.setSummary(summary);
    }

    private final Runnable mAudioOutputListener = () -> updateAudioOutputPreferences(false);

    private void updateAudioOutputPreferences(boolean resetUnsupportedMode) {
        final ListPreference mForceAudioPassthroughMultiple = (ListPreference) findPreference("force_audio_passthrough_multiple");
        if (mForceAudioPassthroughMultiple == null || mForceAudioPassthrough == null) return;
        mForceAudioPassthroughMultiple.setEntries(R.array.pref_passthrough_mode_entries);
        mForceAudioPassthroughMultiple.setEntryValues(R.array.pref_passthrough_mode_values);
        boolean isPassthroughSupported = CustomApplication.isPassthroughSupported();
        boolean isIecEncapsulationCapable = CustomApplication.isIecEncapsulationCapable();
        mForceAudioPassthrough.setEnabled(isPassthroughSupported);
        mForceAudioPassthroughMultiple.setEnabled(isPassthroughSupported);
        mForceAudioPassthrough.setSelectable(isPassthroughSupported);
        mForceAudioPassthroughMultiple.setSelectable(isPassthroughSupported);

        // Remove Mode 1 (IEC61937 manual wrapping) from options if not supported by device.
        if (!isIecEncapsulationCapable
                && mForceAudioPassthroughMultiple != null) {
            removePassthroughModeFromOptions(mForceAudioPassthroughMultiple, "1",
                    resetUnsupportedMode && !CustomApplication.isPassthroughProbePending());
        }
        if (CustomApplication.isUsingProbedPassthrough() && !CustomApplication.isPassthroughModeSupported(3)) {
            removePassthroughModeFromOptions(mForceAudioPassthroughMultiple, "3", resetUnsupportedMode);
        }

        // Mirrors PlayerActivity.isSpatializationSupportedByPlatform(): device/platform must
        // support the Spatializer and be able to spatialize 5.1 or 7.1 content.
        int spatializerCapabilities = CustomApplication.getSpatializerCapabilities();
        final boolean isSpatializationSupportedByPlatform = Build.VERSION.SDK_INT >= 32
                && (spatializerCapabilities & CodecDiscovery.SPATIALIZER_CAP_SUPPORTED) != 0
                && (spatializerCapabilities & CodecDiscovery.SPATIALIZER_CAP_AVAILABLE) != 0
                && (spatializerCapabilities & (CodecDiscovery.SPATIALIZER_CAP_CAN_SPATIALIZE_5_1
                        | CodecDiscovery.SPATIALIZER_CAP_CAN_SPATIALIZE_7_1)) != 0;
        mEnableSpatialization.setOnPreferenceChangeListener((preference, newValue) -> {
            updateDownmixPreferencesState(isSpatializationSupportedByPlatform && (Boolean) newValue);
            return true;
        });

        // Get initial frame timing state
        boolean frameTimingEnabled = mSharedPreferences.getBoolean("enable_android_frame_timing", false);

        boolean spatializationOverridesDownmix = isSpatializationSupportedByPlatform
                && mEnableSpatialization.isChecked();
        if (isPassthroughSupported) {
            String passthroughMode = mSharedPreferences.getString("force_audio_passthrough_multiple", "0");
            boolean passthroughEnabled = !"0".equals(passthroughMode)
                    && CustomApplication.isPassthroughModeSupported(Integer.parseInt(passthroughMode));
            mForceAudioPassthrough.setEnabled(passthroughEnabled);
            mForceAudioPassthrough.setSelectable(passthroughEnabled);
            updateAudioSpeedState(passthroughEnabled);
            updateAudioDecoderChoiceState(passthroughEnabled);
            updateSpatializationPreferenceState(isSpatializationSupportedByPlatform, passthroughEnabled);
            updateDownmixPreferencesState(passthroughEnabled || spatializationOverridesDownmix);
            // Dynamic audio delay depends on both passthrough and frame timing
            updateDynamicAudioDelayState(passthroughEnabled, frameTimingEnabled);
            mForceAudioPassthroughMultiple.setOnPreferenceChangeListener((preference, newValue) -> {
                if (!CustomApplication.isPassthroughModeSupported(Integer.parseInt(newValue.toString()))) return false;
                boolean newPassthroughEnabled = !"0".equals(newValue.toString());
                mForceAudioPassthrough.setEnabled(newPassthroughEnabled);
                mForceAudioPassthrough.setSelectable(newPassthroughEnabled);
                updateAudioSpeedState(newPassthroughEnabled);
                updateAudioDecoderChoiceState(newPassthroughEnabled);
                updateSpatializationPreferenceState(isSpatializationSupportedByPlatform, newPassthroughEnabled);
                updateDownmixPreferencesState(newPassthroughEnabled
                        || (isSpatializationSupportedByPlatform && mEnableSpatialization.isChecked()));
                return true;
            });
        } else {
            // Ensure stored value reflects the fact passthrough is unsupported so that
            // audio-speed UI downstream does not treat it as active.
            if (resetUnsupportedMode && !CustomApplication.isPassthroughProbePending()
                    && !"0".equals(mSharedPreferences.getString("force_audio_passthrough_multiple", "0"))) {
                mSharedPreferences.edit().putString("force_audio_passthrough_multiple", "0").apply();
            }
            updateAudioSpeedState(false);
            updateAudioDecoderChoiceState(false);
            updateSpatializationPreferenceState(isSpatializationSupportedByPlatform, false);
            updateDownmixPreferencesState(spatializationOverridesDownmix);
            // Frame timing can still affect dynamic audio delay even without passthrough
            updateDynamicAudioDelayState(false, frameTimingEnabled);
        }
    }

    public void onResume() {
        if (mRootKey == null) {
            updateRootDynamicVisibility();
        } else if (KEY_ACTIVATE_REFRESHRATE_SWITCH.equals(mRootKey)) {
            updateRefreshRateOptions();
        } else if (KEY_AUDIO_CATEGORY.equals(mRootKey)) {
            if (Build.VERSION.SDK_INT == Build.VERSION_CODES.M) {
                CustomApplication application = CustomApplication.getApplication();
                if (application != null) application.refreshLegacyPassthroughCapabilities();
                updateAudioOutputPreferences(false);
            }
        } else if (KEY_SUBTITLES_CATEGORY.equals(mRootKey)) {
            updateOsStatus();
            refreshFontsFolderPickerAvailability();
        }
    }

    public void onSaveInstanceState(Bundle outState) {
    }
    private boolean updateTraktSignInState() {
        if (mTraktSigninPreference == null) return false;
        boolean wasSignedIn = mTraktSignedIn;
        mTraktSignedIn = Trakt.isTraktV2Enabled(getActivity(), mSharedPreferences);
        if (mTraktSignedIn) {
            setTraktPreferencesEnabled(true);
            if (mTraktStatus == Trakt.Status.ERROR_AUTH) {
                mTraktSigninPreference.setSummary(getResources().getString(R.string.trakt_signin_summary_logged_error));
            } else {
                new TraktService.Client(getActivity(), null, false).sync(0);
                updateTraktSyncStatus();
            }
        } else {
            if (wasSignedIn) {
                new TraktService.Client(getActivity(), null, false).wipe();
            }
            mTraktSigninPreference.setSummary(R.string.trakt_signin_summary);
            if (mTraktSyncCollectionPreference != null) {
                mTraktSyncCollectionPreference.setChecked(TRAKT_SYNC_COLLECTION_DEFAULT);
            }
            if (mTraktLiveScrobblingPreference != null) {
                mTraktLiveScrobblingPreference.setChecked(TRAKT_LIVE_SCROBBLING_DEFAULT);
            }
            setTraktPreferencesEnabled(false);
        }
        return mTraktSignedIn;
    }

    private void setSimklPreferencesEnabled(boolean enabled) {
        if (mSimklWipePreference != null) {
            mSimklWipePreference.setEnabled(enabled);
            mSimklWipePreference.setSelectable(enabled);
        }
        if (mSimklLiveScrobblingPreference != null) {
            mSimklLiveScrobblingPreference.setEnabled(enabled);
            mSimklLiveScrobblingPreference.setSelectable(enabled);
        }
        if (mSimklPushWatchedPreference != null) {
            mSimklPushWatchedPreference.setEnabled(enabled && !mSimklUploading);
            mSimklPushWatchedPreference.setSelectable(enabled);
        }
        if (mSimklSigninPreference != null) {
            mSimklSigninPreference.setEnabled(!enabled);
            mSimklSigninPreference.setSelectable(!enabled);
        }
    }

    private boolean onSimklUserChange() {
        if (mSimklSigninPreference == null) return false;
        final String accessToken = Simkl.getAccessToken(mSharedPreferences);
        final boolean isLoggedIn = accessToken != null && !accessToken.trim().isEmpty();

        if (isLoggedIn) {
            setSimklPreferencesEnabled(true);
            String user = Simkl.getUser(mSharedPreferences);
            if (user != null && !user.isEmpty()) {
                mSimklSigninPreference.setSummary(getResources().getString(R.string.simkl_signin_summary_logged, user));
            } else {
                mSimklSigninPreference.setSummary(R.string.simkl_connected);
            }
        } else {
            setSimklPreferencesEnabled(false);
            mSimklSigninPreference.setSummary(R.string.simkl_signin_summary);
        }
        return isLoggedIn;
    }


    private void showImportDialog() {
        File exportDir = getContext().getExternalFilesDir(null);
        if (exportDir == null || !exportDir.exists()) {
            Toast.makeText(getActivity(), R.string.media_library_export_dir_not_found, Toast.LENGTH_SHORT).show();
            return;
        }

        File backupFile = new File(exportDir, "backup.zip");
        if (!backupFile.exists()) {
            Toast.makeText(getActivity(), R.string.media_library_no_backup_found, Toast.LENGTH_LONG).show();
            return;
        }

        // Show backup file info and proceed to confirmation
        long fileSizeMB = backupFile.length() / (1024 * 1024);
        String message = getContext().getString(R.string.media_library_backup_info, fileSizeMB);

        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.media_library_import_dialog_title)
                .setMessage(message)
                .setPositiveButton(android.R.string.ok, (dialog, which) -> {
                    confirmImport(backupFile.getAbsolutePath());
                })
                .setNegativeButton(android.R.string.cancel, null)
                .show();
    }

    private void confirmImport(String importFilePath) {
        new AlertDialog.Builder(getActivity())
                .setTitle(R.string.media_library_import_confirm_title)
                .setMessage(R.string.media_library_import_warning)
                .setPositiveButton(R.string.media_library_import_button_confirm, (dialog, which) -> {
                    Intent intent = new Intent(MediaLibraryBackupService.ACTION_IMPORT, null, getActivity(), MediaLibraryBackupService.class);
                    intent.putExtra(MediaLibraryBackupService.EXTRA_IMPORT_FILE, importFilePath);
                    getContext().startService(intent);
                    Toast.makeText(getActivity(), R.string.media_library_import_in_progress, Toast.LENGTH_LONG).show();
                })
                .setNegativeButton(android.R.string.cancel, null)
                .setCancelable(true)
                .show();
    }

    @Override
    public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
                                          String key) {
        if (KEY_ACTIVATE_REFRESHRATE_SWITCH.equals(mRootKey)) {
            updateRefreshRateOptions();
        }
        if (key == null) return;
        if (Trakt.KEY_TRAKT_ACCESS_TOKEN.equals(key)) {
            if (mTraktSigninPreference == null) return;
            if (mTraktSignedIn == Trakt.isTraktV2Enabled(getActivity(), sharedPreferences)) return;
            mTraktStatus = Trakt.Status.SUCCESS;
            updateTraktSignInState();
        } else if (key.equals(Simkl.KEY_SIMKL_USER) || key.equals(Simkl.KEY_SIMKL_ACCESS_TOKEN)) {
            onSimklUserChange();
        } else if (key.equals(TraktService.PREFERENCE_TRAKT_LAST_SYNC_STATUS)
                || key.equals(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_DURATION)
                || key.equals(TraktService.PREFERENCE_TRAKT_SKIPPED_NO_METADATA)
                || key.equals("trakt_last_sync")) {
            updateTraktSyncStatus();
        } else if (key.equals(KEY_TRAKT_SYNC_COLLECTION)) {
            if (Trakt.isTraktV2Enabled(getActivity(), mSharedPreferences)) {
                Boolean newBoolean = (Boolean) sharedPreferences.getBoolean(KEY_TRAKT_SYNC_COLLECTION, TRAKT_SYNC_COLLECTION_DEFAULT);
                if (newBoolean) {
                    TraktService.sync(getActivity(),
                            TraktService.FLAG_SYNC_MOVIES |
                                    TraktService.FLAG_SYNC_SHOWS |
                                    TraktService.FLAG_SYNC_TO_DB_COLLECTION |
                                    TraktService.FLAG_SYNC_TO_TRAKT_COLLECTION);
                } else {
                    new TraktService.Client(getActivity(), null, false).wipeCollection();
                }
            }
        } else if (key.equals(KEY_APP_THEME)) {
            // Theme changed - set result code and restart activity to apply new theme
            Activity activity = getActivity();
            if (activity != null) {
                activity.setResult(ACTIVITY_RESULT_THEME_CHANGED);

                // Check if this is a leanback settings activity
                boolean isLeanbackSettings = (activity instanceof com.archos.mediacenter.video.leanback.settings.VideoSettingsActivity) ||
                                              (activity instanceof com.archos.mediacenter.video.leanback.settings.VideoSettingsMoreLeanbackActivity) ||
                                              (activity instanceof com.archos.mediacenter.video.leanback.settings.VideoSettingsLicencesActivity);

                if (isLeanbackSettings) {
                    // Recreate settings activity so theme changes immediately
                    activity.recreate();
                } else if (!(activity instanceof LeanbackActivity)) {
                    // Phone mode: recreate to apply theme
                    activity.recreate();
                }
            }
        } else if (key.equals("force_audio_passthrough_multiple") || key.equals(KEY_FORCE_AUDIO_PASSTHROUGH)) {
            boolean passthroughEnabled = !"0".equals(sharedPreferences.getString("force_audio_passthrough_multiple", "0"));
            updateAudioDecoderChoiceState(passthroughEnabled);
            updateAudioSpeedState(passthroughEnabled);
            boolean frameTimingEnabled = sharedPreferences.getBoolean("enable_android_frame_timing", false);
            updateDynamicAudioDelayState(passthroughEnabled, frameTimingEnabled);
        } else if (key.equals(KEY_AUDIO_DECODER_CHOICE)) {
            boolean passthroughEnabled = CustomApplication.isPassthroughSupported()
                    && !"0".equals(sharedPreferences.getString("force_audio_passthrough_multiple", "0"));
            updateAudioSpeedState(passthroughEnabled);
        }
    }

    /*
        tapping the version row opens the store listing for this app.
     */

    private void openStoreListing() {
        Context context = getContext();
        if (context == null) return;
        boolean googlePlay = MiscUtils.isGooglePlayServicesAvailable(context);
        try {
            context.startActivity(new Intent(Intent.ACTION_VIEW,
                    Uri.parse((googlePlay ? "market://details?id=" : "amzn://apps/android?p=") + context.getPackageName())));
        } catch (ActivityNotFoundException e1) {
            try {
                context.startActivity(new Intent(Intent.ACTION_VIEW,
                        Uri.parse((googlePlay ? "http://play.google.com/store/apps/details?id=" : "http://www.amazon.com/gp/mas/dl/android?p=") + context.getPackageName())));
            } catch (ActivityNotFoundException e2) {
            }
        }
    }

    /*
        preference helper
     */

    public static class PreferenceHelper{

        public static boolean shouldDisplayAllFiles(Context context){
            if (context != null)
                return PreferenceManager.getDefaultSharedPreferences(context).getBoolean(KEY_DISPLAY_ALL_FILE, false);
            else return false;
        }
    }

}
