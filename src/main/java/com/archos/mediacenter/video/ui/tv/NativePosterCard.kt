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
package com.archos.mediacenter.video.ui.tv

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.util.TypedValue
import android.view.View
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.withTranslation
import androidx.recyclerview.widget.RecyclerView
import coil3.asDrawable
import coil3.imageLoader
import coil3.request.Disposable
import com.archos.mediacenter.video.ui.common.LauncherPerfTracer
import com.archos.mediacenter.video.ui.common.posterRequest
import com.archos.mediacenter.video.ui.model.HomeVideoItem
import com.archos.mediacenter.video.ui.theme.NovaThemeColors
import kotlin.math.roundToInt

/** A single recyclable focus target. Geometry and text measurement stay out of the scroll draw loop. */
@SuppressLint("ViewConstructor") // Created only by the grid adapter with the active Nova palette.
internal class NativePosterCard(context: Context, private val colors: NovaThemeColors, cellWidth: Int) : View(context) {
    private val dp = resources.displayMetrics.density
    private val gutter = 7 * dp
    private val topInset = 6 * dp
    private val posterWidth = cellWidth - 2 * gutter
    private val posterHeight = 1.5f * posterWidth
    private val poster = RectF(0f, 0f, posterWidth, posterHeight)
    private val corners = Path().apply { addRoundRect(poster, 8 * dp, 8 * dp, Path.Direction.CW) }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val titlePaint = textPaint(12f, colors.onBackground.toArgb())
    private val subtitlePaint = textPaint(11f, colors.textMuted.toArgb(), medium = false)
    private val badgePaint = textPaint(10f, colors.badgeText.toArgb())
    private val titleBaseline = posterHeight + 6 * dp - titlePaint.ascent()
    private val subtitleBaseline = titleBaseline + titlePaint.descent() + 2 * dp - subtitlePaint.ascent()
    private var title = ""
    private var subtitle = ""
    private var badge: String? = null
    private var watched = false
    private var progress = 0f
    private var image: Drawable? = null
    private var request: Disposable? = null
    private var fallback: StaticLayout? = null
    private var boundItem: HomeVideoItem? = null
    var firstArtwork: LauncherPerfTracer.FirstArtwork.Card? = null
    var hidePoster = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    init {
        isFocusable = true
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        if (Build.VERSION.SDK_INT >= 26) defaultFocusHighlightEnabled = false
        val height = topInset + subtitleBaseline + subtitlePaint.descent() + 10 * dp
        layoutParams = RecyclerView.LayoutParams(cellWidth, height.roundToInt())
    }

