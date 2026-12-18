package org.knouauto;

import org.knouauto.browser.BrowserLauncher;
import org.knouauto.enums.LectureSelector;
import org.knouauto.enums.PlayerSelector;
import org.knouauto.logger.ColorLogger;
import org.knouauto.login.KnouLogin;
import org.knouauto.login.LoginFailedException;
import org.knouauto.model.Exam;
import org.knouauto.model.Lecture;
import org.knouauto.model.Video;
import org.knouauto.settings.BrowserProfile;
import org.knouauto.ui.LectureSelectionDialog;
import org.knouauto.ui.TwoFactorDialog;
import org.openqa.selenium.*;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.WebDriverWait;

import javax.swing.*;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.Consumer;

public class AutoPlayer {

    public static final String LOGIN_URL = "https://ucampus.knou.ac.kr/ekp/user/login/retrieveULOLogin.do";
    public static final String STUDY_URL = "https://ucampus.knou.ac.kr/ekp/user/study/retrieveUMYStudy.sdo";

    public static final int VIDEO_ELAPSE_PERCENT = 60;
    public static final long DRIVER_WAIT_SEC = 5L;

    // 종료 훅(다른 스레드)에서도 읽으므로 volatile
    private volatile WebDriver driver;
    private WebDriverWait wait;
    private JavascriptExecutor js;
    private SwingWorker<Void, String> worker;
    private String mainWindowHandle;
    private Runnable stopCallback;
    private Runnable loginSuccessCallback;
    private Consumer<LoginFailedException.Reason> loginFailureCallback;
    private Consumer<List<String>> lectureSelectionCallback;

    private final ColorLogger log;

    private boolean isPlayingVideo = false;
    private boolean doOverLimit;
    private boolean skipLecturePopup;
    private List<String> savedLectures = List.of();

    // 이번 실행 요약용
    private int watchedThisRun = 0;
    private int failedThisRun = 0;
    private boolean limitHit = false;
    private String stopReason;   // null이면 정상 종료
    private long runStartedAt;

    public AutoPlayer(ColorLogger log) {
        this.log = log;
        // 창을 강제로 닫는 등 정리 없이 끝나도 Chrome이 남지 않게 한다.
        // (전용 프로필을 쓰는 Chrome이 남아 있으면 다음 실행에서 그 프로필을 쓸 수 없다)
        Runtime.getRuntime().addShutdownHook(new Thread(this::quitDriver, "quit-browser"));
    }

    public void setStopCallback (Runnable stopCallback) {
        this.stopCallback = stopCallback;
    }

    public void setLoginSuccessCallback(Runnable loginSuccessCallback) {
        this.loginSuccessCallback = loginSuccessCallback;
    }

    // 로그인 실패 시 원인과 함께 호출 (아이디/비밀번호 거부, 추가 인증 취소, 응답 없음 등)
    public void setLoginFailureCallback(Consumer<LoginFailedException.Reason> loginFailureCallback) {
        this.loginFailureCallback = loginFailureCallback;
    }

    // 과목 선택 팝업에서 OK로 확정한 과목 제목 목록을 전달
    public void setLectureSelectionCallback(Consumer<List<String>> lectureSelectionCallback) {
        this.lectureSelectionCallback = lectureSelectionCallback;
    }

