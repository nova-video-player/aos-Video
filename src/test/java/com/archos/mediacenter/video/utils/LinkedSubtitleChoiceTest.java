/*
 * Copyright 2026 Courville Software
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.archos.mediacenter.video.utils;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class LinkedSubtitleChoiceTest {

    private static final String VIDEO = "https://a.example/v.m3u8";
    private static final String OTHER = "https://b.example/other.mp4";

    @Test
    public void linkedSubtitlesAreChosenWhenTheUserHasChosenNothing() {
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onOpen();
        choice.onArrived(VIDEO);
        assertTrue(choice.isWanted());
    }

    @Test
    public void aTrackChosenBeforeTheyArriveIsKept() {
        // the video plays, the user picks the embedded English track, the French subtitles arrive
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onOpen();
        choice.onUserChoice(VIDEO);
        choice.onArrived(VIDEO);
        assertFalse(choice.isWanted());
    }

    @Test
    public void choosingNoneCountsAsAChoice() {
        // "none" is reported like any other track
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onUserChoice(VIDEO);
        choice.onArrived(VIDEO);
        assertFalse(choice.isWanted());
    }

    @Test
    public void aChoiceMadeAfterTheyArrivedCancelsTheWait() {
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onArrived(VIDEO);
        assertTrue(choice.isWanted());
        choice.onUserChoice(VIDEO);
        assertFalse(choice.isWanted());
    }

    @Test
    public void theChoiceStaysWhenTheSourceIsOpenedAgain() {
        // a quality or audio change opens the same video again
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onUserChoice(VIDEO);
        choice.onOpen();
        choice.onArrived(VIDEO);
        assertFalse(choice.isWanted());
    }

    @Test
    public void theChoiceForAnotherVideoDoesNotCount() {
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onUserChoice(OTHER);
        choice.onOpen();
        choice.onArrived(VIDEO);
        assertTrue(choice.isWanted());
    }

    @Test
    public void theyAreChosenOnlyOnce() {
        LinkedSubtitleChoice choice = new LinkedSubtitleChoice();
        choice.onArrived(VIDEO);
        choice.done();
        assertFalse(choice.isWanted());
    }
}
