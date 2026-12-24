package org.knouauto.login;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.knouauto.browser.BrowserLauncher;
import org.knouauto.login.LoginFailedException.Reason;
import org.knouauto.login.TwoFactorPrompt.Cancel;
import org.knouauto.login.TwoFactorPrompt.Method;
import org.knouauto.login.TwoFactorPrompt.SendEmail;
import org.knouauto.login.TwoFactorPrompt.Submit;
import org.openqa.selenium.WebDriver;
import org.opentest4j.TestAbortedException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 아이디 탭 로그인과 추가 인증 흐름을 모의 서버({@link MockCampus})와 실제 Chrome(창 숨김)으로 확인한다.
 * Chrome을 띄울 수 없는 환경에서는 건너뛴다.
 */
class KnouLoginTest {

    private static final KnouLogin.Timeouts FAST = new KnouLogin.Timeouts(
            Duration.ofSeconds(10), Duration.ofSeconds(6), Duration.ofMillis(300), Duration.ofMillis(50));

    @TempDir
    Path temporaryFolder;

    // 실제 경로처럼 공백과 한글이 들어간 폴더 (예: Application Support/KNOU Auto Player, 한글 사용자 이름)
    private Path profileDirectory;

    private MockCampus campus;
    private WebDriver driver;
    private final List<String> logLines = new ArrayList<>();
    private final List<String> launchWarnings = new ArrayList<>();

    @BeforeEach
    void start() throws Exception {
        profileDirectory = Files.createDirectories(
                temporaryFolder.resolve("KNOU Auto Player").resolve("사용자 폴더").resolve("u-tester01"));
        campus = new MockCampus();
        driver = openBrowser();
    }

    @AfterEach
    void stop() {
        quit(driver);
        if (campus != null) {
            campus.close();
        }
    }

