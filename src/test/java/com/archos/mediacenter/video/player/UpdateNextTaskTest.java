package com.archos.mediacenter.video.player;

import android.app.Application;
import android.content.ContentResolver;
import android.database.MatrixCursor;
import android.net.Uri;

import com.archos.mediaprovider.video.VideoStore;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@RunWith(RobolectricTestRunner.class)
@Config(application = Application.class, manifest = Config.NONE, sdk = 30)
public class UpdateNextTaskTest {
    @Test
    public void bingeTriesSameFolderFirstThenOtherDistinctCopiesOfOnlyThatEpisode() {
        ContentResolver resolver = mock(ContentResolver.class);
        MatrixCursor current = new MatrixCursor(new String[]{"_data", "_id", "e_episode", "s_id", "e_season"});
        current.addRow(new Object[]{"smb://nas/E06.mkv", 10, 6, 21, 3});
        MatrixCursor next = new MatrixCursor(new String[]{"_id", "_data", "e_season", "e_episode"});
        next.addRow(new Object[]{11, "smb://old/E07.mkv", 3, 7});
        next.addRow(new Object[]{12, "smb://old/E07.mkv", 3, 7});
        next.addRow(new Object[]{13, "smb://nas/E07.mkv", 3, 7});
        next.addRow(new Object[]{14, "smb://nas/other/E07.mkv", 3, 7});
        next.addRow(new Object[]{15, "smb://nas/E07-alt.mkv", 3, 7});
        next.addRow(new Object[]{16, "smb://nas/E08.mkv", 3, 8});
        when(resolver.query(eq(VideoStore.Video.Media.EXTERNAL_CONTENT_URI), any(), anyString(),
                any(), anyString())).thenReturn(current, next);

        UpdateNextTask task = new UpdateNextTask(resolver, null, Uri.parse("smb://nas/E06.mkv"), null, -1, -1);
        UpdateNextTask.Result result = task.run(false, true);

        assertEquals(13, result.id);
        assertEquals(Uri.parse("smb://nas/E07.mkv"), result.uri);
        assertEquals(15, result.nextCopy.id);
        assertEquals(11, result.nextCopy.nextCopy.id);
        assertEquals(14, result.nextCopy.nextCopy.nextCopy.id);
        assertNull(result.nextCopy.nextCopy.nextCopy.nextCopy);
    }
}
