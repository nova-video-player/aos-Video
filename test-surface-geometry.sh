#!/usr/bin/env bash
# Copyright 2026 Courville Software
# SPDX-License-Identifier: Apache-2.0
set -eu
cd "$(dirname "$0")"
NOVA_TEST_SURFACE_MATRIX=$(mktemp)
export NOVA_TEST_SURFACE_MATRIX
trap 'rm -f "$NOVA_TEST_SURFACE_MATRIX"' EXIT
pkg-config --exists libass libxml-2.0 libavutil || { echo "Host libass, libxml2 and libavutil development files are required" >&2; exit 1; }
./gradlew --offline "$@" testNoamazonDebugUnitTest --rerun --tests '*SurfaceGeometryTest' --tests '*SurfaceControllerFormatTest'
test -s "$NOVA_TEST_SURFACE_MATRIX"
python3 ../native/avos/test/integration/subtitles/test_host_native.py HostNativeTests.test_surface_geometry -v