    @Test
    void wrongPasswordIsRejectedWithSiteMessage() {
        ScriptedPrompt prompt = new ScriptedPrompt();

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, "wrong-password"));

        assertEquals(Reason.REJECTED, error.getReason());
        assertTrue(error.getMessage().contains(MockCampus.WRONG_PASSWORD_MESSAGE), error.getMessage());
        assertEquals(0, prompt.opened);
    }

    @Test
    void wrongPasswordShownAsBrowserAlertIsRejected() {
        campus.rejection = MockCampus.Rejection.NATIVE_ALERT;
        ScriptedPrompt prompt = new ScriptedPrompt();

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, "wrong-password"));

        assertEquals(Reason.REJECTED, error.getReason());
        assertTrue(error.getMessage().contains(MockCampus.WRONG_PASSWORD_MESSAGE), error.getMessage());
    }

    @Test
    void emailCodeSignsInAndBrowserIsRememberedNextTime() throws Exception {
        ScriptedPrompt first = new ScriptedPrompt(new SendEmail(), new Submit(Method.EMAIL, MockCampus.EMAIL_CODE));

        login(first, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(MockCampus.USER_ID, first.openedUserId);
        assertEquals(MockCampus.MASKED_EMAIL, first.openedEmail);
        assertEquals(1, first.sentMessages.size(), "이메일 전송 알림");
        int secondsLeft = first.sentSecondsLeft.get(0);
        assertTrue(secondsLeft > 60 && secondsLeft <= 600, "사이트가 표시한 남은 시간(초): " + secondsLeft);
        assertTrue(first.failures.isEmpty(), first.failures.toString());
        assertEquals(1, first.closed);
        assertEquals(1, campus.emailsSent.get());
        assertEquals(1, campus.skipCookiesIssued.get(), "추가 인증 생략을 체크하고 인증해야 한다");
        assertTrue(logLines.stream().anyMatch(line -> line.contains("6개월")), logLines.toString());

        // 프로그램을 다시 실행한 상황: 같은 프로필 폴더로 Chrome을 새로 띄운다
        quit(driver);
        driver = openBrowser();
        ScriptedPrompt second = new ScriptedPrompt();

        login(second, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(0, second.opened, "두 번째 실행에서는 추가 인증을 묻지 않아야 한다");
        assertEquals(1, campus.twoFactorSkipped.get());
        assertTrue(launchWarnings.isEmpty(), launchWarnings.toString());
    }

    @Test
    void wrongCodeCanBeRetried() throws Exception {
        ScriptedPrompt prompt = new ScriptedPrompt(new SendEmail(),
                new Submit(Method.EMAIL, "000000"), new Submit(Method.EMAIL, MockCampus.EMAIL_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(1, prompt.failures.size(), prompt.failures.toString());
        assertTrue(prompt.failures.get(0).contains("인증"), prompt.failures.get(0));
        assertEquals(1, prompt.rejections, "번호가 틀린 것으로 알린다");
        assertTrue(prompt.scriptFinished());
    }

    @Test
    void appCodeSignsInWithoutSendingEmail() throws Exception {
        ScriptedPrompt prompt = new ScriptedPrompt(new Submit(Method.APP, MockCampus.APP_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(0, campus.emailsSent.get());
        assertEquals(1, campus.skipCookiesIssued.get());
        assertTrue(prompt.failures.isEmpty(), prompt.failures.toString());
    }

    @Test
    void switchingFromEmailToAppStillWorks() throws Exception {
        ScriptedPrompt prompt = new ScriptedPrompt(new SendEmail(), new Submit(Method.APP, MockCampus.APP_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertTrue(prompt.failures.isEmpty(), prompt.failures.toString());
    }

    @Test
    void stayingOnAnotherSiteAfterLoginStillReachesStudyPage() throws Exception {
        // 로그인을 마친 뒤 사이트가 학습 사이트 밖의 주소(통합 로그인·포털 등)에 머무는 경우
        campus.afterLoginUrl = campus.otherSiteUrl() + "/portal";
        ScriptedPrompt prompt = new ScriptedPrompt(new Submit(Method.APP, MockCampus.APP_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertTrue(prompt.failures.isEmpty(), prompt.failures.toString());
    }

    @Test
    void errorAfterPasswordWasAcceptedIsNotRejection() {
        // 비밀번호는 맞았고 그 뒤 단계에서 사이트 오류가 난 경우: 저장된 로그인 정보를 지우면 안 된다
        campus.failTwoFactorCheck = true;
        ScriptedPrompt prompt = new ScriptedPrompt();

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertNotEquals(Reason.REJECTED, error.getReason(), error.getMessage());
        assertEquals(0, prompt.opened);
    }

    @Test
    void signsInEvenIfSkipOptionIsGone() throws Exception {
        // 사이트에서 "이 브라우저에서 추가 인증 사용 안함"이 없어진 경우: 인증은 되고, 다음에도 묻는다
        campus.pageScript = "document.getElementById('modalBrowser').remove();";
        ScriptedPrompt prompt = new ScriptedPrompt(new Submit(Method.APP, MockCampus.APP_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(0, campus.skipCookiesIssued.get());
        assertTrue(logLines.contains("추가 인증 완료"), logLines.toString());
    }

    @Test
    void missingMethodIsReportedAndAnotherMethodWorks() throws Exception {
        campus.pageScript = "document.querySelector(\"input[name='modalAuth'][value='APP']\").remove();";
        ScriptedPrompt prompt = new ScriptedPrompt(new Submit(Method.APP, MockCampus.APP_CODE),
                new SendEmail(), new Submit(Method.EMAIL, MockCampus.EMAIL_CODE));

        login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD);

        assertEquals(campus.studyUrl(), driver.getCurrentUrl());
        assertEquals(1, prompt.failures.size(), prompt.failures.toString());
        assertTrue(prompt.failures.get(0).contains("인증 방법"), prompt.failures.get(0));
        assertEquals(0, prompt.rejections, "번호가 틀린 것은 아니다");
    }

    @Test
    void emailCodeBeforeSendingShowsSiteGuidance() {
        ScriptedPrompt prompt = new ScriptedPrompt(new Submit(Method.EMAIL, MockCampus.EMAIL_CODE), new Cancel());

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertEquals(Reason.TWO_FACTOR_CANCELLED, error.getReason());
        assertEquals(1, prompt.failures.size(), prompt.failures.toString());
        assertTrue(prompt.failures.get(0).contains("전송"), prompt.failures.get(0));
        assertEquals(0, campus.skipCookiesIssued.get());
    }

    @Test
    void failedSendingIsReportedAndCanBeCancelled() {
        campus.failSending = true;
        ScriptedPrompt prompt = new ScriptedPrompt(new SendEmail(), new Cancel());

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertEquals(Reason.TWO_FACTOR_CANCELLED, error.getReason());
        assertTrue(prompt.sentMessages.isEmpty(), prompt.sentMessages.toString());
        assertEquals(1, prompt.failures.size(), prompt.failures.toString());
        assertTrue(prompt.failures.get(0).contains("실패"), prompt.failures.get(0));
        assertEquals(1, prompt.closed);
    }

    @Test
    void cancellingTwoFactorKeepsCredentialsValid() {
        ScriptedPrompt prompt = new ScriptedPrompt(new Cancel());

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertEquals(Reason.TWO_FACTOR_CANCELLED, error.getReason());
        assertEquals(1, prompt.opened);
        assertEquals(1, prompt.closed);
    }

    @Test
    void stopWhileWaitingForCodeClosesPrompt() {
        ScriptedPrompt prompt = new ScriptedPrompt();
        prompt.interruptOnAwait = true;

        assertThrows(InterruptedException.class, () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertEquals(1, prompt.opened);
        assertEquals(1, prompt.closed);
    }

    @Test
    void noResponseFromSiteIsTimeoutNotRejection() {
        campus.ignoreLogin = true;
        ScriptedPrompt prompt = new ScriptedPrompt();

        LoginFailedException error = assertThrows(LoginFailedException.class,
                () -> login(prompt, MockCampus.USER_ID, MockCampus.PASSWORD));

        assertEquals(Reason.TIMEOUT, error.getReason());
        assertEquals(1, campus.loginRequests.get());
        assertFalse(error.getMessage().contains(MockCampus.PASSWORD), "비밀번호가 메시지에 들어가면 안 된다");
    }

    @Test
    void secondBrowserOnSameProfileFallsBackToTemporaryProfile() {
        // 같은 프로필을 쓰는 Chrome이 떠 있는 상태 (프로그램을 두 번 실행했거나 이전 Chrome이 남은 경우)
        List<String> warnings = new ArrayList<>();
        WebDriver second = BrowserLauncher.launch(true, true, profileDirectory, warnings::add);
        try {
            second.get(campus.loginUrl());
            assertTrue(second.getCurrentUrl().startsWith(campus.baseUrl()));
            assertEquals(1, warnings.size(), "임시 브라우저로 바꿔 실행했다는 안내가 한 번 나와야 한다");
        } finally {
            quit(second);
        }
    }

    // ---------------------------------------------------------------- 도우미

    private void login(TwoFactorPrompt prompt, String userId, String password)
            throws LoginFailedException, InterruptedException {
        KnouLogin.Log log = new KnouLogin.Log() {
            @Override
            public void info(String message) {
                logLines.add(message);
            }

            @Override
            public void status(String text) {
            }
        };
        new KnouLogin(driver, campus.loginUrl(), campus.studyUrl(), prompt, log, FAST).login(userId, password);
    }

    private WebDriver openBrowser() {
        try {
            return BrowserLauncher.launch(true, true, profileDirectory, launchWarnings::add);
        } catch (Exception e) {
            if (Boolean.getBoolean("knou.test.requireBrowser")) {
                throw e;
            }
            throw new TestAbortedException("Chrome을 띄울 수 없어 건너뜁니다: " + e.getMessage());
        }
    }

    private static void quit(WebDriver target) {
        if (target != null) {
            try {
                target.quit();
            } catch (Exception ignored) {
                // 이미 닫힌 브라우저
            }
        }
    }
}
