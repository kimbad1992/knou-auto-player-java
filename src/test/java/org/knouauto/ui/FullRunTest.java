package org.knouauto.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.knouauto.GUI;
import org.knouauto.browser.BrowserLauncher;
import org.knouauto.logger.ColorLogger;
import org.knouauto.login.MockCampus;
import org.knouauto.login.MockCampus.Clip;
import org.knouauto.login.MockCampus.ClipKind;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.settings.AutoLoginStore;
import org.opentest4j.TestAbortedException;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.setField;
import static org.knouauto.ui.UiTestSupport.text;

/**
 * 메인 창에서 '수강 시작'을 눌러 결과가 나올 때까지: 프로그램의 실제 코드와 Chrome(창 숨김)으로 모의 사이트의 강의를 본다.
 * 창은 띄우지 않고, 학교 사이트에는 접속하지 않는다.
 */
class FullRunTest {

    @TempDir
    Path home;

    private String realHome;
    private MockCampus campus;
    private GUI gui;
    private final List<String> savedLogins = new ArrayList<>();

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
        try {
            BrowserLauncher.launch(true, true, null, warning -> {
            }).quit();
        } catch (Exception e) {
            if (Boolean.getBoolean("knou.test.requireBrowser")) {
                throw e;
            }
            throw new TestAbortedException("Chrome을 띄울 수 없어 건너뜁니다: " + e.getMessage());
        }
    }

    @BeforeEach
    void open() throws Exception {
        // 아이디별 Chrome 정보 폴더가 실제 앱의 폴더에 생기지 않게 한다
        realHome = System.setProperty("user.home", home.toString());
        Preferences.userNodeForPackage(AutoLoginStore.class).clear();
        campus = new MockCampus();
        campus.twoFactorRequired = false;
        onEdt(() -> {
            gui = new GUI();
            Object autoPlayer = field(gui, "autoPlayer");
            setField(autoPlayer, "loginUrl", campus.loginUrl());
            setField(autoPlayer, "studyUrl", campus.studyUrl());
            // 비밀번호를 이 컴퓨터의 자격 증명 저장소에 넣지 않는다
            setField(gui, "autoLoginStore", new AutoLoginStore() {
                @Override
                public void save(String userId, String password) {
                    savedLogins.add(userId + "/" + password);
                }
            });
            text(gui, "userIdField").setText(MockCampus.USER_ID);
            text(gui, "passwordField").setText(MockCampus.PASSWORD);
        });
    }

    @AfterEach
    void close() throws Exception {
        try {
            if (running()) {
                onEdt(() -> button("startButton").doClick(0));
                await("정리", () -> !running());
            }
        } finally {
            onEdt(() -> gui.dispose());
            campus.close();
            System.setProperty("user.home", realHome);
        }
        // 어떻게 끝나든 Chrome이 남지 않는다 (남으면 다음 실행에서 전용 정보를 쓸 수 없다)
        List<String> left = ProcessHandle.current().descendants()
                .filter(ProcessHandle::isAlive)
                .map(process -> process.info().command().orElse(""))
                .filter(command -> command.toLowerCase().contains("chrome"))
                .toList();
        assertEquals(List.of(), left);
    }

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
        assertEquals("영상 1개를 보지 못했습니다", label("statusLabel"), logText());
        assertTrue(label("detailLabel").startsWith("4개 중 2개 시청, 1개 건너뜀, 1개 종료 미확인 · "), label("detailLabel"));
        assertFalse(logText().contains("모두 시청"), logText());

        // 다시 시작하면 지난 결과가 사라진다
        onEdt(() -> button("startButton").doClick(0));
        assertEquals("시작하는 중", label("statusLabel"));
    }

    @Test
    void everythingWatchedIsReportedAsComplete() throws Exception {
        start(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.PLAYABLE))));
        await("끝", () -> !running());
        assertEquals("영상을 모두 시청했습니다", label("statusLabel"), logText());
        assertTrue(label("detailLabel").startsWith("1개 시청 · "), label("detailLabel"));
    }

    @Test
    void limitIsReportedWithWhatWasWatched() throws Exception {
        start(new Course("알고리즘", List.of(
                new Clip("1강. 힙 정렬", ClipKind.PLAYABLE), new Clip("2강. 탐색 트리", ClipKind.OVER_LIMIT))));
        await("끝", () -> !running());
        assertEquals("일일 수강 한도에 도달해 종료했습니다", label("statusLabel"), logText());
        assertTrue(label("detailLabel").startsWith("1개 시청 · "), label("detailLabel"));
    }

    @Test
    void stoppingWhilePreparingIsNotFailure() throws Exception {
        start(new Course("알고리즘", List.of(new Clip("1강. 힙 정렬", ClipKind.NEVER_READY))));
        await("재생 준비", () -> logText().contains("▶ 알고리즘"));
        // 재생 창에서 플레이어가 나오기를 기다리는 동안
        Thread.sleep(1500);
        onEdt(() -> button("startButton").doClick(0));
        await("중지", () -> !running());
        assertEquals("중지했습니다", label("statusLabel"), logText());
        assertEquals("", label("detailLabel").strip(), logText());
        assertFalse(logText().contains("×"), logText());
    }

    // ---------------------------------------------------------------- 도우미

    // 모든 과목을 지난번에 고른 것으로 해 두고 시작한다
    private void start(Course... courses) throws Exception {
        campus.courses = List.of(courses);
        new AutoLoginStore().saveSelectedLectures(campus.courses.stream().map(Course::title).toList());
        onEdt(() -> {
            ((JCheckBox) field(gui, "skipLecturePopupCheckBox")).setSelected(true);
            button("startButton").doClick(0);
        });
    }

    private void await(String what, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!condition.call()) {
            assertTrue(System.nanoTime() < deadline, what + "을(를) 기다리다 시간이 지났습니다.\n" + logText());
            Thread.sleep(50);
        }
        onEdt(() -> {
        });
    }

    private boolean running() throws Exception {
        return (boolean) field(gui, "running");
    }

    private JButton button(String name) throws Exception {
        return (JButton) field(gui, name);
    }

    private String label(String name) throws Exception {
        return ((JLabel) field(gui, name)).getText();
    }

    private String logText() throws Exception {
        return ((ColorLogger) field(gui, "log")).getText();
    }
}
