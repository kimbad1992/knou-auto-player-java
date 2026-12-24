package org.knouauto;

import org.knouauto.browser.BrowserLauncher;
import org.knouauto.enums.LectureSelector;
import org.knouauto.enums.PlayerSelector;
import org.knouauto.logger.ColorLogger;
import org.knouauto.login.KnouLogin;
import org.knouauto.login.LoginFailedException;
import org.knouauto.model.Exam;
import org.knouauto.model.Lecture;
import org.knouauto.model.PlaybackSpeed;
import org.knouauto.model.RunResult;
import org.knouauto.model.SpeedTrial;
import org.knouauto.model.StudyItem;
import org.knouauto.model.Video;
import org.knouauto.settings.BrowserProfile;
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
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.function.Consumer;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AutoPlayer {

    public static final String LOGIN_URL = "https://ucampus.knou.ac.kr/ekp/user/login/retrieveULOLogin.do";
    public static final String STUDY_URL = "https://ucampus.knou.ac.kr/ekp/user/study/retrieveUMYStudy.sdo";

    // 영상 길이 대비 실제로 재생한 시간이 이 비율이 되면 완료로 본다 (재생 위치가 아님)
    public static final int VIDEO_ELAPSE_PERCENT = 60;
    public static final long DRIVER_WAIT_SEC = 5L;
    // 과목을 펼친 뒤 강의 보기 버튼이 보일 때까지 (목록을 늦게 불러오는 과목이 있음)
    public static final long VIEW_BUTTON_WAIT_SEC = 15L;
    // 플레이어가 영상 길이를 읽을 때까지. 넘기면 그 영상은 실패로 처리
    public static final long DURATION_WAIT_SEC = 30L;
    // 영상이 멈춰 있으면 이 간격으로 다시 재생을 시도하고, 이만큼 계속 안 되면 그 영상은 실패로 처리
    public static final long STALL_RESUME_SEC = 5L;
    public static final long STALL_GIVE_UP_SEC = 180L;
    // 강의 목록의 "39분 / 66분" (지금까지 학습한 분 / 영상 길이 분)
    private static final Pattern PROGRESS_PATTERN = Pattern.compile("(\\d+)\\s*분\\s*/\\s*(\\d+)\\s*분");
    // 목록의 분은 내림이라 기준에 살짝 못 미칠 수 있어, 목록 기준으로 남은 시간을 볼 때는 이만큼 더 듣는다
    public static final long PROGRESS_MARGIN_SEC = 60L;

    // 배속을 플레이어가 이만큼 받아 주지 않으면 포기한다 (0.5초마다 한 번)
    private static final int SPEED_SET_TRIES = 10;
    // 배속으로 본 시간이 목록에 늦게 반영될 수 있어 몇 번 다시 읽는다
    private static final int SPEED_CHECK_TRIES = 3;
    private static final long SPEED_CHECK_WAIT_SEC = 5L;

    // 테스트에서만 빨리 가는 시계로 바꾼다
    private LongSupplier clock = System::currentTimeMillis;
    // 테스트에서만 모의 사이트 주소로 바꾼다
    private String loginUrl = LOGIN_URL;
    private String studyUrl = STUDY_URL;

    // 종료 훅(다른 스레드)에서도 읽으므로 volatile
    private volatile WebDriver driver;
    private volatile Optional<ProcessHandle> chrome = Optional.empty();
    private WebDriverWait wait;
    private JavascriptExecutor js;
    private SwingWorker<Void, String> worker;
    private String mainWindowHandle;
    private Consumer<RunResult> stopCallback;
    private Runnable loginSuccessCallback;
    private Consumer<LoginFailedException.Reason> loginFailureCallback;
    private Consumer<List<String>> lectureSelectionCallback;
    private StudyListener studyListener;

    private final ColorLogger log;

    private boolean isPlayingVideo = false;
    private boolean doOverLimit;
    private boolean skipLecturePopup;
    private List<String> savedLectures = List.of();
    // 과목 id -> 마지막으로 펼치기를 누른 시각. 펼치는 중에 다시 누르면 접히므로 기록해 둔다
    private final Map<String, Long> expandClickedAt = new HashMap<>();

    // 배속 (테스트 기능). 첫 영상에서 사이트가 인정하는지 확인하고, 인정하지 않으면 남은 영상은 1배로 본다
    private PlaybackSpeed speed = PlaybackSpeed.NORMAL;
    private boolean speedConfirmed = false;
    private boolean speedOff = false;
    private final Set<Video> normalSpeedOnly = new HashSet<>();
    // 지금 영상에 쓸 속도와, 실제로 재생한 시간·그동안 지나간 영상의 길이
    private double playbackRate = 1;
    private double realMillis;
    private double contentMillis;

    // 이번 실행에서 볼 영상 -> 화면에 보낸 목록에서의 자리
    private final Map<Video, Integer> itemIndex = new IdentityHashMap<>();

    // 이번 실행 요약용
    private int watchedThisRun = 0;
    private int failedThisRun = 0;
    private int skippedThisRun = 0;
    private int unconfirmedThisRun = 0;   // 기준까지 봤지만 학습 종료를 확인하지 못한 영상
    private boolean limitHit = false;
    private String stopReason;   // null이면 정상 종료
    private boolean stoppedByProblem = false;
    private String stopCause = "";   // 화면에 보여 줄 까닭
    private boolean reachedEnd = false;   // 고른 과목의 목록을 끝까지 다뤘다
    private long runStartedAt;

    public AutoPlayer(ColorLogger log) {
        this.log = log;
        // 창을 강제로 닫는 등 정리 없이 끝나도 Chrome이 남지 않게 한다.
        // (전용 프로필을 쓰는 Chrome이 남아 있으면 다음 실행에서 그 프로필을 쓸 수 없다)
        Runtime.getRuntime().addShutdownHook(new Thread(this::quitDriver, "quit-browser"));
    }

    // 정상 종료·중지·오류로 실행이 끝나면 결과와 함께 호출
    public void setStopCallback(Consumer<RunResult> stopCallback) {
        this.stopCallback = stopCallback;
    }

    public void setLoginSuccessCallback(Runnable loginSuccessCallback) {
        this.loginSuccessCallback = loginSuccessCallback;
    }

    // 로그인 실패 시 원인과 함께 호출 (아이디/비밀번호 거부, 추가 인증 취소, 응답 없음 등)
    public void setLoginFailureCallback(Consumer<LoginFailedException.Reason> loginFailureCallback) {
        this.loginFailureCallback = loginFailureCallback;
    }

    // 과목 고르기와 볼 영상 목록을 보여 줄 화면
    public void setStudyListener(StudyListener studyListener) {
        this.studyListener = studyListener;
    }

    // 과목 고르기에서 확정한 과목 제목 목록을 전달
    public void setLectureSelectionCallback(Consumer<List<String>> lectureSelectionCallback) {
        this.lectureSelectionCallback = lectureSelectionCallback;
    }

    /**
     * @param skipLecturePopup 저장된 과목 선택이 있으면 묻지 않고 바로 시작
     * @param savedLectures    이전에 선택한 과목 제목 목록 (처음부터 골라 둘 과목)
     * @param speed            재생 속도
     */
    public void start(String userId, String userPassword, boolean enableHeadless, boolean muteAudio, boolean overLimit,
                      boolean skipLecturePopup, List<String> savedLectures, PlaybackSpeed speed) {
        worker = new SwingWorker<>() {
            @Override
            protected Void doInBackground() {
                try {
                    watchedThisRun = 0;
                    failedThisRun = 0;
                    skippedThisRun = 0;
                    unconfirmedThisRun = 0;
                    limitHit = false;
                    stopReason = null;
                    stoppedByProblem = false;
                    stopCause = "";
                    itemIndex.clear();
                    AutoPlayer.this.speed = speed;
                    speedConfirmed = false;
                    speedOff = speed == PlaybackSpeed.NORMAL;
                    normalSpeedOnly.clear();
                    reachedEnd = false;
                    expandClickedAt.clear();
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
                        endByProblem("로그인하지 못해 종료했습니다");
                        // 화면에는 앞머리와 주소를 뺀 까닭만 보여 준다 (기록에는 그대로 남아 있다)
                        stopCause = e.getMessage().replaceFirst("^로그인 실패: ", "")
                                .replaceFirst("\\s*\\(현재 주소: .*\\)$", "");
                    }
                    if (loginFailureCallback != null) {
                        SwingUtilities.invokeLater(() -> loginFailureCallback.accept(reason));
                    }
                } catch (UnhandledAlertException e) {
                    String alertText = e.getAlertText();
                    log.error("사이트 알림: " + (alertText == null ? e.getMessage() : alertText));
                    endByProblem("오류로 종료했습니다");
                    stopCause = alertText == null ? "" : "사이트 알림: " + alertText;
                } catch (Exception e) {
                    if (isCancelled()) {
                        stopReason = "중지했습니다";
                    } else {
                        log.error("오류: " + e.getMessage());
                        logRootCause(e);
                        endByProblem("오류로 종료했습니다");
                    }
                } finally {
                    cleanup();
                    RunResult result = logRunSummary(isCancelled());

                    // 버튼 상태를 초기화하고 결과를 보여 주는 작업을 finally 블록에서 수행
                    if (stopCallback != null) {
                        SwingUtilities.invokeLater(() -> stopCallback.accept(result));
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
    private void initializeDriver(String userId, boolean enableHeadless, boolean muteAudio) throws Exception {
        Path profileDirectory = null;
        try {
            profileDirectory = BrowserProfile.directoryFor(userId);
        } catch (IOException | RuntimeException e) {
            log.warn("브라우저 정보 폴더를 만들지 못해 임시 브라우저로 실행합니다. 추가 인증을 다시 물을 수 있습니다.");
            System.err.println("브라우저 프로필 폴더 생성 실패: " + e);
        }
        Path profile = profileDirectory;
        launchUninterrupted(() -> BrowserLauncher.launch(enableHeadless, muteAudio, profile, log::warn));
        WebDriver launched = driver;
        js = (JavascriptExecutor) launched;
        wait = new WebDriverWait(launched, Duration.ofSeconds(DRIVER_WAIT_SEC));
        // Main Window 지정
        mainWindowHandle = launched.getWindowHandle();
    }

    // 브라우저가 뜨는 도중에 끊으면 Chrome이 남고, 띄우지 못한 것으로 알고 하나를 더 띄운다.
    // 그래서 다른 스레드에서 띄우고, 중지를 누르면 다 뜰 때까지 기다렸다가 정리할 때 닫는다.
    private void launchUninterrupted(Callable<WebDriver> launcher) throws Exception {
        FutureTask<WebDriver> launch = new FutureTask<>(launcher);
        Thread thread = new Thread(launch, "launch-browser");
        thread.setDaemon(true);
        thread.start();
        InterruptedException stopped = null;
        while (true) {
            try {
                WebDriver launched = launch.get();
                chrome = BrowserLauncher.chromeProcess(launched);
                driver = launched;
                break;
            } catch (InterruptedException e) {
                stopped = e;
            } catch (ExecutionException e) {
                if (stopped != null) {
                    throw stopped;
                }
                throw e.getCause() instanceof Exception cause ? cause : e;
            }
        }
        if (stopped != null) {
            throw stopped;
        }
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
        new KnouLogin(driver, loginUrl, studyUrl, new TwoFactorDialog(AutoPlayer::findMainWindow), loginLog,
                KnouLogin.Timeouts.defaults()).login(userId, userPassword);
        log.info("로그인 완료");
        if (loginSuccessCallback != null) {
            SwingUtilities.invokeLater(loginSuccessCallback);
        }
        loadAndPlayLectures();
    }

    // SwingWorker의 작업 완료 / 예외로 인한 작업 종료시 호출
    private void cleanup() {
        // 중지로 끊긴 스레드에는 중단 표시가 남아 있어, 그대로 두면 학습 종료와 브라우저 종료 요청도 바로 끊긴다
        Thread.interrupted();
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
            BrowserLauncher.quit(current, chrome);
        }
    }

    public void stop() {
        if (worker != null && !worker.isDone()) {
            worker.cancel(true); // 작업 취소
        }
    }

    // 중지를 눌러 작업이 끊겼는지. 이때 나는 오류는 영상의 실패가 아니다
    private boolean isStopping() {
        return worker.isCancelled() || Thread.currentThread().isInterrupted();
    }

    private void endByProblem(String reason) {
        stopReason = reason;
        stoppedByProblem = true;
    }

    // Selenium 예외는 겉 메시지만으로 원인을 알기 어려우므로(예: Selenium Manager 준비 실패) 가장 안쪽 원인을 한 줄 더 남긴다
    private void logRootCause(Throwable e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root != e) {
            log.error("원인: " + root.getClass().getSimpleName() + (root.getMessage() == null ? "" : ": " + root.getMessage()));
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

            // 수강할 과목 결정: 저장된 선택으로 바로 시작하거나 화면에서 고르게 한다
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
                    // 펼치는 중이라 아직 안 보이면 getText()가 빈 문자열이므로 textContent로도 읽는다
                    String videoTitle = textOf(videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_TITLE.get())));
                    video.setTitle(videoTitle.isEmpty() ? "영상 " + (lecture.getVideos().size() + 1) : videoTitle);
                    Matcher progress = PROGRESS_PATTERN.matcher(textOf(videoElement));
                    if (progress.find()) {
                        video.setProgress(Integer.parseInt(progress.group(1)), Integer.parseInt(progress.group(2)));
                    }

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
                    boolean isWatched = isWatched(videoElement);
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
                log.info("남은 영상 총 " + notWatchedVideoCount + "개");
            }
        } catch (Exception e) {
            if (!isStopping()) {
                log.error("강의 목록을 불러오지 못했습니다: " + e.getMessage());
                endByProblem("오류로 종료했습니다");
            }
        }

        return lectureList;
    }

    // 강의 목록에서 수강완료로 나오는 영상인지
    private static boolean isWatched(WebElement videoElement) {
        try {
            WebElement mark = videoElement.findElement(By.cssSelector(LectureSelector.VIDEO_WATCHED.get()));
            return Objects.toString(mark.getAttribute("class"), "").contains("on");
        } catch (NoSuchElementException e) {
            return false;
        }
    }

    // 바로 시작 옵션이 켜져 있고 저장된 선택이 현재 과목 목록과 하나라도 맞으면 묻지 않고 진행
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

        List<String> selected = askLectures(lectureTitles, savedLectures);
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
        stopReason = "과목을 고르지 않아 종료했습니다";
        return List.of();
    }


    private void loadAndPlayLectures() {
        List<Lecture> lectures = loadLectures();
        notifyPlaybackRate();
        showItems(lectures);

        lectureLoop:
        for (Lecture lecture : lectures) {
            videoLoop:
            for (int v = 0; v < lecture.getVideos().size(); v++) {
                Video video = lecture.getVideos().get(v);
                if (worker.isCancelled()) {
                    return; // 작업이 취소되었으면 즉시 종료
                }

                if (video.isWaiting() || video.isWatched()) {
                    continue;
                }

                String title = lecture.getTitle() + " :: " + video.getTitle();
                String label = lecture.getTitle() + " · " + video.getTitle();

                // 목록상 이미 기준보다 1분 넘게 더 들었는데도 수강완료가 아니면 기준이 더 높은 과목이라 60%로는 끝나지 않는다
                if (video.hasProgress()
                        && video.getStudiedMinutes() >= video.getLengthMinutes() * VIDEO_ELAPSE_PERCENT / 100.0 + 1) {
                    log.info("· " + label + " · 이미 " + video.getStudiedMinutes() + "분 / " + video.getLengthMinutes()
                            + "분 학습했지만 수강완료가 아니라 건너뜁니다. (기준이 " + VIDEO_ELAPSE_PERCENT + "%보다 높은 과목으로 보임)");
                    skippedThisRun++;
                    mark(video, StudyItem.State.SKIPPED, VIDEO_ELAPSE_PERCENT + "% 넘게 봤지만 수강완료가 아닙니다.");
                    continue;
                }

                long videoStartedAt = System.currentTimeMillis();
                List<WebElement> playerFrames;

                // 강의 보기 → 재생 창 → 볼 플레이어 찾기
                try {
                    if (worker.isCancelled() || Thread.currentThread().isInterrupted()) {
                        return; // 작업이 취소되었으면 즉시 종료
                    }

                    log.status("재생 준비 중 · " + label);
                    log.info("▶ " + label);
                    mark(video, StudyItem.State.PLAYING, normalSpeedOnly.contains(video) ? "1배로 이어서 봅니다." : null);
                    playbackRate = speedOff || normalSpeedOnly.contains(video) ? 1 : speed.rate();
                    realMillis = 0;
                    contentMillis = 0;

                    // 메인 창으로 포커스 전환
                    switchToMainWindow();

                    clickViewButton(lecture, video);

                    // 팝업 창으로 포커스 전환
                    switchToPopupWindow();

                    playerFrames = findPlayerFrames();
                    // 한도 초과 같은 알림은 이 단계에서 드러나므로 첫 플레이어에 한 번 들어가 본다
                    wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(playerFrames.get(0)));
                } catch (UnhandledAlertException e) {
                    String alertMsg = Objects.toString(e.getAlertText(), "");
                    handleAlertAccept(e);

                    if (alertMsg.contains("초과")) {
                        // 일일 수강 한도 초과
                        limitHit = true;
                        markRestLimited(lecture, video);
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

                    // 알림을 닫았으니 플레이어를 다시 찾아 이어서 진행
                    try {
                        switchToPopupWindow();
                        playerFrames = findPlayerFrames();
                    } catch (Exception ex) {
                        if (isStopping()) {
                            return;
                        }
                        log.error("× " + label + " · 열지 못했습니다: " + ex.getMessage());
                        failedThisRun++;
                        mark(video, StudyItem.State.FAILED, "영상을 열지 못했습니다.");
                        continue;
                    }
                } catch (InterruptedException e) {
                    return;
                } catch (Exception e) {
                    if (isStopping()) {
                        return;
                    }
                    log.error("× " + label + " · 열지 못했습니다: " + e.getMessage());
                    failedThisRun++;
                    mark(video, StudyItem.State.FAILED, "영상을 열지 못했습니다.");
                    continue;
                }

                try {
                    String failure = playAllPlayers(video, title, label, playerFrames);
                    if (failure != null) {
                        failedThisRun++;
                        mark(video, StudyItem.State.FAILED, failure);
                        closeFailedPopup();
                        continue;
                    }
                    boolean ended = endVideo();
                    boolean speedUnknown = false;
                    // 플레이어가 배속을 받지 않았으면 두 시간이 같으므로 확인할 것이 없다
                    if (!speedConfirmed && contentMillis - realMillis > 1000) {
                        SpeedTrial trial = measureSpeed(lecture, video);
                        if (needsNormalSpeed(trial)) {
                            // 같은 영상을 이어서 1배로 본다. 인정된 시간은 남아 있으므로 모자란 만큼만 보면 된다
                            video.setProgress(trial.after(), video.getLengthMinutes());
                            // 연습 문제는 이미 한 번 풀었다
                            video.setExercise(true);
                            normalSpeedOnly.add(video);
                            v--;
                            continue;
                        }
                        speedUnknown = !trial.completed() && !trial.readable();
                    }
                    watchedThisRun++;
                    String done = "✓ " + label + " · " + formatDuration(System.currentTimeMillis() - videoStartedAt);
                    if (!ended || speedUnknown) {
                        unconfirmedThisRun++;
                    }
                    if (!ended) {
                        done += " (학습 종료는 확인하지 못했습니다)";
                    }
                    log.success(done);
                    mark(video, ended && !speedUnknown ? StudyItem.State.DONE : StudyItem.State.UNCONFIRMED,
                            !ended ? "학습 종료를 확인하지 못했습니다."
                                    : speedUnknown ? "배속이 인정됐는지 확인하지 못했습니다." : null);
                } catch (InterruptedException e) {
                    return;
                }
            }
        }
        reachedEnd = true;
        log.status("Chrome 닫는 중");
    }

    // ---------------------------------------------------------------- 배속 (테스트 기능)

    private void notifyPlaybackRate() {
        double rate = speedOff ? 1 : speed.rate();
        SwingUtilities.invokeLater(() -> studyListener.onPlaybackRate(rate));
    }

    private void turnSpeedOff() {
        speedOff = true;
        notifyPlaybackRate();
    }

    /**
     * 배속으로 본 영상을 사이트가 얼마나 인정했는지 강의 목록을 새로 읽어 확인한다.
     * 반영이 늦을 수 있으므로 인정된 것으로 나오지 않으면 몇 번 다시 읽는다.
     */
    private SpeedTrial measureSpeed(Lecture lecture, Video video) throws InterruptedException {
        log.status("배속 확인 중 · " + lecture.getTitle() + " · " + video.getTitle());
        int before = video.hasProgress() ? video.getStudiedMinutes() : 0;
        SpeedTrial trial = null;
        for (int i = 0; i < SPEED_CHECK_TRIES; i++) {
            if (i > 0) {
                Thread.sleep(Duration.ofSeconds(SPEED_CHECK_WAIT_SEC));
            }
            trial = readStudied(lecture, video, before);
            if (trial.completed() || trial.verdict() == SpeedTrial.Verdict.ACCEPTED) {
                break;
            }
        }
        return trial;
    }

    private SpeedTrial readStudied(Lecture lecture, Video video, int before) throws InterruptedException {
        int after = -1;
        boolean completed = false;
        try {
            switchToMainWindow();
            driver.get(studyUrl);
            // 새로 읽은 목록은 모두 접혀 있다
            expandClickedAt.clear();
            WebDriverWait listWait = new WebDriverWait(driver, Duration.ofSeconds(VIEW_BUTTON_WAIT_SEC));
            listWait.until(ExpectedConditions.presenceOfElementLocated(By.id(lecture.getId())));
            expandLecture(lecture);
            WebElement row = listWait.until(ExpectedConditions.presenceOfElementLocated(By.id(video.getId())));
            completed = isWatched(row);
            Matcher progress = PROGRESS_PATTERN.matcher(textOf(row));
            if (progress.find()) {
                after = Integer.parseInt(progress.group(1));
                video.setProgress(video.getStudiedMinutes(), Integer.parseInt(progress.group(2)));
            }
        } catch (Exception e) {
            if (isStopping()) {
                throw new InterruptedException();
            }
            System.err.println("배속 확인 중 강의 목록을 읽지 못했습니다: " + e.getMessage());
        }
        return new SpeedTrial(realMillis / 60000, contentMillis / 60000, before, after, completed);
    }

    // 결과를 기록에 남기고, 배속을 계속 쓸지 정한다. 이 영상을 1배로 마저 봐야 하면 true
    private boolean needsNormalSpeed(SpeedTrial trial) {
        String measured = String.format(" · %s속으로 %.0f분 재생, ", speed.label(), trial.realMinutes())
                + (trial.readable() ? "학습 시간 " + trial.gained() + "분 늘어남" : "목록에 학습 시간 없음");
        switch (trial.verdict()) {
            case ACCEPTED -> {
                speedConfirmed = true;
                log.success("    배속이 인정됩니다" + measured);
            }
            case REJECTED -> {
                turnSpeedOff();
                log.warn("    배속이 인정되지 않아 1배로 봅니다" + measured);
            }
            case TOO_SHORT -> log.info("    영상이 짧아 배속은 다음 영상에서 확인합니다" + measured);
            case UNKNOWN -> {
                turnSpeedOff();
                log.warn("    배속이 인정되는지 알 수 없어 1배로 봅니다" + measured);
            }
        }
        return !trial.completed() && trial.readable() && trial.verdict() != SpeedTrial.Verdict.ACCEPTED;
    }

    // 플레이어의 속도를 맞춘다. 플레이어 API와 영상 요소 양쪽에 알린다
    private void applyPlaybackRate(double rate) {
        try {
            js.executeScript("var r = arguments[0], p = window.jwplayer && jwplayer();"
                    + "if (p && p.setPlaybackRate) { p.setPlaybackRate(r); }"
                    + "var v = document.querySelector('video');"
                    + "if (v && Math.abs(v.playbackRate - r) > 0.01) { v.playbackRate = r; }", rate);
        } catch (Exception ignored) {
            // 다음 확인 때 다시 시도
        }
    }

    /**
     * 재생 창에서 볼 플레이어 프레임 목록 (화면 순서).
     * 한 화면에 플레이어가 여러 개면 '오리엔테이션' 상자에 든 것만 빼고 모두 차례로 본다.
     * 오리엔테이션뿐이면 마지막 것을 본다.
     */
    private List<WebElement> findPlayerFrames() throws InterruptedException {
        By framesSelector = By.cssSelector(PlayerSelector.FRAMES.get());
        List<WebElement> frames;
        try {
            wait.until(ExpectedConditions.presenceOfAllElementsLocatedBy(framesSelector));
            // 플레이어를 하나씩 붙이는 화면이 있어 잠깐 기다렸다가 다시 센다
            Thread.sleep(Duration.ofSeconds(1L));
            frames = driver.findElements(framesSelector);
        } catch (TimeoutException e) {
            log.warn("영상 화면을 찾지 못해 기본 화면으로 다시 시도합니다.");
            return List.of(wait.until(ExpectedConditions.presenceOfElementLocated(By.id(PlayerSelector.ROOT.get()))));
        }
        if (frames.size() <= 1) {
            return frames.isEmpty()
                    ? List.of(driver.findElement(By.id(PlayerSelector.ROOT.get())))
                    : frames;
        }

        List<WebElement> targets = new ArrayList<>();
        StringBuilder detail = new StringBuilder();
        for (WebElement frame : frames) {
            String boxTitle = contentBoxTitle(frame);
            boolean orientation = boxTitle.contains("오리엔테이션");
            if (!orientation) {
                targets.add(frame);
            }
            detail.append(" [").append(frame.getAttribute("id")).append(": ")
                    .append(boxTitle.isEmpty() ? "제목 없음" : boxTitle)
                    .append(orientation ? ", 건너뜀" : "").append("]");
        }
        if (targets.isEmpty()) {
            targets.add(frames.get(frames.size() - 1));
        }

        int skipped = frames.size() - targets.size();
        log.info("    플레이어 " + frames.size() + "개"
                + (skipped > 0 ? " 중 " + targets.size() + "개 재생 (오리엔테이션 제외)" : " · 차례로 재생"));
        System.err.println("플레이어 프레임:" + detail);
        return targets;
    }

    // 플레이어 프레임을 감싼 상자의 제목. 상자가 없으면 빈 문자열
    private String contentBoxTitle(WebElement frame) {
        try {
            WebElement contentBox = frame.findElement(By.xpath(PlayerSelector.CONTENT_BOX.get()));
            return textOf(contentBox.findElement(By.cssSelector(PlayerSelector.CONTENT_BOX_TITLE.get())));
        } catch (NoSuchElementException e) {
            return "";
        }
    }

    /**
     * 플레이어를 차례로 재생하며 기준 진행률까지 지켜본다.
     * 플레이어가 여러 개일 때 재생 버튼이 끝내 안 보이는 것(숨은 프레임 등)은 건너뛴다.
     *
     * @return 실패 사유. 플레이어를 하나라도 기준까지 봤으면 null
     */
    private String playAllPlayers(Video video, String title, String label, List<WebElement> playerFrames)
            throws InterruptedException {
        int count = playerFrames.size();
        int watched = 0;
        // 연습 문제를 통과하지 못한 경우에만, 첫 플레이어 재생을 시작한 뒤 한 번 푼다
        boolean exerciseDone = video.isExercise();
        // 목록의 학습 시간은 강의 하나 단위라 플레이어가 하나일 때만 이어서 센다 (여러 개면 플레이어마다 60%를 새로 채움)
        long alreadySeconds = count == 1 && video.hasProgress() ? video.getStudiedMinutes() * 60L : -1;

        for (int i = 0; i < count; i++) {
            WebElement frame = playerFrames.get(i);
            String player = count > 1 ? "플레이어 " + (i + 1) + "/" + count : null;

            if (!startPlayer(frame)) {
                if (isStopping()) {
                    throw new InterruptedException();
                }
                if (player != null) {
                    log.warn("    " + player + " · 재생 버튼이 없어 건너뜁니다.");
                    continue;
                }
                return failed(label, "재생 버튼을 찾지 못했습니다.");
            }

            if (!exerciseDone) {
                exerciseDone = true;
                solveExercises(label);
                // 연습 문제 처리 후 지금 플레이어로 돌아온다 (항상 첫 번째 프레임으로 가면 다른 플레이어를 보게 됨)
                try {
                    switchToPopupWindow();
                    wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(frame));
                } catch (TimeoutException e) {
                    return failed(label, "연습 문제 뒤 영상 화면으로 돌아가지 못했습니다.");
                }
            }

            String playerTitle = player == null ? title : title + " (" + player + ")";
            String failure = watchingVideo(playerTitle, frame, alreadySeconds);
            if (failure != null) {
                return failed(label + (player == null ? "" : " · " + player), failure);
            }
            watched++;

            if (i < count - 1) {
                pausePlayer();
            }
        }

        return watched > 0 ? null : failed(label, "재생할 수 있는 플레이어가 없습니다.");
    }

    private String failed(String label, String reason) {
        log.error("× " + label + " · " + reason);
        return reason;
    }

    // 플레이어 프레임으로 들어가 재생을 시작한다 (이어서 보기가 뜨면 이어서). 재생 버튼이 안 보이면 false
    private boolean startPlayer(WebElement frame) throws InterruptedException {
        try {
            switchToPopupWindow();
            // 화면 밖에 걸친 플레이어가 멈추는 경우가 있어 보이게 스크롤 (창 숨기기 모드는 창이 작다)
            try {
                js.executeScript("arguments[0].scrollIntoView({block: 'center'});", frame);
            } catch (Exception ignored) {
            }
            wait.until(ExpectedConditions.frameToBeAvailableAndSwitchToIt(frame));
        } catch (TimeoutException e) {
            return false;
        }

        Thread.sleep(Duration.ofSeconds(1L));

        // 비디오 재생 버튼 클릭
        try {
            WebElement playButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(PlayerSelector.PLAY.get())));
            playButton.click();
        } catch (Exception e) {
            return false;
        }

        try {
            WebElement continueButton = wait.until(ExpectedConditions.visibilityOfElementLocated(By.cssSelector(PlayerSelector.WATCH_CONTINUE.get())));
            continueButton.click();
        } catch (NoSuchElementException | TimeoutException e) {
            // 이어서 보기 버튼이 없으면 처음부터 재생
        }
        return true;
    }

    // 재생 창의 연습 문제 풀이. 연습 문제가 없으면 그냥 넘어간다. 끝나면 재생 창 최상위 문서에 있다
    private void solveExercises(String label) {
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
    }

    // 다음 플레이어로 넘어가기 전에 지금 플레이어를 멈춘다 (소리가 겹치지 않도록). 실패해도 그대로 진행
    private void pausePlayer() {
        try {
            js.executeScript(
                    "if (window.jwplayer) { var p = jwplayer();" +
                    " if (p.getState && p.getState() === 'playing') { p.pause(); } }");
        } catch (Exception ignored) {
        }
    }

    // 실패한 영상의 재생 창 정리: 학습 종료를 시도하고, 안 되면 창을 닫는다 (다음 영상이 남은 창을 잡지 않도록)
    private void closeFailedPopup() {
        isPlayingVideo = false;
        try {
            switchToPopupWindow();
            if (driver.getWindowHandle().equals(mainWindowHandle)) {
                return;
            }
            js.executeScript("if (typeof fnStudyEnd === 'function') { fnStudyEnd(); }");
            wait.until(ExpectedConditions.alertIsPresent()).accept();
        } catch (Exception e) {
            try {
                if (!driver.getWindowHandle().equals(mainWindowHandle)) {
                    driver.close();
                }
            } catch (Exception ignored) {
            }
        } finally {
            try {
                switchToMainWindow();
            } catch (Exception ignored) {
            }
        }
    }

    /**
     * 현재 플레이어를 실제로 재생한 시간이 영상 길이의 VIDEO_ELAPSE_PERCENT가 될 때까지 지켜본다.
     * 사이트는 재생 위치가 아니라 '재생 중이었던 시간'을 진도로 쌓는다. 이어보기로 뒤에서 시작해도 그만큼은 쳐 주지 않으므로
     * 같은 방식으로 재생 중인 시간만 센다. 멈춰 있으면 다시 재생하고, 끝까지 갔는데 모자라면 처음부터 다시 본다.
     * 배속이면 그동안 지나간 영상의 길이로 센다. 사이트가 그렇게 인정하는지는 다 본 뒤에 확인한다. (measureSpeed)
     *
     * @param alreadySeconds 강의 목록에 나온 지금까지의 학습 시간(초). 이만큼은 이미 들은 것으로 치고 남은 만큼만 재생한다.
     *                       모르면 -1 (이번 실행에서 60%를 새로 채움)
     * @return 실패 사유. 기준까지 봤으면 null
     */
    private String watchingVideo(String title, WebElement currentFrame, long alreadySeconds) throws InterruptedException {
        isPlayingVideo = true;
        long startedAt = clock.getAsLong();
        boolean fromList = alreadySeconds >= 0;
        long alreadyMillis = fromList ? alreadySeconds * 1000 : 0;
        boolean remainingLogged = false;
        double playedMillis = 0;
        int speedTries = 0;            // 플레이어가 바란 속도가 아니어서 잇달아 맞춘 수
        long lastPlayingAt = 0;        // 직전 확인 때 재생 중이었으면 그 시각
        long stoppedSince = startedAt; // 재생 중이 아니게 된 시각 (재생 중이면 0)
        long lastResumeAt = 0;
        boolean resumeLogged = false;
        double lastPosition = -1;

        while (true) {
            // 돌발 퀴즈 확인 및 처리
            if (handleSurpriseQuiz(currentFrame)) {
                // 퀴즈 처리 후 영상이 일시정지 상태일 수 있으므로 다시 재생
                try {
                    WebElement playButton = driver.findElement(By.cssSelector(PlayerSelector.PLAY.get()));
                    if (playButton.isDisplayed()) {
                        playButton.click();
                    }
                } catch (Exception e) {
                    // 재생 버튼이 없으면 그대로 진행
                }
            }

            PlayerState state = readPlayerState();
            long now = clock.getAsLong();
            // 플레이어 API가 없으면 재생 위치가 조금씩 늘어나는지로 판단 (이어보기 같은 큰 이동은 재생으로 치지 않음)
            boolean playing = state.state() != null
                    ? "playing".equals(state.state())
                    : lastPosition >= 0 && state.position() > lastPosition && state.position() - lastPosition <= 3;
            lastPosition = state.position();

            if (playing) {
                // 배속을 켰을 때만 플레이어의 속도를 믿는다. 바란 속도보다 많이 세지는 않는다
                double rate = playbackRate == 1 ? 1 : Math.min(state.rate(), playbackRate);
                if (lastPlayingAt > 0) {
                    playedMillis += (now - lastPlayingAt) * rate;
                    realMillis += now - lastPlayingAt;
                    contentMillis += (now - lastPlayingAt) * rate;
                }
                // 배속으로 시작한 수강에서만 속도를 맞춘다. 1배로 돌아왔는데 플레이어에 배속이 남아 있으면 그것도 푼다
                if (speed != PlaybackSpeed.NORMAL) {
                    if (Math.abs(state.rate() - playbackRate) <= 0.01) {
                        speedTries = 0;
                    } else if (speedTries++ < SPEED_SET_TRIES) {
                        applyPlaybackRate(playbackRate);
                    } else if (playbackRate != 1) {
                        log.warn("    배속 재생이 되지 않아 1배로 봅니다.");
                        playbackRate = 1;
                        applyPlaybackRate(1);
                        turnSpeedOff();
                    }
                }
                lastPlayingAt = now;
                stoppedSince = 0;
            } else {
                lastPlayingAt = 0;
                if (stoppedSince == 0) {
                    stoppedSince = now;
                }
            }

            if (state.duration() > 0) {
                // 기준 = 영상 길이의 60% (목록 기준으로 이어서 셀 때는 여유분을 더함)
                long targetMillis = (long) (state.duration() * 10 * VIDEO_ELAPSE_PERCENT)
                        + (fromList ? Duration.ofSeconds(PROGRESS_MARGIN_SEC).toMillis() : 0);
                if (fromList && !remainingLogged) {
                    long remainingMinutes = (long) Math.ceil(Math.max(0, targetMillis - alreadyMillis) / 60000.0);
                    log.info("    지금까지 " + alreadySeconds / 60 + "분 학습 · 기준까지 " + remainingMinutes + "분 더 재생"
                            + (playbackRate == 1 ? "" : " (" + speed.label() + "속으로 " + (int) Math.ceil(remainingMinutes / playbackRate) + "분)"));
                    remainingLogged = true;
                }
                long studiedMillis = alreadyMillis + (long) playedMillis;
                // 영상 길이가 아니라 다음 영상으로 넘어가는 기준까지를 센다 (막대가 다 차면 넘어간다)
                long leftMillis = Math.max(0, targetMillis - studiedMillis);
                double percent = studiedMillis * 100.0 / targetMillis;
                log.progress(title, (long) Math.ceil(leftMillis / playbackRate / 1000), percent);
                if (studiedMillis >= targetMillis) {
                    // 학습 종료(endVideo)까지는 재생 중으로 둔다
                    return null;
                }
            } else if (now - startedAt > Duration.ofSeconds(DURATION_WAIT_SEC).toMillis()) {
                isPlayingVideo = false;
                return "영상 길이를 읽지 못했습니다.";
            }

            // 멈춰 있으면 몇 초마다 다시 재생을 시도하고, 너무 오래 안 되면 포기
            if (stoppedSince > 0 && now - stoppedSince > Duration.ofSeconds(STALL_RESUME_SEC).toMillis()) {
                if (now - stoppedSince > Duration.ofSeconds(STALL_GIVE_UP_SEC).toMillis()) {
                    isPlayingVideo = false;
                    return "영상이 재생되지 않습니다.";
                }
                if (now - lastResumeAt > Duration.ofSeconds(STALL_RESUME_SEC).toMillis()) {
                    if (resumePlayback(state)) {
                        log.info("    끝까지 봤지만 학습 시간이 모자라 처음부터 다시 봅니다.");
                    } else if (!resumeLogged) {
                        log.info("    영상이 멈춰 있어 다시 재생합니다.");
                        resumeLogged = true;
                    }
                    lastResumeAt = now;
                }
            }

            Thread.sleep(500);
        }
    }

    /** 플레이어 상태. state는 JW Player의 getState() 값이고, API가 없으면 null (재생 위치·길이는 화면 글자로 읽음) */
    private record PlayerState(String state, double position, double duration, double rate) {
    }

    private PlayerState readPlayerState() {
        try {
            Object result = js.executeScript(
                    "var p = window.jwplayer && jwplayer();" +
                    "if (!p || !p.getState) { return null; }" +
                    "var v = document.querySelector('video');" +
                    "return [String(p.getState()), Number(p.getPosition()) || 0, Number(p.getDuration()) || 0," +
                    " Number(v ? v.playbackRate : p.getPlaybackRate && p.getPlaybackRate()) || 1];");
            if (result instanceof List<?> values && values.size() == 4) {
                double duration = ((Number) values.get(2)).doubleValue();
                return new PlayerState((String) values.get(0), ((Number) values.get(1)).doubleValue(),
                        Double.isFinite(duration) ? duration : 0, ((Number) values.get(3)).doubleValue());
            }
        } catch (Exception e) {
            // 플레이어 API를 못 쓰면 화면 글자로
        }
        return new PlayerState(null, stringToSecond(playerText(PlayerSelector.ELAPSED)),
                stringToSecond(playerText(PlayerSelector.TOTAL_DURATION)), 1);
    }

    /**
     * 멈춘 플레이어를 다시 재생: 이어보기 확인이 떠 있으면 '예', 끝까지 갔으면 처음부터, 아니면 그냥 재생.
     *
     * @return 처음부터 다시 재생했으면 true
     */
    private boolean resumePlayback(PlayerState state) {
        try {
            List<WebElement> confirm = driver.findElements(By.cssSelector(PlayerSelector.WATCH_CONTINUE.get()));
            if (!confirm.isEmpty() && confirm.get(0).isDisplayed()) {
                confirm.get(0).click();
                return false;
            }
            boolean ended = "complete".equals(state.state())
                    || (state.duration() > 0 && state.position() >= state.duration() - 1);
            if (state.state() != null) {
                js.executeScript("var p = jwplayer(); if (arguments[0]) { p.seek(0); } p.play();", ended);
                return ended;
            }
            WebElement playButton = driver.findElement(By.cssSelector(PlayerSelector.PLAY.get()));
            if (playButton.isDisplayed()) {
                playButton.click();
            }
        } catch (Exception e) {
            // 다음 확인 때 다시 시도
        }
        return false;
    }

    // 현재 플레이어 프레임 안 요소의 글자 (재생 시간 등). 아직 없으면 빈 문자열
    private String playerText(PlayerSelector selector) {
        try {
            Object text = js.executeScript("return arguments[0].textContent;",
                    driver.findElement(By.cssSelector(selector.get())));
            return Objects.toString(text, "").trim();
        } catch (NoSuchElementException e) {
            return "";
        }
    }

    // 화면에 안 보이는 요소는 getText()가 빈 문자열이라 textContent로 한 번 더 읽는다
    private static String textOf(WebElement element) {
        String text = element.getText().trim();
        if (text.isEmpty()) {
            text = Objects.toString(element.getDomProperty("textContent"), "").replaceAll("\\s+", " ").trim();
        }
        return text;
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

    // 실행이 끝날 때 한 줄 요약. 같은 결과를 아래 막대에도 보여 준다
    private RunResult logRunSummary(boolean cancelled) {
        RunResult.Counts counts = new RunResult.Counts(
                watchedThisRun, failedThisRun, skippedThisRun, unconfirmedThisRun);
        String duration = formatDuration(System.currentTimeMillis() - runStartedAt);
        RunResult result;
        if (cancelled) {
            result = RunResult.endedEarly("중지했습니다", false, counts, duration);
        } else if (stopReason != null) {
            result = RunResult.endedEarly(stopReason, stoppedByProblem, counts, duration);
        } else if (limitHit) {
            result = RunResult.endedEarly("하루 한도에 도달했습니다", false, counts, duration);
        } else if (!reachedEnd) {
            result = RunResult.endedEarly("오류로 종료했습니다", true, counts, duration);
        } else {
            result = RunResult.finished(counts, duration);
        }

        result = result.withCause(stopCause);
        if (result.problem()) {
            log.error(result.logLine());
        } else if (result.complete()) {
            log.success(result.logLine());
        } else {
            log.info(result.logLine());
        }
        return result;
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
        try {
            for (int i = 0; i < parts.length; i++) {
                seconds += Integer.parseInt(parts[i].trim()) * units[units.length - parts.length + i];
            }
        } catch (RuntimeException e) {
            // 아직 시간이 안 채워진 표시("--:--" 등)는 0초로 본다
            return 0;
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
     * 화면에서 과목을 고르게 하고 답을 기다린다. 저장된 선택(defaultSelected)에 있는 과목은 골라 둔 상태로 보여 준다.
     *
     * @return 시작으로 확정한 과목 제목 목록, 취소하면 null
     */
    private List<String> askLectures(List<String> lectureTitles, List<String> defaultSelected) throws Exception {
        CompletableFuture<List<String>> answer = new CompletableFuture<>();
        SwingUtilities.invokeLater(() -> studyListener.onChooseLectures(lectureTitles, defaultSelected, answer));
        return answer.get();
    }

    // 볼 영상을 차례대로 화면에 보낸다
    private void showItems(List<Lecture> lectures) {
        List<StudyItem> items = new ArrayList<>();
        for (Lecture lecture : lectures) {
            for (Video video : lecture.getVideos()) {
                if (!video.isWaiting() && !video.isWatched()) {
                    itemIndex.put(video, items.size());
                    items.add(new StudyItem(lecture.getTitle().trim(), video.getTitle(), minutesToGoal(video)));
                }
            }
        }
        if (!items.isEmpty()) {
            SwingUtilities.invokeLater(() -> studyListener.onStudyItems(items));
        }
    }

    // 목록의 학습 시간으로 어림한, 기준까지 남은 시간(분). watchingVideo가 세는 방식과 같다
    static int minutesToGoal(Video video) {
        if (!video.hasProgress()) {
            return StudyItem.UNKNOWN;
        }
        double goal = video.getLengthMinutes() * VIDEO_ELAPSE_PERCENT / 100.0 + PROGRESS_MARGIN_SEC / 60.0;
        return (int) Math.max(1, Math.ceil(goal - video.getStudiedMinutes()));
    }

    private void mark(Video video, StudyItem.State state, String note) {
        int index = itemIndex.get(video);
        SwingUtilities.invokeLater(() -> studyListener.onStudyItem(index, state, note));
    }

    // 한도에 도달한 과목의 남은 영상은 이번에 보지 않는다
    private void markRestLimited(Lecture lecture, Video from) {
        List<Video> videos = lecture.getVideos();
        for (Video video : videos.subList(videos.indexOf(from), videos.size())) {
            if (itemIndex.containsKey(video)) {
                mark(video, StudyItem.State.LIMITED, null);
            }
        }
    }

    // 추가 인증 창의 부모로 쓸 메인 창 (없으면 null)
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
        // 펼치기 버튼은 토글이라, 이미 펼쳐졌거나 펼치는 중인 과목을 다시 누르면 도리어 접힌다
        long sinceLastClick = System.currentTimeMillis() - expandClickedAt.getOrDefault(lecture.getId(), 0L);
        if (isExpanded(lectureElement) || sinceLastClick < Duration.ofSeconds(VIEW_BUTTON_WAIT_SEC).toMillis()) {
            return;
        }
        WebElement expandButton = lectureElement.findElement(By.cssSelector(LectureSelector.MORE.get().replace("@", lecture.getId().split("-")[1])));
        if (expandButton.isDisplayed()) {
            try {
                js.executeScript("arguments[0].click();", expandButton);
                expandClickedAt.put(lecture.getId(), System.currentTimeMillis());
            } catch (Exception e) {
                log.error("과목을 펼치지 못했습니다: " + lecture.getTitle());
            }
        }
    }

    // 과목의 영상 목록이 화면에 보이면 펼쳐진 상태
    private boolean isExpanded(WebElement lectureElement) {
        for (WebElement item : lectureElement.findElements(By.cssSelector(LectureSelector.VIDEO_ROOT.get()))) {
            if (item.isDisplayed()) {
                return true;
            }
        }
        return false;
    }

    private void waitForViewButtonAndClick(Video video) {
        By viewButtonSelector = By.cssSelector("#" + video.getId() + " > " + LectureSelector.VIDEO_SHOW_VIDEO.get());
        WebElement viewButton;
        try {
            // 펼친 뒤 목록이 늦게 보이는 과목이 있어 기본 대기보다 길게 기다린다
            viewButton = new WebDriverWait(driver, Duration.ofSeconds(VIEW_BUTTON_WAIT_SEC))
                    .until(ExpectedConditions.visibilityOfElementLocated(viewButtonSelector));
            viewButton = wait.until(ExpectedConditions.elementToBeClickable(viewButton));
        } catch (TimeoutException e) {
            // 그래도 안 보이면 숨은 채로 누른다 (스크립트 클릭은 화면에 안 보여도 동작)
            List<WebElement> buttons = driver.findElements(viewButtonSelector);
            if (buttons.isEmpty()) {
                throw e;
            }
            viewButton = buttons.get(0);
        }
        js.executeScript("arguments[0].click();", viewButton);
    }

}