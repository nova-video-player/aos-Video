/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.archos.mediacenter.video.utils;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * The qualities and audio languages of an adaptive stream (HLS, DASH, Smooth Streaming), as the
 * player engine reports them with the track metadata. The engine reads the manifest, so what is
 * listed here is what it can play. Kept free of Android classes so it can be tested on the JVM.
 */
public final class StreamChoices {

    // keys and layout of public/avos_mp_metadata.h in aos-avos
    public static final int KEY_NB_QUALITY = 9003;
    public static final int KEY_NB_AUDIO = 9004;
    private static final int KEY_QUALITY = 40000;
    private static final int QUALITY_FIELDS = 4;
    private static final int QUALITY_HEIGHT = 1;
    private static final int QUALITY_BANDWIDTH = 2;
    private static final int QUALITY_CODEC = 3;
    private static final int KEY_AUDIO = 41000;
    private static final int AUDIO_FIELDS = 4;
    private static final int AUDIO_LANGUAGE = 0;
    private static final int AUDIO_NAME = 1;
    private static final int AUDIO_TRACK = 2;
    private static final int MAX_CHOICES = 24;

    /** The values of the metadata the engine sent. */
    public interface Metadata {
        boolean has(int key);
        int getInt(int key);
        String getString(int key);
    }

    public static final class Quality {
        /** In pixels, 0 when the manifest does not tell. */
        public final int height;
        /** The BANDWIDTH of the manifest, which the player engine also compares. */
        public final long bandwidth;
        /** The video codec, or null when the manifest does not tell. */
        public final String codec;

        Quality(int height, long bandwidth, String codec) {
            this.height = height;
            this.bandwidth = bandwidth;
            this.codec = codec;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Quality)) return false;
            Quality quality = (Quality) other;
            return height == quality.height && bandwidth == quality.bandwidth
                    && Objects.equals(codec, quality.codec);
        }

        @Override
        public int hashCode() {
            return Objects.hash(height, bandwidth, codec);
        }
    }

    public static final class Audio {
        /** The language tag, empty when not told. */
        public final String language;
        /** The text to show. */
        public final String label;
        /**
         * The number (from 1) to give the engine as extra_audio_track to play this one. It can
         * only be played by opening the stream again.
         */
        public final int track;

        Audio(String language, String label, int track) {
            this.language = language;
            this.label = label;
            this.track = track;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Audio && ((Audio) other).language.equals(language)
                    && ((Audio) other).label.equals(label) && ((Audio) other).track == track;
        }

        @Override
        public int hashCode() {
            return (language.hashCode() * 31 + label.hashCode()) * 31 + track;
        }
    }

    private StreamChoices() {}

    /**
     * @return the qualities, the best first, or null when the engine did not report any list
     *         (it only does while it reads the manifest itself)
     */
    public static List<Quality> qualities(Metadata data) {
        if (!data.has(KEY_NB_QUALITY)) return null;
        int count = Math.min(data.getInt(KEY_NB_QUALITY), MAX_CHOICES);
        List<Quality> qualities = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int key = KEY_QUALITY + i * QUALITY_FIELDS;
            if (!data.has(key + QUALITY_BANDWIDTH)) continue;
            qualities.add(new Quality(number(data, key + QUALITY_HEIGHT),
                    number(data, key + QUALITY_BANDWIDTH), codec(number(data, key + QUALITY_CODEC))));
        }
        return qualities;
    }

    /**
     * @return the audio the engine can only play by opening the stream again (another group or
     *         codec than the one played), or null as {@link #qualities}. The languages it plays
     *         with the video are ordinary audio tracks of the engine, switched while playing.
     */
    public static List<Audio> audio(Metadata data) {
        if (!data.has(KEY_NB_AUDIO)) return null;
        int count = Math.min(data.getInt(KEY_NB_AUDIO), MAX_CHOICES);
        List<Audio> audio = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            int key = KEY_AUDIO + i * AUDIO_FIELDS;
            String language = text(data, key + AUDIO_LANGUAGE);
            int track = data.has(key + AUDIO_TRACK) ? data.getInt(key + AUDIO_TRACK) : i + 1;
            audio.add(new Audio(language, audioLabel(text(data, key + AUDIO_NAME), language, i), track));
        }
        return audio;
    }

    /** @return the text to show for each quality */
    public static List<String> labels(List<Quality> qualities) {
        if (qualities.isEmpty()) return Collections.emptyList();
        boolean severalCodecs = false;
        for (Quality quality : qualities) {
            severalCodecs |= !Objects.equals(quality.codec, qualities.get(0).codec);
        }
        List<String> labels = new ArrayList<>(qualities.size());
        for (Quality quality : qualities) {
            int sameHeight = 0;
            for (Quality other : qualities) {
                if (other.height == quality.height
                        && (!severalCodecs || Objects.equals(other.codec, quality.codec))) {
                    sameHeight++;
                }
            }
            String label = quality.height > 0 ? quality.height + "p" : bitrate(quality.bandwidth);
            if (severalCodecs && quality.codec != null) label += " " + quality.codec;
            if (quality.height > 0 && sameHeight > 1) label += " · " + bitrate(quality.bandwidth);
            labels.add(label);
        }
        return labels;
    }

    private static String bitrate(long bandwidth) {
        return bandwidth >= 1000000
                ? String.format(Locale.ROOT, "%.1f Mbps", bandwidth / 1000000.0)
                : Math.round(bandwidth / 1000.0) + " kbps";
    }

    private static String codec(int family) {
        switch (family) {
            case 1: return "H.264";
            case 2: return "HEVC";
            default: return null;
        }
    }

    // The engine leaves out the strings that are empty and the media metadata throws when a key
    // is asked for that is not there: a language or a name of a track may well be missing.
    private static String text(Metadata data, int key) {
        if (!data.has(key)) return "";
        String text = data.getString(key);
        return text != null ? text : "";
    }

    private static int number(Metadata data, int key) {
        return data.has(key) ? data.getInt(key) : 0;
    }

    private static String audioLabel(String name, String language, int index) {
        String display = "";
        if (!language.isEmpty()) {
            display = Locale.forLanguageTag(language).getDisplayLanguage();
        }
        if (!name.isEmpty() && !name.equalsIgnoreCase(language)) {
            return !display.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(display.toLowerCase(Locale.ROOT))
                    && name.length() <= 3 ? name + " (" + display + ")" : name;
        }
        return !display.isEmpty() ? display : "#" + (index + 1);
    }
}
