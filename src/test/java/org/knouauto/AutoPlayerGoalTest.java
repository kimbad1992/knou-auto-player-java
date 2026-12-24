package org.knouauto;

import org.junit.jupiter.api.Test;
import org.knouauto.model.StudyItem;
import org.knouauto.model.Video;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 강의 목록의 "N분 / M분"으로 어림한 남은 시간 */
class AutoPlayerGoalTest {

    @Test
    void minutesToGoalFollowsTheSixtyPercentRule() {
        assertEquals(StudyItem.UNKNOWN, AutoPlayer.minutesToGoal(new Video()));
        assertEquals(27, AutoPlayer.minutesToGoal(video(0, 43)), "43분의 60%인 25.8분 + 1분");
        assertEquals(8, AutoPlayer.minutesToGoal(video(19, 43)));
        assertEquals(1, AutoPlayer.minutesToGoal(video(26, 43)), "기준을 막 넘겼어도 조금은 더 본다");
    }

    private static Video video(int studied, int length) {
        Video video = new Video();
        video.setProgress(studied, length);
        return video;
    }
}
