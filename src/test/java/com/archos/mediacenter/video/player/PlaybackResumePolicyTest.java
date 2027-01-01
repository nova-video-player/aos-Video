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

package com.archos.mediacenter.video.player;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PlaybackResumePolicyTest {

    @Test
    public void backgroundCheckpointWinsOverOriginalExplicitPosition() {
        assertEquals(PlaybackResumePolicy.StartupSource.CHECKPOINT,
                PlaybackResumePolicy.chooseStartupSource(false, 25_000, 10_000, -1));
    }

    @Test
    public void continuingSessionKeepsLivePositionInsteadOfOriginalExplicitPosition() {
        assertEquals(PlaybackResumePolicy.StartupSource.RETAINED_LIVE,
                PlaybackResumePolicy.chooseStartupSource(true, -1, 10_000, 25_000));
    }

    @Test
    public void freshLaunchStillUsesExplicitPosition() {
        assertEquals(PlaybackResumePolicy.StartupSource.EXPLICIT,
                PlaybackResumePolicy.chooseStartupSource(false, -1, 10_000, -1));
    }

    @Test
    public void retainedLiveSelectionSurvivesDefaultDatabaseMetadata() {
        assertTrue(PlaybackResumePolicy.shouldPreserveLiveSelection(true, true));
        assertFalse(PlaybackResumePolicy.shouldPreserveLiveSelection(false, true));
    }

    @Test
    public void externalLaunchStartsANewSessionUnlessThisIsLifecycleReattachment() {
        assertTrue(PlaybackResumePolicy.startsNewExternalSession(-1, true));
        assertFalse(PlaybackResumePolicy.startsNewExternalSession(25_000, true));
        assertFalse(PlaybackResumePolicy.startsNewExternalSession(-1, false));
    }

    @Test
    public void launchGenerationDistinguishesSameUriCommandFromReattachment() {
        assertTrue(PlaybackResumePolicy.isContinuingLaunch(true, "launch-a", "launch-a"));
        assertFalse(PlaybackResumePolicy.isContinuingLaunch(true, "launch-a", "launch-b"));
        assertFalse(PlaybackResumePolicy.isContinuingLaunch(false, "launch-a", "launch-a"));
        assertTrue(PlaybackResumePolicy.isContinuingLaunch(true, null, null));

        assertTrue(PlaybackResumePolicy.mayRestoreCheckpoint(false, null, "launch-a"));
        assertTrue(PlaybackResumePolicy.mayRestoreCheckpoint(true, "launch-a", "launch-a"));
        assertFalse(PlaybackResumePolicy.mayRestoreCheckpoint(true, "launch-b", "launch-a"));
    }

    @Test
    public void externalStartOverIsNotReplacedBySameUriDatabaseResume() {
        assertFalse(PlaybackResumePolicy.shouldPromoteSameUriToLastPosition(0, 3, true));
        assertTrue(PlaybackResumePolicy.shouldPromoteSameUriToLastPosition(0, 3, false));
        assertFalse(PlaybackResumePolicy.shouldPromoteSameUriToLastPosition(3, 3, false));
    }

    @Test
    public void externalResultFallsBackFromLiveStateToLifecycleCheckpoint() {
        assertEquals(30_000, PlaybackResumePolicy.chooseExternalResultPosition(
                30_000, 20_000, 10_000));
        assertEquals(20_000, PlaybackResumePolicy.chooseExternalResultPosition(
                -1, 20_000, 10_000));
        assertEquals(10_000, PlaybackResumePolicy.chooseExternalResultPosition(
                -1, -1, 10_000));
        assertEquals(0, PlaybackResumePolicy.chooseExternalResultPosition(-1, -1, -1));
        assertEquals(0, PlaybackResumePolicy.chooseExternalResultPosition(0, -1, 10_000));
    }

    @Test
    public void databaseResumeRequiresPriorPlayUnlessRemoteWasExplicitlyRequested() {
        assertFalse(PlaybackResumePolicy.isDatabaseResumeEligible(0, 1, 3));
        assertTrue(PlaybackResumePolicy.isDatabaseResumeEligible(1, 1, 3));
        assertTrue(PlaybackResumePolicy.isDatabaseResumeEligible(0, 3, 3));
    }

    @Test
    public void pauseIsRestoredOnlyForARecreatedCheckpointOfTheSameUri() {
        assertTrue(PlaybackResumePolicy.isPausedSession(true, 25_000, "file", "file"));
        assertFalse(PlaybackResumePolicy.isPausedSession(true, -1, "file", "file"));
        assertFalse(PlaybackResumePolicy.isPausedSession(true, 25_000, "old", "new"));
    }

    @Test
    public void contentLaunchSessionFollowsResolvedFileUri() {
        String launch = "content://com.archos.media.videocommunity/external/video/media/7";
        String file = "smb://server/show/S01E01.mkv";
        assertEquals(file, PlaybackResumePolicy.sessionUriAfterResolve(launch, launch, file));
        assertEquals(file, PlaybackResumePolicy.sessionUriAfterResolve(file, file, file));
        assertEquals("smb://server/other.mkv",
                PlaybackResumePolicy.sessionUriAfterResolve("smb://server/other.mkv", launch, file));
    }

    @Test
    public void externalResultSaysWhoEndedPlayback() {
        assertEquals("playback_completion", PlaybackResumePolicy.externalResultEndBy(true, true));
        assertEquals("playback_completion", PlaybackResumePolicy.externalResultEndBy(true, false));
        assertEquals("user", PlaybackResumePolicy.externalResultEndBy(false, true));
    }

    @Test
    public void externalResultOmitsEndByWhenDurationIsAPlaceholder() {
        assertEquals(null, PlaybackResumePolicy.externalResultEndBy(false, false));
    }
}
