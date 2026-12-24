package org.knouauto.model;

import org.junit.jupiter.api.Test;
import org.knouauto.model.SpeedTrial.Verdict;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 2배속으로 6분 재생해 영상 12분이 지났을 때, 목록이 얼마나 늘었는지로 가려낸다 */
class SpeedTrialTest {

    @Test
    void contentTimeCreditedMeansAccepted() {
        assertEquals(Verdict.ACCEPTED, trial(0, 12).verdict());
        assertEquals(Verdict.ACCEPTED, trial(5, 16).verdict(), "내림 때문에 1분 모자라 보여도");
    }

    @Test
    void realTimeCreditedMeansRejected() {
        assertEquals(Verdict.REJECTED, trial(0, 6).verdict());
        assertEquals(Verdict.REJECTED, trial(3, 10).verdict(), "내림 때문에 1분 많아 보여도");
    }

    @Test
    void unchangedOrUnreadableListIsUnknown() {
        assertEquals(Verdict.UNKNOWN, trial(4, 4).verdict());
        assertEquals(Verdict.UNKNOWN, trial(0, -1).verdict());
    }

    @Test
    void shortVideoCannotTell() {
        assertEquals(Verdict.TOO_SHORT, new SpeedTrial(2, 4, 0, 4, false).verdict());
        assertEquals(Verdict.TOO_SHORT, new SpeedTrial(6, 6, 0, 6, false).verdict(), "배속이 걸리지 않았다");
    }

    private static SpeedTrial trial(int before, int after) {
        return new SpeedTrial(6, 12, before, after, false);
    }
}
