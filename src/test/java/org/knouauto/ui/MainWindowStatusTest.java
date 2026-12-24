package org.knouauto.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.knouauto.AutoPlayer;
import org.knouauto.GUI;
import org.knouauto.logger.ColorLogger;
import org.knouauto.model.RunResult;
import org.knouauto.model.StudyItem;
import org.knouauto.settings.AutoLoginStore;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.WebElement;

import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.prefs.Preferences;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.invoke;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.setField;
import static org.knouauto.ui.UiTestSupport.studyText;
import static org.knouauto.ui.UiTestSupport.text;

/** 메인 창이 지금 상태를 사실대로 알려 주는지. (창은 띄우지 않고, 학교 사이트에도 접속하지 않는다) */
class MainWindowStatusTest {

    private static final List<String> OPTIONS = List.of("headlessCheckBox", "muteAudioCheckBox",
            "overLimitCheckBox", "skipLecturePopupCheckBox");

    private GUI gui;

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
    }

    @BeforeEach
    void open() throws Exception {
        Preferences.userNodeForPackage(AutoLoginStore.class).clear();
        reopen();
        onEdt(() -> {
            text(gui, "userIdField").setText("tester01");
            text(gui, "passwordField").setText("mock-pass-1!");
        });
    }

    @AfterEach
    void close() throws Exception {
        onEdt(() -> gui.dispose());
    }

    // ---------------------------------------------------------------- 1·2. 끝난 결과

    @Test
    void failureStaysAfterRun() throws Exception {
        finishRun(4, 1);
        assertEquals("영상 1개를 보지 못했습니다", studyText(gui, "headline"));
        assertEquals("5개 중 4개 시청 · 1시간 52분", studyText(gui, "detail"));
        // 설정 화면을 보고 있어도 끝난 것을 알 수 있다
        assertTrue(label("statusLabel").endsWith("에 끝남"), label("statusLabel"));
        assertEquals("영상 1개를 보지 못했습니다", label("detailLabel"));
        assertFalse(logText().contains("모두 시청"), logText());
    }

    @Test
    void completionStaysAfterRun() throws Exception {
        finishRun(4, 0);
        assertEquals("영상을 모두 시청했습니다", studyText(gui, "headline"));
        assertEquals("4개 시청 · 1시간 52분", studyText(gui, "detail"));
        assertEquals("영상을 모두 시청했습니다", label("detailLabel"));
    }

    @Test
    void resultStaysUntilNextStartAndMatchesLog() throws Exception {
        finishRun(4, 1);
        assertTrue(logText().strip().endsWith("영상 1개를 보지 못했습니다 · 5개 중 4개 시청 · 1시간 52분"), logText());

        // 비밀번호를 지우면 시작할 수 없는 까닭이 먼저고, 다시 채우면 결과가 돌아온다
        onEdt(() -> text(gui, "passwordField").setText(""));
        assertEquals("아이디와 비밀번호를 입력해 주세요", label("detailLabel"));
        onEdt(() -> text(gui, "passwordField").setText("mock-pass-1!"));
        assertEquals("영상 1개를 보지 못했습니다", label("detailLabel"));
    }

    @Test
    void failedLoginShowsCauseOnPage() throws Exception {
        AutoPlayer autoPlayer = (AutoPlayer) field(gui, "autoPlayer");
        invoke(autoPlayer, "endByProblem", String.class, "로그인하지 못해 종료했습니다");
        setField(autoPlayer, "stopCause", "로그인 응답이 없습니다. 잠시 후 다시 시도해 주세요.");
        finishRun(0, 0);
        assertEquals("로그인하지 못해 종료했습니다", studyText(gui, "headline"));
        assertEquals("로그인하지 못해 종료했습니다", label("detailLabel"));
        assertEquals("로그인 응답이 없습니다. 잠시 후 다시 시도해 주세요.", message());

        // 알려 줄 까닭이 따로 없으면 어디서 볼지 알린다
        setField(autoPlayer, "stopCause", "");
        finishRun(0, 0);
        assertEquals("자세한 기록에서 까닭을 확인해 주세요.", message());
    }

    private String message() throws Exception {
        JPanel holder = (JPanel) field(field(gui, "studyPage"), "messageHolder");
        return ((WrapText) holder.getComponent(0)).getText();
    }

    @Test
    void rejectedAccountTakesPriorityOverResult() throws Exception {
        onEdt(() -> setField(gui, "loginRejected", true));
        AutoPlayer autoPlayer = (AutoPlayer) field(gui, "autoPlayer");
        setField(autoPlayer, "stopCause", "5회 틀려 계정이 잠겼습니다.");
        invoke(autoPlayer, "endByProblem", String.class, "로그인하지 못해 종료했습니다");
        finishRun(0, 0);
        JComponent errorRow = (JComponent) field(gui, "accountErrorRow");
        assertTrue(errorRow.isVisible(), "입력칸 바로 밑에서 알린다");
        assertEquals("5회 틀려 계정이 잠겼습니다.", ((WrapText) field(gui, "accountError")).getText(), "사이트가 말한 까닭 그대로");
        assertEquals("tester01", label("statusLabel"), "지난 실패 대신 다시 시작할 수 있는 상태");

        // 고치기 시작하면 지난 실패가 다시 나오지 않는다
        onEdt(() -> text(gui, "passwordField").setText("mock-pass-2!"));
        assertEquals("tester01", label("statusLabel"));
        assertFalse(errorRow.isVisible());
    }

    // ---------------------------------------------------------------- 3. 진행 막대

    @Test
    void progressIsFullWhenVideoReachesItsGoal() throws Exception {
        onEdt(() -> invoke(gui, "setRunning", boolean.class, true));
        // 길이 2초짜리 영상이 계속 재생되는 플레이어. 60%인 1.2초를 재생하면 다음 영상으로 넘어간다
        JavascriptExecutor player = (JavascriptExecutor) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{JavascriptExecutor.class}, (proxy, method, args) ->
                        ((String) args[0]).contains("jwplayer") ? List.of("playing", 1.0, 2.0, 1.0) : Boolean.FALSE);
        AutoPlayer autoPlayer = (AutoPlayer) field(gui, "autoPlayer");
        setField(autoPlayer, "js", player);

        Method watch = AutoPlayer.class.getDeclaredMethod("watchingVideo", String.class, WebElement.class, long.class);
        watch.setAccessible(true);
        assertEquals(null, watch.invoke(autoPlayer, "과목 :: 1강", null, -1L));

        onEdt(() -> {
        });
        assertEquals(100, ((RunBar) field(gui, "progressBar")).getValue());
        assertEquals("1강", label("statusLabel"));
        assertEquals("과목", label("detailLabel"));
        assertEquals("00:00 남음", label("timeLabel"));
        setField(autoPlayer, "isPlayingVideo", false);
    }

    // ---------------------------------------------------------------- 4. 수강 방식 저장

    @Test
    void optionsAreKeptWithoutAutoLogin() throws Exception {
        onEdt(() -> {
            option("muteAudioCheckBox").doClick(0);
            option("skipLecturePopupCheckBox").doClick(0);
        });
        reopen();
        assertFalse(option("muteAudioCheckBox").isSelected(), "음소거를 껐다");
        assertTrue(option("skipLecturePopupCheckBox").isSelected(), "이전 선택으로 바로 시작을 켰다");
        assertTrue(option("headlessCheckBox").isSelected(), "건드리지 않은 것은 처음 값");
        assertFalse(option("autoLoginCheckBox").isSelected(), "자동 로그인은 켜지지 않는다");
    }

    // 다 본 뒤 Chrome이 늦게 닫혀도 남은 시간이 있는 것처럼 보이지 않는다
    @Test
    void nothingIsLeftWhileFinishing() throws Exception {
        onEdt(() -> {
            invoke(gui, "setRunning", boolean.class, true);
            gui.onStudyItems(List.of(new StudyItem("알고리즘", "1강. 힙 정렬", 9)));
            gui.onStudyItem(0, StudyItem.State.PLAYING, null);
            gui.onProgress("알고리즘 :: 1강. 힙 정렬", 30, 95);
        });
        assertTrue(studyText(gui, "headline").endsWith("남음"), studyText(gui, "headline"));
        onEdt(() -> {
            gui.onStudyItem(0, StudyItem.State.DONE, null);
            gui.onStatus("Chrome 닫는 중");
        });
        assertEquals("마무리하는 중", studyText(gui, "headline"));
        assertFalse(studyText(gui, "detail").contains("영상 1개"), studyText(gui, "detail"));
        assertEquals("Chrome 닫는 중", label("statusLabel"));
        assertFalse(((JLabel) field(gui, "timeLabel")).isVisible() && label("timeLabel").contains("남음"), label("timeLabel"));
    }

    // 재생 속도는 처음에 1배이고, 바꾸면 다음에도 그대로다. 수강 중에는 바꿀 수 없다
    @Test
    void playbackSpeedIsKeptAndLockedWhileRunning() throws Exception {
        assertEquals(0, speedChoice().getSelectedIndex());
        onEdt(() -> speedChoice().setSelectedIndex(2));
        reopen();
        assertEquals(2, speedChoice().getSelectedIndex());
        assertTrue(option("muteAudioCheckBox").isSelected(), "다른 설정은 그대로");
        onEdt(() -> {
            text(gui, "userIdField").setText("tester01");
            text(gui, "passwordField").setText("mock-pass-1!");
        });
        assertTrue(label("detailLabel").endsWith("2배속"), label("detailLabel"));
        onEdt(() -> invoke(gui, "setRunning", boolean.class, true));
        assertFalse(speedChoice().isEnabled());
    }

    private SegmentedControl speedChoice() throws Exception {
        return (SegmentedControl) field(gui, "speedChoice");
    }

    @Test
    void turningOffAutoLoginKeepsOptions() throws Exception {
        onEdt(() -> {
            option("muteAudioCheckBox").doClick(0);
            option("autoLoginCheckBox").doClick(0);
            option("autoLoginCheckBox").doClick(0);
        });
        reopen();
        assertFalse(option("muteAudioCheckBox").isSelected());
    }

    // 전에 자동 로그인을 쓰던 사람의 설정은 그대로 읽는다. (저장하는 이름이 바뀌지 않았다)
    @Test
    void optionsSavedByOlderVersionAreRead() throws Exception {
        Preferences prefs = Preferences.userNodeForPackage(AutoLoginStore.class);
        prefs.putBoolean("autoLogin", true);
        prefs.put("userId", "tester01");
        prefs.putBoolean("headless", false);
        prefs.putBoolean("muteAudio", true);
        prefs.putBoolean("overLimit", false);
        prefs.putBoolean("skipLecturePopup", true);
        reopen();
        assertFalse(option("headlessCheckBox").isSelected());
        assertTrue(option("muteAudioCheckBox").isSelected());
        assertFalse(option("overLimitCheckBox").isSelected());
        assertTrue(option("skipLecturePopupCheckBox").isSelected());
        assertEquals("tester01", new AutoLoginStore().loadUserId().orElseThrow());
    }

    // ---------------------------------------------------------------- 5. 수강 중의 스위치

    @Test
    void optionsAreLockedWhileRunning() throws Exception {
        onEdt(() -> invoke(gui, "setRunning", boolean.class, true));
        for (String name : OPTIONS) {
            assertFalse(option(name).isEnabled(), name);
        }
        assertTrue(((JLabel) field(gui, "optionsLockedLabel")).isVisible());
        assertTrue(option("autoLoginCheckBox").isEnabled(), "자동 로그인은 수강 중에도 끌 수 있다");
        onEdt(() -> invoke(gui, "setRunning", boolean.class, false));
        assertFalse(((JLabel) field(gui, "optionsLockedLabel")).isVisible());
        for (String name : OPTIONS) {
            assertTrue(option(name).isEnabled(), name);
        }
    }

    // 로그인한 뒤에 켜면 기다릴 로그인이 없으므로 바로 저장한다. (OS 자격 증명 저장소는 건드리지 않는다)
    @Test
    void autoLoginTurnedOnAfterLoginIsSavedAtOnce() throws Exception {
        List<String> saved = new ArrayList<>();
        setField(gui, "autoLoginStore", new AutoLoginStore() {
            @Override
            public void save(String userId, String password) {
                saved.add(userId);
            }
        });
        onEdt(() -> option("autoLoginCheckBox").doClick(0));
        assertEquals(List.of(), saved, "아직 로그인하지 않았다");
        onEdt(() -> {
            option("autoLoginCheckBox").doClick(0);
            invoke(gui, "setRunning", boolean.class, true);
            setField(gui, "loggedIn", true);
            option("autoLoginCheckBox").doClick(0);
        });
        assertEquals(List.of("tester01"), saved);
    }

    // ---------------------------------------------------------------- 6. 과목 고르기의 체크 표시

    @Test
    void onlySelectedLectureShowsCheckMark() {
        assertTrue(hasCheckMark(true), "고른 과목");
        assertFalse(hasCheckMark(false), "고르지 않은 과목");
        // 키보드 초점이 있어도 가운데는 비어 있다
        assertEquals(Color.GREEN.getRGB(), paintCheck(false, true).getRGB(44, 44), "초점이 있는 빈 동그라미");
    }

    // 체크 표시가 꺾이는 자리에 흰 선이 있는지 본다
    private static boolean hasCheckMark(boolean selected) {
        BufferedImage image = paintCheck(selected, false);
        return image.getRGB(Math.round(image.getWidth() * 0.44f), Math.round(image.getHeight() * 0.66f))
                == Color.WHITE.getRGB();
    }

    // 초록 바탕에 4배로 그린다
    private static BufferedImage paintCheck(boolean selected, boolean focused) {
        JCheckBox box = new JCheckBox() {
            @Override
            public boolean isFocusOwner() {
                return focused;
            }
        };
        box.setSelected(selected);
        CheckIcon icon = new CheckIcon();
        int scale = 4;
        BufferedImage image = new BufferedImage(icon.getIconWidth() * scale, icon.getIconHeight() * scale,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.GREEN);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.scale(scale, scale);
        icon.paintIcon(box, g, 0, 0);
        g.dispose();
        return image;
    }

    // ---------------------------------------------------------------- 도우미

    private void reopen() throws Exception {
        onEdt(() -> {
            if (gui != null) {
                gui.dispose();
            }
            gui = new GUI();
        });
    }

    // 영상을 이만큼 보고(실패하고) 끝난 실행을 흉내 낸다
    private void finishRun(int watched, int failed) throws Exception {
        AutoPlayer autoPlayer = (AutoPlayer) field(gui, "autoPlayer");
        onEdt(() -> invoke(gui, "setRunning", boolean.class, true));
        setField(autoPlayer, "watchedThisRun", watched);
        setField(autoPlayer, "failedThisRun", failed);
        setField(autoPlayer, "reachedEnd", true);
        setField(autoPlayer, "runStartedAt", System.currentTimeMillis() - 6_720_000L);
        Method summarize = AutoPlayer.class.getDeclaredMethod("logRunSummary", boolean.class);
        summarize.setAccessible(true);
        Object result = summarize.invoke(autoPlayer, false);
        onEdt(() -> invoke(gui, "onStopped", RunResult.class, result));
        onEdt(() -> {
        });
    }

    private JCheckBox option(String name) throws Exception {
        return (JCheckBox) field(gui, name);
    }

    private String label(String name) throws Exception {
        return ((JLabel) field(gui, name)).getText();
    }

    private String logText() throws Exception {
        return ((ColorLogger) field(gui, "log")).getText();
    }
}
