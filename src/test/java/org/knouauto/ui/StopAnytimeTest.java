package org.knouauto.ui;

import org.junit.jupiter.api.Test;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.invoke;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.studyText;

/** 재생하기 전 어느 때든 중지가 듣고 Chrome이 남지 않는지 */
class StopAnytimeTest extends FullRunSupport {

    // 브라우저가 뜨는 중, 로그인하는 중, 과목을 묻기 직전 등 언제 눌러도 멈춘다
    @Test
    void stopWorksAtAnyMomentBeforePlaying() throws Exception {
        campus.courses = List.of(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        for (int delay : new int[]{0, 150, 400, 700, 1000, 1400, 1900, 2500}) {
            onEdt(() -> button("startButton").doClick(0));
            Thread.sleep(delay);
            onEdt(() -> {
                if ((boolean) field(gui, "running")) {
                    invoke(gui, "requestStop");
                }
            });
            await(delay + "ms 뒤에 누른 중지", () -> !running());
            assertEquals("중지했습니다", studyText(gui, "headline"), delay + "ms\n" + logText());
        }
    }
}
