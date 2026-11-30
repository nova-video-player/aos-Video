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

package com.archos.mediacenter.video.browser.filebrowsing.network;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import android.content.DialogInterface;
import android.widget.EditText;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import com.archos.mediacenter.video.R;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowToast;

/** "Add indexed folder by URI" must explain why a pasted URI is refused. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = {24, 33})
public class CreateShareDialogTest {

    private String submit(String uri) {
        ActivityController<AppCompatActivity> controller = Robolectric.buildActivity(AppCompatActivity.class);
        controller.get().setTheme(androidx.appcompat.R.style.Theme_AppCompat_Light_NoActionBar);
        AppCompatActivity activity = controller.setup().get();
        CreateShareDialog dialog = new CreateShareDialog();
        dialog.show(activity.getSupportFragmentManager(), "share");
        ShadowLooper.idleMainLooper();
        AlertDialog alertDialog = (AlertDialog) dialog.getDialog();
        assertNotNull(alertDialog);
        ((EditText) alertDialog.findViewById(R.id.edit_sharepath)).setText(uri);
        alertDialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick();
        ShadowLooper.idleMainLooper();
        assertEquals(1, ShadowToast.shownToastCount());
        return ShadowToast.getTextOfLatestToast();
    }

    @Test
    public void scopedIPv6ExplainsWhy() {
        String shown = submit("webdav://[fe80::1%25wlan0]/Movies/");
        assertEquals(org.robolectric.RuntimeEnvironment.getApplication().getString(R.string.invalid_host_scoped_ipv6), shown);
    }

    @Test
    public void otherInvalidUriKeepsGenericError() {
        String shown = submit("webdav://bad_host/Movies/");
        assertEquals(org.robolectric.RuntimeEnvironment.getApplication().getString(R.string.ssh_remote_address_error), shown);
    }
}
