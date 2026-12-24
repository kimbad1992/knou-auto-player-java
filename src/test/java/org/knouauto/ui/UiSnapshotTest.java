package org.knouauto.ui;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.knouauto.GUI;
import org.knouauto.logger.ColorLogger;
import org.knouauto.model.RunResult;
import org.knouauto.model.StudyItem;

import javax.imageio.ImageIO;
import javax.swing.AbstractButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPasswordField;
import javax.swing.RootPaneContainer;
import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Window;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.invoke;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.text;

/**
 * 화면을 띄우지 않고 그려서 build/ui-snapshots 에 PNG로 남기고, 글자가 잘리는 곳이 없는지 확인한다.
 * 글꼴을 함께 배포하므로 Windows와 macOS에서 글자 폭이 같다.
 */
class UiSnapshotTest {

    private static final Path OUTPUT = Path.of("build", "ui-snapshots");

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
        Files.createDirectories(OUTPUT);
    }

    @Test
    void mainWindow() throws Exception {
        GUI[] window = new GUI[1];
        try {
            onEdt(() -> {
                GUI gui = new GUI();
                window[0] = gui;
                // 저장된 크기가 없으므로 처음 열리는 크기 그대로
                gui.validate();
                snapshot(gui, "main-idle");
                assertNothingClipped(gui, "설정 화면");

                text(gui, "userIdField").setText("tester01");
                ((JPasswordField) text(gui, "passwordField")).setText("mock-pass-1!");
                for (String name : List.of("headlessCheckBox", "autoLoginCheckBox", "overLimitCheckBox")) {
                    ((AbstractButton) field(gui, name)).setSelected(true);
                }
                gui.validate();
                snapshot(gui, "main-ready");
                assertNothingClipped(gui, "설정 화면 (입력 뒤)");

                // 로그인이 거부된 뒤
                invoke(gui, "showAccountError", String.class, "");
                gui.validate();
                snapshot(gui, "main-login-rejected");
                assertNothingClipped(gui, "설정 화면 (로그인 거부)");
                text(gui, "userIdField").setText("tester01");

                // 수강 화면: 아직 시작하지 않았을 때
                invoke(gui, "showPage", String.class, "study");
                gui.validate();
                snapshot(gui, "main-empty");
                assertEquals("강의 목록", UiTestSupport.studyText(gui, "headline"));
                assertNothingClipped(gui, "수강 화면");

                // 과목 고르기
                invoke(gui, "setRunning", boolean.class, true);
                gui.onChooseLectures(List.of("데이터베이스시스템", "알고리즘", "운영체제", "컴퓨터구조",
                        "소프트웨어공학", "인공지능", "대학영어", "세계의역사"), List.of("알고리즘", "운영체제"),
                        new CompletableFuture<>());
                gui.validate();
                snapshot(gui, "main-choose");
                assertNothingClipped(gui, "과목 고르기");
                StudyPage page = (StudyPage) field(gui, "studyPage");
                AbstractButton toggle = UiTestSupport.button(page, "toggleAllButton");
                JLabel hint = (JLabel) field(page, "detail");
                assertTrue(hint.isVisible());
                assertTrue(toggle.getHeight() >= 24);
                var bounds = toggle.getBounds();
                toggle.doClick(0);
                gui.validate();
                assertFalse(hint.isVisible(), "직접 고르면 지난 선택 안내를 숨긴다");
                assertEquals(bounds, toggle.getBounds(), "전체 선택과 전체 해제의 위치와 크기는 같다");
                snapshot(gui, "main-choose-all");
                invoke(gui, "endChoice");
                assertEquals("강의 목록", UiTestSupport.studyText(gui, "headline"));

                // 수강 중
                ColorLogger log = (ColorLogger) field(gui, "log");
                log.info("로그인 완료");
                log.info("과목 선택: 데이터베이스시스템, 알고리즘");
                log.info("데이터베이스시스템 · 남은 영상 3개");
                log.success("✓ 6강. 관계 대수 (41:52)");
                log.info("▶ 7강. 정규화 (43:10)");
            });
            // 기록은 EDT에 넘겨져 들어가므로 한 번 비운 뒤에 그린다
            onEdt(() -> {
                GUI gui = window[0];
                // 재생을 준비하는 동안: 하는 일과 대상이 두 줄로 보인다
                gui.onStudyItems(List.of(new StudyItem("데이터베이스시스템", "6강. 관계 대수", 25),
                        new StudyItem("데이터베이스시스템", "7강. 정규화", 26),
                        new StudyItem("데이터베이스시스템", "8강. 트랜잭션", 27),
                        new StudyItem("알고리즘", "5강. 힙 정렬", 25), new StudyItem("알고리즘", "6강. 탐색 트리", 29)));
                gui.onStudyItem(0, StudyItem.State.DONE, null);
                gui.onStudyItem(1, StudyItem.State.PLAYING, null);
                gui.onStatus("재생 준비 중 · 데이터베이스시스템 · 7강. 정규화");
                gui.validate();
                snapshot(gui, "main-preparing");
                assertNothingClipped(gui, "수강 화면 (준비 중)");

                gui.onProgress("데이터베이스시스템 :: 7강. 정규화", 450, 71.0);
                gui.validate();
                snapshot(gui, "main-running");
                assertNothingClipped(gui, "수강 화면 (수강 중)");

                invoke(gui, "showPage", String.class, "log");
                gui.validate();
                snapshot(gui, "main-log");
                assertNothingClipped(gui, "자세한 기록");

                // 수강 중의 설정 화면: 수강 방식이 잠긴다
                invoke(gui, "showPage", String.class, "settings");
                gui.validate();
                snapshot(gui, "main-options-locked");
                assertNothingClipped(gui, "설정 화면 (수강 중)");

                // 끝난 뒤: 결과가 아래 판에 남는다
                invoke(gui, "showPage", String.class, "study");
                gui.onStudyItem(1, StudyItem.State.DONE, null);
                gui.onStudyItem(2, StudyItem.State.UNCONFIRMED, "학습 종료를 확인하지 못했습니다.");
                gui.onStudyItem(3, StudyItem.State.FAILED, "재생 버튼을 찾지 못했습니다.");
                gui.onStudyItem(4, StudyItem.State.LIMITED, null);
                invoke(gui, "onStopped", RunResult.class,
                        RunResult.finished(new RunResult.Counts(4, 1, 0, 1), "1시간 52분"));
                gui.validate();
                snapshot(gui, "main-finished-with-failure");
                assertNothingClipped(gui, "수강 화면 (끝난 뒤)");
                assertResultsFit(gui);

                // 모두 봤을 때: 앵무새가 고개를 든다
                invoke(gui, "onStopped", RunResult.class,
                        RunResult.finished(new RunResult.Counts(5, 0, 0, 0), "2시간 11분"));
                gui.validate();
                snapshot(gui, "main-complete");
                assertNothingClipped(gui, "수강 화면 (모두 봤을 때)");

                // 가장 작은 창에 긴 이름과 많은 영상: 밀려나지 않고 줄어들며 목록만 스크롤된다
                invoke(gui, "setRunning", boolean.class, true);
                List<StudyItem> many = new ArrayList<>();
                for (int i = 1; i <= 40; i++) {
                    many.add(new StudyItem("데이터베이스시스템과 정보처리의 기초 및 응용 (2026-2학기)",
                            i + "강. 정규화와 함수적 종속성, 그리고 무손실 분해를 이용한 스키마 설계", 27));
                }
                gui.onStudyItems(many);
                gui.onStudyItem(0, StudyItem.State.PLAYING, null);
                gui.onProgress(many.get(0).lecture() + " :: " + many.get(0).title(), 450, 71.0);
                Dimension full = gui.getSize();
                gui.setSize(gui.getMinimumSize());
                gui.validate();
                snapshot(gui, "main-minimum-running");
                gui.setSize(full);
                invoke(gui, "onStopped", RunResult.class,
                        RunResult.endedEarly("중지했습니다", false, new RunResult.Counts(0, 0, 0, 0), "1분"));

                // 가장 작게 줄였을 때: 설정 화면은 스크롤된다
                invoke(gui, "showPage", String.class, "settings");
                gui.setSize(gui.getMinimumSize());
                gui.validate();
                snapshot(gui, "main-minimum");
                assertNothingClipped(gui, "최소 크기");
            });
        } finally {
            onEdt(() -> {
                if (window[0] != null) {
                    window[0].dispose();
                }
            });
        }
    }

    @Test
    void twoFactorDialog() throws Exception {
        TwoFactorDialog prompt = new TwoFactorDialog(() -> null);
        JDialog[] dialog = new JDialog[1];
        onEdt(() -> {
            dialog[0] = prompt.build(null, "tester01", "te****@example.com");
            snapshot(dialog[0], "two-factor-start");
            assertNothingClipped(dialog[0], "추가 인증 창");
        });

        prompt.emailSent("등록된 이메일로 인증번호가 발송되었습니다.", 175);
        onEdt(() -> {
            text(prompt, "codeField").setText("135790");
            dialog[0].validate();
            snapshot(dialog[0], "two-factor-sent");
            assertNothingClipped(dialog[0], "추가 인증 창 (보낸 뒤)");
        });

        onEdt(() -> UiTestSupport.button(prompt, "confirmButton").doClick(0));
        prompt.codeRejected("인증 실패: 인증번호가 일치하지 않습니다. 다시 확인해 주세요.");
        onEdt(() -> snapshot(dialog[0], "two-factor-failed"));

        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            dialog[0].validate();
            snapshot(dialog[0], "two-factor-app");
            assertNothingClipped(dialog[0], "추가 인증 창 (앱)");
        });

        prompt.close();
        onEdt(() -> {
        });
    }

    // ---------------------------------------------------------------- 도우미

    // 끝난 결과는 어느 것이든 처음 창 크기에서 말줄임표 없이 보여야 한다
    private static void assertResultsFit(GUI gui) throws Exception {
        RunResult.Counts many = new RunResult.Counts(98, 12, 0, 0);
        for (RunResult result : List.of(
                RunResult.finished(new RunResult.Counts(98, 0, 0, 12), "12시간 52분"),
                RunResult.finished(new RunResult.Counts(98, 0, 12, 0), "12시간 52분"),
                RunResult.finished(new RunResult.Counts(98, 0, 0, 0), "12시간 52분"),
                RunResult.endedEarly("하루 한도에 도달했습니다", false, many, "12시간 52분"),
                RunResult.endedEarly("추가 인증을 취소해 종료했습니다", false, new RunResult.Counts(0, 0, 0, 0), "1분"),
                RunResult.endedEarly("로그인하지 못해 종료했습니다", true, new RunResult.Counts(0, 0, 0, 0), "1분"))) {
            invoke(gui, "onStopped", RunResult.class, result);
            gui.validate();
            assertNothingClipped(gui, result.headline());
        }
    }

    // 창의 내용을 2배 해상도로 그려 저장한다
    private static void snapshot(Window window, String name) throws Exception {
        JComponent root = ((RootPaneContainer) window).getRootPane();
        int scale = 2;
        BufferedImage image = new BufferedImage(root.getWidth() * scale, root.getHeight() * scale,
                BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            root.paint(g);
        } finally {
            g.dispose();
        }
        ImageIO.write(image, "png", OUTPUT.resolve(name + ".png").toFile());
    }

    // 보이는 글자(이름표·버튼)가 필요한 너비보다 좁게 놓이지 않았는지 확인
    private static void assertNothingClipped(Window window, String where) {
        List<String> clipped = new ArrayList<>();
        collectClipped(((RootPaneContainer) window).getContentPane(), clipped);
        assertTrue(clipped.isEmpty(), where + "에서 글자가 잘립니다: " + clipped);
    }

    private static void collectClipped(Container parent, List<String> clipped) {
        for (Component child : parent.getComponents()) {
            if (!child.isVisible()) {
                continue;
            }
            String text = null;
            if (child instanceof JLabel label) {
                text = label.getText();
            } else if (child instanceof AbstractButton button) {
                text = button.getText();
            }
            if (text != null && !text.isEmpty()) {
                Dimension preferred = child.getPreferredSize();
                if (child.getWidth() < preferred.width || child.getHeight() < preferred.height) {
                    clipped.add("'" + text + "' " + child.getWidth() + "x" + child.getHeight()
                            + " (필요 " + preferred.width + "x" + preferred.height + ")");
                }
            }
            if (child instanceof Container container) {
                collectClipped(container, clipped);
            }
        }
    }
}
