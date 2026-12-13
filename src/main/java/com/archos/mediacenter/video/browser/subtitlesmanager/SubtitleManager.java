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

package com.archos.mediacenter.video.browser.subtitlesmanager;

import static com.archos.filecorelibrary.FileUtils.getName;
import static com.archos.filecorelibrary.FileUtils.stripExtensionFromName;
import static com.archos.mediacenter.video.browser.subtitlesmanager.ISO639codes.getLanguageNameForLetterCode;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

import com.archos.filecorelibrary.AuthenticationException;
import com.archos.filecorelibrary.FileEditorFactory;
import com.archos.filecorelibrary.FileUtils;
import com.archos.filecorelibrary.MetaFile2;
import com.archos.filecorelibrary.MimeUtils;
import com.archos.mediacenter.filecoreextension.UriUtils;
import com.archos.mediacenter.filecoreextension.upnp2.RawListerFactoryWithUpnp;
import com.archos.mediacenter.filecoreextension.upnp2.UpnpFile2;
import com.archos.mediacenter.video.utils.SubtitleLink;
import com.archos.mediacenter.utils.MediaUtils;
import com.archos.mediacenter.video.utils.VideoMetadata;
import com.archos.mediacenter.video.utils.VideoUtils;
import com.archos.mediaprovider.ArchosMediaIntent;
import com.jcraft.jsch.JSchException;
import com.jcraft.jsch.SftpException;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.Serializable;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Created by alexandre on 12/05/15.
 */
public class SubtitleManager {

    private static final Logger log = LoggerFactory.getLogger(SubtitleManager.class);

    private final SubtitleCache cache = new SubtitleCache();
    private boolean removedSidecar;

    public void abort() {
        cache.cancel();
        if (mListener != null) mListener.onAbort();
    }

    public static class SubtitleFile implements Serializable{

        public final MetaFile2 mFile;
        /**
         * The "name" of the file. We put the langage here if we have it
         */
        public final String mName;

        public SubtitleFile(MetaFile2 file, String name) {
            mFile = file;
            mName = name;
        }

        /**
         * NOTE: we're checking filename and file size only (not Uri)
         * @param o
         * @return
         */
        @Override
        public boolean equals(Object o) {
            // test checks if the file is already in the list via fileSize and fleName
            SubtitleFile other = (SubtitleFile)o;
            //log.trace("equals: {} vs {} ({} vs {})", mFile.getStreamingUri(), other.mFile.getStreamingUri(), mFile.length(), other.mFile.length());
            // do not compare entire fileName but only trailing part (i.e. "en.srt" instead of "videoName.en.srt") to capture copy of Subs/en.srt to videoName.en.srt by privatePrefetchSub
            //return ((mFile.getName().equals(other.mFile.getName())) && (mFile.length() == other.mFile.length()));
            return ((mFile.getName().endsWith(other.mFile.getName())) && (mFile.length() == other.mFile.length()));
        }
    }
    public static void deleteAssociatedSubs(Uri fileUri, Context context) {
        if (log.isDebugEnabled()) log.debug("deleteAssociatedSubs: {}", fileUri.toString());
        try {
            String stem = stripExtension(fileUri);
            discardListing(fileUri);
            SubtitleScan scan = new SubtitleScan(fileUri);
            List<MetaFile2> siblings = scan.listDirectory(FileUtils.getParentUrl(fileUri));
            for (MetaFile2 sub : scan.findSubtitles(siblings, stem, false, true)) {
                if (!VideoUtils.isAssociatedSubtitle(sub.getName(), stem)) continue;
                // Even an exact match like Subs/fr.srt can be shared when deleting fr.mkv.
                if (!siblings.contains(sub) && languageOnly(sub.getName())) continue;
                try {
                    sub.getFileEditorInstance(context).delete();
                } catch (Exception e) {
                    log.warn("Could not delete associated subtitle ({})", e.getClass().getSimpleName());
                }
            }
        } catch (Exception e) {
            log.error("deleteAssociatedSubs: caught Exception", e);
        }

    }

    public interface Listener{
        void onAbort();
        void onError(Uri uri, Exception e);
        void onSuccess(Uri uri);
        void onNoSubtitlesFound(Uri uri);
    }

    /**
     * Cache entry for subtitle enumeration and AVOS processing results
     * Holds both raw file list and processed metadata
     */
    private static class SubtitleCacheEntry {
        List<SubtitleFile> subtitleFiles;
        VideoMetadata processedMetadata;

        SubtitleCacheEntry(List<SubtitleFile> files) {
            this.subtitleFiles = files;
            this.processedMetadata = null;
        }

        void updateMetadata(VideoMetadata metadata) {
            this.processedMetadata = metadata != null ? new VideoMetadata(metadata) : null;
        }
    }

