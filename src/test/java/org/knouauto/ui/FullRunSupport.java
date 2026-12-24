package org.knouauto.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.io.TempDir;
import org.knouauto.GUI;
import org.knouauto.browser.BrowserLauncher;
import org.knouauto.logger.ColorLogger;
import org.knouauto.login.MockCampus;
import org.knouauto.login.MockCampus.Course;
import org.knouauto.model.StudyItem.State;
import org.knouauto.model.StudyProgress;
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
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.setField;
import static org.knouauto.ui.UiTestSupport.text;

/**
 * 메인 창에서 '수강 시작'을 눌러 결과가 나올 때까지 돌려 보는 테스트의 바탕: 프로그램의 실제 코드와 Chrome(창 숨김)으로 모의 사이트의 강의를 본다.
 * 창은 띄우지 않고, 학교 사이트에는 접속하지 않는다.
 */
abstract class FullRunSupport {

    @TempDir
    Path home;

    private String realHome;
    MockCampus campus;
    GUI gui;
    final List<String> savedLogins = new ArrayList<>();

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
        // 어떻게 끝나든 Chrome이 남지 않는다 (남으면 다음 실행에서 전용 정보를 쓸 수 없다).
        // chromedriver가 먼저 죽어 떨어져 나온 Chrome도 이 테스트의 정보 폴더로 찾는다
        long deadline = System.nanoTime() + Duration.ofSeconds(3).toNanos();
        while (!browsersLeft().isEmpty() && System.nanoTime() < deadline) {
            Thread.sleep(100);
        }
        assertEquals(List.of(), browsersLeft());
    }

    private List<String> browsersLeft() {
        return Stream.concat(
                        ProcessHandle.current().descendants()
                                .filter(process -> process.info().command().orElse("").toLowerCase().contains("chrome")),
                        ProcessHandle.allProcesses()
                                .filter(process -> process.info().commandLine().orElse("").contains(home.toString())))
                .filter(ProcessHandle::isAlive)
                .map(process -> process.pid() + " " + process.info().command().orElse(""))
                .distinct()
                .toList();
    }

    // ---------------------------------------------------------------- 도우미

    // 모든 과목을 지난번에 고른 것으로 해 두고 시작한다
    void start(Course... courses) throws Exception {
        campus.courses = List.of(courses);
        new AutoLoginStore().saveSelectedLectures(campus.courses.stream().map(Course::title).toList());
        onEdt(() -> {
            ((JCheckBox) field(gui, "skipLecturePopupCheckBox")).setSelected(true);
            button("startButton").doClick(0);
        });
    }

    void await(String what, Callable<Boolean> condition) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(60).toNanos();
        while (!condition.call()) {
            assertTrue(System.nanoTime() < deadline, what + "을(를) 기다리다 시간이 지났습니다.\n" + logText());
            Thread.sleep(50);
        }
        onEdt(() -> {
        });
    }

    boolean running() throws Exception {
        return (boolean) field(gui, "running");
    }

    List<State> states() throws Exception {
        StudyProgress progress = ((StudyPage) field(gui, "studyPage")).progress();
        return IntStream.range(0, progress.items().size()).mapToObj(progress::state).toList();
    }

    JButton button(String name) throws Exception {
        return (JButton) field(gui, name);
    }

    String label(String name) throws Exception {
        return ((JLabel) field(gui, name)).getText();
    }

    String logText() throws Exception {
        return ((ColorLogger) field(gui, "log")).getText();
    }
}
