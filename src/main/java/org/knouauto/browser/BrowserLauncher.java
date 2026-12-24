package org.knouauto.browser;

import org.openqa.selenium.HasCapabilities;
import org.openqa.selenium.SessionNotCreatedException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;

import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Consumer;

/**
 * Chrome 실행. 전용 프로필 폴더를 주면 로그인 쿠키(추가 인증 생략)가 다음 실행까지 남는다.
 */
public final class BrowserLauncher {

    private static final String[] HEADLESS_ARGUMENTS = {"--headless", "window-size=800x600", "disable-gpu"};
    private static final String[] MUTE_ARGUMENTS = {"--mute-audio"};

    // 전용 프로필이 계속 커지지 않도록 디스크 캐시를 제한 (50MB)
    private static final long DISK_CACHE_BYTES = 50L * 1024 * 1024;

    // 닫으라고 한 뒤 Chrome이 스스로 닫히기를 기다리는 시간 (보통 0.1초 안에 닫힌다)
    private static final long CLOSE_WAIT_SECONDS = 3;

    private BrowserLauncher() {
    }

    /**
     * @param profileDirectory 전용 프로필 폴더. null이면 실행할 때마다 새 임시 프로필을 쓴다.
     * @param warn             전용 프로필을 쓰지 못해 임시 프로필로 바꿔 실행할 때 안내를 받는다.
     */
    public static WebDriver launch(boolean headless, boolean muteAudio, Path profileDirectory, Consumer<String> warn) {
        if (profileDirectory != null) {
            try {
                return new ChromeDriver(chromeOptions(headless, muteAudio, profileDirectory));
            } catch (SessionNotCreatedException e) {
                // 같은 프로필을 쓰는 Chrome이 이미 떠 있으면 새로 띄울 수 없다.
                // (프로그램을 두 번 실행했거나, 프로그램이 비정상 종료되어 이전 Chrome이 남은 경우)
                System.err.println(e.getMessage());
                warn.accept("전용 브라우저 정보를 쓸 수 없어 임시 브라우저로 실행합니다. 추가 인증을 다시 물을 수 있습니다. "
                        + "(프로그램이 이미 실행 중이거나 이전 Chrome이 남아 있는 경우입니다. 계속되면 컴퓨터를 다시 시작해 주세요)");
            }
        }
        return new ChromeDriver(chromeOptions(headless, muteAudio, null));
    }

    /**
     * 띄운 Chrome의 프로세스. 닫을 때 확인하려고 띄운 직후에 잡아 둔다.
     * (나중에 번호로 찾으면 그사이 Chrome이 닫히고 같은 번호를 쓰게 된 다른 프로그램을 가리킬 수 있다)
     *
     * @return chromedriver가 알려 주지 않는 버전이면 empty
     */
    public static Optional<ProcessHandle> chromeProcess(WebDriver driver) {
        return driver instanceof HasCapabilities browser
                && browser.getCapabilities().getCapability("goog:processID") instanceof Number id
                ? ProcessHandle.of(id.longValue()) : Optional.empty();
    }

    /**
     * 브라우저를 닫고, Chrome이 정말 닫혔는지 확인한다.
     * 명령을 처리하던 중에 닫으면 chromedriver만 먼저 끝나 Chrome이 남을 수 있다. 남은 Chrome은 전용 프로필을 붙잡고 있어
     * 다음 실행에서 임시 브라우저를 쓰게 만든다. 닫는 도중에 중지를 눌러도 끝까지 닫는다.
     *
     * @param chrome 띄운 직후 {@link #chromeProcess}로 잡아 둔 프로세스
     */
    public static void quit(WebDriver driver, Optional<ProcessHandle> chrome) {
        Thread closer = new Thread(() -> {
            try {
                driver.quit();
            } catch (Exception e) {
                System.err.println("브라우저 종료 실패: " + e.getMessage());
            }
            chrome.ifPresent(BrowserLauncher::ensureClosed);
        }, "close-browser");
        closer.start();
        boolean interrupted = false;
        while (true) {
            try {
                closer.join();
                break;
            } catch (InterruptedException e) {
                interrupted = true;
            }
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    private static void ensureClosed(ProcessHandle process) {
        if (!closes(process)) {
            process.destroy();
            if (!closes(process)) {
                process.destroyForcibly();
            }
        }
    }

    private static boolean closes(ProcessHandle process) {
        try {
            process.onExit().get(CLOSE_WAIT_SECONDS, TimeUnit.SECONDS);
        } catch (TimeoutException | ExecutionException | InterruptedException e) {
            return !process.isAlive();
        }
        return true;
    }

    static ChromeOptions chromeOptions(boolean headless, boolean muteAudio, Path profileDirectory) {
        ChromeOptions options = new ChromeOptions();
        if (headless) {
            options.addArguments(HEADLESS_ARGUMENTS);
        }
        if (muteAudio) {
            options.addArguments(MUTE_ARGUMENTS);
        }
        if (profileDirectory != null) {
            options.addArguments("--user-data-dir=" + profileDirectory.toAbsolutePath());
            options.addArguments("--disk-cache-size=" + DISK_CACHE_BYTES);
        }

        // 프로필에 비밀번호가 저장되거나 비밀번호 관련 안내창이 화면을 가리지 않게 한다
        Map<String, Object> prefs = new HashMap<>();
        prefs.put("credentials_enable_service", false);
        prefs.put("profile.password_manager_enabled", false);
        prefs.put("profile.password_manager_leak_detection", false);
        options.setExperimentalOption("prefs", prefs);
        return options;
    }
}