    private final Context mContext;
    private final Handler mHandler;
    private final Listener mListener;
    // Thread-safe cache for subtitle enumeration results keyed by video URI string
    // Using String key (Uri.toString()) instead of Uri object to handle Uri object inequality
    private static final ConcurrentHashMap<String, SubtitleCacheEntry> mSubtitleCache = new ConcurrentHashMap<>();

    public SubtitleManager(Context context, Listener listener){
        mContext = context;
        mListener = listener;
        mHandler = new Handler(Looper.getMainLooper());
    }

    private static volatile List<String> prefetchedListOfSubs = Collections.emptyList();

    private static List<String> listOfLocalSubs;

    public static List<String> getPreFetchedListOfSubs() {
        if (log.isDebugEnabled()) log.debug("getPreFetchedListOfSubs: {}", Arrays.toString(prefetchedListOfSubs.toArray()));
        return prefetchedListOfSubs;
    }

    public static List<String> getListOfLocalSubs() {
        if (listOfLocalSubs != null) if (log.isDebugEnabled()) log.debug("getListOfLocalSubs: {}", Arrays.toString(listOfLocalSubs.toArray()));
        else if (log.isDebugEnabled()) log.debug("getListOfLocalSubs: null");
        return listOfLocalSubs;
    }

    /**
     * Get cached subtitle files for a video if they exist
     * Cache is invalidated when exiting VideoDetailsFragment or VideoInfoActivityFragment
     * @param videoUri The video file URI
     * @return List of SubtitleFiles if cached, null otherwise
     */
    public static List<SubtitleFile> getCachedSubtitleFiles(Uri videoUri) {
        String uriKey = videoUri.toString();
        SubtitleCacheEntry entry = mSubtitleCache.get(uriKey);
        if (entry != null) {
            if (log.isDebugEnabled()) log.debug("getCachedSubtitleFiles: cache hit for {}", uriKey);
            return entry.subtitleFiles;
        }
        if (log.isDebugEnabled()) log.debug("getCachedSubtitleFiles: cache miss for {}", uriKey);
        return null;
    }

    /**
     * Get cached processed AVOS metadata if it exists
     * @param videoUri The video file URI
     * @return VideoMetadata if cached, null otherwise
     */
    public static VideoMetadata getCachedProcessedMetadata(Uri videoUri) {
        String uriKey = videoUri.toString();
        SubtitleCacheEntry entry = mSubtitleCache.get(uriKey);
        if (entry != null && entry.processedMetadata != null) {
            if (log.isDebugEnabled()) log.debug("getCachedProcessedMetadata: cache hit for {}", uriKey);
            return new VideoMetadata(entry.processedMetadata);
        }
        if (log.isDebugEnabled()) log.debug("getCachedProcessedMetadata: cache miss for {}", uriKey);
        return null;
    }

    /**
     * Cache enumerated subtitle files for a video
     * @param videoUri The video file URI
     * @param subtitleFiles List of found subtitles
     */
    public static void cacheSubtitleFiles(Uri videoUri, List<SubtitleFile> subtitleFiles) {
        String uriKey = videoUri.toString();
        mSubtitleCache.put(uriKey, new SubtitleCacheEntry(subtitleFiles));
        if (log.isDebugEnabled()) log.debug("cacheSubtitleFiles: cached {} subtitles for {}", subtitleFiles.size(), uriKey);
    }

    /**
     * Cache processed AVOS metadata for a video
     * @param videoUri The video file URI
     * @param metadata The processed VideoMetadata from AVOS
     */
    public static void cacheProcessedMetadata(Uri videoUri, VideoMetadata metadata) {
        String uriKey = videoUri.toString();
        SubtitleCacheEntry entry = mSubtitleCache.get(uriKey);
        if (entry != null) {
            entry.updateMetadata(metadata);
            if (log.isDebugEnabled()) log.debug("cacheProcessedMetadata: cached metadata for {}", uriKey);
        } else {
            // If cache entry doesn't exist, create one (shouldn't normally happen but be safe)
            SubtitleCacheEntry newEntry = new SubtitleCacheEntry(new ArrayList<>());
            newEntry.updateMetadata(metadata);
            mSubtitleCache.put(uriKey, newEntry);
            if (log.isDebugEnabled()) log.debug("cacheProcessedMetadata: created new cache entry with metadata for {}", uriKey);
        }
    }

    /**
     * Invalidate cached subtitle data for a specific video
     * Called when exiting VideoDetailsFragment or VideoInfoActivityFragment to ensure fresh enumeration on next browse
     * @param videoUri The video file URI to invalidate cache for
     */
    public static void invalidateCache(Uri videoUri) {
        String uriKey = videoUri.toString();
        mSubtitleCache.remove(uriKey);
        discardListing(videoUri);
        if (log.isDebugEnabled()) log.debug("invalidateCache: cleared cache for {}", uriKey);
    }

