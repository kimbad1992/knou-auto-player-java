package org.knouauto.ui;

import org.junit.jupiter.api.Test;
import org.knouauto.login.MockCampus;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.model.StudyItem.State;
import org.knouauto.settings.AutoLoginStore;

import javax.swing.JCheckBox;
import javax.swing.JLabel;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.studyText;

/** 처음부터 끝까지 돌렸을 때 결과를 사실대로 알려 주는지 */
class FullRunTest extends FullRunSupport {

    @Test
    void mixedResultIsReportedAsItIs() throws Exception {
        start(new Course("데이터베이스시스템", List.of(
                        new Clip("1강. 개요", ClipKind.WATCHED),
                        new Clip("2강. 관계 모델", ClipKind.PLAYABLE, "1분 / 1분"),
                        new Clip("3강. 관계 대수", ClipKind.NO_END_CONFIRM),
                        new Clip("4강. 정규화", ClipKind.PLAYABLE, "39분 / 40분"),
                        new Clip("5강. 트랜잭션", ClipKind.WAITING))),
                new Course("알고리즘", List.of(
                        new Clip("1강. 힙 정렬", ClipKind.NO_PLAY_BUTTON))));
        // 로그인한 뒤에 켠 자동 로그인은 바로 저장된다
        await("로그인", () -> logText().contains("로그인 완료"));
        onEdt(() -> ((JCheckBox) field(gui, "autoLoginCheckBox")).doClick(0));
        assertEquals(List.of(MockCampus.USER_ID + "/" + MockCampus.PASSWORD), savedLogins);

        await("끝", () -> !running());
        assertEquals("영상 1개를 보지 못했습니다", studyText(gui, "headline"), logText());
        assertTrue(studyText(gui, "detail").startsWith("4개 중 2개 시청, 1개 건너뜀, 1개 종료 미확인 · "),
                studyText(gui, "detail"));
        assertFalse(logText().contains("모두 시청"), logText());
        assertEquals(List.of(State.DONE, State.UNCONFIRMED, State.SKIPPED, State.FAILED), states());

        // 보지 못한 과목만 묻지 않고 다시 본다. 지난 결과는 사라진다
        assertEquals("1개 다시 보기", button("startButton").getText());
        assertEquals("알고리즘 · 1강. 힙 정렬", label("detailLabel"));
        assertTrue(button("sideButton").isVisible());
        assertEquals("과목 고르기", button("sideButton").getText());
        onEdt(() -> ((JCheckBox) field(gui, "skipLecturePopupCheckBox")).setSelected(false));
        campus.courses = List.of(campus.courses.get(0),
                new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        // 누른 직후를 본다. 밖에서 읽으면 이미 다음 단계로 넘어가 있을 수 있다
        onEdt(() -> {
            button("startButton").doClick(0);
            assertEquals("시작하는 중", ((JLabel) field(gui, "statusLabel")).getText());
        });
        assertEquals("강의 목록", studyText(gui, "headline"));
        await("다시 보기", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertEquals(List.of(State.DONE), states());
        assertEquals("수강 시작", button("startButton").getText());
        assertEquals(List.of("데이터베이스시스템", "알고리즘"), new AutoLoginStore().loadSelectedLectures(),
                "다시 보기는 지난번에 고른 과목을 바꾸지 않는다");
    }

    @Test
    void everythingWatchedIsReportedAsComplete() throws Exception {
        start(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertTrue(studyText(gui, "detail").startsWith("1개 시청 · "), studyText(gui, "detail"));
    }
}
