// SPDX-License-Identifier: Apache-2.0
package com.archos.mediacenter.video.player;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;

import androidx.preference.PreferenceManager;

import com.archos.mediacenter.utils.trakt.Trakt;
import com.archos.mediacenter.utils.trakt.TraktService;
import com.archos.mediacenter.utils.videodb.VideoDbInfo;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertFalse;
import static org.mockito.Mockito.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, sdk = 33)
public class TraktPauseTimerTest {
    @Test public void pauseCancelsRefreshAndRepeatedPlayQueuesOnlyOneTimer() {
        PlayerService service = Robolectric.buildService(PlayerService.class).get();
        Handler handler = new Handler(Looper.getMainLooper());
        TraktService.Client client = mock(TraktService.Client.class);
        VideoDbInfo file = new VideoDbInfo("file:///movie.mp4");
        file.watchSession = "previous-viewing";
        setField(service, "mVideoInfo", file);
        setField(service, "mTraktClient", client);
        setField(service, "mHandler", handler);
        setField(service, "mPreferences", PreferenceManager.getDefaultSharedPreferences(service));
        Runnable refresh = getField(service, "mTraktWatchingRunnable");
        Player previous = Player.sPlayer;
        Player.sPlayer = mock(Player.class);
        try {
            service.onPlay(PlayerController.STATE_NORMAL);
            service.onPause(PlayerController.STATE_NORMAL);
            assertFalse(handler.hasCallbacks(refresh));
            shadowOf(handler.getLooper()).idleFor(Trakt.WATCHING_DELAY_MS, TimeUnit.MILLISECONDS);
            verify(client).watching(file, 0);

            service.onPlay(PlayerController.STATE_NORMAL);
            service.onPlay(PlayerController.STATE_NORMAL);
            clearInvocations(client);
            shadowOf(handler.getLooper()).idleFor(Trakt.WATCHING_DELAY_MS, TimeUnit.MILLISECONDS);
            verify(client).watching(file, 0);
        } finally {
            handler.removeCallbacks(refresh);
            Player.sPlayer = previous;
        }
    }
}