    public void preFetchHTTPSubtitlesAndPrepareUpnpSubs(Uri video, Uri source) {
        prefetch(video, source, false);
    }

    public void preFetchForExternalPlayer(Uri video) {
        prefetch(video, video, true);
    }

    private void prefetch(Uri video, Uri source, boolean external) {
        // PlayerService owns its startup deadline and needs the actual completion
        // even after that deadline. External apps can only be launched once.
        List<String> files = new CopyOnWriteArrayList<>();
        Runnable complete = new Runnable() {
            private boolean delivered;

            @Override
            public void run() {
                if (delivered || cache.isCancelled()) return;
                delivered = true;
                prefetchedListOfSubs = new ArrayList<>(files);
                if (mListener == null) return;
                // A late AVOS rescan can pause playback even when nothing changed.
                if (!external && files.isEmpty() && !removedSidecar && !FileUtils.isLocal(source)
                        && !"upnp".equalsIgnoreCase(video.getScheme())) {
                    mListener.onNoSubtitlesFound(video);
                } else {
                    mListener.onSuccess(video);
                }
            }
        };
        if (external && !FileUtils.isLocal(source)) mHandler.postDelayed(complete, 5000);
        new Thread(() -> {
            try {
                File directory = MediaUtils.getSubsDir(mContext);
                boolean advertised = false;
                if ("upnp".equalsIgnoreCase(video.getScheme())) {
                    removeStaleUpnpSubs(video, source, directory);
                    prepareUpnpSubs(video, source, directory, files);
                    advertised = fetchAdvertisedSubs(video, source, directory, files);
                }
                if (advertised) {
                    // The server told us where the subtitles are, no need to guess.
                } else if (UriUtils.isWebUri(source)) {
                    cache.fetchHttp(source, directory, files);
                } else if (!"upnp".equals(source.getScheme()) && UriUtils.isImplementedByFileCore(source)) {
                    prefetchFiles(source, directory, files, !external);
                }
            } catch (Exception e) {
                log.warn("Subtitle prefetch failed ({})", e.getClass().getSimpleName());
            } finally {
                mHandler.removeCallbacks(complete);
                mHandler.post(complete);
            }
        }, "SubtitleFetch").start();
    }

