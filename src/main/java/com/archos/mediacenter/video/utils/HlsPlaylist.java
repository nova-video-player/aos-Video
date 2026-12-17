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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The qualities offered by an HLS master playlist. Kept free of Android classes so it can be
 * tested on the JVM.
 */
public final class HlsPlaylist {

    private static final String STREAM_INF = "#EXT-X-STREAM-INF:";
    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");
    private static final int MAX_VARIANTS = 50;

    public static final class Variant {
        /** In pixels, 0 when the playlist does not tell. */
        public final int height;
        /** The BANDWIDTH attribute, which the player engine also reads. */
        public final long bandwidth;
        /** The video codec, or null when the playlist does not tell. */
        public final String codec;

        Variant(int height, long bandwidth, String codec) {
            this.height = height;
            this.bandwidth = bandwidth;
            this.codec = codec;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Variant)) return false;
            Variant variant = (Variant) other;
            return height == variant.height && bandwidth == variant.bandwidth
                    && Objects.equals(codec, variant.codec);
        }

        @Override
        public int hashCode() {
            return Objects.hash(height, bandwidth, codec);
        }
    }

    private HlsPlaylist() {}

    /** @return whether the address or the type given with it name an HLS playlist */
    public static boolean looksLikeHls(String url, String mimeType) {
        if (mimeType != null && mimeType.toLowerCase(Locale.ROOT).endsWith("mpegurl")) return true;
        return url != null && url.toLowerCase(Locale.ROOT).contains(".m3u");
    }

    /**
     * @return the variants with a picture, the best first. Empty for anything but a master
     *         playlist.
     */
    public static List<Variant> parse(String playlist) {
        List<Variant> variants = new ArrayList<>();
        if (playlist == null) return variants;
        String text = playlist.startsWith("\uFEFF") ? playlist.substring(1) : playlist;
        if (!text.startsWith("#EXTM3U")) return variants;

        Variant pending = null;
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (line.startsWith(STREAM_INF)) {
                pending = variantOf(line.substring(STREAM_INF.length()));
            } else if (!line.isEmpty() && !line.startsWith("#")) {
                // the address of the variant described above; redundant copies are listed once
                if (pending != null && !variants.contains(pending)
                        && variants.size() < MAX_VARIANTS) {
                    variants.add(pending);
                }
                pending = null;
            }
        }
        return sorted(variants);
    }

    /** @return the variants, the best first (the list is sorted in place) */
    static List<Variant> sorted(List<Variant> variants) {
        Collections.sort(variants, (a, b) -> a.height != b.height
                ? Integer.compare(b.height, a.height) : Long.compare(b.bandwidth, a.bandwidth));
        return variants;
    }

    /** @return the text to show for each variant */
    public static List<String> labels(List<Variant> variants) {
        boolean severalCodecs = false;
        for (Variant variant : variants) {
            severalCodecs |= !Objects.equals(variant.codec, variants.get(0).codec);
        }
        List<String> labels = new ArrayList<>(variants.size());
        for (Variant variant : variants) {
            int sameHeight = 0;
            for (Variant other : variants) {
                if (other.height == variant.height
                        && (!severalCodecs || Objects.equals(other.codec, variant.codec))) {
                    sameHeight++;
                }
            }
            String label = variant.height > 0 ? variant.height + "p" : bitrate(variant.bandwidth);
            if (severalCodecs && variant.codec != null) label += " " + variant.codec;
            if (variant.height > 0 && sameHeight > 1) label += " · " + bitrate(variant.bandwidth);
            labels.add(label);
        }
        return labels;
    }

    private static String bitrate(long bandwidth) {
        return bandwidth >= 1000000
                ? String.format(Locale.ROOT, "%.1f Mbps", bandwidth / 1000000.0)
                : Math.round(bandwidth / 1000.0) + " kbps";
    }

    /** @return the variant, or null when it has no picture or no usable bandwidth */
    private static Variant variantOf(String attributes) {
        long bandwidth = 0;
        int height = 0;
        String codecs = null;
        Matcher matcher = ATTRIBUTE.matcher(attributes);
        while (matcher.find()) {
            String value = matcher.group(2).replace("\"", "").trim();
            switch (matcher.group(1)) {
                case "BANDWIDTH":
                    bandwidth = number(value);
                    break;
                case "RESOLUTION":
                    height = (int) Math.min(number(value.substring(value.indexOf('x') + 1)),
                            Integer.MAX_VALUE);
                    break;
                case "CODECS":
                    codecs = value;
                    break;
            }
        }
        String codec = videoCodec(codecs);
        // without picture size, only a codec list can tell that a variant is audio only
        if (bandwidth <= 0 || (height == 0 && codecs != null && codec == null)) return null;
        return new Variant(height, bandwidth, codec);
    }

    private static String videoCodec(String codecs) {
        if (codecs == null) return null;
        for (String codec : codecs.split(",")) {
            String name = codec.trim().toLowerCase(Locale.ROOT);
            if (name.startsWith("avc")) return "H.264";
            if (name.startsWith("hvc") || name.startsWith("hev")) return "HEVC";
            if (name.startsWith("dvh")) return "Dolby Vision";
            if (name.startsWith("av01")) return "AV1";
            if (name.startsWith("vp09")) return "VP9";
        }
        return null;
    }

    private static long number(String value) {
        try {
            return Math.max(Long.parseLong(value), 0);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
