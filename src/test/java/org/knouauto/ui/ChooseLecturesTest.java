package org.knouauto.ui;

import org.junit.jupiter.api.Test;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.model.StudyItem;
import org.knouauto.settings.AutoLoginStore;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.invoke;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.studyText;

/** 수강 화면 안에서 과목을 골라 시작하기 */
class ChooseLecturesTest extends FullRunSupport {

    // 과목을 화면 안에서 골라 시작하고, 고른 것은 다음에 그대로 골라져 있다
    @Test
    void lecturesAreChosenOnThePage() throws Exception {
        campus.courses = List.of(new Course("데이터베이스시스템", List.of(new Clip("1강. 개요", ClipKind.PLAYABLE))),
                new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        onEdt(() -> {
            invoke(gui, "showPage", String.class, "settings");
            button("startButton").doClick(0);
        });
        await("과목 고르기", () -> field(gui, "lectureAnswer") != null);
        StudyPage page = (StudyPage) field(gui, "studyPage");
        assertEquals("수강할 과목", studyText(gui, "headline"));
        assertEquals("2개 중 0개 선택", label("statusLabel"));
        assertFalse(button("startButton").isEnabled(), "고르기 전에는 시작할 수 없다");

        onEdt(() -> {
            JButton toggleAll = (JButton) field(page, "toggleAllButton");
            assertEquals("전체 선택", toggleAll.getText());
            toggleAll.doClick(0);
            assertEquals("2개 중 2개 선택", label("statusLabel"));
            assertEquals("전체 해제", toggleAll.getText());
            toggleAll.doClick(0);
            assertEquals("2개 중 0개 선택", label("statusLabel"));
            assertFalse(button("startButton").isEnabled());
            toggleAll.doClick(0);
            ((JCheckBox) ((List<?>) field(page, "choices")).get(0)).doClick(0);
            assertEquals("전체 선택", toggleAll.getText());
            assertEquals("수강 시작", button("startButton").getText());
            button("startButton").doClick(0);
        });
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"), logText());
        assertEquals(List.of("알고리즘"), page.progress().items().stream().map(StudyItem::lecture).toList());
        assertEquals(List.of("알고리즘"), new AutoLoginStore().loadSelectedLectures());
    }

    @Test
    void choosingCanBeCancelledOrStoppedByClosing() throws Exception {
        campus.courses = List.of(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        onEdt(() -> button("startButton").doClick(0));
        await("과목 고르기", () -> field(gui, "lectureAnswer") != null);
        assertEquals("취소", button("sideButton").getText());
        onEdt(() -> button("sideButton").doClick(0));
        await("끝", () -> !running());
        assertEquals("과목을 고르지 않아 종료했습니다", studyText(gui, "headline"), logText());

        // 고르는 중에 창을 닫으면 기다리던 작업이 끝난다
        onEdt(() -> button("startButton").doClick(0));
        await("과목 고르기", () -> field(gui, "lectureAnswer") != null);
        onEdt(() -> invoke(gui, "requestStop"));
        await("끝", () -> !running());
        assertEquals("중지했습니다", studyText(gui, "headline"), logText());
    }
}
