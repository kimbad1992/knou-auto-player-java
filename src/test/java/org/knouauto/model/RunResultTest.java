package org.knouauto.model;

import org.junit.jupiter.api.Test;
import org.knouauto.model.RunResult.Counts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 빠짐없이 봤을 때만 모두 시청했다고 하는지 */
class RunResultTest {

    @Test
    void everyVideoWatched() {
        RunResult result = RunResult.finished(new Counts(5, 0, 0, 0), "2시간 3분");
        assertEquals("영상을 모두 시청했습니다 · 5개 시청 · 2시간 3분", result.logLine());
        assertTrue(result.complete());
    }

    @Test
    void mixedCountsAddUp() {
        assertEquals("영상 1개를 보지 못했습니다 · 6개 중 3개 시청, 2개 건너뜀, 1개 종료 미확인 · 1시간",
                RunResult.finished(new Counts(3, 1, 2, 1), "1시간").logLine());
        assertEquals("일일 수강 한도에 도달해 종료했습니다 · 3개 시청, 1개 종료 미확인 · 1시간",
                RunResult.endedEarly("일일 수강 한도에 도달해 종료했습니다", false, new Counts(3, 0, 0, 1), "1시간").logLine());
    }

    @Test
    void failedVideoIsNotCompletion() {
        RunResult result = RunResult.finished(new Counts(4, 1, 0, 0), "1시간 52분");
        assertEquals("영상 1개를 보지 못했습니다 · 5개 중 4개 시청 · 1시간 52분", result.logLine());
        assertTrue(result.problem());
    }

    @Test
    void skippedVideoIsNotCompletion() {
        RunResult result = RunResult.finished(new Counts(4, 0, 2, 0), "1시간");
        assertEquals("영상 2개를 건너뛰었습니다 · 6개 중 4개 시청 · 1시간", result.logLine());
        assertFalse(result.problem());
        assertFalse(result.complete());
    }

    @Test
    void unconfirmedEndingIsNotCompletion() {
        RunResult result = RunResult.finished(new Counts(3, 0, 0, 1), "1시간");
        assertEquals("학습 종료 1개를 확인하지 못했습니다 · 3개 시청 · 1시간", result.logLine());
        assertTrue(result.problem());
    }

    @Test
    void nothingToWatch() {
        assertEquals("볼 영상이 없어 종료했습니다", RunResult.finished(new Counts(0, 0, 0, 0), "10초").logLine());
    }

    @Test
    void endedEarlyDoesNotClaimTotal() {
        assertEquals("중지했습니다 · 2개 시청, 1개 실패 · 40분",
                RunResult.endedEarly("중지했습니다", false, new Counts(2, 1, 0, 0), "40분").logLine());
        assertEquals("중지했습니다",
                RunResult.endedEarly("중지했습니다", false, new Counts(0, 0, 1, 0), "1분").logLine());
    }
}
