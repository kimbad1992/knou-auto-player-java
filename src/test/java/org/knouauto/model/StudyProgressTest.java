package org.knouauto.model;

import org.junit.jupiter.api.Test;
import org.knouauto.model.StudyItem.State;

import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StudyProgressTest {

    private final StudyProgress progress = new StudyProgress(List.of(
            new StudyItem("데이터베이스시스템", "6강", 25),
            new StudyItem("데이터베이스시스템", "7강", 26),
            new StudyItem("알고리즘", "5강", 25),
            new StudyItem("알고리즘", "6강", 29)));

    @Test
    void countsWhatIsLeft() {
        assertEquals(4, progress.remaining());
        assertEquals(105, progress.totalMinutesLeft());

        progress.mark(0, State.DONE);
        progress.mark(1, State.PLAYING);
        progress.playingSecondsLeft(450);
        assertEquals(3, progress.remaining());
        assertEquals(1, progress.playing());
        assertEquals(8, progress.minutesLeft(1), "7분 30초는 8분");
        assertEquals(8 + 25 + 29, progress.totalMinutesLeft());
        assertEquals(1, progress.unwatched("데이터베이스시스템"));
    }

    @Test
    void lectureIsCompleteOnlyWhenEveryEndingIsConfirmed() {
        progress.mark(0, State.DONE);
        progress.mark(1, State.UNCONFIRMED);
        assertEquals(0, progress.unwatched("데이터베이스시스템"));
        assertFalse(progress.complete("데이터베이스시스템"));
        progress.mark(1, State.DONE);
        assertTrue(progress.complete("데이터베이스시스템"));
    }

    @Test
    void failedAndLimitedVideosAreNotLeftForThisRun() {
        progress.mark(0, State.FAILED);
        progress.mark(2, State.LIMITED);
        progress.mark(3, State.LIMITED);
        assertEquals(1, progress.remaining());
        assertEquals(26, progress.totalMinutesLeft());
        assertEquals(Set.of("데이터베이스시스템"), progress.failedLectures());
        assertEquals(List.of("6강"), progress.failed().stream().map(StudyItem::title).toList());
        assertEquals(2, progress.unwatched("알고리즘"));

        progress.mark(1, State.DONE);
        assertEquals(0, progress.remaining());
        assertTrue(progress.anyLeftForLater(), "한도로 미룬 영상이 남아 있다");
        progress.mark(2, State.DONE);
        progress.mark(3, State.SKIPPED);
        assertFalse(progress.anyLeftForLater());
    }

    // 하나라도 모르면 짧게 어림하지 않고 모른다고 한다
    @Test
    void totalIsUnknownWhenAnyVideoIsUnknown() {
        StudyProgress partly = new StudyProgress(List.of(
                new StudyItem("알고리즘", "1강", 10), new StudyItem("알고리즘", "2강", StudyItem.UNKNOWN)));
        assertEquals(StudyItem.UNKNOWN, partly.totalMinutesLeft());
        partly.mark(1, State.DONE);
        assertEquals(10, partly.totalMinutesLeft());
    }

    @Test
    void roughTimesReadNaturally() {
        assertEquals("약 1분", StudyProgress.roughDuration(0));
        assertEquals("약 8분", StudyProgress.roughDuration(8));
        assertEquals("약 30분", StudyProgress.roughDuration(26));
        assertEquals("약 1시간", StudyProgress.roughDuration(58));
        assertEquals("약 1시간 30분", StudyProgress.roughDuration(89));
        assertEquals("오후 5:20쯤 끝남", StudyProgress.roughEnd(LocalTime.of(15, 50), 89));
        assertEquals("내일 오전 1:05쯤 끝남", StudyProgress.roughEnd(LocalTime.of(23, 0), 124));
        assertEquals("내일 오전 12:00쯤 끝남", StudyProgress.roughEnd(LocalTime.of(23, 58), 1));
        assertEquals("2일 뒤 오전 9:00쯤 끝남", StudyProgress.roughEnd(LocalTime.of(9, 0), 48 * 60));
        assertEquals("오후 12:05", StudyProgress.clock(LocalTime.of(12, 5)));
    }
}
