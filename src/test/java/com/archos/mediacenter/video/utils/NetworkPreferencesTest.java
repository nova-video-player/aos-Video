// Copyright 2026 Courville Software
// SPDX-License-Identifier: Apache-2.0

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;

import android.app.Application;
import android.content.SharedPreferences;

import com.archos.filecorelibrary.samba.SambaDiscovery;
import com.archos.mediacenter.video.CustomApplication;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.MockedStatic;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.util.Arrays;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class NetworkPreferencesTest {
    @Test
    public void discoverySeesTheNewValueOnItsFirstRestart() {
        SharedPreferences prefs = RuntimeEnvironment.getApplication().getSharedPreferences("network", 0);
        SambaDiscovery discovery = mock(SambaDiscovery.class);
        String key = VideoPreferencesCommon.KEY_SMB_DISABLE_MDNS_DISCOVERY;
        doAnswer(call -> {
            assertTrue(prefs.getBoolean(key, false));
            return null;
        }).when(discovery).notifyPrefChange();
        try (MockedStatic<CustomApplication> app = mockStatic(CustomApplication.class)) {
            app.when(CustomApplication::getSambaDiscovery).thenReturn(discovery);
            VideoPreferencesCommon.applyNetworkSwitch(prefs, key, true);
            VideoPreferencesCommon.applyNetworkSwitch(prefs, key, true);
            verify(discovery).notifyPrefChange();
        }
    }

    @Test
    public void storageScanOnlyIncludesDistinctLocalPaths() {
        assertArrayEquals(new String[]{"/storage/emulated/0", "/storage/My USB", "/storage/A#1"},
                VideoPreferencesCommon.scanPaths(Arrays.asList("/storage/emulated/0", "file:///storage/My%20USB",
                        "/storage/My USB", "/storage/A#1", "smb://nas/share", "content://storage/id",
                        "relative", "", null)));
    }
}
