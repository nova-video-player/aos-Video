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

import android.content.Intent;
import android.os.Bundle;

import java.util.HashMap;
import java.util.Map;

/** The "headers" extra through which the app launching the player sets HTTP headers. */
public final class HttpHeaders {

    public static final String EXTRA = "headers";

    private HttpHeaders() {}

    /**
     * Accepts both a Bundle of strings and the MX Player API form, a String array alternating
     * names and values.
     *
     * @return the headers, or null when there are none
     */
    public static Map<String, String> from(Intent intent) {
        // only for the video they were given for (LaunchExtras)
        if (!LaunchExtras.applies(intent)) return null;
        Bundle extras = intent.getExtras();
        if (extras == null) return null;
        @SuppressWarnings("deprecation") // the type of the value is what has to be found out
        Object value = extras.get(EXTRA);
        Map<String, String> headers = new HashMap<>();
        if (value instanceof Bundle) {
            Bundle bundle = (Bundle) value;
            for (String name : bundle.keySet()) {
                String header = bundle.getString(name);
                if (header != null) headers.put(name, header);
            }
        } else if (value instanceof String[]) {
            String[] pairs = (String[]) value;
            for (int i = 0; i + 1 < pairs.length; i += 2) {
                if (pairs[i] != null && pairs[i + 1] != null) headers.put(pairs[i], pairs[i + 1]);
            }
        }
        return headers.isEmpty() ? null : headers;
    }

    /** Takes the headers out of an intent that is reused for another video. */
    public static void remove(Intent intent) {
        intent.removeExtra(EXTRA);
    }

    public static Bundle toBundle(Map<String, String> headers) {
        Bundle bundle = new Bundle();
        for (Map.Entry<String, String> header : headers.entrySet()) {
            bundle.putString(header.getKey(), header.getValue());
        }
        return bundle;
    }
}
