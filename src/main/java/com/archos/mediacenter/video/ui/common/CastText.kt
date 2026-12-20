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
package com.archos.mediacenter.video.ui.common

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

internal fun buildStyledCastText(
    prefix: String,
    actors: String,
    actorColor: Color,
    roleColor: Color
): AnnotatedString = buildAnnotatedString {
    if (prefix.isNotEmpty()) {
        withStyle(SpanStyle(color = roleColor, fontWeight = FontWeight.Medium)) {
            append(prefix)
        }
    }
    var depth = 0
    var segmentStart = 0
    fun flushSegment(endExclusive: Int, isRole: Boolean) {
        if (endExclusive <= segmentStart) return
        val style = if (isRole) {
            SpanStyle(color = roleColor, fontWeight = FontWeight.Normal)
        } else {
            SpanStyle(color = actorColor, fontWeight = FontWeight.Medium)
        }
        withStyle(style) {
            append(actors.substring(segmentStart, endExclusive))
        }
    }
    for (i in actors.indices) {
        when (actors[i]) {
            '(' -> {
                if (depth == 0) {
                    flushSegment(i, isRole = false)
                    segmentStart = i
                }
                depth++
            }
            ')' -> {
                if (depth > 0) {
                    depth--
                    if (depth == 0) {
                        flushSegment(i + 1, isRole = true)
                        segmentStart = i + 1
                    }
                }
            }
        }
    }
    flushSegment(actors.length, isRole = depth > 0)
}
