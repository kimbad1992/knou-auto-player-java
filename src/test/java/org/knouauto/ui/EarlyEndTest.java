package org.knouauto.ui;

import org.junit.jupiter.api.Test;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.model.StudyItem.State;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.studyText;

/** 한도와 중지로 도중에 끝났을 때 결과를 사실대로 알려 주는지 */
class EarlyEndTest extends FullRunSupport {

    @Test
    void limitIsReportedWithWhatWasWatched() throws Exception {
        start(new Course("알고리즘", List.of(
                        new Clip("1강. 힙 정렬", ClipKind.PLAYABLE), new Clip("2강. 탐색 트리", ClipKind.OVER_LIMIT),
                        new Clip("3강. 그래프", ClipKind.PLAYABLE))),
                new Course("운영체제", List.of(new Clip("1강. 프로세스", ClipKind.PLAYABLE))));
        await("끝", () -> !running());
        assertEquals("일일 수강 한도에 도달해 종료했습니다", studyText(gui, "headline"), logText());
        assertTrue(studyText(gui, "detail").startsWith("2개 시청 · "), studyText(gui, "detail"));
        // 한도에 도달한 과목의 남은 영상은 보지 않고 다음 과목으로 넘어간다
        assertEquals(List.of(State.DONE, State.LIMITED, State.LIMITED, State.DONE), states());
    }

    // 도중에 멈춘 뒤에는 실패한 것만이 아니라 남은 영상도 봐야 하므로 평소처럼 시작한다
    @Test
    void retryIsOfferedOnlyWhenNothingElseIsLeft() throws Exception {
        start(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.NO_PLAY_BUTTON),
                new Clip("2강. 탐색 트리", ClipKind.NEVER_READY))));
        await("두 번째 영상", () -> logText().contains("▶ 알고리즘 · 2강"));
        onEdt(() -> button("startButton").doClick(0));
        await("중지", () -> !running());
        assertEquals(List.of(State.FAILED, State.WAITING), states());
        assertEquals("수강 시작", button("startButton").getText());
        assertFalse(button("sideButton").isVisible());
    }

    @Test
    void stoppingWhilePreparingIsNotFailure() throws Exception {
        start(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.NEVER_READY))));
        await("재생 준비", () -> logText().contains("▶ 알고리즘"));
        // 재생 창에서 플레이어가 나오기를 기다리는 동안
        Thread.sleep(1500);
        onEdt(() -> button("startButton").doClick(0));
        await("중지", () -> !running());
        assertEquals("중지했습니다", studyText(gui, "headline"), logText());
        assertEquals("", studyText(gui, "detail").strip(), logText());
        assertEquals(List.of(State.WAITING), states());
        assertFalse(logText().contains("×"), logText());
    }
}
