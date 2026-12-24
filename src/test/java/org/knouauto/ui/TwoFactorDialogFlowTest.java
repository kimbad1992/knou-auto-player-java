package org.knouauto.ui;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.knouauto.browser.BrowserLauncher;
import org.knouauto.login.KnouLogin;
import org.knouauto.login.MockCampus;
import org.knouauto.login.TwoFactorPrompt;
import org.openqa.selenium.WebDriver;
import org.opentest4j.TestAbortedException;

import javax.swing.SwingUtilities;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.button;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.text;

/**
 * 추가 인증 창과 로그인을 함께 돌려 본다: 사용자가 창에서 누르는 대로 실제 Chrome(창 숨김)이
 * 모의 서버({@link MockCampus})의 로그인 화면을 조작해 로그인까지 가는지.
 * 로그인은 프로그램처럼 작업 스레드에서, 창 조작은 EDT에서 한다.
 */
class TwoFactorDialogFlowTest {

    private static final KnouLogin.Timeouts FAST = new KnouLogin.Timeouts(
            Duration.ofSeconds(10), Duration.ofSeconds(6), Duration.ofMillis(300), Duration.ofMillis(50));

    @TempDir
    Path profileDirectory;

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
    }

    // 창을 화면에 띄우지 않는 것만 다르고, 나머지는 실제 창 그대로
    private static final class HiddenDialog implements TwoFactorPrompt {
        final TwoFactorDialog dialog = new TwoFactorDialog(() -> null);
        final BlockingQueue<String> events = new LinkedBlockingQueue<>();

        @Override
        public void open(String userId, String maskedEmail) {
            try {
                SwingUtilities.invokeAndWait(() -> dialog.build(null, userId, maskedEmail));
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
            events.add("open");
        }

        @Override
        public Action awaitAction() throws InterruptedException {
            return dialog.awaitAction();
        }

        @Override
        public void emailSent(String message, int secondsLeft) {
            dialog.emailSent(message, secondsLeft);
            events.add("sent");
        }

        @Override
        public void codeRejected(String message) {
            dialog.codeRejected(message);
            events.add("rejected");
        }

        @Override
        public void failed(String message) {
            dialog.failed(message);
            events.add("failed");
        }

        @Override
        public void close() {
            dialog.close();
            events.add("close");
        }

        void expect(String event) throws InterruptedException {
            assertEquals(event, events.poll(20, TimeUnit.SECONDS));
        }
    }

    @Test
    void codeTypedInDialogSignsIn() throws Exception {
        ExecutorService worker = Executors.newSingleThreadExecutor();
        WebDriver driver = null;
        try (MockCampus campus = new MockCampus()) {
            driver = openBrowser();
            WebDriver browser = driver;
            HiddenDialog prompt = new HiddenDialog();
            KnouLogin.Log quiet = new KnouLogin.Log() {
                @Override
                public void info(String message) {
                }

                @Override
                public void status(String text) {
                }
            };
            Future<?> login = worker.submit(() -> {
                new KnouLogin(browser, campus.loginUrl(), campus.studyUrl(), prompt, quiet, FAST)
                        .login(MockCampus.USER_ID, MockCampus.PASSWORD);
                return null;
            });

            prompt.expect("open");
            onEdt(() -> button(prompt.dialog, "confirmButton").doClick(0));
            prompt.expect("sent");

            // 틀린 번호: 사이트의 실패 사유가 창에 나오고 다시 입력할 수 있다
            onEdt(() -> {
                text(prompt.dialog, "codeField").setText("000000");
                assertTrue(button(prompt.dialog, "confirmButton").isEnabled());
                button(prompt.dialog, "confirmButton").doClick(0);
            });
            prompt.expect("rejected");

            onEdt(() -> {
                assertNotNull(field(prompt.dialog, "dialog"));
                text(prompt.dialog, "codeField").setText(MockCampus.EMAIL_CODE);
                button(prompt.dialog, "confirmButton").doClick(0);
            });
            prompt.expect("close");
            login.get(30, TimeUnit.SECONDS);

            assertEquals(campus.studyUrl(), driver.getCurrentUrl());
            assertEquals(1, campus.emailsSent.get());
            assertEquals(1, campus.skipCookiesIssued.get());
            onEdt(() -> assertNull(field(prompt.dialog, "dialog"), "로그인이 끝나면 창이 닫힌다"));
        } finally {
            worker.shutdownNow();
            if (driver != null) {
                driver.quit();
            }
        }
    }

    private WebDriver openBrowser() {
        try {
            return BrowserLauncher.launch(true, true, profileDirectory, warning -> {
            });
        } catch (Exception e) {
            if (Boolean.getBoolean("knou.test.requireBrowser")) {
                throw e;
            }
            throw new TestAbortedException("Chrome을 띄울 수 없어 건너뜁니다: " + e.getMessage());
        }
    }
}