    private fun textPaint(sp: Float, color: Int, medium: Boolean = true) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, resources.displayMetrics)
        if (medium) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }

    fun bind(item: HomeVideoItem) {
        val reload = boundItem?.posterModel != item.posterModel || boundItem?.title != item.title
        boundItem = item
        title = TextUtils.ellipsize(item.title, titlePaint, posterWidth, TextUtils.TruncateAt.END).toString()
        subtitle = TextUtils.ellipsize(item.subtitle, subtitlePaint, posterWidth, TextUtils.TruncateAt.END).toString()
        badge = item.resolutionBadge
        watched = item.isWatched
        progress = item.progressFraction.coerceIn(0f, 1f)
        contentDescription = listOfNotNull(
            item.title, item.subtitle.takeIf { it.isNotBlank() }, badge,
            when {
                watched -> "100%"
                progress > 0f -> "${(progress * 100).roundToInt()}%"
                else -> null
            }
        ).joinToString(", ")

        if (reload) loadArtwork(item)
        invalidate()
    }

    private fun loadArtwork(item: HomeVideoItem) {
        request?.dispose()
        image = null
        fallback = null
        val model = item.posterModel
        if (model == null) {
            showFallback(item.title)
            return
        }
        val builder = posterRequest(context, model, clipCorners = true)
        firstArtwork?.let { trace ->
            trace.enqueued()
            builder.listener(onSuccess = { _, result -> trace.loaded(result.dataSource.name) })
        }
        request = context.imageLoader.enqueue(builder.target(
            onSuccess = { result ->
                if (boundItem?.posterModel == model) {
                    image = result.asDrawable(resources).apply {
                        val scale = maxOf(posterWidth / intrinsicWidth, posterHeight / intrinsicHeight)
                        val x = (posterWidth - scale * intrinsicWidth) / 2
                        val y = (posterHeight - scale * intrinsicHeight) / 2
                        setBounds(x.roundToInt(), y.roundToInt(), (posterWidth - x).roundToInt(), (posterHeight - y).roundToInt())
                    }
                    invalidate()
                }
            },
            onError = { if (boundItem?.posterModel == model) showFallback(item.title) }
        ).build())
    }

    private fun showFallback(text: String) {
        fallback = StaticLayout.Builder.obtain(
            text, 0, text.length, textPaint(13f, colors.textSecondary.toArgb()), (posterWidth - 20 * dp).toInt()
        ).setMaxLines(3).setEllipsize(TextUtils.TruncateAt.END).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
        invalidate()
    }

    fun recycle() {
        firstArtwork = null
        boundItem = null
        request?.dispose()
        request = null
        image = null
        fallback = null
    }

    /** Coordinates within the AndroidView, including the selected poster's zoom. */
    fun posterBounds(): Rect {
        val dx = posterWidth * (ZOOM - 1) / 2
        val dy = posterHeight * (ZOOM - 1) / 2
        return Rect(
            (x + gutter - dx).roundToInt(), (y + topInset - dy).roundToInt(),
            (x + gutter + posterWidth + dx).roundToInt(), (y + topInset + posterHeight + dy).roundToInt()
        )
    }

    override fun onDraw(canvas: Canvas) {
        canvas.withTranslation(gutter, topInset) {
            if (!hidePoster) drawPoster(this)
            drawText(title, 0f, titleBaseline, titlePaint)
            drawText(subtitle, 0f, subtitleBaseline, subtitlePaint)
        }
    }

    private fun drawPoster(canvas: Canvas) {
        canvas.save()
        if (isFocused) canvas.scale(ZOOM, ZOOM, poster.centerX(), poster.centerY())
        canvas.save()
        canvas.clipPath(corners)
        if (image == null) canvas.drawColor(colors.surfaceVariant.toArgb())
        image?.let {
            it.draw(canvas)
            firstArtwork?.drawn()
            firstArtwork = null
        }
        fallback?.let {
            canvas.withTranslation((posterWidth - it.width) / 2, (posterHeight - it.height) / 2) {
                it.draw(this)
            }
        }
        badge?.let { drawBadge(canvas, it, true) }
        if (watched) drawBadge(canvas, "✓", false)
        if (progress > 0f) {
            paint.color = colors.progressTrack.toArgb()
            canvas.drawRect(0f, posterHeight - 4 * dp, posterWidth, posterHeight, paint)
            paint.color = colors.primary.toArgb()
            canvas.drawRect(0f, posterHeight - 4 * dp, posterWidth * progress, posterHeight, paint)
        }
        canvas.restore()
        if (isFocused) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 2.5f * dp
            paint.color = colors.focusBorder.toArgb()
            canvas.drawPath(corners, paint)
            paint.style = Paint.Style.FILL
        }
        canvas.restore()
    }

    private fun drawBadge(canvas: Canvas, text: String, resolution: Boolean) {
        val width = badgePaint.measureText(text) + 10 * dp
        val x = if (resolution != (layoutDirection == LAYOUT_DIRECTION_RTL)) posterWidth - width - 6 * dp else 6 * dp
        paint.color = (if (resolution) colors.badgeBackground else colors.watchedBadgeBackground).toArgb()
        canvas.drawRoundRect(x, 6 * dp, x + width, 23 * dp, 4 * dp, 4 * dp, paint)
        badgePaint.color = (if (resolution) colors.badgeText else colors.watchedBadgeText).toArgb()
        canvas.drawText(text, x + 5 * dp, 18 * dp, badgePaint)
    }

    private companion object {
        const val ZOOM = 1.05f
    }
}
