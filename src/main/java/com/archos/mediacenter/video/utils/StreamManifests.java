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

import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

import java.io.StringReader;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The video qualities offered by a DASH (MPD) or Smooth Streaming manifest, chosen by the same
 * rules as the player engine: H.264 or HEVC video, not encrypted. Kept free of Android classes so
 * it can be tested on the JVM.
 */
public final class StreamManifests {

    private static final int MAX_VARIANTS = 50;

    private StreamManifests() {}

    /** @return whether the address or the type given with it name a DASH or Smooth Streaming manifest */
    public static boolean looksLikeManifest(String url, String mimeType) {
        if (mimeType != null && mimeType.toLowerCase(Locale.ROOT).equals("application/dash+xml")) {
            return true;
        }
        if (url == null) return false;
        String path = url.toLowerCase(Locale.ROOT);
        int end = path.length();
        for (char stop : new char[] {'?', '#'}) {
            int at = path.indexOf(stop);
            if (at >= 0 && at < end) end = at;
        }
        path = path.substring(0, end);
        return path.endsWith(".mpd") || path.endsWith(".ism/manifest")
                || path.endsWith(".isml/manifest");
    }

    /**
     * @return the variants with a picture, the best first. Empty for anything but a manifest the
     *         engine can play with a choice of qualities.
     */
    public static List<HlsPlaylist.Variant> parse(String manifest) {
        List<HlsPlaylist.Variant> variants = new ArrayList<>();
        if (manifest == null || manifest.length() > 8 * 1024 * 1024) return variants;
        try {
            Document document = document(manifest);
            Element root = document.getDocumentElement();
            String name = local(root);
            if (name.equals("MPD")) {
                dash(root, variants);
            } else if (name.equals("SmoothStreamingMedia")) {
                smooth(root, variants);
            }
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return HlsPlaylist.sorted(variants);
    }

    private static Document document(String text) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        // a manifest has no use for DTDs, and they are how XML bombs are made
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
            // not every parser knows the feature, Android's does not read external entities
        }
        try {
            factory.setExpandEntityReferences(false);
        } catch (RuntimeException ignored) {
            // the same
        }
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(
                text.startsWith("\uFEFF") ? text.substring(1) : text)));
    }

    private static String local(Node node) {
        String name = node.getNodeName();
        int colon = name.indexOf(':');
        return colon >= 0 ? name.substring(colon + 1) : name;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> found = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            if (node instanceof Element && local(node).equals(name)) found.add((Element) node);
        }
        return found;
    }

    private static long number(String value) {
        try {
            return value == null ? 0 : Math.max(Long.parseLong(value.trim()), 0);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 1 for H.264, 2 for HEVC, 0 for what the codec string does not tell, -1 for the rest. */
    private static int family(String codecs) {
        if (codecs == null) return 0;
        String lower = codecs.toLowerCase(Locale.ROOT);
        if (lower.contains("avc1") || lower.contains("avc3")) return 1;
        if (lower.contains("hvc1") || lower.contains("hev1")) return 2;
        return -1;
    }

    private static String codecName(int family) {
        return family == 1 ? "H.264" : family == 2 ? "HEVC" : null;
    }

    // ---------------------------------------------------------------- DASH

    private static void dash(Element mpd, List<HlsPlaylist.Variant> out) {
        List<Element> periods = children(mpd, "Period");
        // the engine plays one period
        if (periods.size() != 1) return;
        Element best = null;
        int bestScore = -1;
        for (Element set : children(periods.get(0), "AdaptationSet")) {
            List<Element> reps = children(set, "Representation");
            if (reps.isEmpty() || !isVideo(set, reps.get(0))) continue;
            if (!children(set, "ContentProtection").isEmpty()) return;
            for (Element rep : reps) {
                if (!children(rep, "ContentProtection").isEmpty()) return;
            }
            String mime = attribute(set, reps.get(0), "mimeType");
            if (mime != null && !mime.equals("video/mp4")) continue;
            int score = family(attribute(set, reps.get(0), "codecs"));
            score = score == 1 ? 3 : score == 2 ? 2 : -1;
            if (score > bestScore) {
                bestScore = score;
                best = set;
            }
        }
        if (best == null) return;
        for (Element rep : children(best, "Representation")) {
            long bandwidth = number(rep.getAttribute("bandwidth"));
            int family = family(attribute(best, rep, "codecs"));
            if (bandwidth <= 0 || family < 0) continue;
            long height = number(rep.hasAttribute("height") ? rep.getAttribute("height")
                    : best.getAttribute("height").isEmpty() ? best.getAttribute("maxHeight")
                    : best.getAttribute("height"));
            add(out, new HlsPlaylist.Variant((int) Math.min(height, Integer.MAX_VALUE), bandwidth,
                    codecName(family)));
        }
    }

    private static boolean isVideo(Element set, Element rep) {
        String type = set.getAttribute("contentType");
        if (!type.isEmpty()) return type.equals("video");
        String mime = attribute(set, rep, "mimeType");
        return mime != null && mime.startsWith("video/");
    }

    private static String attribute(Element set, Element rep, String name) {
        if (rep.hasAttribute(name)) return rep.getAttribute(name);
        return set.hasAttribute(name) ? set.getAttribute(name) : null;
    }

    // ---------------------------------------------------------------- Smooth Streaming

    private static void smooth(Element media, List<HlsPlaylist.Variant> out) {
        if (!children(media, "Protection").isEmpty()) return;
        for (Element stream : children(media, "StreamIndex")) {
            if (!"video".equalsIgnoreCase(stream.getAttribute("Type"))) continue;
            for (Element level : children(stream, "QualityLevel")) {
                String fourcc = level.getAttribute("FourCC").toUpperCase(Locale.ROOT);
                long bandwidth = number(level.getAttribute("Bitrate"));
                if (bandwidth <= 0 || !(fourcc.equals("H264") || fourcc.equals("AVC1")
                        || fourcc.equals("X264") || fourcc.equals("DAVC"))) {
                    continue;
                }
                add(out, new HlsPlaylist.Variant(
                        (int) Math.min(number(level.getAttribute("MaxHeight")), Integer.MAX_VALUE),
                        bandwidth, "H.264"));
            }
            return;
        }
    }

    private static void add(List<HlsPlaylist.Variant> out, HlsPlaylist.Variant variant) {
        if (!out.contains(variant) && out.size() < MAX_VARIANTS) out.add(variant);
    }
}
