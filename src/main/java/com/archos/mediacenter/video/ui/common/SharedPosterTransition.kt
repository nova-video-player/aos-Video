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

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.BoundsTransform
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier

@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = compositionLocalOf<SharedTransitionScope?> { null }

val LocalAnimatedVisibilityScope = compositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * Holds the active poster shared-element key for the currently navigating card
 * so that only the clicked poster participates in the shared-element flight (zero
 * overhead on idle grid cards and zero duplicate-key risk across rows).
 */
val LocalActiveSharedPosterKey = compositionLocalOf<String?> { null }

@OptIn(ExperimentalSharedTransitionApi::class)
private val PosterBoundsTransform = BoundsTransform { _, _ ->
    tween(durationMillis = 350, easing = FastOutSlowInEasing)
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedPosterElement(
    key: String?,
    onlyWhenActive: Boolean = false,
    forceActive: Boolean = false
): Modifier {
    if (key.isNullOrBlank()) return this
    if (onlyWhenActive && !forceActive && LocalActiveSharedPosterKey.current != key) return this
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val animScope = LocalAnimatedVisibilityScope.current ?: return this
    return with(sharedScope) {
        this@sharedPosterElement.sharedElement(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = animScope,
            boundsTransform = PosterBoundsTransform
        )
    }
}