    /**
     * @param skipLecturePopup 저장된 과목 선택이 있으면 팝업 없이 바로 시작
     * @param savedLectures    이전에 선택한 과목 제목 목록 (팝업 기본 체크 상태)
     */
    public void start(String userId, String userPassword, boolean enableHeadless, boolean muteAudio, boolean overLimit,
                      boolean skipLecturePopup, List<String> savedLectures) {
        worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                try {
                    watchedThisRun = 0;
                    failedThisRun = 0;
                    limitHit = false;
                    stopReason = null;
                    runStartedAt = System.currentTimeMillis();
                    doOverLimit = overLimit;
                    AutoPlayer.this.skipLecturePopup = skipLecturePopup;
                    AutoPlayer.this.savedLectures = savedLectures == null ? List.of() : List.copyOf(savedLectures);

                    // WebDriver 초기화 및 옵션 설정
                    log.status("브라우저 준비 중");
                    initializeDriver(userId, enableHeadless, muteAudio);

                    // 로그인 및 강의 실행
                    startLearning(userId, userPassword);
                } catch (InterruptedException e) {
                    stopReason = "중지했습니다";
                } catch (LoginFailedException e) {
                    LoginFailedException.Reason reason = e.getReason();
                    if (reason == LoginFailedException.Reason.TWO_FACTOR_CANCELLED) {
                        log.info(e.getMessage());
                        stopReason = "추가 인증을 취소해 종료했습니다";
                    } else {
                        log.error(e.getMessage());
                        stopReason = "로그인하지 못해 종료했습니다";
                    }
                    if (loginFailureCallback != null) {
                        SwingUtilities.invokeLater(() -> loginFailureCallback.accept(reason));
                    }
                } catch (UnhandledAlertException e) {
                    String alertText = e.getAlertText();
                    log.error("사이트 알림: " + (alertText == null ? e.getMessage() : alertText));
                    stopReason = "오류로 종료했습니다";
                } catch (Exception e) {
                    if (isCancelled()) {
                        stopReason = "중지했습니다";
                    } else {
                        log.error("오류: " + e.getMessage());
                        stopReason = "오류로 종료했습니다";
                    }
                } finally {
                    cleanup();
                    logRunSummary(isCancelled());

                    // 버튼 상태를 초기화하는 작업을 finally 블록에서 수행
                    if (stopCallback != null) {
                        SwingUtilities.invokeLater(stopCallback);
                    }
                }
                return null;
            }

            @Override
            protected void process(List<String> chunks) {
                chunks.forEach(log::system);
            }

