// Copyright 2026 Pratik Patel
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

package com.archos.mediacenter.video.player.exo;

import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Plain-data description of what ExoPlayer found in a stream, plus the small conversions needed
 * to present it the way the avos backend does. No Android or Media3 classes here, on purpose:
 * {@link ExoMediaPlayer} copies what it needs out of Media3 on the player thread, and everything
 * else (metadata building, unit tests) works on this immutable snapshot from any thread.
 */
public final class ExoMediaInfo {

    /** avos/ffmpeg disposition bits, as consumed by VideoMetadata. */
    public static final int DISPOSITION_DEFAULT = 0x0001;
    public static final int DISPOSITION_FORCED = 0x0040;

    /** ffmpeg AVCOL_TRC_* values, as consumed by VideoMetadata.colorTrc. */
    public static final int COLOR_TRC_BT709 = 1;
    public static final int COLOR_TRC_SMPTE2084 = 16;
    public static final int COLOR_TRC_ARIB_STD_B67 = 18;

    public static final class AudioTrack {
        public final String name;
        public final String format;
        public final int bitRate;
        public final int sampleRate;
        public final String channels;
        public final String language;
        public final int disposition;
        public final boolean supported;
        public final boolean selected;

        public AudioTrack(String name, String format, int bitRate, int sampleRate, String channels,
                          String language, int disposition, boolean supported, boolean selected) {
            this.name = name == null ? "" : name;
            this.format = format == null ? "" : format;
            this.bitRate = Math.max(bitRate, 0);
            this.sampleRate = Math.max(sampleRate, 0);
            this.channels = channels == null ? "" : channels;
            this.language = language == null ? "" : language;
            this.disposition = disposition;
            this.supported = supported;
            this.selected = selected;
        }
    }

    public static final class VideoTrack {
        public final String format;
        public final int width;
        public final int height;
        public final int bitRate;
        public final float frameRate;
        /** One of the COLOR_TRC_* values, or 0 when unknown. */
        public final int colorTrc;

        public VideoTrack(String format, int width, int height, int bitRate, float frameRate, int colorTrc) {
            this.format = format == null ? "" : format;
            this.width = Math.max(width, 0);
            this.height = Math.max(height, 0);
            this.bitRate = Math.max(bitRate, 0);
            this.frameRate = frameRate > 0 ? frameRate : 0f;
            this.colorTrc = colorTrc;
        }
    }

    public static final ExoMediaInfo EMPTY = new ExoMediaInfo(0, 0, 0, null,
            Collections.<AudioTrack>emptyList(), true, true);

    public final int durationMs;
    public final int videoWidth;
    public final int videoHeight;
    /** Null when the stream has no (playable) video. */
    public final VideoTrack video;
    public final List<AudioTrack> audio;
    public final boolean seekable;
    public final boolean pausable;

    public ExoMediaInfo(int durationMs, int videoWidth, int videoHeight, VideoTrack video,
                        List<AudioTrack> audio, boolean seekable, boolean pausable) {
        this.durationMs = Math.max(durationMs, 0);
        this.videoWidth = Math.max(videoWidth, 0);
        this.videoHeight = Math.max(videoHeight, 0);
        this.video = video;
        this.audio = audio == null ? Collections.<AudioTrack>emptyList() : Collections.unmodifiableList(audio);
        this.seekable = seekable;
        this.pausable = pausable;
    }

    /** Index in {@link #audio} of the track being played, or -1 when none is selected. */
    public int selectedAudioIndex() {
        for (int i = 0; i < audio.size(); i++) {
            if (audio.get(i).selected) return i;
        }
        return -1;
    }

    // ------------------------------------------------------------------ conversions

    /** Short human readable codec name from a MIME type, similar to what avos reports. */
    public static String codecName(String mime) {
        if (mime == null) return "";
        switch (mime.toLowerCase(Locale.ROOT)) {
            // video
            case "video/avc": return "H.264";
            case "video/hevc": return "HEVC";
            case "video/dolby-vision": return "Dolby Vision";
            case "video/av01": return "AV1";
            case "video/x-vnd.on2.vp9": return "VP9";
            case "video/x-vnd.on2.vp8": return "VP8";
            case "video/mp4v-es": return "MPEG-4";
            case "video/mpeg2": return "MPEG-2";
            case "video/mpeg": return "MPEG-1";
            case "video/wvc1": return "VC-1";
            case "video/3gpp": return "H.263";
            // audio
            case "audio/ac3": return "AC3";
            case "audio/eac3": return "E-AC3";
            case "audio/eac3-joc": return "E-AC3 JOC";
            case "audio/ac4": return "AC4";
            case "audio/true-hd": return "TrueHD";
            case "audio/vnd.dts": return "DTS";
            case "audio/vnd.dts.hd": return "DTS-HD";
            case "audio/vnd.dts.hd;profile=lbr": return "DTS Express";
            case "audio/vnd.dts.uhd;profile=p2": return "DTS:X";
            case "audio/mp4a-latm": return "AAC";
            case "audio/mpeg": return "MP3";
            case "audio/mpeg-l2": return "MP2";
            case "audio/opus": return "Opus";
            case "audio/vorbis": return "Vorbis";
            case "audio/flac": return "FLAC";
            case "audio/raw": return "PCM";
            case "audio/alac": return "ALAC";
            default:
                int slash = mime.indexOf('/');
                return slash >= 0 && slash + 1 < mime.length() ? mime.substring(slash + 1).toUpperCase(Locale.ROOT) : mime;
        }
    }

    /** "2.0", "5.1", "7.1"... avos reports the layout, not just a channel count. */
    public static String channelLayout(int channelCount) {
        switch (channelCount) {
            case 1: return "1.0";
            case 2: return "2.0";
            case 3: return "2.1";
            case 4: return "4.0";
            case 5: return "5.0";
            case 6: return "5.1";
            case 7: return "6.1";
            case 8: return "7.1";
            default: return channelCount > 0 ? channelCount + "ch" : "";
        }
    }

    /**
     * Frame rate as {numerator, denominator}, snapping the NTSC family to the exact fractions
     * (23.976 -> 24000/1001 ...) so refresh-rate matching downstream sees the same values avos gives.
     */
    public static int[] frameRateFraction(float fps) {
        if (!(fps > 0f)) return new int[] {0, 1};
        float[] ntsc = {23.976f, 29.97f, 47.952f, 59.94f, 119.88f};
        int[] num = {24000, 30000, 48000, 60000, 120000};
        for (int i = 0; i < ntsc.length; i++) {
            if (Math.abs(fps - ntsc[i]) < 0.01f) return new int[] {num[i], 1001};
        }
        return new int[] {Math.round(fps * 1000f), 1000};
    }

    /**
     * Display aspect ratio of a decoded frame. Media3 reports the coded size, the pixel aspect
     * ratio, and a rotation that has NOT been applied by the decoder; 90/270 swaps the axes.
     * Returns 0 when the size is unknown.
     */
    public static double displayAspect(int width, int height, float pixelWidthHeightRatio, int unappliedRotationDegrees) {
        if (width <= 0 || height <= 0) return 0d;
        double par = pixelWidthHeightRatio > 0f ? pixelWidthHeightRatio : 1d;
        double aspect = (width * par) / height;
        int rot = ((unappliedRotationDegrees % 360) + 360) % 360;
        return (rot == 90 || rot == 270) ? 1d / aspect : aspect;
    }

    /** Buffered fraction as the 0..100 percentage IMediaPlayer.OnBufferingUpdateListener expects. */
    public static int clampPercent(int percent) {
        return Math.max(0, Math.min(100, percent));
    }
}
