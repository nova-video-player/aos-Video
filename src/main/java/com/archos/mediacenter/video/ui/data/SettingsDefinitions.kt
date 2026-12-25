// Copyright 2026 Nova Video Player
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
package com.archos.mediacenter.video.ui.data

import android.content.Context
import android.content.SharedPreferences
import android.content.res.Resources
import androidx.annotation.ArrayRes
import androidx.annotation.StringRes
import androidx.core.content.res.use
import com.archos.mediacenter.video.R
import com.archos.mediacenter.video.R.styleable as Attr
import com.archos.mediacenter.video.utils.PlaybackPreferences
import com.archos.mediacenter.video.utils.VideoPreferencesCommon as Classic
import java.util.Locale
import org.xmlpull.v1.XmlPullParser

internal data class SettingDefinition(
    val key: String,
    @StringRes val title: Int,
    @StringRes val summary: Int,
    val enabled: Boolean,
    val dependency: String?,
    val disableDependentsState: Boolean,
    val defaultChecked: Boolean,
    val defaultValue: String?,
    @ArrayRes val labels: Int,
    @ArrayRes val values: Int
)

/**
 * Read the compiled XML once per settings visit. Keep resource IDs so a locale change
 * resolves the new labels. Inflating a PreferenceScreen would also persist its defaults
 * and construct custom preferences that are unrelated to the current screen.
 */
internal class SettingsDefinitions(private val resources: Resources) {
    private val byKey = mutableMapOf<String, SettingDefinition>()

    init {
        resources.getXml(R.xml.preferences_video).use { xml ->
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                val checkbox = xml.name == "CheckBoxPreference"
                resources.obtainAttributes(xml, Attr.NovaSetting).use read@{ attributes ->
                    val key = attributes.getString(Attr.NovaSetting_android_key) ?: return@read
                    byKey[key] = SettingDefinition(
                        key = key,
                        title = attributes.getResourceId(Attr.NovaSetting_android_title, 0),
                        summary = attributes.getResourceId(Attr.NovaSetting_android_summary, 0),
                        enabled = attributes.getBoolean(Attr.NovaSetting_android_enabled, true),
                        dependency = attributes.getString(Attr.NovaSetting_android_dependency),
                        disableDependentsState = attributes.getBoolean(Attr.NovaSetting_android_disableDependentsState, false),
                        defaultChecked = checkbox && attributes.getBoolean(Attr.NovaSetting_android_defaultValue, false),
                        defaultValue = if (checkbox) null else attributes.getString(Attr.NovaSetting_android_defaultValue),
                        labels = attributes.getResourceId(Attr.NovaSetting_android_entries, 0),
                        values = attributes.getResourceId(Attr.NovaSetting_android_entryValues, 0)
                    )
                }
            }
        }
    }

    // Unlike ordinary settings, the license entries have no keys. Their nested VIEW URLs
    // identify the rows. Parse the shared list only when the user enters Licenses.
    val licenses: List<SettingOption> by lazy {
        val android = "http://schemas.android.com/apk/res/android"
        buildList {
            resources.getXml(R.xml.preferences_licences).use { xml ->
                var title: String? = null
                var summary: String? = null
                while (xml.next() != XmlPullParser.END_DOCUMENT) {
                    if (xml.eventType != XmlPullParser.START_TAG) continue
                    when (xml.name) {
                        "Preference" -> resources.obtainAttributes(xml, Attr.NovaSetting).use {
                            title = it.getString(Attr.NovaSetting_android_title)
                            summary = it.getString(Attr.NovaSetting_android_summary)
                        }
                        "intent" -> {
                            val url = xml.getAttributeValue(android, "data") ?: continue
                            if (url.startsWith("https://") || url.startsWith("http://")) {
                                add(SettingOption(url, title ?: continue, summary = summary))
                            }
                        }
                    }
                }
            }
        }
    }

    // Keep interface, TMDb and OpenSubtitles options separate and build each on demand.
    private val languageLists = mutableMapOf<String, List<SettingOption>>()
    private var languagesLocale: Locale? = null

    fun languages(context: Context, codes: String = PlaybackPreferences.OPENSUBTITLES_LANGUAGES): List<SettingOption> {
        val locale = Locale.getDefault()
        if (languagesLocale != locale) {
            languageLists.clear()
            languagesLocale = locale
        }
        return languageLists.getOrPut(codes) {
            val labels = mutableListOf<String>()
            val values = mutableListOf<String>()
            if (codes == Classic.UI_LANGUAGES) {
                Classic.buildUILanguageList(context.resources, labels, values)
            } else {
                PlaybackPreferences.buildLanguageList(context, codes, labels, values)
            }
            values.zip(labels) { value, label -> SettingOption(value, label) }.distinctBy { it.value }
        }
    }

    operator fun get(@StringRes keyRes: Int) = get(resources.getString(keyRes))
    operator fun get(key: String) = byKey.getValue(key)

    fun checked(key: String, prefs: SharedPreferences): Boolean =
        prefs.getBoolean(key, get(key).defaultChecked)

    // Match CheckBoxPreference dependencies. Device eligibility remains a separate rule.
    fun isEnabled(key: String, prefs: SharedPreferences): Boolean {
        val setting = get(key)
        if (!setting.enabled) return false
        val parent = setting.dependency ?: return true
        return isEnabled(parent, prefs) && checked(parent, prefs) != get(parent).disableDependentsState
    }

    fun disabledKeys(prefs: SharedPreferences) = byKey.keys.filterNotTo(mutableSetOf<String>()) { isEnabled(it, prefs) }
    operator fun contains(key: String) = key in byKey
}