    // Servers such as minidlna name streams with a number and can give it to another
    // video after a rescan. These copies are made again below for the current video.
    private void removeStaleUpnpSubs(Uri video, Uri source, File directory) {
        String stem = stripExtension(source);
        if (!VideoUtils.isSafeFileName(stem) || stem.equals(stripExtension(video))) return;
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            String name = entry.getName();
            if (!name.startsWith(stem + ".")
                    || !VideoUtils.getSubtitleExtensions().contains(MimeUtils.getExtension(name))) continue;
            String base = stripExtensionFromName(name);
            if (base.equals(stem) || (base.startsWith(stem + ".")
                    && NUMBERED_COPY.matcher(base.substring(stem.length() + 1)).matches())) entry.delete();
        }
    }

    private boolean fetchAdvertisedSubs(Uri video, Uri source, File directory, List<String> files) {
        String stem = stripExtension(source);
        if (cache.isCancelled() || !VideoUtils.isSafeFileName(stem)) return false;
        try {
            return cache.fetchAdvertised(findAdvertisedSubs(video, source), stem, directory, files);
        } catch (Exception e) {
            // The server may be gone or not discovered yet, guessing can still work.
            log.warn("UPnP subtitle lookup failed ({})", e.getClass().getSimpleName());
            return false;
        }
    }

    // Overridden in tests, which have no UPnP server.
    Map<String, String> findAdvertisedSubs(Uri video, Uri source) throws Exception {
        return UpnpFile2.findSubtitles(video, source);
    }

    private void prepareUpnpSubs(Uri video, Uri source, File directory, List<String> files) {
        String from = stripExtension(video);
        String to = stripExtension(source);
        if (!VideoUtils.isSafeFileName(to) || !VideoUtils.isSafeFileName(from)) return;
        File[] entries = directory.listFiles();
        if (entries == null) return;
        for (File entry : entries) {
            if (cache.isCancelled()) return;
            String name = entry.getName();
            // Preserve the full label when the server assigns a numeric stream name.
            if (entry.isFile() && FileUtils.matchesSubtitleStem(name, from)
                    && VideoUtils.getSubtitleExtensions().contains(MimeUtils.getExtension(name))) {
                if (to.equals(from)) {
                    files.add(entry.getPath());
                    continue;
                }
                File target = new File(directory, to + name.substring(from.length()));
                try {
                    cache.save(target, new FileInputStream(entry), entry.length(), Long.MAX_VALUE);
                    files.add(target.getPath());
                } catch (IOException e) {
                    log.warn("Could not prepare UPnP subtitle ({})", e.getClass().getSimpleName());
                }
            }
        }
    }

    static Map<String, MetaFile2> cacheTargets(String stem, List<MetaFile2> subs) {
        Map<String, MetaFile2> targets = new LinkedHashMap<>();
        for (MetaFile2 sub : subs) {
            String name = sub.getName();
            if (!VideoUtils.isSafeFileName(name)) continue;
            boolean named = FileUtils.matchesSubtitleStem(name, stem);
            String target = named ? name : stem + "." + name;
            // Prefer a named subtitle over Subs/en.srt when both map to the same file.
            if (named || !targets.containsKey(target)) targets.put(target, sub);
        }
        return targets;
    }

    // AVOS identifies an existing external track by path. Let a replacement
    // finish before the initial scan when we already have a copy of that name.
    public static boolean hasCachedSidecar(Context context, Uri source) {
        String stem = stripExtension(source);
        if (!VideoUtils.isSafeFileName(stem)) return false;
        String[] names;
        try {
            names = MediaUtils.getSubsDir(context).list();
        } catch (SecurityException unavailable) {
            return true;
        }
        if (names == null) return true;
        for (String name : names) {
            if (FileUtils.matchesSubtitleStem(name, stem)
                    && VideoUtils.getSubtitleExtensions().contains(MimeUtils.getExtension(name))) return true;
        }
        return false;
    }

    void prefetchFiles(Uri video, File directory, List<String> files, boolean playback) throws Exception {
        String stem = stripExtension(video);
        if (!VideoUtils.isSafeFileName(stem)) return;
        // AVOS already scans filesystem siblings. Providers and network shares need a local copy.
        boolean filesystem = video.getScheme() == null || "file".equalsIgnoreCase(video.getScheme());
        if (cache.isCancelled()) return;
        List<MetaFile2> subs = playback ? takeListing(video) : null;
        if (cache.isCancelled()) return;
        boolean reused = subs != null;
        if (!reused) subs = filesystem ? getSubtitleListExcludingFirstLevelSubs(video) : getSubtitleList(video);
        Map<String, MetaFile2> targets = cacheTargets(stem, subs);
        // Remove stale episode-prefixed copies left by older versions. Do not remove
        // a current candidate before its replacement has been copied successfully.
        if (cache.isCancelled()) return;
        File[] cached = directory.listFiles();
        MediaUtils.trimSubtitleCache(cached);
        if (cached != null) {
            for (File entry : cached) {
                if (cache.isCancelled()) return;
                String name = entry.getName();
                if (name.startsWith(stem + ".") && !targets.containsKey(name)
                        && VideoUtils.getSubtitleExtensions().contains(MimeUtils.getExtension(name))
                        && !isCachedSubtitle(name, stem) && entry.delete()) removedSidecar = true;
            }
        }
        if (!copyTargets(targets, directory, files) && reused && !cache.isCancelled()) {
            // A sidecar may have been replaced or renamed since opening details.
            copyTargets(cacheTargets(stem, getSubtitleList(video)), directory, files);
        }
    }

    private boolean copyTargets(Map<String, MetaFile2> targets, File directory, List<String> files) {
        boolean complete = true;
        for (Map.Entry<String, MetaFile2> item : targets.entrySet()) {
            if (cache.isCancelled()) return false;
            MetaFile2 sub = item.getValue();
            File target = new File(directory, item.getKey());
            if (files.contains(target.getPath())) continue;
            try {
                long expected = sub.length();
                cache.save(target, FileEditorFactory.getFileEditorForUrl(sub.getUri(), mContext).getInputStream(),
                        expected, Long.MAX_VALUE);
                files.add(target.getPath());
                Intent intent = new Intent(ArchosMediaIntent.ACTION_VIDEO_SCANNER_METADATA_UPDATE, Uri.fromFile(target));
                intent.setPackage(mContext.getPackageName());
                mContext.sendBroadcast(intent);
            } catch (Exception e) {
                // One missing or unreadable language must not hide the rest of the batch.
                complete = false;
                log.warn("Could not cache subtitle ({})", e.getClass().getSimpleName());
            }
        }
        return complete;
    }

    private static String stripExtension(Uri video) {
        String httpName = VideoUtils.httpVideoName(video);
        return stripExtensionFromName(httpName != null ? httpName : getName(video));
    }

    /**
     * returns a list of metafiles detected as subs in the same directory as the video
     * @param video
     * @return
     * @throws SftpException
     * @throws AuthenticationException
     * @throws JSchException
     * @throws IOException
     */
    public static List<MetaFile2> getSubtitleList(Uri video) throws SftpException, AuthenticationException, JSchException, IOException {
        if (log.isDebugEnabled()) log.debug("getSubtitleList");
        return getSubtitleList(video, false);
    }

    public static List<MetaFile2> getSubtitleListExcludingFirstLevelSubs(Uri video) throws SftpException, AuthenticationException, JSchException, IOException {
        if (log.isDebugEnabled()) log.debug("getSubtitleListExcludingFirstLevelSubs");
        // AVOS scans the video's directory. Decide by traversal depth: the player can
        // supply a bare path while the local file lister returns file:// URIs.
        SubtitleScan scan = new SubtitleScan(video);
        return scan.findSubtitles(scan.listDirectory(FileUtils.getParentUrl(video)), stripExtension(video), false, false);
    }

    public static List<MetaFile2> getSubtitleList(Uri video, boolean addAllSubs) throws SftpException, AuthenticationException, JSchException, IOException {
        final Uri parentUri = FileUtils.getParentUrl(video);
        SubtitleScan scan = new SubtitleScan(video);
        return scan.findSubtitles(scan.listDirectory(parentUri), stripExtension(video), addAllSubs, true);
    }

    // Build the display names only when a Subs folder needs language-only fallback.
    private static final class LanguageNames {
        static final Set<String> names = new HashSet<>();
        static {
            Collections.addAll(names, "brazilian.por", "latin american.spa", "simplified.chi", "traditional.chi");
            for (String code : Locale.getISOLanguages()) {
                Locale locale = Locale.forLanguageTag(code);
                names.add(locale.getDisplayLanguage(Locale.ENGLISH).toLowerCase(Locale.ROOT));
                names.add(locale.getDisplayLanguage(locale).toLowerCase(Locale.ROOT));
            }
        }
    }

    private static final Pattern TRACK_NUMBER = Pattern.compile("^[0-9]+[._ -]+");
    private static final Pattern NUMBERED_COPY = Pattern.compile("[0-9]+");

    private static boolean languageOnly(String name) {
        String label = stripExtensionFromName(name).toLowerCase(Locale.ROOT);
        // Rips often number the languages, e.g. 2_English.srt.
        label = TRACK_NUMBER.matcher(label).replaceFirst("");
        if (VideoUtils.isSubtitleLabel(label) || LanguageNames.names.contains(label)) return true;
        // Allow a language name followed by a region or track tags such as English SDH.
        int region = label.indexOf(" (");
        if (region > 0 && label.endsWith(")") && LanguageNames.names.contains(label.substring(0, region))) {
            return true;
        }
        for (int i = label.length() - 1; i > 0; i--) {
            if ((label.charAt(i) == '.' || label.charAt(i) == ' ')
                    && LanguageNames.names.contains(label.substring(0, i))
                    && VideoUtils.isSubtitleLabel(label.substring(i + 1))) return true;
        }
        return false;
    }

    // Cache entries can also come from the subtitle wizard (Movie.1.srt) or a
    // language-only file. This broader rule must never authorize source deletion.
    private static boolean isCachedSubtitle(String name, String stem) {
        if (VideoUtils.isAssociatedSubtitle(name, stem)) return true;
        if (stem == null || stem.isEmpty() || !name.startsWith(stem + ".")
                || !VideoUtils.getSubtitleExtensions().contains(MimeUtils.getExtension(name))) return false;
        String suffix = name.substring(stem.length() + 1);
        return NUMBERED_COPY.matcher(stripExtensionFromName(suffix)).matches() || languageOnly(suffix);
    }

    // Hand off one details scan to playback. Keep raw matches (including
    // VobSub .idx files) separate from the UI list and from local AVOS metadata.
    private static final long LISTING_TTL_MS = 30_000;
    private static final long EMPTY_LISTING_TTL_MS = 5_000;
    private static final long LISTING_WAIT_MS = 200;
    private static final AtomicReference<SubtitleScan> recentListing = new AtomicReference<>();

    private static void discardListing(Uri video) {
        SubtitleScan scan = recentListing.get();
        if (scan != null && video.equals(scan.video) && recentListing.compareAndSet(scan, null)) {
            scan.ready.countDown();
        }
    }

    private static List<MetaFile2> takeListing(Uri video) {
        SubtitleScan scan = recentListing.get();
        if (scan == null || !video.equals(scan.video)) return null;
        // Only the subtitle worker waits. A slow server must not hold up a fresh
        // lookup indefinitely or change PlayerService's playback deadline.
        boolean ready;
        try {
            ready = scan.ready.await(LISTING_WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        }
        // Invalidation or a newer details request may have won while we waited.
        // Consume a timed-out scan too so its late result cannot be reused.
        if (!recentListing.compareAndSet(scan, null) || !ready) return null;
        List<MetaFile2> files = scan.matches;
        if (files == null) return null;
        long lifetimeMs = files.isEmpty() ? EMPTY_LISTING_TTL_MS : LISTING_TTL_MS;
        return SystemClock.elapsedRealtime() - scan.startedMs < lifetimeMs ? files : null;
    }

    private static final class SubtitleScan {
        final Uri video;
        final long startedMs = SystemClock.elapsedRealtime();
        boolean complete = true;
        final CountDownLatch ready = new CountDownLatch(1);
        List<MetaFile2> matches;

        SubtitleScan(Uri video) {
            this.video = video;
        }

        private List<MetaFile2> listDirectory(Uri parent) {
            if (parent == null) {
                complete = false;
                return Collections.emptyList();
            }
            try {
                List<MetaFile2> entries = RawListerFactoryWithUpnp.getRawListerForUrl(parent).getFileList();
                if (entries != null) return entries;
            } catch (IOException | AuthenticationException | SftpException | JSchException e) {
                log.warn("Subtitle listing failed ({})", e.getClass().getSimpleName());
            }
            complete = false;
            return Collections.emptyList();
        }

        private List<MetaFile2> findSubtitles(List<MetaFile2> entries, String stem, boolean manual, boolean includeFilesHere) {
            List<MetaFile2> files = new ArrayList<>();
            for (MetaFile2 item : entries) {
                String name = item.getName();
                if (!VideoUtils.isSafeFileName(name)) continue;
                if (item.isDirectory()) {
                    String lower = name.toLowerCase(Locale.ROOT);
                    if (!lower.equals("subs") && !lower.equals("sub")
                            && !lower.equals("subtitles") && !lower.equals("subtitle")) continue;
                    List<MetaFile2> nested = findSubtitles(listDirectory(item.getUri()), stem, true, true);
                    if (manual) {
                        files.addAll(nested);
                    } else {
                        int before = files.size();
                        for (MetaFile2 sub : nested) {
                            if (FileUtils.matchesSubtitleStem(sub.getName(), stem)) files.add(sub);
                        }
                        if (files.size() == before) {
                            for (MetaFile2 sub : nested) {
                                if (languageOnly(sub.getName())) files.add(sub);
                            }
                        }
                    }
                } else if (includeFilesHere && (manual || FileUtils.matchesSubtitleStem(name, stem))
                        && VideoUtils.getSubtitleExtensions().contains(item.getExtension())) {
                    files.add(item);
                }
            }
            return files;
        }
    }

    private static void addCachedSubtitles(List<MetaFile2> result, List<MetaFile2> cache,
                                            List<MetaFile2> siblings, String stem) {
        if (!VideoUtils.isSafeFileName(stem)) return;
        for (MetaFile2 file : cache) {
            if (file.isFile() && isCachedSubtitle(file.getName(), stem)) result.add(file);
        }
        // Older versions wrote form-encoded names. Only consult them as a last
        // resort and never take My+Film's tracks when that literal sibling exists.
        if (!result.isEmpty()) return;
        String legacy;
        try {
            legacy = URLEncoder.encode(stem, "UTF-8");
        } catch (java.io.UnsupportedEncodingException impossible) {
            throw new AssertionError(impossible);
        }
        if (stem.equals(legacy)) return;
        for (MetaFile2 item : siblings) {
            if (legacy.equals(stripExtensionFromName(item.getName()))
                    || FileUtils.matchesSubtitleStem(item.getName(), legacy)) return;
        }
        for (MetaFile2 file : cache) {
            if (file.isFile() && isCachedSubtitle(file.getName(), legacy)) result.add(file);
        }
    }

    /**
     * returns a list of subtitles of the video's directory and of AVP subs directory
     * Only used on leanback, needs to be ported to legacy UI
     * @param video
     * @return
     */
    public List<SubtitleFile> listLocalAndRemotesSubtitles(Uri video, boolean addCache) {
        return listLocalAndRemotesSubtitles(video, false, false, addCache);
    }

    public List<SubtitleFile> listLocalAndRemotesSubtitles(Uri video, boolean addAllSubs, boolean includeIdx, boolean addCache) {
        if (log.isDebugEnabled()) log.debug("listLocalAndRemotesSubtitles: {} addAllSubs={} includeIdx={} addCache={}", video, addAllSubs, includeIdx, addCache);
        List<MetaFile2> allFiles = new ArrayList<MetaFile2>();
        List<SubtitleFile> subList = new LinkedList<SubtitleFile>();

        String stem = stripExtension(video);
        SubtitleScan scan = new SubtitleScan(video);
        boolean remoteDetails = addCache && !addAllSubs && !includeIdx && UriUtils.isImplementedByFileCore(video)
                && !FileUtils.isLocal(video) && !"upnp".equals(video.getScheme());
        if (remoteDetails) recentListing.set(scan);
        List<MetaFile2> siblings;
        List<MetaFile2> matches;
        try {
            siblings = UriUtils.isImplementedByFileCore(video)
                    ? scan.listDirectory(FileUtils.getParentUrl(video)) : Collections.emptyList();
            matches = scan.findSubtitles(siblings, stem, addAllSubs, true);
            if (remoteDetails && scan.complete && !Thread.currentThread().isInterrupted()) {
                scan.matches = matches;
            }
        } finally {
            // Playback only needs the remote entries, before local cache and UI processing.
            if (remoteDetails) scan.ready.countDown();
        }
        allFiles.addAll(matches);
        if (addCache) {
            List<MetaFile2> cached = scan.listDirectory(Uri.fromFile(MediaUtils.getSubsDir(mContext)));
            if (addAllSubs) allFiles.addAll(cached);
            else addCachedSubtitles(allFiles, cached, siblings, stem);
        }

        final List<String> SubtitleExtensions = VideoUtils.getSubtitleExtensions();

        for (MetaFile2 file : allFiles) {
            // Check file starting with same name
            try {

                // Check if it is a subtitles file
                final String fileExtension = file.getExtension();
                if (fileExtension != null) {
                    String subtitleName = null;
                    String subtitleFileName = null;
                    if (SubtitleExtensions.contains(fileExtension.toLowerCase(Locale.US))&&(!fileExtension.toLowerCase(Locale.US).equals("idx") || includeIdx)) {
                        subtitleFileName = stripExtensionFromName(getName(file.getName()));
                        subtitleName = getSubLanguageFromSubPathAndVideoPath(mContext, file.getUri().getPath(), video.getPath());
                        if (subtitleFileName.equals(subtitleName)) {
                            String defaultFormatName = fileExtension != null ? fileExtension.toUpperCase(Locale.US) : "SRT";
                            subtitleName = defaultFormatName;
                        }
                        subList.add(new SubtitleFile(file, subtitleName));
                        if (log.isTraceEnabled()) log.trace("listLocalAndRemotesSubtitles: add external {} ({})", file.getUri().toString(), subtitleName);
                    }
                }
            } catch (Exception e) {
            }
        }
        // Remove duplicates due to the fact that the remote subtitles may have already been downloaded to the tmp folder
        List<SubtitleFile> subListUnique = new LinkedList<SubtitleFile>();
        listOfLocalSubs = new LinkedList<String>();
        for (SubtitleFile f : subList) {
            // this test checks if the file is already in the list via fileSize and fleName (it captures Subs/en.srt then it is renamed in privatePrefetchSub to videoName.en.srt)
            // refer to equal() method for this
            if (!subListUnique.contains(f)) {
                if (log.isDebugEnabled()) log.debug("listLocalAndRemotesSubtitles: adding only unique {} ({})", f.mFile.getUri().toString(), f.mName);
                subListUnique.add(f);
                if (FileUtils.isLocal(f.mFile.getUri())) listOfLocalSubs.add(f.mFile.getUri().getPath());
            } else {
                if (log.isDebugEnabled()) log.debug("listLocalAndRemotesSubtitles: skipping duplicate {} ({})", f.mFile.getUri().toString(), f.mName);
            }
        }

        return subListUnique;
    }

    public static String getLanguage3(String basename) {
        // extract the 2 or 3 letters language code in a string located at after the start of the string or character "_" or "." or "]" till the end of the string or till a closing ".HI"
        // for some reason, some yts subtitles have a .HI at the end of the filename, and apparently this is not for Hindi but Hearing Impaired, note that they are preceded by SDH for Deaf and hard of Hearing
        Pattern pattern = Pattern.compile("(?:^|" + SEP + ")(" + COUNTRYCODE + ")(?:" + SEP + HI + "|$)");
        Matcher matcher = pattern.matcher(basename);
        if (matcher.find()) {
            return matcher.group(1);
        } else {
            return null;
        }
    }

    // exclude parenthesis and brackets not to match mx (HI) in Rebel.Moon.-.Part.Two.The.Scargiver.2024.1080p.WEBRip.x265.10bit.AAC5.1-[YTS.MX].SDH.eng.HI.srt
    private static final String SEP = "[\\p{Punct}&&[^\\[\\]()\\s]]++";
    private static final String COUNTRYCODE = "[a-zA-Z]{2,3}";
    private static final String HI = "(HI|SDH)";

    public static String convertYTSSubNamingExceptions(String name) {
        String lowercaseName = name.toLowerCase(Locale.ROOT);
        if (lowercaseName.endsWith("simplified.chi") || lowercaseName.endsWith("zh-cn")) {
            return "s_chinese_simplified";
        } else if (lowercaseName.endsWith("traditional.chi") || lowercaseName.endsWith("zh-tw")) {
            return "s_traditional_chinese";
        } else if (lowercaseName.endsWith("brazilian.por") || lowercaseName.endsWith("pt-br")) {
            return "s_brazilian";
        } else if (lowercaseName.endsWith("pt-pt")) {
            return "pt";
        } else if (lowercaseName.endsWith("latin american.spa")) {
            return "s_spanish_la";
        } else if (lowercaseName.endsWith("english")) {
            return "eng";
        } else {
            return name;
        }
    }

    public static boolean isSamiTrack(VideoMetadata.SubtitleTrack track) {
        if (!track.isExternal || track.path == null) return false;
        String path = track.path.toLowerCase(Locale.ROOT);
        return path.endsWith(".smi") || path.endsWith(".sami");
    }

    /** A multilingual sidecar supplies its own language for each track. */
    public static String getExternalTrackLanguage(Context context, VideoMetadata.SubtitleTrack track, String videoPath) {
        if (isSamiTrack(track) && track.language != null && !track.language.isEmpty()) {
            String base = Locale.forLanguageTag(track.language.replace('_', '-')).getLanguage();
            if (!base.isEmpty()) return base;
        }
        return getSubLanguageFromSubPathAndVideoPath(context, track.path, videoPath);
    }

    public static String getSubLanguageFromSubPathAndVideoPath(Context context, String subPath, String videoPath) {
        String subFilenameWithoutExtension = stripExtensionFromName(getName(subPath));
        String videoFilenameWithoutExtension = stripExtensionFromName(getName(videoPath));
        // subtitles downloaded from a link are named after the link, not after the video
        if (subFilenameWithoutExtension.startsWith(SubtitleLink.PREFIX)) {
            int dot = subFilenameWithoutExtension.indexOf('.');
            videoFilenameWithoutExtension = dot < 0 ? subFilenameWithoutExtension
                    : subFilenameWithoutExtension.substring(0, dot);
            String number = dot < 0 ? "" : subFilenameWithoutExtension.substring(dot + 1);
            String extension = MimeUtils.getExtension(getName(subPath));
            if (extension != null && number.matches("\\d+")) {
                return extension.toUpperCase(Locale.US) + " " + number;
            }
        }
        if (subFilenameWithoutExtension.equals(videoFilenameWithoutExtension)) {
            String extension = MimeUtils.getExtension(getName(subPath));
            String formatName = extension != null ? extension.toUpperCase(Locale.US) : "SRT";
            if (log.isDebugEnabled()) log.debug("getSubLanguageFromSubPathAndVideoPath: video and sub have same name {} -> {}", subFilenameWithoutExtension, formatName);
            return formatName;
        }
        // subtract video name from sub name if they start the same (they should) but there could be Subs/en.srt too
        String lastPart = null;
        if (subFilenameWithoutExtension.startsWith(videoFilenameWithoutExtension + ".")) {
            lastPart = subFilenameWithoutExtension.substring(videoFilenameWithoutExtension.length() + 1);
        } else lastPart = subFilenameWithoutExtension;
        if (log.isDebugEnabled()) log.debug("getSubLanguageFromSubPathAndVideoPath: ({} - {})={}", subPath, videoPath, lastPart);
        // treat yts Simplified.chi.srt Traditional.chi.srt Latin American.spa.srt English.srt Brazilian.por.srt and reuse s_ special strings for this
        String lang = convertYTSSubNamingExceptions(lastPart);
        String subLanguageName = null;
        if (lastPart.equals(lang))
            // get 2 or 3 letter code for language
            lang = getLanguage3(lastPart);
        if (lang != null) {
            subLanguageName = getLanguageNameForLetterCode(context, lang);
            if (lang.equals(subLanguageName)) lang = null; // match was not a valid 2 or 3 letter code
        }
        if (lang != null) {
            // note that subLanguageName is already set to proper value
            // treat yts SDH and HI as hearing impaired e.g. SDH.eng.HI.srt: add it to the language name
            if (isSubtitleHearingImpaired(subFilenameWithoutExtension))
                subLanguageName = subLanguageName + " (HI)";
        } else { // subLanguageName is likely subFilenameWithoutExtension but cannot compare here because video filename not available
            subLanguageName = subFilenameWithoutExtension;
        }
        if (log.isDebugEnabled()) log.debug("getSubLanguageFromSubPathAndVideoPath: {} -> {}", subPath, subLanguageName);
        return subLanguageName;
    }

    public static boolean isSubtitleHearingImpaired(String basename) {
        // extract the 2 or 3 letters language code in a string located at after the start of the string or character "_" or "." or "]" till the end of the string or till a closing ".HI"
        // for some reason, some yts subtitles have a .HI at the end of the filename, and apparently this is not for Hindi but Hearing Impaired, note that they are preceded by SDH for Deaf and hard of Hearing
        Pattern pattern = Pattern.compile("(?:^|" + SEP + ")(" + COUNTRYCODE + ")" + SEP + HI + "$");
        Matcher matcher = pattern.matcher(basename);
        //log.debug("isSubtitleHearingImpaired: {} -> {}", basename, matcher.group(1));
        return matcher.find();
    }

}
