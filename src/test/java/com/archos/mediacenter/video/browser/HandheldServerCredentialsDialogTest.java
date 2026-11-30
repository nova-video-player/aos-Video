// Copyright 2026 Courville Software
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

package com.archos.mediacenter.video.browser;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import android.content.DialogInterface;
import android.net.Uri;
import android.os.Bundle;
import android.widget.EditText;
import android.widget.Spinner;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.browser.filebrowsing.network.FtpBrowser.FTPServerCredentialsDialog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

import java.util.concurrent.atomic.AtomicReference;

/** The handheld login prompt must submit the port of the shortcut that opened it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {24, 33})
public class HandheldServerCredentialsDialogTest {

    private AlertDialog show(String uri, AtomicReference<Uri> connected) {
        ActivityController<AppCompatActivity> controller = Robolectric.buildActivity(AppCompatActivity.class);
        controller.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar);
        AppCompatActivity activity = controller.setup().get();
        FTPServerCredentialsDialog dialog = new FTPServerCredentialsDialog();
        Bundle args = new Bundle();
        args.putParcelable(ServerCredentialsDialog.URI, Uri.parse(uri));
        dialog.setArguments(args);
        dialog.setOnConnectClickListener((username, connectUri, password) -> connected.set(connectUri));
        dialog.show(activity.getSupportFragmentManager(), "credentials");
        ShadowLooper.idleMainLooper();
        AlertDialog alertDialog = (AlertDialog) dialog.getDialog();
        assertNotNull(alertDialog);
        return alertDialog;
    }

    @Test
    public void keepsNonDefaultPortAfterInitialSpinnerSelection() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://[::1]:8080/media/", connected);
        assertEquals("8080", ((EditText) alertDialog.findViewById(R.id.port)).getText().toString());
        assertEquals("::1", ((EditText) alertDialog.findViewById(R.id.remote)).getText().toString());
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNotNull(connected.get());
        assertEquals("webdav://[::1]:8080/media/", connected.get().toString());
    }

    @Test
    public void explainsThatScopedIPv6IsNotSupported() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://[::1]:8080/media/", connected);
        ((EditText) alertDialog.findViewById(R.id.remote)).setText("fe80::1%wlan0");
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNull(connected.get());
        // one actionable message, not followed by the generic remote address error
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(alertDialog.getContext().getString(R.string.invalid_host_scoped_ipv6), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void unparsablePortBlocksSubmission() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://nas:8080/media/", connected);
        ((EditText) alertDialog.findViewById(R.id.port)).setText("2147483648");
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNull(connected.get());
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(alertDialog.getContext().getString(R.string.invalid_port), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void scopedHostWithUnparsablePortShowsOneMessage() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://nas:8080/media/", connected);
        ((EditText) alertDialog.findViewById(R.id.remote)).setText("fe80::1%wlan0");
        ((EditText) alertDialog.findViewById(R.id.port)).setText("2147483648");
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNull(connected.get());
        assertEquals(1, ShadowToast.shownToastCount());
        assertEquals(alertDialog.getContext().getString(R.string.invalid_host_scoped_ipv6), ShadowToast.getTextOfLatestToast());
    }

    @Test
    public void acceptsLongSingleLabelHostName() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://nas:8080/media/", connected);
        ((EditText) alertDialog.findViewById(R.id.remote)).setText("synology-ds920plus");
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertNotNull(connected.get());
        assertEquals("webdav://synology-ds920plus:8080/media/", connected.get().toString());
    }

    @Test
    public void clearsPortWhenUserSwitchesProtocol() {
        AtomicReference<Uri> connected = new AtomicReference<>();
        AlertDialog alertDialog = show("webdav://nas.lan:8080/media/", connected);
        Spinner type = alertDialog.findViewById(R.id.ssh_spinner);
        int other = type.getSelectedItemPosition() == 0 ? 1 : 0;
        type.setSelection(other);
        ShadowLooper.idleMainLooper();
        assertEquals("", ((EditText) alertDialog.findViewById(R.id.port)).getText().toString());
    }
}
