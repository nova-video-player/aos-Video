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

import android.os.Parcel;

import com.archos.medialib.IMediaPlayer;
import com.archos.medialib.MediaMetadata;

import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * {@link MediaMetadata} view of an {@link ExoMediaInfo}, laid out with the same keys the avos
 * backend uses so that VideoMetadata and the track menus work unchanged.
 *
 * Subtitle tracks are deliberately never advertised: the ExoPlayer backend is audio/video only and
 * subtitles belong to the avos subtitle engine. Advertising tracks nobody can render would give the
 * user menu entries that display nothing (AndroidMediaPlayer does the same).
 */
final class ExoMetadata extends MediaMetadata {

    private final Map<Integer, Object> mValues = new HashMap<>();

    ExoMetadata(ExoMediaInfo info) {
        mValues.put(IMediaPlayer.METADATA_KEY_PAUSE_AVAILABLE, info.pausable);
        mValues.put(IMediaPlayer.METADATA_KEY_SEEK_BACKWARD_AVAILABLE, info.seekable);
        mValues.put(IMediaPlayer.METADATA_KEY_SEEK_FORWARD_AVAILABLE, info.seekable);
        mValues.put(IMediaPlayer.METADATA_KEY_SEEK_AVAILABLE, info.seekable);
        if (info.durationMs > 0) mValues.put(IMediaPlayer.METADATA_KEY_DURATION, info.durationMs);

        ExoMediaInfo.VideoTrack video = info.video;
        mValues.put(IMediaPlayer.METADATA_KEY_NB_VIDEO_TRACK, video == null ? 0 : 1);
        if (info.videoWidth > 0) mValues.put(IMediaPlayer.METADATA_KEY_VIDEO_WIDTH, info.videoWidth);
        if (info.videoHeight > 0) mValues.put(IMediaPlayer.METADATA_KEY_VIDEO_HEIGHT, info.videoHeight);
        if (video != null) {
            int base = IMediaPlayer.METADATA_KEY_VIDEO_TRACK;
            mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FORMAT, video.format);
            mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_WIDTH, video.width);
            mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_HEIGHT, video.height);
            mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_BIT_RATE, video.bitRate);
            if (video.frameRate > 0f) {
                int[] fraction = ExoMediaInfo.frameRateFraction(video.frameRate);
                mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS, Math.round(video.frameRate));
                mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_RATE, fraction[0]);
                mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_FPS_SCALE, fraction[1]);
            }
            if (video.colorTrc != 0) mValues.put(base + IMediaPlayer.METADATA_KEY_VIDEO_TRACK_COLOR_TRC, video.colorTrc);
            // Deliberately not reported: VIDEO_TRACK_DECODER (Media3 does not say whether a
            // hardware or software codec was picked) and the DoVi-unsupported flag. Absent keys
            // are skipped by Player.handleMetadata(), so no spurious "software fallback" toast.
        }

        int audioCount = info.audio.size();
        mValues.put(IMediaPlayer.METADATA_KEY_NB_AUDIO_TRACK, audioCount);
        mValues.put(IMediaPlayer.METADATA_KEY_CURRENT_AUDIO_TRACK, info.selectedAudioIndex());
        for (int i = 0; i < audioCount; i++) {
            ExoMediaInfo.AudioTrack a = info.audio.get(i);
            int base = IMediaPlayer.METADATA_KEY_AUDIO_TRACK + i * IMediaPlayer.METADATA_KEY_AUDIO_TRACK_MAX;
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_NAME, a.name);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_FORMAT, a.format);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_BIT_RATE, a.bitRate);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_SAMPLE_RATE, a.sampleRate);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_CHANNELS, a.channels);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_VBR, false);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_SUPPORTED, a.supported);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_LANGUAGE, a.language);
            mValues.put(base + IMediaPlayer.METADATA_KEY_AUDIO_TRACK_DISPOSITION, a.disposition);
        }

        // Audio/video backend only: subtitles are rendered by the avos subtitle engine.
        mValues.put(IMediaPlayer.METADATA_KEY_NB_SUBTITLE_TRACK, 0);
        mValues.put(IMediaPlayer.METADATA_KEY_CURRENT_SUBTITLE_TRACK, -1);
    }

    @Override
    public boolean has(int metadataId) {
        return mValues.containsKey(metadataId);
    }

    @Override
    public Set<Integer> keySet() {
        return Collections.unmodifiableSet(mValues.keySet());
    }

    @Override
    public boolean parse(Parcel parcel) {
        return false; // never built from a parcel
    }

    @Override
    public String getString(int key) {
        Object o = mValues.get(key);
        return o instanceof String ? (String) o : null;
    }

    @Override
    public int getInt(int key) {
        Object o = mValues.get(key);
        return o instanceof Integer ? (Integer) o : 0;
    }

    @Override
    public boolean getBoolean(int key) {
        Object o = mValues.get(key);
        return o instanceof Boolean && (Boolean) o;
    }

    @Override
    public long getLong(int key) {
        Object o = mValues.get(key);
        if (o instanceof Long) return (Long) o;
        return o instanceof Integer ? (Integer) o : 0L;
    }

    @Override
    public double getDouble(int key) {
        Object o = mValues.get(key);
        return o instanceof Double ? (Double) o : 0d;
    }

    @Override
    public byte[] getByteArray(int key) {
        Object o = mValues.get(key);
        return o instanceof byte[] ? (byte[]) o : null;
    }

    @Override
    public Date getDate(int key) {
        Object o = mValues.get(key);
        return o instanceof Date ? (Date) o : null;
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof ExoMetadata && mValues.equals(((ExoMetadata) o).mValues);
    }

    @Override
    public int hashCode() {
        return mValues.hashCode();
    }

    @Override
    public String toString() {
        return "ExoMetadata" + mValues;
    }
}
