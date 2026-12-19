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
import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The subtitles an HLS master playlist (EXT-X-MEDIA of type SUBTITLES) or a DASH manifest
 * (a text set that is a single file) points to, as links for the subtitle files of the player.
 * Segmented subtitles of DASH (in the segments of the video) and TTML are not handled. Kept free
 * of Android classes so it can be tested on the JVM.
 */
public final class ManifestSubtitles {

    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");
    private static final int MAX_LINKS = 8;

    private ManifestSubtitles() {}

    /**
     * @param base the address of the playlist or manifest, to resolve the relative ones
     * @return the subtitles to offer, empty for anything else
     */
    public static List<SubtitleLink> parse(String text, String base) {
        List<SubtitleLink> links = new ArrayList<>();
        if (text == null || base == null || text.length() > 8 * 1024 * 1024) return links;
        String body = text.startsWith("\uFEFF") ? text.substring(1) : text;
        try {
            if (body.startsWith("#EXTM3U")) hls(body, base, links);
            else if (body.contains("<MPD")) dash(body, base, links);
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return links;
    }

    /** @return the address resolved against another, or null when it is not a web address */
    static String resolve(String base, String reference) {
        try {
            String url = URI.create(base).resolve(URI.create(reference.trim())).toString();
            return url.startsWith("http://") || url.startsWith("https://") ? url : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static void add(List<SubtitleLink> out, String url, String label) {
        if (url == null || out.size() >= MAX_LINKS) return;
        for (SubtitleLink link : out) if (link.url.equals(url)) return;
        out.add(new SubtitleLink(url, label));
    }

    /** A language tag such as pt-BR is known to the player by its first part. */
    private static String label(String language, String name) {
        if (language != null && !language.isEmpty()) {
            int dash = language.indexOf('-');
            return dash > 0 ? language.substring(0, dash) : language;
        }
        return name == null ? "" : name;
    }

    private static void hls(String text, String base, List<SubtitleLink> out) {
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("#EXT-X-MEDIA:")) continue;
            String type = null, name = "", language = "", uri = "";
            boolean forced = false;
            Matcher matcher = ATTRIBUTE.matcher(line.substring("#EXT-X-MEDIA:".length()));
            while (matcher.find()) {
                String value = matcher.group(2).replace("\"", "").trim();
                switch (matcher.group(1)) {
                    case "TYPE": type = value; break;
                    case "NAME": name = value; break;
                    case "LANGUAGE": language = value; break;
                    case "URI": uri = value; break;
                    case "FORCED": forced = "YES".equals(value); break;
                }
            }
            if ("SUBTITLES".equals(type) && !uri.isEmpty() && !forced) {
                add(out, resolve(base, uri), label(language, name));
            }
        }
    }

    private static final String[] FILES = {".vtt", ".srt", ".ass", ".ssa"};

    private static void dash(String text, String base, List<SubtitleLink> out) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
            // not every parser knows the feature
        }
        Element mpd = factory.newDocumentBuilder().parse(new InputSource(new StringReader(text)))
                .getDocumentElement();
        String mpdBase = baseOf(mpd, base);
        for (Element period : children(mpd, "Period")) {
            String periodBase = baseOf(period, mpdBase);
            for (Element set : children(period, "AdaptationSet")) {
                String setBase = baseOf(set, periodBase);
                for (Element rep : children(set, "Representation")) {
                    String mime = rep.hasAttribute("mimeType") ? rep.getAttribute("mimeType")
                            : set.getAttribute("mimeType");
                    boolean isText = "text".equals(set.getAttribute("contentType"))
                            || mime.startsWith("text/") || mime.startsWith("application/x-subrip");
                    if (!isText || !children(rep, "SegmentTemplate").isEmpty()
                            || !children(set, "SegmentTemplate").isEmpty()
                            || !children(rep, "SegmentList").isEmpty()
                            || children(rep, "BaseURL").isEmpty()) {
                        continue;
                    }
                    String url = baseOf(rep, setBase);
                    String lower = url == null ? "" : url.toLowerCase(Locale.ROOT);
                    int query = lower.indexOf('?');
                    if (query >= 0) lower = lower.substring(0, query);
                    for (String extension : FILES) {
                        if (lower.endsWith(extension)) {
                            List<Element> labels = children(set, "Label");
                            add(out, url, label(set.getAttribute("lang"),
                                    labels.isEmpty() ? "" : labels.get(0).getTextContent()));
                            break;
                        }
                    }
                    break;
                }
            }
        }
    }

    /** @return the address given by the BaseURL of an element, else the one it inherits */
    private static String baseOf(Element element, String inherited) {
        List<Element> bases = children(element, "BaseURL");
        if (bases.isEmpty() || inherited == null) return inherited;
        String resolved = resolve(inherited, bases.get(0).getTextContent());
        return resolved != null ? resolved : inherited;
    }

    private static List<Element> children(Element parent, String name) {
        List<Element> found = new ArrayList<>();
        NodeList nodes = parent.getChildNodes();
        for (int i = 0; i < nodes.getLength(); i++) {
            Node node = nodes.item(i);
            String tag = node.getNodeName();
            if (node instanceof Element && tag.substring(tag.indexOf(':') + 1).equals(name)) {
                found.add((Element) node);
            }
        }
        return found;
    }
}
