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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

/**
 * The audio languages of an HLS master playlist (alternative renditions) or a DASH manifest. The
 * order and the grouping are those of the player engine, which counts the choice from 1 in the
 * extra_audio_track option. Kept free of Android classes so it can be tested on the JVM.
 */
public final class AudioTracks {

    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Z0-9-]+)=(\"[^\"]*\"|[^,]*)");
    private static final int MAX_TRACKS = 32;

    public static final class Track {
        /** The language tag, empty when not told. */
        public final String language;
        /** The text to show. */
        public final String label;

        Track(String language, String label) {
            this.language = language;
            this.label = label;
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof Track && ((Track) other).language.equals(language)
                    && ((Track) other).label.equals(label);
        }

        @Override
        public int hashCode() {
            return language.hashCode() * 31 + label.hashCode();
        }
    }

    private AudioTracks() {}

    /** @return the choices, empty when the stream is not a master playlist or manifest offering any */
    public static List<Track> parse(String text) {
        List<Track> tracks = new ArrayList<>();
        if (text == null || text.length() > 8 * 1024 * 1024) return tracks;
        String body = text.startsWith("\uFEFF") ? text.substring(1) : text;
        try {
            if (body.startsWith("#EXTM3U")) hls(body, tracks);
            else if (body.contains("<MPD")) dash(body, tracks);
        } catch (Exception e) {
            return new ArrayList<>();
        }
        return tracks;
    }

    private static void hls(String text, List<Track> out) {
        for (String raw : text.split("\n")) {
            String line = raw.trim();
            if (!line.startsWith("#EXT-X-MEDIA:")) continue;
            String type = null;
            String name = "";
            String language = "";
            boolean uri = false;
            Matcher matcher = ATTRIBUTE.matcher(line.substring("#EXT-X-MEDIA:".length()));
            while (matcher.find()) {
                String value = matcher.group(2).replace("\"", "").trim();
                switch (matcher.group(1)) {
                    case "TYPE": type = value; break;
                    case "NAME": name = value; break;
                    case "LANGUAGE": language = value; break;
                    case "URI": uri = !value.isEmpty(); break;
                }
            }
            // only the renditions of their own playlist are alternatives to choose from
            if (!"AUDIO".equals(type) || !uri) continue;
            add(out, language, label(name, language, out.size()));
        }
    }

    private static void dash(String text, List<Track> out) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(false);
        try {
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        } catch (Exception ignored) {
            // not every parser knows the feature
        }
        Document document = factory.newDocumentBuilder().parse(new InputSource(new StringReader(text)));
        Element mpd = document.getDocumentElement();
        List<Element> periods = children(mpd, "Period");
        if (periods.size() != 1) return;
        List<String> languages = new ArrayList<>();
        for (Element set : children(periods.get(0), "AdaptationSet")) {
            List<Element> reps = children(set, "Representation");
            if (reps.isEmpty() || !isAudio(set, reps.get(0))) continue;
            if (!children(set, "ContentProtection").isEmpty()) return;
            String language = set.getAttribute("lang");
            if (languages.contains(language)) continue;
            languages.add(language);
            String name = "";
            List<Element> labels = children(set, "Label");
            if (!labels.isEmpty()) name = labels.get(0).getTextContent().trim();
            add(out, language, label(name, language, out.size()));
        }
    }

    private static boolean isAudio(Element set, Element rep) {
        String type = set.getAttribute("contentType");
        if (!type.isEmpty()) return type.equals("audio");
        String mime = rep.hasAttribute("mimeType") ? rep.getAttribute("mimeType") : set.getAttribute("mimeType");
        return mime.startsWith("audio/");
    }

    private static void add(List<Track> out, String language, String label) {
        Track track = new Track(language, label);
        if (!out.contains(track) && out.size() < MAX_TRACKS) out.add(track);
    }

    private static String label(String name, String language, int index) {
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
