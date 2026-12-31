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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StreamChoicesTest {

    /** What the engine sends: key ids as in avos_mp_metadata.h. */
    private static final class Fake implements StreamChoices.Metadata {
        final Map<Integer, Object> values = new HashMap<>();

        Fake quality(int index, int width, int height, int bandwidth, int codec) {
            int key = 40000 + index * 4;
            values.put(key, width);
            values.put(key + 1, height);
            values.put(key + 2, bandwidth);
            values.put(key + 3, codec);
            return this;
        }

        Fake qualities(int count) {
            values.put(StreamChoices.KEY_NB_QUALITY, count);
            return this;
        }

        Fake audio(int index, String language, String name, int track) {
            int key = 41000 + index * 4;
            values.put(key, language);
            values.put(key + 1, name);
            values.put(key + 2, track);
            return this;
        }

        Fake audio(int index, String language, String name) {
            int key = 41000 + index * 4;
            values.put(key, language);
            values.put(key + 1, name);
            return this;
        }

        Fake audios(int count) {
            values.put(StreamChoices.KEY_NB_AUDIO, count);
            return this;
        }

        @Override public boolean has(int key) { return values.containsKey(key); }
        // like the media metadata: asking for a key that is not there throws
        @Override public int getInt(int key) {
            if (!values.containsKey(key)) throw new RuntimeException("no key " + key);
            return (Integer) values.get(key);
        }
        @Override public String getString(int key) {
            if (!values.containsKey(key)) throw new RuntimeException("no key " + key);
            return (String) values.get(key);
        }
    }

    private static List<String> labels(Fake data) {
        return StreamChoices.labels(StreamChoices.qualities(data));
    }

    @Test
    public void saysNothingWhenTheEngineReportsNothing() {
        Fake none = new Fake();
        assertNull(StreamChoices.qualities(none));
        assertNull(StreamChoices.audio(none));
    }

    @Test
    public void readsTheQualitiesInTheOrderOfTheEngine() {
        Fake data = new Fake().qualities(2)
                .quality(0, 1920, 1080, 6100000, 1).quality(1, 1280, 720, 3100000, 2);
        List<StreamChoices.Quality> qualities = StreamChoices.qualities(data);
        assertEquals(2, qualities.size());
        assertEquals(1080, qualities.get(0).height);
        assertEquals(6100000, qualities.get(0).bandwidth);
        assertEquals("H.264", qualities.get(0).codec);
        assertEquals("HEVC", qualities.get(1).codec);
    }

    @Test
    public void readsNoMoreThanTheEngineSent() {
        Fake data = new Fake().qualities(3).quality(0, 640, 360, 800000, 1);
        assertEquals(1, StreamChoices.qualities(data).size());
    }

    @Test
    public void labelsTheHeight() {
        assertEquals(Arrays.asList("1080p", "720p", "240p"), labels(new Fake().qualities(3)
                .quality(0, 1920, 1080, 6100000, 1).quality(1, 1280, 720, 3100000, 1)
                .quality(2, 426, 240, 500000, 1)));
    }

    @Test
    public void toldApartByBitrateAtTheSameHeight() {
        assertEquals(Arrays.asList("720p · 3.0 Mbps", "720p · 800 kbps", "360p"),
                labels(new Fake().qualities(3).quality(0, 1280, 720, 3000000, 1)
                        .quality(1, 1280, 720, 800000, 1).quality(2, 640, 360, 400000, 1)));
    }

    @Test
    public void namesTheCodecsWhenTheyDiffer() {
        assertEquals(Arrays.asList("1080p HEVC", "1080p H.264"), labels(new Fake().qualities(2)
                .quality(0, 1920, 1080, 8000000, 2).quality(1, 1920, 1080, 6000000, 1)));
    }

    @Test
    public void usesTheBitrateWhenTheSizeIsUnknown() {
        assertEquals(Arrays.asList("3.1 Mbps", "500 kbps"), labels(new Fake().qualities(2)
                .quality(0, 0, 0, 3100000, 0).quality(1, 0, 0, 500000, 0)));
    }

    @Test
    public void readsTheAudioLanguages() {
        List<StreamChoices.Audio> audio = StreamChoices.audio(new Fake().audios(3)
                .audio(0, "en", "English").audio(1, "es", "Castellano").audio(2, "", ""));
        assertEquals(3, audio.size());
        assertEquals("en", audio.get(0).language);
        assertEquals("English", audio.get(0).label);
        assertEquals("Castellano", audio.get(1).label);
        assertEquals("#3", audio.get(2).label);
    }

    @Test
    public void anAudioWithoutLanguageOrNameIsListed() {
        // the engine leaves out empty strings
        Fake data = new Fake().audios(3);
        data.values.put(41000 + 4 * 1, "fr");
        data.values.put(41000 + 4 * 1 + 2, 2);
        data.values.put(41000 + 4 * 2 + 1, "Director");
        data.values.put(41000 + 4 * 2 + 2, 3);
        List<StreamChoices.Audio> audio = StreamChoices.audio(data);
        assertEquals(3, audio.size());
        assertEquals("", audio.get(0).language);
        assertEquals("#1", audio.get(0).label);
        assertEquals("fr", audio.get(1).language);
        assertEquals("", audio.get(2).language);
        assertEquals("Director", audio.get(2).label);
    }

    @Test
    public void aQualityWithoutHeightOrCodecIsListed() {
        Fake data = new Fake();
        data.values.put(9003, 1);
        data.values.put(40000 + 2, 500000);
        List<StreamChoices.Quality> qualities = StreamChoices.qualities(data);
        assertEquals(1, qualities.size());
        assertEquals(0, qualities.get(0).height);
        assertEquals(500000L, qualities.get(0).bandwidth);
    }

    @Test
    public void readsTheTrackToAskTheEngineFor() {
        List<StreamChoices.Audio> audio = StreamChoices.audio(new Fake().audios(2)
                .audio(0, "en", "English", 2).audio(1, "es", "Castellano", 5));
        assertEquals(2, audio.get(0).track);
        assertEquals(5, audio.get(1).track);
    }

    @Test
    public void countsFromOneWhenTheEngineGivesNoTrack() {
        List<StreamChoices.Audio> audio = StreamChoices.audio(new Fake().audios(2)
                .audio(0, "en", "English").audio(1, "es", "Castellano"));
        assertEquals(1, audio.get(0).track);
        assertEquals(2, audio.get(1).track);
    }

    @Test
    public void namesALanguageWhenTheManifestOnlyTellsTheTag() {
        List<StreamChoices.Audio> audio = StreamChoices.audio(new Fake().audios(1)
                .audio(0, "fr", "fr"));
        assertEquals(java.util.Locale.forLanguageTag("fr").getDisplayLanguage(), audio.get(0).label);
    }

    @Test
    public void addsNoOptionByDefault() {
        assertNull(StreamQualities.options(null, StreamQualities.DEFAULT_MAX_HEIGHT, null, 0));
        Map<String, String> headers = Collections.singletonMap("Referer", "http://a.com/");
        assertSame(headers, StreamQualities.options(headers,
                StreamQualities.DEFAULT_MAX_HEIGHT, null, 0));
    }

    @Test
    public void tellsTheEngineWhatToPlay() {
        Map<String, String> headers = Collections.singletonMap("Referer", "http://a.com/");
        Map<String, String> limited = StreamQualities.options(headers, 0, null, 0);
        assertEquals("0", limited.get("extra_hls_max_height"));
        assertEquals("http://a.com/", limited.get("Referer"));
        assertFalse(limited.containsKey("extra_hls_bandwidth"));
        assertFalse(limited.containsKey("extra_audio_track"));

        StreamChoices.Quality picked = StreamChoices.qualities(new Fake().qualities(1)
                .quality(0, 1280, 720, 3100000, 1)).get(0);
        Map<String, String> options = StreamQualities.options(null,
                StreamQualities.DEFAULT_MAX_HEIGHT, picked, 2);
        assertEquals("3100000", options.get("extra_hls_bandwidth"));
        assertEquals("720", options.get("extra_hls_height"));
        assertEquals("2", options.get("extra_audio_track"));
        assertTrue(options.size() == 4);
    }
}