            @Override
            protected void done() {
                cleanup();
            }
        };
        worker.execute();
    }

    // WebDriver 초기화. 아이디별 전용 프로필을 써서 로그인 추가 인증 생략(브라우저 쿠키)이 다음 실행까지 남게 한다.
    private void initializeDriver(String userId, boolean enableHeadless, boolean muteAudio) {
        Path profileDirectory = null;
        try {
            profileDirectory = BrowserProfile.directoryFor(userId);
        } catch (IOException | RuntimeException e) {
            log.warn("브라우저 정보 폴더를 만들지 못해 임시 브라우저로 실행합니다. 추가 인증을 다시 물을 수 있습니다.");
            System.err.println("브라우저 프로필 폴더 생성 실패: " + e);
        }
        WebDriver launched = BrowserLauncher.launch(enableHeadless, muteAudio, profileDirectory, log::warn);
        driver = launched;
        js = (JavascriptExecutor) launched;
        wait = new WebDriverWait(launched, Duration.ofSeconds(DRIVER_WAIT_SEC));
        // Main Window 지정
        mainWindowHandle = launched.getWindowHandle();
    }

    // 로그인 및 강의 실행
    private void startLearning(String userId, String userPassword) throws Exception {
        log.status("로그인 중");
        KnouLogin.Log loginLog = new KnouLogin.Log() {
            @Override
            public void info(String message) {
                log.info(message);
            }

            @Override
            public void status(String text) {
                log.status(text);
            }
        };
        new KnouLogin(driver, LOGIN_URL, STUDY_URL, new TwoFactorDialog(AutoPlayer::findMainWindow), loginLog,
                KnouLogin.Timeouts.defaults()).login(userId, userPassword);
        log.info("로그인 완료");
        if (loginSuccessCallback != null) {
            SwingUtilities.invokeLater(loginSuccessCallback);
        }
        loadAndPlayLectures();
    }

    // SwingWorker의 작업 완료 / 예외로 인한 작업 종료시 호출
    private void cleanup() {
        if (isPlayingVideo) {
            try {
                endVideo(); // 비디오 재생 중이면 종료 처리
            } catch (Exception e) {
                log.warn("종료하면서 학습 종료 처리를 하지 못했습니다: " + e.getMessage());
            }
        }

        quitDriver();
        isPlayingVideo = false;
    }

    // 작업 스레드와 종료 훅 양쪽에서 불려도 한 번만 닫는다
    private synchronized void quitDriver() {
        WebDriver current = driver;
        driver = null;
        if (current != null) {
            try {
                current.quit();
            } catch (Exception e) {
                System.err.println("브라우저 종료 실패: " + e.getMessage());
            }
        }
    }

    public void stop() {
        if (worker != null && !worker.isDone()) {
            worker.cancel(true); // 작업 취소
        }
    }

    // 강의 로딩 메서드
    private List<Lecture> loadLectures() {
        List<Lecture> lectureList = new ArrayList<>();
        int totalVideos = 0;
        int watchedVideoCount = 0;
        int waitingVideoCount = 0;
        int notWatchedVideoCount = 0;

        try {
            log.status("강의 목록 불러오는 중");

            // 강의 목록을 가져오기
            List<WebElement> lectures = wait.until(ExpectedConditions.presenceOfAllElementsLocatedBy(By.cssSelector(LectureSelector.ROOT.get())));

            // 수강할 과목 결정: 저장된 선택으로 바로 시작하거나 팝업에서 선택받기
            List<String> selectedLectures = resolveLectureSelection(lectures);

            for (WebElement lectureElement : lectures) {
                Lecture lecture = new Lecture();
                lecture.setId(lectureElement.getAttribute("id"));
                lecture.setTitle(lectureElement.findElement(By.cssSelector(LectureSelector.TITLE.get())).getText());
                lecture.setLectureElement(lectureElement);  // WebElement 저장

                if (!selectedLectures.contains(lecture.getTitle().trim())) {
                    continue;
                }


                // 강의를 펼치는 코드 추가 (JavaScript 사용)
                expandLecture(lecture);

                // 비디오 목록 가져오기
                List<WebElement> videos = lectureElement.findElements(By.cssSelector(LectureSelector.VIDEO_ROOT.get()));

                for (WebElement videoElement : videos) {
                    totalVideos++;

                    Video video = new Video();
                    video.setId(videoElement.getAttribute("id"));
                    video.setTitle(videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_TITLE.get())).getText());

                    // 대기 중인 비디오인지 확인
                    boolean isWaiting = false;
                    try {
                        WebElement waitingElement = videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_WAITING.get()));
                        isWaiting = waitingElement != null && waitingElement.isDisplayed();
                    } catch (NoSuchElementException e) {
                        // 대기 상태가 아닐 경우 예외를 무시
                    }
                    video.setWaiting(isWaiting);

                    // 시청한 비디오인지 확인
                    boolean isWatched = false;
                    try {
                        WebElement watchedElement = videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_WATCHED.get()));
                        isWatched = watchedElement != null && watchedElement.getAttribute("class").contains("on");
                    } catch (NoSuchElementException e) {
                        // 시청 상태가 아닐 경우 예외를 무시
                    }
                    video.setWatched(isWatched);

                    // 연습문제 확인
                    boolean isExercise = false;
                    try {
                        WebElement exerciseElement = videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_EXERCISE.get()));
                        isExercise = exerciseElement != null && exerciseElement.getAttribute("class").contains("on");
                    } catch (NoSuchElementException e) {
                        // 연습문제 상태가 아닐 경우 예외를 무시
                    }
                    video.setExercise(isExercise);

                    // 비디오 상태에 따라 카운트 증가
                    if (isWaiting) {
                        waitingVideoCount++;
                    } else if (isWatched) {
                        watchedVideoCount++;
                    } else {
                        notWatchedVideoCount++;
                    }

                    lecture.getVideos().add(video);
                }
                lectureList.add(lecture);

                // 과목별 한 줄 요약
                long remaining = lecture.getVideos().stream().filter(v -> !v.isWaiting() && !v.isWatched()).count();
                long waiting = lecture.getVideos().stream().filter(Video::isWaiting).count();
                String line = lecture.getTitle() + " · 영상 " + lecture.getVideos().size() + "개 중 " + remaining + "개 남음";
                if (waiting > 0) {
                    line += " (대기 " + waiting + "개)";
                }
                log.info(line);
            }

            if (lectureList.size() > 1) {
                log.info("볼 영상 총 " + notWatchedVideoCount + "개");
            }
        } catch (Exception e) {
            log.error("강의 목록을 불러오지 못했습니다: " + e.getMessage());
            stopReason = "오류로 종료했습니다";
        }

        return lectureList;
    }

    // 팝업 생략 옵션이 켜져 있고 저장된 선택이 현재 과목 목록과 하나라도 맞으면 팝업 없이 진행
    private List<String> resolveLectureSelection(List<WebElement> lectures) throws Exception {
        List<String> lectureTitles = new ArrayList<>();
        for (WebElement lectureElement : lectures) {
            lectureTitles.add(lectureElement.findElement(By.cssSelector(LectureSelector.TITLE.get())).getText().trim());
        }

        if (skipLecturePopup && !savedLectures.isEmpty()) {
            List<String> matched = new ArrayList<>();
            for (String saved : savedLectures) {
                if (lectureTitles.contains(saved)) {
                    matched.add(saved);
                }
            }
            if (!matched.isEmpty()) {
                log.info("과목 선택 (저장된 선택): " + String.join(", ", matched));
                return matched;
            }
            log.warn("저장된 과목이 목록에 없어 다시 선택합니다.");
        }

        List<String> selected = showLectureSelectionPopup(lectureTitles, savedLectures);
        if (selected != null) {
            if (lectureSelectionCallback != null) {
                List<String> confirmed = List.copyOf(selected);
                SwingUtilities.invokeLater(() -> lectureSelectionCallback.accept(confirmed));
            }
            if (selected.isEmpty()) {
                log.warn("선택한 과목이 없습니다.");
                stopReason = "선택한 과목이 없어 종료했습니다";
            } else {
                log.info("과목 선택: " + String.join(", ", selected));
            }
            return selected;
        }
        log.info("과목 선택을 취소했습니다.");
        stopReason = "과목 선택을 취소해 종료했습니다";
        return List.of();
    }


    private void loadAndPlayLectures() {
        List<Lecture> lectures = loadLectures();

        lectureLoop:
        for (Lecture lecture : lectures) {
            videoLoop:
            for (Video video : lecture.getVideos()) {
                if (worker.isCancelled()) {
                    return; // 작업이 취소되었으면 즉시 종료
                }

                if (video.isWaiting() || video.isWatched()) {
                    continue;
                }

    String title = lecture.getTitle() + " :: " + video.getTitle();
    String label = lecture.getTitle() + " · " + video.getTitle();
    long videoStartedAt = System.currentTimeMillis();
    WebElement targetFrame = null;

    // 비디오 재생
    try {
        if (worker.isCancelled() || Thread.currentThread().isInterrupted()) {
            return; // 작업이 취소되었으면 즉시 종료
        }

        log.status("재생 준비 중 · " + label);
        log.info("▶ " + label);

        // 메인 창으로 포커스 전환
        switchToMainWindow();

        clickViewButton(lecture, video);

        // log.info("비디오 표시 버튼 클릭 완료: " + title);

        // 팝업 창으로 포커스 전환
        switchToPopupWindow();

        // --- 올바른 영상 프레임 선택 로직 (V3) ---
        try {
            // 1. id가 'ifrmVODPlayer_'로 시작하는 모든 iframe을 직접 찾음
            List<WebElement> playerFrames = wait.until(ExpectedConditions.presenceOfAllElementsLocatedBy(By.cssSelector("iframe[id^='ifrmVODPlayer_']")));

            // 2. 프레임이 여러 개일 경우, 본 영상을 식별
            if (playerFrames.size() > 1) {
                for (WebElement frame : playerFrames) {
                    try {
                        // 3. 각 iframe에서 상위로 올라가 'content-box'를 찾고, 그 안의 제목을 확인
                        WebElement contentBox = frame.findElement(By.xpath("./ancestor::div[contains(@class, 'content-box')]"));
                        String boxTitle = contentBox.findElement(By.cssSelector(".content-box-title")).getText();

                        // 4. 제목에 '오리엔테이션'이 포함되지 않으면 '본 영상'으로 간주하고 선택
                        if (!boxTitle.contains("오리엔테이션")) {
                            targetFrame = frame;
                            break;
                        }
                    } catch (NoSuchElementException e) {
                    }
                }

                // '오리엔테이션'이 아닌 영상을 명확히 찾지 못했을 경우, 마지막 프레임을 본 영상으로 간주 (fallback)
                if (targetFrame == null) {
                    if (!playerFrames.isEmpty()) {
                        targetFrame = playerFrames.get(playerFrames.size() - 1);
                    }
                }
            }

            // 5. 대상 프레임이 없거나(프레임이 하나였던 경우 등), 최종 선택된 프레임으로 설정
            if (targetFrame == null) {
                if (!playerFrames.isEmpty()) {
                    targetFrame = playerFrames.get(0);
                } else {
                    // CSS 셀렉터로 못찾았을 경우 ID로 최후 시도
                    targetFrame = driver.findElement(By.id(PlayerSelector.ROOT.get()));
                }
            }
            
            // 최종 선택된 프레임으로 전환
            wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(targetFrame));

        } catch (UnhandledAlertException uae) {
            // 한도 초과 등의 Alert은 바깥 handler에서 처리해야 하므로 re-throw
            throw uae;
        } catch (Exception ex) {
            log.warn("영상 화면을 찾지 못해 기본 화면으로 다시 시도합니다.");
            wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(By.id(PlayerSelector.ROOT.get())));
        }
        // --- 프레임 선택 로직 종료 ---
                } catch (UnhandledAlertException e) {
                    String alertMsg = e.getAlertText();
                    handleAlertAccept(e);

                    if (alertMsg.contains("초과")) {
                        // 일일 수강 한도 초과
                        limitHit = true;
                        if (doOverLimit) {
                            log.warn("일일 수강 한도에 도달해 다음 과목으로 넘어갑니다.");
                            break videoLoop;
                        } else {
                            log.warn("일일 수강 한도에 도달했습니다.");
                            break lectureLoop;
                        }
                    } else if (alertMsg.contains("진도율")) {
                        // 진도율 체크되지 않음
                        log.warn("진도율이 체크되지 않고 있다는 알림이 떴습니다.");
                    }
                } catch (Exception e) {
                    log.error("× " + label + " · 열지 못했습니다: " + e.getMessage());
                    failedThisRun++;
                    continue;
                }

                try {
                    Thread.sleep(Duration.ofSeconds(1L));
                } catch (InterruptedException e) {
                    return;
                }

                // 비디오 재생 버튼 클릭
                try {
                    WebElement playButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(PlayerSelector.PLAY.get())));
                    playButton.click();
                } catch (Exception e) {
                    log.error("× " + label + " · 재생 버튼을 찾지 못했습니다.");
                    failedThisRun++;
                    continue;
                }

                try {
                    WebElement continueButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(PlayerSelector.WATCH_CONTINUE.get())));
                    continueButton.click();
                } catch (NoSuchElementException | TimeoutException e) {
                    // 이어서 보기 버튼이 없으면 처음부터 재생
                }

                // 연습 문제를 통과하지 못한 경우에만 풀이
                if (!video.isExercise()) {
                    log.status("연습 문제 확인 중 · " + label);
                    // 연습문제 요소를 찾기 위한 컨텍스트 전환
                    driver.switchTo().defaultContent();

                    try {
                        wait.until(ExpectedConditions.presenceOfElementLocated(By.cssSelector("form[id^='frm_']")));
                        List<WebElement> examForms = driver.findElements(By.cssSelector("form[id^='frm_']"));

                        for (WebElement examForm : examForms) {
                            Exam exam = new Exam(examForm, js);
                            solveExam(exam);  // 각 문제를 해결
                        }

                        log.info("    연습문제 제출 · " + examForms.size() + "문항");
                    } catch (TimeoutException te) {
                        // 연습 문제가 없는 영상
                    } catch (Exception e) {
                        log.error("    연습문제를 처리하지 못했습니다: " + e.getMessage());
                    }

                    // 연습 문제 처리 후 다시 플레이어 프레임으로 전환
                    switchToPopupWindow();
                    wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(PlayerSelector.ROOT.get()));
                }

                try {
                    watchingVideo(title, targetFrame);
                    boolean ended = endVideo();
                    watchedThisRun++;
                    String done = "✓ " + label + " · " + formatDuration(System.currentTimeMillis() - videoStartedAt);
                    if (!ended) {
                        done += " (학습 종료 처리는 실패)";
                    }
                    log.success(done);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
    }

    private void watchingVideo(String title, WebElement currentFrame) throws InterruptedException {
        String totalTime = (String) js.executeScript("return arguments[0].textContent;",
                driver.findElement(By.cssSelector(PlayerSelector.TOTAL_DURATION.get())));
        int totalSeconds = stringToSecond(totalTime);


        boolean keepPlaying = true;
        int elapsedSeconds = 0;

        isPlayingVideo = true;

        while (keepPlaying) {
            String elapsedTime = (String) js.executeScript("return arguments[0].textContent;",
                    driver.findElement(By.cssSelector(PlayerSelector.ELAPSED.get())));

            elapsedSeconds = stringToSecond(elapsedTime);
            double elapsedPercent = (double) elapsedSeconds / totalSeconds * 100;

            log.progress(title, elapsedTime, totalTime, elapsedPercent);

            if (elapsedPercent >= VIDEO_ELAPSE_PERCENT) {
                keepPlaying = false;
            }

            // 돌발 퀴즈 확인 및 처리
            if (handleSurpriseQuiz(currentFrame)) {
                // 퀴즈 처리 후 영상이 일시정지 상태일 수 있으므로 다시 재생
                try {
                    WebElement playButton = driver.findElement(By.cssSelector(PlayerSelector.PLAY.get()));
                    if(playButton.isDisplayed()) {
                        playButton.click();
                    }
                } catch (Exception e) {
                    // 재생 버튼이 없으면 그대로 진행
                }
            }

            Thread.sleep(500);
        }

        isPlayingVideo = false;

    }

    // 사이트에 학습 종료를 알린다. 성공하면 true.
    private boolean endVideo() {
        try {
            // Cleanup시 endVideo 중복호출 되지 않도록
            isPlayingVideo = false;

            switchToPopupWindow();

            js.executeScript("fnStudyEnd();");

            Alert alert = wait.until(ExpectedConditions.alertIsPresent());
            alert.accept();
            return true;
        } catch (TimeoutException e) {
            log.warn("학습 종료 확인 창이 뜨지 않았습니다.");
        } catch (Exception e) {
            log.warn("학습 종료 처리를 하지 못했습니다: " + e.getMessage());
        }
        return false;
    }

    // 실행이 끝날 때 한 줄 요약
    private void logRunSummary(boolean cancelled) {
        String reason;
        if (cancelled) {
            reason = "중지했습니다";
        } else if (stopReason != null) {
            reason = stopReason;
        } else if (limitHit) {
            reason = "일일 수강 한도에 도달해 종료했습니다";
        } else if (watchedThisRun == 0 && failedThisRun == 0) {
            reason = "볼 영상이 없어 종료했습니다";
        } else {
            reason = "선택한 과목의 영상을 모두 시청했습니다";
        }

        StringBuilder summary = new StringBuilder(reason);
        if (watchedThisRun > 0 || failedThisRun > 0) {
            summary.append(" · 시청 ").append(watchedThisRun).append("개");
            if (failedThisRun > 0) {
                summary.append(", 실패 ").append(failedThisRun).append("개");
            }
            summary.append(" · ").append(formatDuration(System.currentTimeMillis() - runStartedAt));
        }

        boolean finishedAll = !cancelled && stopReason == null && !limitHit && watchedThisRun > 0 && failedThisRun == 0;
        if (finishedAll) {
            log.success(summary.toString());
        } else {
            log.info(summary.toString());
        }
    }

    private static String formatDuration(long millis) {
        long totalSeconds = Math.max(0, millis / 1000);
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        if (hours > 0) {
            return hours + "시간 " + minutes + "분";
        }
        if (minutes > 0) {
            return minutes + "분";
        }
        return seconds + "초";
    }

    private int stringToSecond(String time) {
        if (time == null || time.isEmpty()) {
            return 0;
        }

        String[] parts = time.split(":");
        int[] units = {3600, 60, 1};
        int seconds = 0;

        // 뒤에서부터 시간을 초 단위로 변환하여 더함
        for (int i = 0; i < parts.length; i++) {
            seconds += Integer.parseInt(parts[i]) * units[units.length - parts.length + i];
        }

        return seconds;
    }

    private void switchToMainWindow() {
        driver.switchTo().window(mainWindowHandle);
        driver.switchTo().defaultContent();
    }

    private void switchToPopupWindow() {
        for (String windowHandle : driver.getWindowHandles()) {
            if (!windowHandle.equals(mainWindowHandle)) {
                driver.switchTo().window(windowHandle);
                break;
            }
        }
    }

    private void solveExam(Exam exam) {
        try {
            int attemptCount = 0;
            boolean isAnswerCorrect = false;

            // 최대 두 번까지 시도
            while (attemptCount < 2 && !isAnswerCorrect) {
                if (exam.isDescriptive()) {
                    isAnswerCorrect = descriptiveAnswer(exam);
                } else {
                    isAnswerCorrect = choiceAnswer(exam);
                }

                // 정답/오답인 Case의 처리
//                if (!isAnswerCorrect) {
//                    log.info("오답입니다. 다시 시도합니다.");
//                } else {
//                    log.info("정답입니다. 다음 문제로 이동합니다.");
//                }

                attemptCount++;
            }

//            if (!isAnswerCorrect) {
//                log.warn("최대 시도 횟수를 초과했습니다. 다음 문제로 넘어갑니다.");
//            }
        } catch (Exception e) {
            log.error("    연습문제 풀이 중 오류: " + e.getMessage());
        }
    }


    private boolean descriptiveAnswer(Exam exam) {
        try {
            List<WebElement> answerFields = exam.getExamForm().findElements(By.cssSelector(".answerTxt"));
            for (WebElement field : answerFields) {
                field.sendKeys("잘모루겠습니다교수님");
            }
            exam.submitAnswer();  // Exam 클래스의 메서드를 사용하여 제출

            return checkResult(exam);
        } catch (UnhandledAlertException e) {
            handleAlertAccept(e);
            return false;
        } catch (Exception e) {
            log.error("    서술형 문제를 처리하지 못했습니다.");
            return false;
        }
    }

    private boolean choiceAnswer(Exam exam) {
        try {
            if (!exam.getAnswerChoices().isEmpty()) {
                int randomIndex = new Random().nextInt(exam.getAnswerChoices().size());
                exam.selectAnswer(randomIndex);  // Exam 클래스의 메서드를 사용하여 선택
            }
            exam.submitAnswer();  // Exam 클래스의 메서드를 사용하여 제출

            return checkResult(exam);
        } catch (UnhandledAlertException e) {
            handleAlertAccept(e);
            return false;
        } catch (Exception e) {
            log.error("    객관식 문제를 처리하지 못했습니다: " + e.getMessage());
            return false;
        }
    }

    private boolean checkResult(Exam exam) throws UnhandledAlertException {
        try {
            WebElement resultCnt = exam.getExamForm().findElement(By.id("resultCnt"));
            wait.until(ExpectedConditions.presenceOfElementLocated(By.id(resultCnt.getAttribute("id"))));
            String resultValue = resultCnt.getAttribute("value");

            return "1".equals(resultValue);
        } catch (UnhandledAlertException e) {
            // 문제 풀이 메서드에서 Alert을 처리하도록 Throw
            throw e;
        } catch (NoSuchElementException e) {
            // #resultCnt를 찾지 못하는 경우는 새로운 유형의 퀴즈로 간주
            if (e.getMessage().contains("resultCnt")) {
                return true; // 결과 필드가 없는 새 유형의 문제는 통과로 간주
            }
            // 다른 요소 문제일 경우 에러를 다시 던짐
            throw e;
        } catch (Exception e) {
            log.error("    정답을 확인하지 못했습니다: " + e.getMessage());
            return false;
        }
    }

    private void handleAlertAccept(UnhandledAlertException e) {
        // log.error("알림이 발생했습니다: " + e.getAlertText());
        try {
            Alert alert = wait.until(ExpectedConditions.alertIsPresent());
            if (alert != null) {
                alert.accept();
            }
        } catch (TimeoutException te) {
            // log.warn("Alert 대기 시간 초과: 알림이 존재하지 않습니다.");
            // 이미 처리된 Alert이므로 PASS
        } catch (Exception ex) {
            log.warn("알림 창을 닫지 못했습니다.");
        }
    }

    private boolean handleSurpriseQuiz(WebElement originalFrame) {
        boolean isQuizVisible;
        try {
            // 현재 iframe 내에서 JavaScript를 실행하여 상위 문서의 퀴즈 모달을 '읽기 전용'으로 확인 (포커스 이동 없음)
            // '.modal' div에 'active' 클래스가 있는지 확인하는 방식으로 변경
            isQuizVisible = (boolean) js.executeScript(
                "var topDoc = window.top.document;" +
                "var modals = topDoc.querySelectorAll(arguments[0]);" +
                "var isVisible = false;" +
                "for (var i = 0; i < modals.length; i++) {" +
                "    if (modals[i].classList.contains('active')) {" +
                "        isVisible = true;" +
                "        break;" +
                "    }" +
                "}" +
                "return isVisible;",
                PlayerSelector.SURPRISE_QUIZ_MODAL.get()
            );
        } catch (Exception e) {
            return false; // 감지에 실패하면 이번 주기는 건너뜀 (0.5초마다 재시도)
        }

        // --- 퀴즈가 실제로 보일 때만 아래 로직 실행 ---
        if (isQuizVisible) {
            try {
                // 컨텍스트 전환 (이제 진짜 퀴즈를 풀어야 하므로)
                driver.switchTo().defaultContent();

                // 보이는 모달 찾기
                WebElement visibleModal = null;
                List<WebElement> modals = driver.findElements(By.cssSelector(PlayerSelector.SURPRISE_QUIZ_MODAL.get() + ".active"));
                for (WebElement modal : modals) {
                    if (modal.isDisplayed()) {
                        visibleModal = modal;
                        break;
                    }
                }


                if (visibleModal != null) {

                    WebElement quizFormElement = visibleModal.findElement(By.cssSelector(PlayerSelector.SURPRISE_QUIZ_FORM.get()));
                    Exam quiz = new Exam(quizFormElement, js);

                    // 1. 임의의 보기 선택
                    if (!quiz.getAnswerChoices().isEmpty()) {
                        int randomIndex = new Random().nextInt(quiz.getAnswerChoices().size());
                        quiz.selectAnswer(randomIndex);
                    }

                    // 2. 확인 버튼 클릭
                    quiz.submitAnswer();

                    // 3. "학습 계속하기" 버튼 클릭
                    WebElement closeButton = wait.until(ExpectedConditions.visibilityOf(visibleModal.findElement(By.cssSelector(PlayerSelector.SURPRISE_QUIZ_CLOSE_BUTTON.get()))));
                    js.executeScript("arguments[0].click();", closeButton);

                    // 퀴즈 창이 완전히 사라질 때까지 대기
                    wait.until(ExpectedConditions.invisibilityOf(visibleModal));
                    log.info("    돌발 퀴즈 응답");
                }
            } catch (Exception e) {
                log.error("    돌발 퀴즈를 처리하지 못했습니다: " + e.getMessage());
            } finally {
                // 로직이 끝나면 항상 플레이어 프레임으로 복귀
                try {
                    switchToPopupWindow();
                    wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(originalFrame));
                } catch (Exception e) {
                    log.warn("영상 화면으로 돌아가지 못했습니다.");
                }
            }
            return true;
        }

        return false; // 퀴즈가 보이지 않으면 아무것도 하지 않고 종료
    }

    /**
     * 과목 선택 창. 저장된 선택(defaultSelected)에 있는 과목은 기본 체크 상태로 띄운다.
     *
     * @return 시작으로 확정한 과목 제목 목록, 취소하면 null
     */
    private List<String> showLectureSelectionPopup(List<String> lectureTitles, List<String> defaultSelected) throws Exception {
        // Swing UI는 반드시 EDT에서: invokeAndWait + FutureTask로 결과 회수
        java.util.concurrent.FutureTask<List<String>> task = new java.util.concurrent.FutureTask<>(
                () -> LectureSelectionDialog.choose(findMainWindow(), lectureTitles, defaultSelected));
        SwingUtilities.invokeAndWait(task);
        return task.get();
    }

    // 과목 선택·추가 인증 창의 부모로 쓸 메인 창 (없으면 null)
    private static Window findMainWindow() {
        for (Frame frame : Frame.getFrames()) {
            if (frame.isVisible()) {
                return frame;
            }
        }
        return null;
    }

    private void clickViewButton(Lecture lecture, Video video) {
        List<WebElement> viewButtonList = driver.findElements(By.cssSelector("#" + video.getId() + " > " + LectureSelector.VIDEO_SHOW_VIDEO.get()));

        if (viewButtonList.isEmpty()) {
            // 강의보기 버튼이 존재하지 않는 경우(과목 전환 Case)
            expandLecture(lecture);
            waitForViewButtonAndClick(video);
        } else {
            WebElement viewButton = viewButtonList.get(0);
            if (!viewButton.isDisplayed()) {
                // 강의보기 버튼이 가시적이지 않을 경우 펼치기
                expandLecture(lecture);
                waitForViewButtonAndClick(video);
            } else {
                // 클릭 가능한 상태가 될 때까지 대기 후 클릭
                viewButton = wait.until(ExpectedConditions.elementToBeClickable(viewButton));
                js.executeScript("arguments[0].click();", viewButton);
            }
        }
    }

    private void expandLecture(Lecture lecture) {
        WebElement lectureElement = lecture.getLectureElement(driver);
        WebElement expandButton = lectureElement.findElement(By.cssSelector(LectureSelector.MORE.get().replace("@", lecture.getId().split("-")[1])));
        if (expandButton.isDisplayed()) {
            try {
                js.executeScript("arguments[0].click();", expandButton);
            } catch (Exception e) {
                log.error("과목을 펼치지 못했습니다: " + lecture.getTitle());
            }
        }
    }

    private void waitForViewButtonAndClick(Video video) {
        // 강의 보기 버튼을 다시 대기
        WebElement viewButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector("#" + video.getId() + " > " + LectureSelector.VIDEO_SHOW_VIDEO.get())));
        viewButton = wait.until(ExpectedConditions.elementToBeClickable(viewButton));
        js.executeScript("arguments[0].click();", viewButton);
    }

}