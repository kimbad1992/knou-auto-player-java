package org.knouauto.ui;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.model.StudyItem.State;

import java.util.List;
import java.util.Map;
import java.util.function.LongSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.setField;
import static org.knouauto.ui.UiTestSupport.studyText;

/**
 * 배속(테스트 기능): 사이트가 인정하는지 첫 영상으로 확인하고, 어느 쪽이든 수강을 잃지 않는지.
 * 20분짜리 영상을 기다리지 않도록 프로그램의 시계만 120배 빨리 가게 한다.
 */
class PlaybackSpeedTest extends FullRunSupport {

    private static final int CLOCK_SPEED = 120;

    @BeforeEach
    void chooseDoubleSpeed() throws Exception {
        long start = System.currentTimeMillis();
        LongSupplier fast = () -> start + (System.currentTimeMillis() - start) * CLOCK_SPEED;
        onEdt(() -> {
            setField(field(gui, "autoPlayer"), "clock", fast);
            ((SegmentedControl) field(gui, "speedChoice")).setSelectedIndex(2);
        });
    }

    // 영상의 시간만큼 인정하는 사이트: 첫 영상에서 확인한 뒤로는 묻지 않고 계속 2배로 본다
    @Test
    void acceptedSpeedIsUsedForTheRest() throws Exception {
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.LONG, "0분 / 20분", List.of("13분 / 20분 완료")),
                new Clip("2강. 탐색 트리", ClipKind.LONG, "0분 / 20분", List.of("13분 / 20분 완료")))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertEquals(List.of(State.DONE, State.DONE), states());
        assertEquals(1, count("학습 시간 "), logText());
        assertTrue(logText().contains("배속이 인정됩니다 · 2배속으로 7분 재생, 학습 시간 13분 늘어남"), logText());
        assertEquals(Map.of("0-0", 1, "0-1", 1), campus.studyEnds, "영상마다 한 번씩만 본다");
        assertEquals(List.of("2", "2"), campus.endSpeeds);
    }

    // 실제로 흐른 시간만 세는 사이트: 모자란 만큼 1배로 마저 보고, 나머지도 1배로 본다
    @Test
    void rejectedSpeedFallsBackWithoutLosingTheVideo() throws Exception {
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.LONG, "0분 / 20분", List.of("7분 / 20분", "13분 / 20분 완료")),
                new Clip("2강. 탐색 트리", ClipKind.LONG, "0분 / 20분", List.of("13분 / 20분 완료")))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertTrue(studyText(gui, "detail").startsWith("2개 시청"), studyText(gui, "detail"));
        assertTrue(logText().contains("배속이 인정되지 않아 1배로 봅니다 · 2배속으로 7분 재생, 학습 시간 7분 늘어남"), logText());
        assertTrue(logText().contains("지금까지 7분 학습 · 기준까지 6분 더 재생\n"), logText());
        assertEquals(1, count("학습 시간 "), logText());
        assertEquals(Map.of("0-0", 2, "0-1", 1), campus.studyEnds, "첫 영상만 두 번 나눠 본다");
        assertEquals(List.of("2", "1", "1"), campus.endSpeeds, "플레이어에 남은 배속도 푼다");
    }

    // 배속을 막는 플레이어: 처음부터 1배로 세므로 모자라지 않는다
    @Test
    void playerThatRefusesSpeedIsWatchedNormally() throws Exception {
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.LONG_FIXED_SPEED, "0분 / 20분", List.of("13분 / 20분 완료")))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertTrue(logText().contains("배속 재생이 되지 않아 1배로 봅니다."), logText());
        assertFalse(logText().contains("학습 시간 "), logText());
    }

    // 학습 시간이 목록에 나오지 않는 사이트: 인정됐는지 모르므로 봤다고 하지 않고, 나머지는 1배로 본다
    @Test
    void unreadableListIsNotReportedAsDone() throws Exception {
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.LONG),
                new Clip("2강. 탐색 트리", ClipKind.LONG))));
        await("끝", () -> !running());
        assertEquals(List.of(State.UNCONFIRMED, State.DONE), states(), logText());
        assertTrue(logText().contains("배속이 인정되는지 알 수 없어 1배로 봅니다"), logText());
        assertEquals(List.of("2", "1"), campus.endSpeeds);
    }

    // 1배를 고르면 배속과 관련된 일은 아무것도 하지 않는다
    @Test
    void normalSpeedNeverTouchesThePlayer() throws Exception {
        onEdt(() -> ((SegmentedControl) field(gui, "speedChoice")).setSelectedIndex(0));
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.LONG, "0분 / 20분", List.of("13분 / 20분 완료")))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertFalse(logText().contains("배속"), logText());
        assertEquals(List.of("1"), campus.endSpeeds);
    }

    private int count(String text) throws Exception {
        return logText().split(text, -1).length - 1;
    }
}
