// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import com.archos.mediacenter.video.player.SurfaceController.VideoFormat;

/** Layout in local view pixels. The native video box origin is relative to the subtitle canvas. */
record SurfaceGeometry(int videoWidth, int videoHeight, int marginLeft, int marginTop,
                       int subtitleWidth, int subtitleHeight, boolean extendVertically,
                       int boxLeft, int boxTop, int topCropHeight, boolean originalFourThree,
                       boolean fillHeight, boolean warnCutout) {
    record Display(int width, int height, int left, int top, int right, int bottom,
                   boolean allowCutout, boolean mirrorCutout, boolean hdmi, int hdmiWidth, int hdmiHeight) {}
    record Picture(int width, int height, double pixelAspect, int format, int zoom,
                   int stretchWidth, int stretchHeight, boolean topBottom, boolean sideBySide) {}

    static SurfaceGeometry calculate(Display display, Picture picture, boolean useMargins, boolean projector) {
        int left = display.allowCutout ? 0 : display.left;
        int right = display.allowCutout ? 0 : display.right;
        int top = display.allowCutout ? 0 : display.top;
        int bottom = display.allowCutout ? 0 : display.bottom;
        // "Cut both sides" mirrors a one-sided notch on the horizontal axis so the
        // picture looks symmetric on a rounded screen. Vertical insets stay independent.
        if (display.mirrorCutout) {
            if (left > 0 && right == 0) right = left;
            else if (right > 0 && left == 0) left = right;
        }
        // Keep the full parent height for gravity and the cutout-safe dimensions for
        // fit and clipping. A taller parent alone does not mean there are letterbox bars.
        int parentHeight = display.hdmi ? display.hdmiHeight : display.height;
        int availableWidth = display.hdmi ? display.hdmiWidth : display.width - left - right;
        int availableHeight = display.hdmi ? display.hdmiHeight : display.height - top - bottom;
        if (picture.width <= 0 || picture.height <= 0 || availableWidth <= 0 || availableHeight <= 0)
            return null;

        double aspect = switch (picture.format) {
            case VideoFormat.FORCE43 -> 4f / 3f;
            case VideoFormat.FORCE169 -> 16f / 9f;
            case VideoFormat.FORCE185 -> 1.85f;
            case VideoFormat.FORCE239 -> 2.39f;
            default -> picture.pixelAspect * ((double) picture.width / picture.height);
        };
        double availableAspect = (double) availableWidth / availableHeight;
        // This also selects the Fullscreen icon. It predicts which axis Fill would grow.
        // Whether the current format actually leaves bars is determined after zoom and crop.
        boolean fillHeight = availableAspect < aspect;
        boolean warnCutout = false;
        int width = availableWidth;
        int height = availableHeight;
        float cropWidth = 1, cropHeight = 1;
        switch (picture.format) {
            case VideoFormat.ORIGINAL, VideoFormat.FORCE43, VideoFormat.FORCE169,
                    VideoFormat.FORCE185, VideoFormat.FORCE239 -> {
                if (fillHeight) {
                    height = (int) (width / aspect);
                } else {
                    // Pillarboxed picture: keep it centered when cutout preferences change.
                    left = right = top = bottom = 0;
                    width = (int) (height * aspect);
                }
            }
            case VideoFormat.FILL -> {
                if (!fillHeight) height = (int) (width / aspect);
                else if (availableAspect < 1 || display.allowCutout) width = (int) (height * aspect);
                // In landscape, growing a wide picture to full height can push it into
                // the notch on one side. Keep the available rectangle and let the
                // controller explain the fullscreen-with-cutout option once.
                else warnCutout = true;
            }
            case VideoFormat.AUTO -> {
                // Optimized mode splits the difference between fit and fill before cropping.
                if (availableAspect > aspect) {
                    width += ((int) (height * aspect) - width) / 2;
                    cropHeight = (float) height / (float) (width / aspect);
                } else {
                    height += ((int) (width / aspect) - height) / 2;
                    cropWidth = (float) width / (float) (height * aspect);
                }
            }
            case VideoFormat.STRETCH -> { /* Use the entire available rectangle. */ }
        }

        // Manual zoom then width/height stretch on top of the selected format.
        // Stereo doubling and the AUTO crop both operate on the already adjusted box.
        boolean adjusted = picture.zoom != 100 || picture.stretchWidth != 100 || picture.stretchHeight != 100;
        if (adjusted) {
            width = (int) ((long) width * picture.zoom * picture.stretchWidth / 10000);
            height = (int) ((long) height * picture.zoom * picture.stretchHeight / 10000);
        }
        if (picture.topBottom && aspect <= 1.5) width *= 2;
        if (picture.sideBySide && aspect >= 3.0) height *= 2;
        width = Math.round(width / cropWidth);
        height = Math.round(height / cropHeight);

        // The layout above is in HDMI pixels, but both views are children of the
        // activity on the mirrored phone. Applying the external dimensions directly
        // put a 1920x1080 box inside a 2404x1080 phone viewport. Android then mirrored
        // that smaller box. Convert back to local coordinates before setting LayoutParams.
        // The parent and available limits must follow the same conversion. Otherwise
        // (parentHeight - height) / 2 mixes two displays when locating subtitles.
        if (display.hdmi && display.width > 0 && display.height > 0) {
            width = mapDimension(width, display.hdmiWidth, display.width);
            height = mapDimension(height, display.hdmiHeight, display.height);
            parentHeight = availableHeight = display.height;
            availableWidth = display.width;
        }
        int marginLeft = display.hdmi ? 0 : (int) ((left - right) / 2.0f);
        int marginTop = display.hdmi ? 0 : (int) ((top - bottom) / 2.0f);
        // All subtitle formats can use top/bottom bars when the preference is on.
        // Compare the final picture with the cutout-safe height: STRETCH can remove
        // the bars, and AUTO can crop even when the source aspect predicts bars.
        // Using the full parent height here would count the cutout twice, once as
        // letterbox space and again as a margin. Side bars are never subtitle space.
        boolean extend = useMargins && height < availableHeight;
        boolean stereo = picture.topBottom || picture.sideBySide;
        // Fit width can put a baked-in bottom bar below the screen. Portrait Fit
        // can likewise put both sides of the video off screen. Clip the subtitle
        // canvas on each overflowing axis so bottom dialogue stays visible and text
        // wraps to the visible width. AUTO may clip horizontally while extending
        // vertically. Stereo has its own overlay in per-eye coordinates.
        // ssa_geom_compute() maps the oversized video box to negative libass margins
        // so positioned ASS signs and moves still track the picture. Zoomed PGS and
        // VobSub cues use the visible canvas and stay clear of playback controls.
        boolean clipWidth = !stereo && width > availableWidth;
        boolean clipHeight = !stereo && height > availableHeight;
        int boxLeft = clipWidth ? (availableWidth - width) / 2 : 0;
        int boxTop = 0;
        // An extended subtitle view starts at the parent's top. Centered playback
        // needs half the bar height plus the video's cutout margin. Omitting that
        // half-height displaced signs upward. Projector gravity needs only the
        // margin. When tethered, both surfaces share gravity and margins, which cancel.
        if (extend) boxTop = (projector ? 0 : (parentHeight - height) / 2) + marginTop;
        else if (clipHeight && !projector) boxTop = (availableHeight - height) / 2;
        // Top-aligned projector overflow belongs to this canvas height. Native receives
        // its surface resize separately and uses this value to reject stale crop geometry.
        int topCropHeight = projector && clipHeight ? availableHeight : 0;
        // Some 4:3 encodes omit a few active-edge pixels. Identify them by source
        // display aspect in Original mode; native places PGS using the final video
        // box. Forced 4:3 can produce identical dimensions on a different source.
        boolean originalFourThree = picture.format == VideoFormat.ORIGINAL && !adjusted && !stereo
                && !clipWidth && !clipHeight && Math.abs(aspect * 3 / 4 - 1) <= 0.01;
        int subtitleHeight = clipHeight ? availableHeight : height;
        if (extend) subtitleHeight = parentHeight;
        return new SurfaceGeometry(width, height, marginLeft, marginTop,
                clipWidth ? availableWidth : width, subtitleHeight,
                extend, boxLeft, boxTop, topCropHeight, originalFourThree, fillHeight, warnCutout);
    }

    private static int mapDimension(int dimension, int sourceViewport, int destinationViewport) {
        return (int) Math.round(dimension * (double) destinationViewport / sourceViewport);
    }
}
