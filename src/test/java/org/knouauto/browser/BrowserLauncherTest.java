package org.knouauto.browser;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.WebDriver;
import org.opentest4j.TestAbortedException;

import java.util.Optional;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 어떤 상황에서 닫아도 Chrome이 남지 않는지 */
class BrowserLauncherTest {

    private WebDriver driver;
    private Optional<ProcessHandle> chrome;

    @BeforeEach
    void launch() {
        try {
            driver = BrowserLauncher.launch(true, true, null, warning -> {
            });
        } catch (Exception e) {
            if (Boolean.getBoolean("knou.test.requireBrowser")) {
                throw e;
            }
            throw new TestAbortedException("Chrome을 띄울 수 없어 건너뜁니다: " + e.getMessage());
        }
        chrome = BrowserLauncher.chromeProcess(driver);
        assertTrue(chrome.isPresent(), "chromedriver가 Chrome의 프로세스 번호를 알려 준다");
    }

    // chromedriver가 먼저 죽으면 Chrome에 닫으라고 할 수 없다
    @Test
    void orphanedChromeIsClosed() throws Exception {
        ProcessHandle chromedriver = chrome.orElseThrow().parent().orElseThrow();
        chromedriver.destroyForcibly();
        chromedriver.onExit().get(5, TimeUnit.SECONDS);
        assertTrue(chrome.orElseThrow().isAlive(), "Chrome은 아직 떠 있다");

        BrowserLauncher.quit(driver, chrome);
        assertFalse(chrome.orElseThrow().isAlive());
    }

    // 닫는 도중에 중지를 눌러도 끝까지 닫고, 중지를 눌렀다는 표시는 남긴다
    @Test
    void interruptDoesNotCutClosingShort() {
        ProcessHandle chromedriver = chrome.orElseThrow().parent().orElseThrow();
        Thread.currentThread().interrupt();
        BrowserLauncher.quit(driver, chrome);
        assertTrue(Thread.interrupted());
        assertFalse(chrome.orElseThrow().isAlive());
        assertFalse(chromedriver.isAlive());
    }
}
