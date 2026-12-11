// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import static org.junit.Assert.*;

import com.archos.mediacenter.video.player.SurfaceController.VideoFormat;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import org.junit.Test;

public class SurfaceGeometryTest {
    // AVOS reads the same screen-space rectangles when checking native subtitle placement.
    record Example(String name, SurfaceGeometry.Display display, SurfaceGeometry.Picture picture,
                   boolean bars, boolean projector, int[] video, int[] subtitle, int[] nativeHints) {}

    private static int[] integers(String field) {
        return Arrays.stream(field.split(" +")).mapToInt(Integer::parseInt).toArray();
    }

    static List<Example> examples() throws Exception {
        List<Example> cases = new ArrayList<>();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(Objects.requireNonNull(
                SurfaceGeometryTest.class.getResourceAsStream("/surface-cases.psv")), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null;) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] fields = line.split(" *\\| *");
                assertEquals(line, 12, fields.length);
                int[] screen = integers(fields[1]), source = integers(fields[2]), settings = integers(fields[5]);
                String[] cut = fields[4].split(" +");
                SurfaceGeometry.Display display = new SurfaceGeometry.Display(screen[0], screen[1],
                        Integer.parseInt(cut[0]), Integer.parseInt(cut[1]), Integer.parseInt(cut[2]),
                        Integer.parseInt(cut[3]), cut[4].equals("allow"), cut[4].equals("mirror"), false, 0, 0);
                SurfaceGeometry.Picture picture = new SurfaceGeometry.Picture(source[0], source[1],
                        (double) source[2] / source[3], Integer.parseInt(fields[3]),
                        settings[0], settings[1], settings[2], false, false);
                cases.add(new Example(fields[0], display, picture, settings[3] == 1, settings[4] == 1,
                        integers(fields[6]), integers(fields[7]), integers(fields[8])));
            }
        }
        assertFalse("Expected geometry examples", cases.isEmpty());
        return cases;
    }

    @Test
    public void screenRectanglesAndNativeVideoOrigin() throws Exception {
        for (Example e : examples()) {
            SurfaceGeometry g = SurfaceGeometry.calculate(e.display, e.picture, e.bars, e.projector);
            int x = (e.display.width() - g.videoWidth()) / 2 + g.marginLeft();
            int y = (e.projector ? 0 : (e.display.height() - g.videoHeight()) / 2) + g.marginTop();
            assertArrayEquals(e.name + " video", e.video, new int[]{x, y, g.videoWidth(), g.videoHeight()});
            assertArrayEquals(e.name + " subtitle", e.subtitle, new int[]{x - g.boxLeft(), y - g.boxTop(),
                    g.subtitleWidth(), g.subtitleHeight()});
            assertEquals(e.name + " original 4:3", e.nativeHints[0] == 1, g.originalFourThree());
            assertEquals(e.name + " projector crop", e.nativeHints[1], g.topCropHeight());
        }
    }

    @Test
    public void mirroredHdmiUsesLocalCoordinatesAndIgnoresPhoneCutout() {
        SurfaceGeometry.Display hdmi = new SurfaceGeometry.Display(2400, 1080, 120, 40, 0, 0,
                false, false, true, 1920, 1080);
        SurfaceGeometry.Picture cinema = new SurfaceGeometry.Picture(2390, 1000, 1, VideoFormat.ORIGINAL,
                100, 100, 100, false, false);
        SurfaceGeometry layout = SurfaceGeometry.calculate(hdmi, cinema, true, false);
        assertEquals(2400, layout.videoWidth());
        assertEquals(803, layout.videoHeight());
        assertEquals(138, layout.boxTop());
        assertEquals(1080, layout.subtitleHeight());
        assertEquals(0, layout.marginLeft());
        assertEquals(0, layout.marginTop());
    }

    @Test
    public void stereoUsesTheFullOverlayEvenWhenItExceedsTheDisplay() {
        SurfaceGeometry.Display tv = new SurfaceGeometry.Display(1920, 1080, 0, 0, 0, 0,
                false, false, false, 0, 0);
        SurfaceGeometry.Picture topBottom = new SurfaceGeometry.Picture(1440, 1080, 1, VideoFormat.ORIGINAL,
                100, 100, 100, true, false);
        SurfaceGeometry layout = SurfaceGeometry.calculate(tv, topBottom, false, false);
        assertEquals(2880, layout.subtitleWidth());
        assertEquals(1080, layout.subtitleHeight());
        assertEquals(0, layout.boxLeft());
        assertFalse(layout.originalFourThree());

        SurfaceGeometry.Picture sideBySide = new SurfaceGeometry.Picture(3840, 1080, 1, VideoFormat.FILL,
                100, 100, 100, false, true);
        layout = SurfaceGeometry.calculate(tv, sideBySide, false, true);
        assertEquals(2160, layout.videoHeight());
        assertEquals(2160, layout.subtitleHeight());
        assertEquals(0, layout.boxTop());
        assertEquals(0, layout.topCropHeight());
    }

    @Test
    public void aspectModesAcrossDeviceAndSourceShapes() throws IOException {
        // Landscape dimensions. Replay each non-square display in portrait as well.
        int[][] screens = {{1200,1200}, {1600,1200}, {1800,1200}, {1920,1200}, {1920,1080},
                {2160,1080}, {2340,1080}, {2400,1080}, {2520,1080}};
        int[][] sources = {{1080,1080,1,1}, {1440,1080,1,1}, {1920,1080,1,1}, {1850,1000,1,1},
                {2000,1000,1,1}, {2350,1000,1,1}, {2390,1000,1,1}, {1080,1920,1,1},
                {720,576,16,15}, {720,576,64,45}};
        // The combined host runner passes these actual Java results to the C geometry functions.
        String output = System.getenv("NOVA_TEST_SURFACE_MATRIX");
        try (BufferedWriter matrix = output == null ? null : Files.newBufferedWriter(Path.of(output))) {
            for (int[] screen : screens) {
                for (int orientation = 0; orientation < (screen[0] == screen[1] ? 1 : 2); orientation++) {
                    int sw = screen[orientation], sh = screen[1 - orientation];
                    for (int[] source : sources) {
                        for (int mode = VideoFormat.ORIGINAL; mode <= VideoFormat.AUTO; mode++) {
                            if (mode == VideoFormat.AUTO && (double) source[0] / source[1] - (double) sw / sh
                                    <= VideoFormat.VIDEO_FORMAT_AUTO_THRES) continue;
                            SurfaceGeometry.Picture picture = new SurfaceGeometry.Picture(source[0], source[1],
                                    (double) source[2] / source[3], mode, 100, 100, 100, false, false);
                            for (boolean avoidCutout : new boolean[]{false, true}) {
                                SurfaceGeometry.Display display = new SurfaceGeometry.Display(sw, sh,
                                        avoidCutout && sw >= sh ? 80 : 0, avoidCutout && sw < sh ? 80 : 0,
                                        0, 0, !avoidCutout, false, false, 0, 0);
                                for (boolean bars : new boolean[]{false, true}) {
                                    for (boolean projector : new boolean[]{false, true}) {
                                        checkMatrixLayout(display, picture, bars, projector, matrix);
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private static void checkMatrixLayout(SurfaceGeometry.Display d, SurfaceGeometry.Picture p,
                                          boolean bars, boolean projector, BufferedWriter matrix) throws IOException {
        double aspect = switch (p.format()) {
            case VideoFormat.FORCE43 -> 4.0 / 3;
            case VideoFormat.FORCE169 -> 16.0 / 9;
            case VideoFormat.FORCE185 -> 1.85;
            case VideoFormat.FORCE239 -> 2.39;
            default -> (double) p.width() / p.height() * p.pixelAspect();
        };
        int sw = d.width() - d.left(), sh = d.height() - d.top();
        double fit = Math.min(sh, sw / aspect), fill = Math.max(sh, sw / aspect);
        boolean restrictedFill = p.format() == VideoFormat.FILL && !d.allowCutout() && sw >= sh
                && (double) sw / sh < aspect;
        double height = switch (p.format()) {
            case VideoFormat.FILL -> fill;
            case VideoFormat.AUTO -> (fit + fill) / 2;
            case VideoFormat.STRETCH -> sh;
            default -> fit;
        };
        double width = restrictedFill || p.format() == VideoFormat.STRETCH ? sw : height * aspect;
        String id = d.width() + "x" + d.height() + "-" + p.width() + "x" + p.height() + "-par" + p.pixelAspect()
                + "-mode" + p.format() + "-cut" + !d.allowCutout() + "-bars" + bars + "-projector" + projector;
        SurfaceGeometry g = SurfaceGeometry.calculate(d, p, bars, projector);
        // Pixel truncation can contribute one pixel before the AUTO crop is scaled.
        assertEquals(id, width, g.videoWidth(), 2.5);
        assertEquals(id, height, g.videoHeight(), 1.5);
        assertEquals(id, Math.min(sw, g.videoWidth()), g.subtitleWidth());
        boolean extended = bars && g.videoHeight() < sh;
        assertEquals(id, extended ? d.height() : Math.min(sh, g.videoHeight()), g.subtitleHeight());
        assertEquals(id, (g.subtitleWidth() - g.videoWidth()) / 2, g.boxLeft());
        int centeredOffset = projector ? 0 : (g.subtitleHeight() - g.videoHeight()) / 2;
        assertEquals(id, centeredOffset + (extended ? g.marginTop() : 0), g.boxTop());
        boolean original43 = p.format() == VideoFormat.ORIGINAL && Math.abs(aspect * 3 / 4 - 1) <= .01;
        assertEquals(id, original43, g.originalFourThree());

        if (matrix != null) {
            // Canvas origin in screen pixels follows FrameLayout gravity and the view margins.
            int x = (d.width() - g.subtitleWidth()) / 2 + g.marginLeft();
            int y = (projector ? 0 : (d.height() - g.subtitleHeight()) / 2) + (extended ? 0 : g.marginTop());
            matrix.write(id + " " + x + " " + y + " " + g.subtitleWidth() + " " + g.subtitleHeight()
                    + " " + g.boxLeft() + " " + g.boxTop() + " " + g.videoWidth() + " " + g.videoHeight()
                    + " " + (g.originalFourThree() ? 1 : 0) + " " + p.pixelAspect() + " " + g.topCropHeight());
            matrix.newLine();
        }
    }
}
