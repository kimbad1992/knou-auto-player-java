package org.knouauto.login;

import org.knouauto.login.LoginFailedException.Reason;
import org.openqa.selenium.By;
import org.openqa.selenium.JavascriptExecutor;
import org.openqa.selenium.NoAlertPresentException;
import org.openqa.selenium.NoSuchElementException;
import org.openqa.selenium.UnhandledAlertException;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebDriverException;
import org.openqa.selenium.WebElement;

import java.net.URI;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * U-KNOU 캠퍼스 로그인 (학생/직원 → 아이디 탭).
 * <p>
 * (구)로그인이 2026-12-22에 종료되어 아이디 탭으로 로그인한다. 아이디 탭은 비밀번호 확인 뒤
 * 추가 인증(이메일 인증번호 또는 통합인증 앱 번호)을 요구할 수 있고, 인증할 때
 * "이 브라우저에서 추가 인증 사용 안함"을 체크하면 같은 브라우저 프로필에서는 6개월간 생략된다.
 * <p>
 * 사이트는 결과를 페이지 안의 창으로 알려 주므로 주소가 아니라 화면 상태를 읽어 판단한다.
 * <ul>
 *   <li>{@code #alertModal} - 안내창. 로그인 직후에 뜨면 로그인 거부</li>
 *   <li>{@code #loginAuthModal} - 추가 인증 창</li>
 *   <li>로그인 화면을 벗어남 - 로그인 완료</li>
 * </ul>
 */
public final class KnouLogin {

    /** 진행 상황을 받는 쪽 */
    public interface Log {
        void info(String message);

        void status(String text);
    }

    /**
     * @param page     페이지가 열리기를 기다리는 시간
     * @param response 로그인·인증 요청의 결과를 기다리는 시간
     * @param settle   로그인 뒤 주소가 이만큼 그대로면 이동이 끝난 것으로 본다 (중간 경유 페이지 구분)
     * @param poll     화면 상태를 다시 읽는 간격
     */
    public record Timeouts(Duration page, Duration response, Duration settle, Duration poll) {
        public static Timeouts defaults() {
            return new Timeouts(Duration.ofSeconds(20), Duration.ofSeconds(30),
                    Duration.ofMillis(1500), Duration.ofMillis(250));
        }
    }

    private enum Kind {
        /** 페이지를 읽는 중이거나 이동 중 */
        LOADING,
        /** 로그인 화면 (떠 있는 창 없음) */
        LOGIN_FORM,
        /** 안내창이 떠 있음 */
        ALERT,
        /** 추가 인증 창이 떠 있음 */
        TWO_FACTOR,
        /** 로그인 화면이 아닌 다른 페이지 */
        ELSEWHERE
    }

    /**
     * @param email       추가 인증 창에 표시된 (가려진) 이메일
     * @param codeSent    인증번호를 보낸 뒤 남은 시간이 표시되고 있는지
     * @param secondsLeft 표시된 남은 시간(초). 표시되지 않으면 0.
     * @param passwordAccepted 사이트가 아이디/비밀번호를 받아들이고 추가 인증 단계로 넘긴 화면인지
     */
    private record State(Kind kind, String url, String message, String email, boolean codeSent, int secondsLeft,
                         boolean passwordAccepted) {
        static State loading() {
            return new State(Kind.LOADING, "", "", "", false, 0, false);
        }
    }

    private static final String STATE_SCRIPT = """
            function shown(el) {
              return !!el && el.classList.contains('active') && window.getComputedStyle(el).display !== 'none';
            }
            function displayed(el) {
              return !!el && window.getComputedStyle(el).display !== 'none';
            }
            var message = document.getElementById('alertModalMsg');
            var email = document.getElementById('addAuthContact');
            var time = document.getElementById('addAuthTime');
            return {
              ready: document.readyState !== 'loading',
              url: window.location.href,
              alert: shown(document.getElementById('alertModal')) ? (message ? message.textContent : '') : null,
              auth: shown(document.getElementById('loginAuthModal')),
              form: !!document.getElementById('LoginForm') && !!document.getElementById('btn_login'),
              email: email ? email.value : '',
              sent: displayed(document.getElementById('addAuthTimerRow')),
              time: time ? time.textContent : '',
              accepted: /var\\s+needAddAuth\\s*=\\s*["']true["']/.test(document.documentElement.innerHTML)
            };
            """;

    private static final String DISMISS_ALERT_SCRIPT = """
            var box = document.getElementById('alertModal');
            var button = document.getElementById('alertModalConfirmBtn');
            if (box && button && box.classList.contains('active')) { button.click(); }
            """;

    private static final By STUDENT_TYPE = By.cssSelector("input[name='user_type'][value='STUDENT']");
    private static final By ID_TAB = By.cssSelector("input[name='ucampus-login_tab'][data-tab='id']");
    private static final By USER_ID = By.id("username_id");
    private static final By PASSWORD = By.id("password");
    private static final By LOGIN_BUTTON = By.id("btn_login");
    private static final By AUTH_SEND = By.id("addAuthSendBtn");
    private static final By AUTH_CODE = By.id("addAuthOtpCode");
    private static final By AUTH_CONFIRM = By.id("addAuthConfirmBtn");
    private static final By AUTH_SKIP_NEXT_TIME = By.id("modalBrowser");

    private final WebDriver driver;
    private final JavascriptExecutor js;
    private final String loginUrl;
    private final String studyUrl;
    private final String siteAuthority;
    private final String studyPath;
    private final TwoFactorPrompt prompt;
    private final Log log;
    private final Timeouts timeouts;
    /** 인증할 때 "이 브라우저에서 추가 인증 사용 안함"을 체크했는지 */
    private boolean skipRequested;

    /**
     * @param loginUrl 로그인 화면 주소
     * @param studyUrl 로그인 뒤 열 강의실 주소
     */
    public KnouLogin(WebDriver driver, String loginUrl, String studyUrl, TwoFactorPrompt prompt, Log log,
                     Timeouts timeouts) {
        this.driver = driver;
        this.js = (JavascriptExecutor) driver;
        this.loginUrl = loginUrl;
        this.studyUrl = studyUrl;
        this.siteAuthority = URI.create(loginUrl).getAuthority();
        this.studyPath = withoutExtension(URI.create(studyUrl).getPath());
        this.prompt = prompt;
        this.log = log;
        this.timeouts = timeouts;
    }

    /** 로그인하고 강의실 페이지까지 연다. */
    public void login(String userId, String password) throws LoginFailedException, InterruptedException {
        try {
            signIn(userId, password);
            openStudyPage();
        } catch (WebDriverException e) {
            if (hasCause(e, InterruptedException.class)) {
                throw new InterruptedException();
            }
            throw new LoginFailedException(Reason.UNEXPECTED,
                    "로그인 중 브라우저 오류가 발생했습니다: " + firstLine(e.getMessage()));
        }
    }

    private void signIn(String userId, String password) throws LoginFailedException, InterruptedException {
        driver.get(loginUrl);

        State opened = await(timeouts.page(),
                EnumSet.of(Kind.LOGIN_FORM, Kind.ALERT, Kind.TWO_FACTOR, Kind.ELSEWHERE),
                "로그인 화면을 열지 못했습니다.");
        if (opened.kind() == Kind.ELSEWHERE) {
            // 로그인 화면이 다른 페이지로 넘어갔다: 이미 로그인된 상태
            return;
        }
        if (opened.kind() == Kind.ALERT) {
            dismissAlert();
        }

        selectIdTab();
        WebElement idField = awaitDisplayed(USER_ID, "아이디 입력란");
        idField.clear();
        idField.sendKeys(userId);
        WebElement passwordField = find(PASSWORD, "비밀번호 입력란");
        passwordField.clear();
        passwordField.sendKeys(password);
        click(find(LOGIN_BUTTON, "로그인 버튼"));

        State result = await(timeouts.response(),
                EnumSet.of(Kind.ALERT, Kind.TWO_FACTOR, Kind.ELSEWHERE),
                "로그인 응답이 없습니다. 잠시 후 다시 시도해 주세요.");
        switch (result.kind()) {
            case ALERT -> {
                dismissAlert();
                String message = result.message().isEmpty() ? "사이트가 로그인을 거부했습니다." : result.message();
                // 아이디/비밀번호는 통과했는데 그다음 단계에서 뜬 안내는 로그인 정보가 틀린 것이 아니다
                Reason reason = result.passwordAccepted() ? Reason.UNEXPECTED : Reason.REJECTED;
                throw new LoginFailedException(reason, "로그인 실패: " + message);
            }
            case TWO_FACTOR -> passTwoFactor(userId, result);
            default -> {
                // 추가 인증 없이 통과 (이 브라우저는 면제 기간)
            }
        }
    }

    // 학생/직원 → 아이디 탭. 라디오 버튼이 화면에는 숨겨져 있어 스크립트로 누른다.
    private void selectIdTab() throws LoginFailedException {
        select(find(STUDENT_TYPE, "학생/직원 구분"));
        select(find(ID_TAB, "아이디 탭"));
    }

    // ---------------------------------------------------------------- 추가 인증

    private void passTwoFactor(String userId, State opened) throws LoginFailedException, InterruptedException {
        log.info("추가 인증이 필요합니다. 인증 창에 인증번호를 입력해 주세요.");
        log.status("추가 인증 대기 중");
        prompt.open(userId, opened.email());
        try {
            while (true) {
                TwoFactorPrompt.Action action = prompt.awaitAction();
                if (action instanceof TwoFactorPrompt.Cancel) {
                    throw new LoginFailedException(Reason.TWO_FACTOR_CANCELLED, "추가 인증을 취소했습니다.");
                }

                // 기다리는 동안 뜬 안내창(인증 시간 만료 등)은 닫고 진행한다
                State now = readState();
                if (now.kind() == Kind.ALERT) {
                    dismissAlert();
                    now = readState();
                }
                if (now.kind() != Kind.TWO_FACTOR) {
                    throw new LoginFailedException(Reason.UNEXPECTED,
                            "추가 인증 창이 닫혔습니다. 다시 시작해 주세요. (현재 주소: " + now.url() + ")");
                }

                if (action instanceof TwoFactorPrompt.SendEmail) {
                    sendEmailCode();
                } else if (action instanceof TwoFactorPrompt.Submit submit && submitCode(submit)) {
                    log.info(skipRequested
                            ? "추가 인증 완료 · 이 브라우저에서는 6개월 동안 다시 묻지 않습니다."
                            : "추가 인증 완료");
                    log.status("로그인 중");
                    return;
                }
            }
        } finally {
            prompt.close();
        }
    }

    private void sendEmailCode() throws LoginFailedException, InterruptedException {
        if (!selectMethod(TwoFactorPrompt.Method.EMAIL)) {
            return;
        }
        log.status("인증번호 보내는 중");
        click(find(AUTH_SEND, "인증번호 전송 버튼"));

        State result;
        try {
            result = await(timeouts.response(), EnumSet.of(Kind.ALERT, Kind.ELSEWHERE), "");
        } catch (LoginFailedException noResponse) {
            log.status("추가 인증 대기 중");
            prompt.failed("인증번호 전송 응답이 없습니다. 다시 시도해 주세요.");
            return;
        }
        log.status("추가 인증 대기 중");
        if (result.kind() != Kind.ALERT) {
            throw new LoginFailedException(Reason.UNEXPECTED,
                    "추가 인증 중 페이지가 바뀌었습니다. 다시 시작해 주세요. (현재 주소: " + result.url() + ")");
        }
        dismissAlert();
        State after = readState();
        // 보냈으면 사이트가 남은 시간을 표시한다. 안내 문구가 바뀌어도 알 수 있게 화면 상태도 함께 본다.
        boolean sent = result.message().contains("발송")
                || (after.codeSent() && !result.message().contains("실패"));
        if (sent) {
            prompt.emailSent(result.message(), after.codeSent() ? after.secondsLeft() : 0);
        } else {
            prompt.failed(result.message());
        }
    }

    // 인증에 성공하면 true. 실패하면 사유를 창에 알리고 false.
    private boolean submitCode(TwoFactorPrompt.Submit submit) throws LoginFailedException, InterruptedException {
        if (!selectMethod(submit.method())) {
            return false;
        }
        log.status("추가 인증 확인 중");
        // 다음 실행부터 추가 인증을 생략하도록 "이 브라우저에서 추가 인증 사용 안함"을 체크한다.
        // 사이트에서 이 항목이 없어졌더라도 인증은 계속한다. (그때는 실행할 때마다 인증)
        List<WebElement> skipNextTime = driver.findElements(AUTH_SKIP_NEXT_TIME);
        skipRequested = !skipNextTime.isEmpty();
        if (skipRequested) {
            select(skipNextTime.get(0));
        }
        WebElement codeField = find(AUTH_CODE, "인증번호 입력란");
        codeField.clear();
        codeField.sendKeys(submit.code());
        click(find(AUTH_CONFIRM, "인증 확인 버튼"));

        State result;
        try {
            result = await(timeouts.response(), EnumSet.of(Kind.ALERT, Kind.ELSEWHERE), "");
        } catch (LoginFailedException noResponse) {
            log.status("추가 인증 대기 중");
            prompt.failed("인증 확인 응답이 없습니다. 다시 시도해 주세요.");
            return false;
        }
        if (result.kind() == Kind.ALERT) {
            dismissAlert();
            log.status("추가 인증 대기 중");
            prompt.codeRejected(result.message().isEmpty() ? "인증하지 못했습니다. 번호를 확인해 주세요." : result.message());
            return false;
        }
        return true;
    }

    // 인증 방법을 바꾸면 사이트가 입력값과 발급한 인증번호를 초기화하므로, 다를 때만 누른다.
    // 사이트에 그 방법이 없으면 창에 알리고 false. (다른 방법으로 계속할 수 있다)
    private boolean selectMethod(TwoFactorPrompt.Method method) {
        List<WebElement> radios = driver.findElements(
                By.cssSelector("input[name='modalAuth'][value='" + method.name() + "']"));
        if (radios.isEmpty()) {
            prompt.failed("학교 사이트에서 이 인증 방법을 쓸 수 없습니다. 다른 방법을 선택해 주세요.");
            return false;
        }
        select(radios.get(0));
        return true;
    }

    // ---------------------------------------------------------------- 강의실 이동

    private void openStudyPage() throws LoginFailedException, InterruptedException {
        log.status("강의실로 이동 중");
        if (!isStudyPage(currentUrl())) {
            driver.get(studyUrl);
        }
        long deadline = System.nanoTime() + timeouts.page().toNanos();
        State state;
        while (true) {
            checkInterrupted();
            state = readState();
            if (state.kind() == Kind.ELSEWHERE && isStudyPage(state.url())) {
                return;
            }
            boolean backToLogin = state.kind() == Kind.LOGIN_FORM || state.kind() == Kind.TWO_FACTOR
                    || state.kind() == Kind.ALERT;
            if (backToLogin || System.nanoTime() >= deadline) {
                break;
            }
            Thread.sleep(timeouts.poll().toMillis());
        }
        throw new LoginFailedException(Reason.UNEXPECTED,
                "로그인 후 강의실로 이동하지 못했습니다. (현재 주소: " + state.url() + ")");
    }

    private boolean isStudyPage(String url) {
        try {
            URI uri = URI.create(url);
            return siteAuthority.equals(uri.getAuthority()) && uri.getPath() != null
                    && withoutExtension(uri.getPath()).equals(studyPath);
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    // ---------------------------------------------------------------- 화면 상태

    // 경유 페이지일 수 있는 곳(다른 사이트, 로그인 경로)은 이 배수만큼 더 오래 머물러야 도착으로 본다
    private static final int PASSING_PAGE_SETTLE_FACTOR = 4;

    /**
     * 원하는 상태 중 하나가 될 때까지 기다린다.
     * 로그인 화면이 아닌 페이지({@link Kind#ELSEWHERE})는 주소가 한동안 그대로일 때만 도착한 것으로 본다.
     * 로그인을 마치면 사이트가 통합 로그인 등 다른 주소를 거쳐 가므로, 거쳐 가는 페이지에서 멈추지 않기 위해서다.
     *
     * @param timeoutMessage 시간 안에 원하는 상태가 되지 않았을 때의 안내
     */
    private State await(Duration limit, Set<Kind> wanted, String timeoutMessage)
            throws LoginFailedException, InterruptedException {
        long deadline = System.nanoTime() + limit.toNanos();
        String landedUrl = null;
        long landedAt = 0;
        State state;
        while (true) {
            checkInterrupted();
            state = readState();
            long now = System.nanoTime();
            if (state.kind() == Kind.ELSEWHERE) {
                if (!wanted.contains(Kind.ELSEWHERE)) {
                    landedUrl = null;
                } else if (!state.url().equals(landedUrl)) {
                    landedUrl = state.url();
                    landedAt = now;
                } else {
                    long needed = timeouts.settle().toNanos()
                            * (isSignedInPage(state.url()) ? 1 : PASSING_PAGE_SETTLE_FACTOR);
                    if (now - landedAt >= needed) {
                        return state;
                    }
                }
            } else {
                landedUrl = null;
                if (wanted.contains(state.kind())) {
                    return state;
                }
            }
            if (now >= deadline) {
                break;
            }
            Thread.sleep(timeouts.poll().toMillis());
        }
        // 로그인 화면은 벗어났는데 도착 여부가 확실하지 않으면, 강의실 이동 단계에서 최종 확인한다
        if (state.kind() == Kind.ELSEWHERE && wanted.contains(Kind.ELSEWHERE)) {
            return state;
        }
        throw new LoginFailedException(Reason.TIMEOUT, timeoutMessage + " (현재 주소: " + state.url() + ")");
    }

    // 같은 사이트의, 로그인 경로가 아닌 페이지 (그 밖의 페이지는 거쳐 가는 페이지일 수 있다)
    private boolean isSignedInPage(String url) {
        try {
            URI uri = URI.create(url);
            return siteAuthority.equals(uri.getAuthority()) && uri.getPath() != null
                    && !uri.getPath().contains("/login/");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    private State readState() {
        try {
            Object raw = js.executeScript(STATE_SCRIPT);
            if (!(raw instanceof Map<?, ?> map)) {
                return State.loading();
            }
            String url = text(map.get("url"));
            String email = text(map.get("email")).strip();
            boolean codeSent = Boolean.TRUE.equals(map.get("sent"));
            int secondsLeft = codeSent ? parseSeconds(text(map.get("time"))) : 0;
            Kind kind;
            String message = "";
            if (!Boolean.TRUE.equals(map.get("ready"))) {
                kind = Kind.LOADING;
            } else if (map.get("alert") != null) {
                kind = Kind.ALERT;
                message = text(map.get("alert")).strip();
            } else if (Boolean.TRUE.equals(map.get("auth"))) {
                kind = Kind.TWO_FACTOR;
            } else if (Boolean.TRUE.equals(map.get("form"))) {
                kind = Kind.LOGIN_FORM;
            } else {
                kind = Kind.ELSEWHERE;
            }
            return new State(kind, url, message, email, codeSent, secondsLeft,
                    Boolean.TRUE.equals(map.get("accepted")));
        } catch (UnhandledAlertException e) {
            // 브라우저 기본 알림창: 드라이버가 문구를 알려 준다
            String alertText = e.getAlertText();
            closeNativeAlert();
            return new State(Kind.ALERT, "", alertText == null ? "" : alertText.strip(), "", false, 0, false);
        } catch (WebDriverException e) {
            // 페이지 이동 중에는 스크립트가 실패할 수 있다
            if (hasCause(e, InterruptedException.class)) {
                Thread.currentThread().interrupt();
            }
            return State.loading();
        }
    }

    private void dismissAlert() {
        try {
            js.executeScript(DISMISS_ALERT_SCRIPT);
        } catch (UnhandledAlertException e) {
            closeNativeAlert();
        } catch (WebDriverException ignored) {
            // 페이지가 이미 넘어갔으면 닫을 창도 없다
        }
    }

    private void closeNativeAlert() {
        try {
            driver.switchTo().alert().accept();
        } catch (NoAlertPresentException ignored) {
            // 드라이버가 이미 닫았다
        } catch (WebDriverException ignored) {
            // 닫지 못해도 다음 상태 확인에서 다시 처리된다
        }
    }

    private String currentUrl() {
        try {
            return driver.getCurrentUrl();
        } catch (UnhandledAlertException e) {
            closeNativeAlert();
            return "";
        }
    }

    // ---------------------------------------------------------------- 요소 조작

    private WebElement find(By by, String name) throws LoginFailedException {
        try {
            return driver.findElement(by);
        } catch (NoSuchElementException e) {
            throw new LoginFailedException(Reason.UNEXPECTED,
                    "로그인 화면에서 '" + name + "' 항목을 찾지 못했습니다. 사이트 화면이 바뀐 것 같습니다.");
        }
    }

    private WebElement awaitDisplayed(By by, String name) throws LoginFailedException, InterruptedException {
        long deadline = System.nanoTime() + timeouts.page().toNanos();
        while (true) {
            checkInterrupted();
            WebElement element = find(by, name);
            if (element.isDisplayed()) {
                return element;
            }
            if (System.nanoTime() >= deadline) {
                throw new LoginFailedException(Reason.UNEXPECTED,
                        "로그인 화면에서 '" + name + "' 항목이 보이지 않습니다. 사이트 화면이 바뀐 것 같습니다.");
            }
            Thread.sleep(timeouts.poll().toMillis());
        }
    }

    // 라디오 버튼·체크박스를 선택 상태로 만든다 (이미 선택돼 있으면 그대로)
    private void select(WebElement element) {
        if (!element.isSelected()) {
            js.executeScript("arguments[0].click();", element);
        }
    }

    // 사이트의 창이 버튼을 가리고 있어도 눌리도록 스크립트로 누른다
    private void click(WebElement element) {
        js.executeScript("arguments[0].click();", element);
    }

    private static void checkInterrupted() throws InterruptedException {
        if (Thread.currentThread().isInterrupted()) {
            throw new InterruptedException();
        }
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        for (Throwable cause = error; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
            if (cause.getCause() == cause) {
                break;
            }
        }
        return false;
    }

    private static final Pattern NUMBER = Pattern.compile("\\d+");

    // "2분 55초", "02:55" 같은 남은 시간 표시를 초로 바꾼다. 읽을 수 없으면 0.
    static int parseSeconds(String text) {
        Matcher numbers = NUMBER.matcher(text == null ? "" : text);
        List<Integer> parts = new ArrayList<>();
        while (numbers.find() && parts.size() < 3) {
            try {
                parts.add(Integer.parseInt(numbers.group()));
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return switch (parts.size()) {
            case 1 -> parts.get(0);
            case 2 -> parts.get(0) * 60 + parts.get(1);
            default -> 0;
        };
    }

    private static String text(Object value) {
        return value == null ? "" : value.toString();
    }

    private static String firstLine(String message) {
        if (message == null || message.isBlank()) {
            return "알 수 없는 오류";
        }
        return message.strip().split("\\R", 2)[0].strip();
    }

    private static String withoutExtension(String path) {
        if (path == null) {
            return "";
        }
        int slash = path.lastIndexOf('/');
        int dot = path.lastIndexOf('.');
        return dot > slash ? path.substring(0, dot) : path;
    }
}
