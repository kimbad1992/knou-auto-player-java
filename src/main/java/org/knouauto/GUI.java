package org.knouauto;

import com.formdev.flatlaf.ui.FlatUIUtils;
import org.knouauto.logger.ColorLogger;
import org.knouauto.login.LoginFailedException;
import org.knouauto.model.PlaybackSpeed;
import org.knouauto.model.RunResult;
import org.knouauto.model.StudyItem;
import org.knouauto.model.StudyProgress;
import org.knouauto.settings.AutoLoginStore;
import org.knouauto.ui.BottomBar;
import org.knouauto.ui.Card;
import org.knouauto.ui.FadeScrollPane;
import org.knouauto.ui.FadingPages;
import org.knouauto.ui.FinishAlert;
import org.knouauto.ui.GlyphIcon;
import org.knouauto.ui.ParrotPerch;
import org.knouauto.ui.RunBar;
import org.knouauto.ui.SegmentedControl;
import org.knouauto.ui.StudyPage;
import org.knouauto.ui.Theme;
import org.knouauto.ui.ToggleSwitch;
import org.knouauto.ui.WrapText;

import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.prefs.Preferences;

public class GUI extends JFrame implements ColorLogger.StatusListener, StudyListener {

    private static final String APP_NAME = "KNOU Auto Player";
    // 아래 막대의 두 줄: 지금 상태와 그에 딸린 안내
    private static final String DETAIL_NEED_ACCOUNT = "아이디와 비밀번호를 입력해 주세요";
    private static final String ACCOUNT_REJECTED = "아이디나 비밀번호가 맞지 않습니다. 다시 입력해 주세요.";
    private static final String START_TEXT = "수강 시작";
    private static final String STOP_TEXT = "중지";
    private static final String CANCEL_TEXT = "취소";
    private static final String CHOOSE_AGAIN_TEXT = "과목 고르기";
    private static final String LOADING = "강의 목록을 불러오는 중입니다.";
    private static final String OPTIONS_LOCKED = "수강을 중지하면 바꿀 수 있습니다";

    // 화면 두 가지: 수강과 설정(계정·수강 방식). 기록은 수강 화면에서 들어간다
    private static final String PAGE_STUDY = "study";
    private static final String PAGE_SETTINGS = "settings";
    private static final String PAGE_LOG = "log";

    // 마지막 창 크기·위치
    private static final String KEY_WINDOW_X = "windowX";
    private static final String KEY_WINDOW_Y = "windowY";
    private static final String KEY_WINDOW_WIDTH = "windowWidth";
    private static final String KEY_WINDOW_HEIGHT = "windowHeight";

    private static final int MARGIN = 20;
    // 입력칸 밑의 오류가 차지할 너비. 기본 문구가 한 줄에 들어간다
    private static final int ACCOUNT_ERROR_WIDTH = 300;
    private static final int SECTION_GAP = 16;
    private static final int HEADING_GAP = 7;
    private static final int DEFAULT_WIDTH = 500;
    // 이보다 낮게 줄이면 설정 화면이 스크롤된다
    private static final int MINIMUM_HEIGHT = 520;
    private static final int LOG_MINIMUM_HEIGHT = 120;
    private static final int EXIT_WAIT_MILLIS = 15_000;

    private JTextField userIdField;
    private JPasswordField passwordField;
    private JCheckBox headlessCheckBox;
    private JCheckBox muteAudioCheckBox;
    private JCheckBox overLimitCheckBox;
    private JCheckBox autoLoginCheckBox;
    private SegmentedControl speedChoice;
    private JCheckBox skipLecturePopupCheckBox;
    private JComponent accountErrorRow;
    private WrapText accountError;
    private JLabel optionsLockedLabel;
    private SegmentedControl pageChoice;
    private FadingPages pages;
    private StudyPage studyPage;
    private Card accountCard;
    private ParrotPerch parrot;
    private String currentPage = PAGE_SETTINGS;
    private JTextPane logTextPane;
    private JLabel statusLabel;
    private JLabel detailLabel;
    private JLabel timeLabel;
    private RunBar progressBar;
    private JButton startButton;
    /** 시작 버튼 옆의 덜 중요한 버튼: 과목을 고르는 동안 '취소', 보지 못한 영상이 있으면 '과목 고르기' */
    private JButton sideButton;

    private final ColorLogger log;
    private final AutoPlayer autoPlayer;
    private final AutoLoginStore autoLoginStore = new AutoLoginStore();
    private final Preferences windowPrefs = Preferences.userNodeForPackage(GUI.class);

    // 저장된 자동 로그인 정보로 시작된 경우 true (사용자가 직접 누르면 false)
    private boolean startedByAutoLogin = false;
    private boolean running = false;
    private boolean loadingOptions = false;
    // 사이트가 아이디/비밀번호를 거부했다: 정리가 끝나면 설정 화면에서 알리고, 고치거나 다시 시작할 때까지 유지한다
    private boolean loginRejected = false;
    // 이번 실행에서 로그인에 성공했다
    private boolean loggedIn = false;
    // 마지막 실행의 결과. 다시 시작할 때까지 아래 막대에 남긴다 (실행한 적이 없으면 null)
    private RunResult lastResult;
    private LocalTime finishedAt;
    private final FinishAlert finishAlert = new FinishAlert(this);
    // 과목을 고르는 동안 작업이 기다리는 답. 고르는 중이 아니면 null
    private CompletableFuture<List<String>> lectureAnswer;
    // 창 닫기에서 "중지하고 종료"를 고른 경우: 정리가 끝나면 종료
    private boolean exitAfterStop = false;

    public GUI() {
        setTitle(APP_NAME);
        setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
        loadIcon();
        Theme.styleWindow(this, getRootPane());

        setContentPane(buildContent());

        log = new ColorLogger(logTextPane);
        log.setStatusListener(this);
        autoPlayer = new AutoPlayer(log);
        autoPlayer.setStopCallback(this::onStopped);
        autoPlayer.setStudyListener(this);

        addListeners();
        getRootPane().setDefaultButton(startButton);

        // 로그인 오류가 나타나도 설정 화면이 스크롤되지 않을 높이로 연다
        accountErrorRow.setVisible(true);
        pack();
        accountErrorRow.setVisible(false);
        Dimension packed = getSize();
        // 낮게 줄이면 설정 화면에 스크롤 막대가 생기므로 그만큼의 너비를 남겨 둔다
        setMinimumSize(new Dimension(packed.width + UIManager.getInt("ScrollBar.width"),
                Math.min(packed.height, MINIMUM_HEIGHT)));
        restoreWindowBounds(packed);

        loadOptions();
        updateStartButtonState();
        // 임시 폴더에 쓸 수 없으면 자동 시작해도 실패하므로 안내만 하고 건너뛴다
        boolean writable = checkWritableEnvironment();
        // 화면만 확인할 때: java -Dknou.skipAutoLogin=true -jar ...
        if (writable && !Boolean.getBoolean("knou.skipAutoLogin")) {
            loadAutoLogin();
        }
    }

    private void loadIcon() {
        try {
            java.net.URL iconURL = GUI.class.getResource("/icon.png");
            if (iconURL != null) {
                setIconImage(new ImageIcon(iconURL).getImage());
            }
        } catch (Exception e) {
            System.err.println("아이콘 로딩 실패: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 레이아웃

    // 머리글, 화면, 아래 막대를 차례로 놓는다.
    // 좌우 여백은 각자 갖는다. (아래 막대는 창 너비를 다 쓴다)
    private JPanel buildContent() {
        JPanel content = new JPanel(new BorderLayout());
        content.setBorder(BorderFactory.createEmptyBorder(Theme.titleBarHeight() + MARGIN - 8, 0, 0, 0));
        content.add(buildHeader(), BorderLayout.NORTH);
        content.add(buildPages(), BorderLayout.CENTER);
        content.add(buildDock(), BorderLayout.SOUTH);
        return content;
    }

    // 앱 이름, 오른쪽에 화면 고르기 (창의 제목 표시줄에는 제목을 따로 쓰지 않는다)
    private JComponent buildHeader() {
        JLabel title = Theme.title(APP_NAME, Theme.SIZE_TITLE);

        // 매번 보는 수강이 앞, 가끔 바꾸는 설정이 뒤
        pageChoice = new SegmentedControl("수강", "설정");
        pageChoice.setSelectedIndex(1);
        pageChoice.addChangeListener(() -> showPage(pageChoice.getSelectedIndex() == 0 ? PAGE_STUDY : PAGE_SETTINGS));
        // 늘어나지 않고 제 크기대로, 세로 가운데에
        JPanel choice = Theme.clear(new JPanel(new GridBagLayout()));
        choice.add(pageChoice);

        JPanel header = Theme.clear(new JPanel(new BorderLayout(12, 0)));
        header.setBorder(BorderFactory.createEmptyBorder(0, MARGIN + 4, 0, MARGIN));
        header.add(title, BorderLayout.CENTER);
        header.add(choice, BorderLayout.EAST);
        return header;
    }

    private JComponent buildPages() {
        pages = new FadingPages();
        // 카드 위로 내민 앵무새의 머리까지 한 번에 전환한다.
        pages.setBorder(BorderFactory.createEmptyBorder(SECTION_GAP, MARGIN, SECTION_GAP, MARGIN));
        pages.add(buildSettingsPage(), PAGE_SETTINGS);
        studyPage = new StudyPage(() -> showPage(PAGE_LOG));
        pages.add(studyPage, PAGE_STUDY);
        pages.add(buildLogPage(), PAGE_LOG);
        pages.show(PAGE_SETTINGS);
        parrot = new ParrotPerch(pages);
        placeParrot();
        return parrot;
    }

    // 계정 카드 + 수강 방식 카드. 창이 낮으면 이 부분만 스크롤된다.
    private JComponent buildSettingsPage() {
        userIdField = new JTextField(18);
        passwordField = new JPasswordField(18);
        Theme.styleField(userIdField);
        Theme.styleField(passwordField);

        headlessCheckBox = new ToggleSwitch();
        muteAudioCheckBox = new ToggleSwitch();
        overLimitCheckBox = new ToggleSwitch();
        autoLoginCheckBox = new ToggleSwitch();
        skipLecturePopupCheckBox = new ToggleSwitch();
        // 처음에는 가장 흔히 쓰는 방식을 켜 둔다. (바꾼 적이 있으면 loadOptions에서 그 값으로 바뀐다)
        headlessCheckBox.setSelected(true);
        muteAudioCheckBox.setSelected(true);
        overLimitCheckBox.setSelected(true);

        Card account = new Card();
        accountCard = account;
        account.addRow(Card.fieldRow("아이디", userIdField));
        account.addRow(Card.fieldRow("비밀번호", passwordField));
        accountError = new WrapText(ACCOUNT_REJECTED, ACCOUNT_ERROR_WIDTH, Theme.BAD);
        accountErrorRow = Card.noteRow(accountError);
        accountErrorRow.setVisible(false);
        account.addRow(accountErrorRow);
        account.addRow(Card.switchRow("자동 로그인",
                "아이디와 비밀번호를 저장하고, 앱을 켜면 바로 시작합니다.", autoLoginCheckBox));

        Card options = new Card();
        options.addRow(Card.switchRow("Chrome 창 숨기기", null, headlessCheckBox));
        options.addRow(Card.switchRow("음소거", null, muteAudioCheckBox));
        options.addRow(Card.switchRow("하루 한도에 도달하면 다음 과목 수강", null, overLimitCheckBox));
        options.addRow(Card.switchRow("지난번 과목으로 바로 시작", null, skipLecturePopupCheckBox));
        speedChoice = new SegmentedControl(Arrays.stream(PlaybackSpeed.values()).map(PlaybackSpeed::label).toArray(String[]::new));
        options.addRow(Card.choiceRow("재생 속도", "테스트 기능", speedChoice));

        JPanel body = Theme.clear(new ScrollBody());
        body.setLayout(new BoxLayout(body, BoxLayout.Y_AXIS));
        optionsLockedLabel = Theme.muted(OPTIONS_LOCKED);
        optionsLockedLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, 4));
        optionsLockedLabel.setVisible(false);
        addStacked(body, section(sectionLabel("계정"), account), SECTION_GAP);
        JPanel optionsHeading = Theme.clear(new JPanel(new BorderLayout()));
        optionsHeading.add(sectionLabel("수강 방식"), BorderLayout.WEST);
        optionsHeading.add(optionsLockedLabel, BorderLayout.EAST);
        addStacked(body, section(optionsHeading, options), 0);

        return new FadeScrollPane(body);
    }

    private void addStacked(JPanel panel, JComponent child, int gapBelow) {
        child.setAlignmentX(LEFT_ALIGNMENT);
        panel.add(child);
        if (gapBelow > 0) {
            panel.add(Box.createVerticalStrut(gapBelow));
        }
    }

    // 작은 제목 아래에 카드
    private JPanel section(JComponent heading, JComponent body) {
        JPanel panel = Theme.clear(new JPanel(new BorderLayout(0, HEADING_GAP)));
        panel.add(heading, BorderLayout.NORTH);
        panel.add(body, BorderLayout.CENTER);
        return panel;
    }

    private JLabel sectionLabel(String text) {
        JLabel label = Theme.heading(text);
        label.setBorder(BorderFactory.createEmptyBorder(0, 4, 0, 0));
        return label;
    }

    // 기록 제목 줄(돌아가기, 복사·저장·지우기) + 기록 카드
    private JComponent buildLogPage() {
        logTextPane = new LogPane();
        logTextPane.setEditable(false);
        logTextPane.setMargin(new Insets(8, 10, 8, 10));
        // 바탕은 카드의 면이 그대로 보이게 한다
        logTextPane.setOpaque(false);
        JScrollPane scrollPane = new JScrollPane(logTextPane);
        Theme.plainScroll(scrollPane);
        // 창 높이는 설정 화면이 정하고, 기록은 남는 높이를 모두 쓴다
        scrollPane.setPreferredSize(new Dimension(0, LOG_MINIMUM_HEIGHT));
        scrollPane.setMinimumSize(new Dimension(0, LOG_MINIMUM_HEIGHT));

        JButton backButton = Theme.textButton("‹  자세한 기록");
        backButton.setFont(Theme.semibold(Theme.SIZE_SMALL));
        backButton.setForeground(Theme.INK_2);
        backButton.setMargin(new Insets(4, 2, 4, 8));
        backButton.getAccessibleContext().setAccessibleName("수강 화면으로 돌아가기");
        JButton copyButton = toolButton("복사", "기록을 클립보드에 복사");
        JButton saveButton = toolButton("저장", "기록을 파일로 저장");
        JButton clearButton = toolButton("지우기", "기록 비우기");
        backButton.addActionListener(e -> showPage(PAGE_STUDY));
        copyButton.addActionListener(e -> copyLog());
        saveButton.addActionListener(e -> saveLog());
        clearButton.addActionListener(e -> log.clear());

        Box header = Box.createHorizontalBox();
        header.add(backButton);
        header.add(Box.createHorizontalGlue());
        header.add(copyButton);
        header.add(Box.createHorizontalStrut(2));
        header.add(saveButton);
        header.add(Box.createHorizontalStrut(2));
        header.add(clearButton);

        JPanel panel = Theme.clear(new JPanel(new BorderLayout(0, HEADING_GAP - 4)));
        panel.add(header, BorderLayout.NORTH);
        panel.add(Card.wrapping(scrollPane), BorderLayout.CENTER);
        panel.registerKeyboardAction(e -> showPage(PAGE_STUDY),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT);
        return panel;
    }

    private JButton toolButton(String text, String tooltip) {
        JButton button = Theme.textButton(text);
        button.setToolTipText(tooltip);
        return button;
    }

    // 창 아래에 붙은 막대: 지금 상태와 그에 딸린 안내, 오른쪽에 남은 시간과 버튼. 진행은 막대의 윗선에 보인다
    private JComponent buildDock() {
        statusLabel = new JLabel(" ");
        statusLabel.setFont(Theme.semibold(Theme.SIZE_BODY));
        detailLabel = Theme.muted(" ");
        timeLabel = Theme.muted("");
        // 글이 길면 창을 밀어내지 않고 말줄임표로 줄어들게 한다
        statusLabel.setMinimumSize(new Dimension(0, statusLabel.getPreferredSize().height));
        detailLabel.setMinimumSize(new Dimension(0, detailLabel.getPreferredSize().height));
        progressBar = new RunBar();
        sideButton = Theme.textButton(CANCEL_TEXT);
        sideButton.setVisible(false);
        startButton = new JButton(START_TEXT, GlyphIcon.PLAY);
        startButton.setIconTextGap(8);
        startButton.setMargin(new Insets(10, 20, 10, 20));
        Theme.fadeWhenDisabled(startButton, true);

        JPanel text = Theme.clear(new JPanel(new GridBagLayout()));
        GridBagConstraints c = new GridBagConstraints();
        c.gridx = 0;
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        text.add(statusLabel, c);
        c.insets = new Insets(2, 0, 0, 0);
        text.add(detailLabel, c);

        // 과목 이름이 길어도 남은 시간과 버튼은 잘리지 않는다. 버튼은 늘어나지 않고 제 크기대로
        JPanel actions = Theme.clear(new JPanel(new GridBagLayout()));
        c = new GridBagConstraints();
        c.insets = new Insets(0, 0, 0, 16);
        actions.add(timeLabel, c);
        c.insets = new Insets(0, 0, 0, 4);
        actions.add(sideButton, c);
        c.insets = new Insets(0, 0, 0, 0);
        actions.add(startButton, c);
        return new BottomBar(progressBar, text, actions);
    }

    // 켜 둔 수강 방식 한 줄
    private String optionSummaryText() {
        List<String> on = new java.util.ArrayList<>();
        if (headlessCheckBox.isSelected()) {
            on.add("Chrome 창 숨김");
        }
        if (muteAudioCheckBox.isSelected()) {
            on.add("음소거");
        }
        if (overLimitCheckBox.isSelected()) {
            on.add("한도 도달 시 다음 과목");
        }
        if (skipLecturePopupCheckBox.isSelected()) {
            on.add("지난번 과목으로 시작");
        }
        if (selectedSpeed() != PlaybackSpeed.NORMAL) {
            on.add(selectedSpeed().label() + "속");
        }
        return on.isEmpty() ? "켜 둔 수강 방식 없음" : String.join(" · ", on);
    }

    private void showPage(String name) {
        // 고른 탭이 바뀌면 그 탭의 첫 화면이 먼저 나오므로, 보여 줄 화면은 그 뒤에 정한다
        pageChoice.setSelectedIndex(PAGE_SETTINGS.equals(name) ? 1 : 0);
        pages.show(name);
        currentPage = name;
        placeParrot();
    }

    // 앵무새는 쉬는 동안 눈만 내밀고, 수강하는 동안 카드를 물고, 모두 보면 고개를 든다
    private void placeParrot() {
        switch (currentPage) {
            case PAGE_SETTINGS -> parrot.perch(accountCard, ParrotPerch.Pose.PEEK, () -> 0);
            case PAGE_STUDY -> parrot.perch(studyPage.card(), running ? ParrotPerch.Pose.HOLD
                    : lastResult == null ? ParrotPerch.Pose.PEEK
                    : lastResult.complete() ? ParrotPerch.Pose.UP : ParrotPerch.Pose.HOLD, studyPage::textRight);
            default -> parrot.perch(accountCard, ParrotPerch.Pose.HIDDEN, () -> 0);
        }
    }

    // 스크롤 영역 안에서 너비는 창에 맞추고 높이만 넘치면 스크롤되는 패널
    private static final class ScrollBody extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return 16;
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(16, visible.height - 16);
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }

    // 기록이 비어 있는 동안 가운데에 안내를 보여 주는 기록 칸
    private static final class LogPane extends JTextPane {
        private static final String EMPTY_TITLE = "아직 기록이 없습니다";
        private static final String EMPTY_DETAIL = "수강을 시작하면 진행 상황이 여기에 남습니다.";

        LogPane() {
            // 첫 줄이 들어오거나 모두 지워질 때 안내가 남거나 빠지지 않게 전체를 다시 그린다
            getDocument().addDocumentListener(new DocumentListener() {
                @Override
                public void insertUpdate(DocumentEvent e) {
                    repaint();
                }

                @Override
                public void removeUpdate(DocumentEvent e) {
                    repaint();
                }

                @Override
                public void changedUpdate(DocumentEvent e) {
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() > 0) {
                return;
            }
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                FlatUIUtils.setRenderingHints(g2);
                Font titleFont = Theme.font(Theme.SIZE_BODY);
                Font detailFont = Theme.font(Theme.SIZE_SMALL);
                FontMetrics titleMetrics = g2.getFontMetrics(titleFont);
                FontMetrics detailMetrics = g2.getFontMetrics(detailFont);
                int gap = 5;
                int y = (getHeight() - titleMetrics.getHeight() - gap - detailMetrics.getHeight()) / 2;

                g2.setFont(titleFont);
                g2.setColor(Theme.INK_2);
                FlatUIUtils.drawString(this, g2, EMPTY_TITLE,
                        (getWidth() - titleMetrics.stringWidth(EMPTY_TITLE)) / 2, y + titleMetrics.getAscent());
                y += titleMetrics.getHeight() + gap;
                g2.setFont(detailFont);
                g2.setColor(Theme.MUTED);
                FlatUIUtils.drawString(this, g2, EMPTY_DETAIL,
                        (getWidth() - detailMetrics.stringWidth(EMPTY_DETAIL)) / 2, y + detailMetrics.getAscent());
            } finally {
                g2.dispose();
            }
        }
    }

    // ---------------------------------------------------------------- 동작

    private void addListeners() {
        startButton.addActionListener(e -> onStartStopClicked());
        sideButton.addActionListener(e -> onSideClicked());

        // Enter: 아이디 → 비밀번호로 이동, 비밀번호 → 시작
        userIdField.addActionListener(e -> passwordField.requestFocusInWindow());
        passwordField.addActionListener(e -> {
            if (startButton.isEnabled()) {
                startButton.doClick();
            }
        });

        for (JCheckBox option : options()) {
            // 아래 막대에 켜 둔 방식이 보인다
            option.addItemListener(e -> updateStartButtonState());
            // 자동 로그인을 쓰지 않아도 다음에 켤 때 그대로이도록 바꾸는 즉시 저장
            option.addActionListener(e -> saveOptions());
        }
        speedChoice.addChangeListener(() -> {
            updateStartButtonState();
            // 저장된 값을 화면에 옮기는 중이면 다시 저장하지 않는다
            if (!loadingOptions) {
                saveOptions();
            }
        });

        DocumentListener inputWatcher = new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                onAccountEdited();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                onAccountEdited();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                onAccountEdited();
            }
        };
        userIdField.getDocument().addDocumentListener(inputWatcher);
        passwordField.getDocument().addDocumentListener(inputWatcher);

        // 사용자가 직접 체크를 해제하면 저장된 자동 로그인 정보를 바로 삭제
        autoLoginCheckBox.addActionListener(e -> {
            if (autoLoginCheckBox.isSelected()) {
                if (loggedIn) {
                    // 이미 로그인한 뒤에 켰으면 기다릴 로그인이 없으므로 바로 저장 (실행 중에는 입력란이 잠겨 있다)
                    saveAutoLogin(userIdField.getText().trim(), new String(passwordField.getPassword()));
                } else {
                    log.info("자동 로그인: 로그인에 성공하면 아이디와 비밀번호를 저장합니다.");
                }
                return;
            }
            try {
                autoLoginStore.clear();
                log.info("자동 로그인 정보를 삭제했습니다.");
            } catch (Exception ex) {
                log.error("자동 로그인 정보를 지우지 못했습니다: " + ex.getMessage());
            }
        });

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowOpened(WindowEvent e) {
                userIdField.requestFocusInWindow();
            }

            @Override
            public void windowClosing(WindowEvent e) {
                onWindowClosing();
            }
        });
    }

    private void onStartStopClicked() {
        if (lectureAnswer != null) {
            answerLectures(studyPage.selectedLectures());
        } else if (running) {
            requestStop();
        } else if (lastResult != null && !itemsToRetry().isEmpty()) {
            // 보지 못한 영상이 있는 과목만 묻지 않고 다시 본다
            start(true, List.copyOf(studyPage.progress().failedLectures()));
        } else {
            start(skipLecturePopupCheckBox.isSelected(), autoLoginStore.loadSelectedLectures());
        }
    }

    private void onSideClicked() {
        if (lectureAnswer != null) {
            answerLectures(null);
        } else {
            start(false, autoLoginStore.loadSelectedLectures());
        }
    }

    // 다시 볼 영상: 지난 실행에서 보지 못한 것. 중지나 한도로 다른 영상도 남았으면 평소처럼 시작해야 하므로 비워 둔다
    private List<StudyItem> itemsToRetry() {
        StudyProgress progress = studyPage.progress();
        return progress == null || progress.anyLeftForLater() ? List.of() : progress.failed();
    }

    /**
     * @param skipChoice 과목을 묻지 않고 바로 시작
     * @param lectures   볼 과목, 또는 처음부터 골라 둘 과목
     */
    private void start(boolean skipChoice, List<String> lectures) {
        String userId = userIdField.getText().trim();
        String userPassword = new String(passwordField.getPassword());
        boolean enableHeadless = headlessCheckBox.isSelected();
        boolean muteAudio = muteAudioCheckBox.isSelected();
        boolean overLimit = overLimitCheckBox.isSelected();
        boolean autoLoginStart = startedByAutoLogin;
        startedByAutoLogin = false;

        // 자동 로그인 정보는 로그인에 성공했을 때만 저장
        autoPlayer.setLoginSuccessCallback(() -> {
            loggedIn = true;
            saveAutoLogin(userId, userPassword);
        });
        // 사이트가 아이디/비밀번호를 거부하면 설정 화면에서 알리고, 저장된 정보로 시작한 경우에는 자동 로그인을 해제한다.
        // 추가 인증을 취소했거나 사이트 응답이 없었던 경우는 저장된 정보를 그대로 둔다.
        autoPlayer.setLoginFailureCallback(reason -> {
            if (reason != LoginFailedException.Reason.REJECTED) {
                return;
            }
            loginRejected = true;
            if (autoLoginStart) {
                disableAutoLoginAfterFailure();
            }
        });
        autoPlayer.setLectureSelectionCallback(this::saveSelectedLectures);

        clearAccountError();
        lastResult = null;
        loggedIn = false;
        // 화면을 먼저 옮겨야 앵무새가 올라오는 모습이 보인다
        studyPage.showMessage(LOADING);
        showPage(PAGE_STUDY);
        setRunning(true);
        showBusy("시작하는 중");
        // 창이 숨겨져 있어도 어떤 방식으로 돌아가는지 알 수 있게 기록 첫 줄에 남긴다
        log.info("수강 방식: " + optionSummaryText());
        autoPlayer.start(userId, userPassword, enableHeadless, muteAudio, overLimit, skipChoice, lectures, selectedSpeed());
    }

    private void requestStop() {
        endChoice();
        startButton.setEnabled(false);
        showBusy("중지하는 중");
        autoPlayer.stop();
    }

    // AutoPlayer 작업이 끝나면(정상 종료·중지·오류) 호출
    private void onStopped(RunResult result) {
        if (!exitAfterStop) {
            finishAlert.onFinished(result);
        }
        lastResult = result;
        finishedAt = LocalTime.now();
        loggedIn = false;
        lectureAnswer = null;
        studyPage.showResult(result);
        setRunning(false);
        progressBar.setIndeterminate(false);
        progressBar.setValue(0);
        updateStartButtonState();
        if (exitAfterStop) {
            exitNow();
            return;
        }
        if (loginRejected) {
            showAccountError(result.cause());
        }
    }

    private void setRunning(boolean running) {
        this.running = running;
        showStartButton(!running);
        sideButton.setVisible(false);
        placeParrot();
        progressBar.setActive(running);
        // 실행 중에는 시작 시점의 아이디/비밀번호와 수강 방식이 쓰이므로 바꿀 수 없게 잠근다
        userIdField.setEnabled(!running);
        passwordField.setEnabled(!running);
        options().forEach(option -> option.setEnabled(!running));
        speedChoice.setEnabled(!running);
        optionsLockedLabel.setVisible(running);
    }

    // 누를 버튼: 시작이면 검정, 중지면 회색. 실행 중에는 Enter로 중지되지 않도록 기본 버튼에서 뺀다
    private void showStartButton(boolean start) {
        startButton.setText(start ? START_TEXT : STOP_TEXT);
        startButton.setIcon(start ? GlyphIcon.PLAY : GlyphIcon.STOP);
        getRootPane().setDefaultButton(start ? startButton : null);
        Theme.fadeWhenDisabled(startButton, start);
    }

    // 아래 막대의 두 줄. 빈 줄은 자리를 차지하지 않는다
    private void showDock(String status, Color statusColor, String detail, Color detailColor) {
        statusLabel.setText(status);
        statusLabel.setForeground(statusColor);
        statusLabel.setVisible(!status.isEmpty());
        detailLabel.setText(detail);
        detailLabel.setForeground(detailColor);
        detailLabel.setVisible(!detail.isEmpty());
        timeLabel.setText("");
        timeLabel.setVisible(false);
    }

    // ---------------------------------------------------------------- 과목 고르기와 강의 목록

    @Override
    public void onChooseLectures(List<String> titles, List<String> preselected,
                                 CompletableFuture<List<String>> answer) {
        // 묻기 전에 중지를 눌렀으면 기다리게 하지 않고 바로 끝낸다
        if (!running || !startButton.isEnabled()) {
            answer.complete(null);
            return;
        }
        lectureAnswer = answer;
        showStartButton(true);
        sideButton.setText(CANCEL_TEXT);
        sideButton.setVisible(true);
        progressBar.setActive(false);
        // 골라야 다음으로 갈 수 있으므로 다른 화면을 보고 있었어도 여기로 온다
        showPage(PAGE_STUDY);
        studyPage.showChoice(titles, preselected, this::onChoiceChanged);
    }

    private void onChoiceChanged() {
        int count = studyPage.selectedLectures().size();
        startButton.setEnabled(count > 0);
        showDock(studyPage.lectureCount() + "개 중 " + count + "개 선택", Theme.INK, "", Theme.MUTED);
    }

    // 고른 과목(취소하면 null)을 작업에 넘긴다
    private void answerLectures(List<String> lectures) {
        CompletableFuture<List<String>> answer = lectureAnswer;
        endChoice();
        showBusy(lectures == null ? "중지하는 중" : "강의 목록 불러오는 중");
        answer.complete(lectures);
    }

    // 고르기를 끝내고 실행 중인 모습으로 돌아간다
    private void endChoice() {
        if (lectureAnswer == null) {
            return;
        }
        lectureAnswer = null;
        showStartButton(false);
        startButton.setEnabled(true);
        sideButton.setVisible(false);
        progressBar.setActive(true);
        studyPage.showMessage(LOADING);
    }

    @Override
    public void onStudyItems(List<StudyItem> items) {
        if (running) {
            studyPage.showItems(items);
        }
    }

    @Override
    public void onPlaybackRate(double rate) {
        studyPage.setPlaybackRate(rate);
    }

    @Override
    public void onStudyItem(int index, StudyItem.State state, String note) {
        if (running) {
            studyPage.mark(index, state, note);
            if (index > 0 && state == StudyItem.State.PLAYING) {
                parrot.nod();
            }
        }
    }

    private void onAccountEdited() {
        clearAccountError();
        updateStartButtonState();
    }

    // 아이디/비밀번호가 비어 있으면 시작 불가. 무엇이 필요한지는 아래 막대에 적는다. 실행 중에는 중지 버튼으로 항상 활성.
    // 실행한 적이 있으면 그 결과를 다시 시작할 때까지 보여 준다.
    private void updateStartButtonState() {
        if (running) {
            return;
        }
        boolean filled = !userIdField.getText().trim().isEmpty() && passwordField.getPassword().length > 0;
        startButton.setEnabled(filled);
        startButton.setText(START_TEXT);
        sideButton.setVisible(false);
        if (!filled) {
            showDock("", Theme.INK, DETAIL_NEED_ACCOUNT, Theme.MUTED);
        } else if (lastResult != null) {
            showLastResult();
        } else {
            showDock(userIdField.getText().trim(), Theme.INK, optionSummaryText(), Theme.MUTED);
        }
    }

    // 수강 화면의 제목이 결과를 말하므로, 여기에는 끝난 때와 다시 볼 영상을 적는다
    private void showLastResult() {
        String finished = StudyProgress.clock(finishedAt) + "에 끝남";
        List<StudyItem> failed = itemsToRetry();
        if (failed.isEmpty()) {
            showDock(finished, Theme.INK, lastResult.headline(), lastResult.problem() ? Theme.BAD : Theme.MUTED);
            return;
        }
        StudyItem first = failed.get(0);
        showDock(finished, Theme.INK, first.lecture() + " · " + first.title()
                + (failed.size() > 1 ? " 외 " + (failed.size() - 1) + "개" : ""), Theme.MUTED);
        startButton.setText(failed.size() + "개 다시 보기");
        sideButton.setText(CHOOSE_AGAIN_TEXT);
        sideButton.setVisible(true);
    }

    // 로그인이 거부된 경우: 설정 화면으로 돌아가 입력란을 붉게 표시하고 비밀번호부터 고칠 수 있게 한다
    // 까닭은 사이트가 알려 준 말로 보여 준다. (비밀번호가 틀린 것이 아니라 계정이 잠긴 것일 수도 있다)
    private void showAccountError(String cause) {
        loginRejected = true;
        accountError.setText(cause.isBlank() ? ACCOUNT_REJECTED : cause);
        // 무엇을 고칠지 알려 주는 것이 먼저다. 입력을 고친 뒤에 지난 실패가 다시 나오지 않게 한다
        lastResult = null;
        showAccountErrorRow(true);
        updateStartButtonState();
        showPage(PAGE_SETTINGS);
        passwordField.requestFocusInWindow();
        passwordField.selectAll();
    }

    private void clearAccountError() {
        if (!loginRejected) {
            return;
        }
        loginRejected = false;
        showAccountErrorRow(false);
    }

    private void showAccountErrorRow(boolean visible) {
        Theme.styleField(userIdField, visible);
        Theme.styleField(passwordField, visible);
        accountErrorRow.setVisible(visible);
        passwordField.getAccessibleContext().setAccessibleDescription(visible ? accountError.getText() : null);
    }

    // 하는 일을 윗줄에, 대상이 있으면("재생 준비 중 · 7강") 아랫줄에 적는다
    private void showBusy(String text) {
        int split = text.indexOf(" · ");
        showDock(split < 0 ? text : text.substring(0, split), Theme.INK,
                split < 0 ? "" : text.substring(split + 3), Theme.MUTED);
        progressBar.setIndeterminate(true);
    }

    @Override
    public void onStatus(String text) {
        if (!running) {
            return;
        }
        showBusy(text);
    }

    @Override
    public void onProgress(String title, long secondsLeft, double percent) {
        if (!running) {
            return;
        }
        // 다 채우기 전에 100%로 보이지 않게 내린다
        int value = (int) Math.max(0, Math.min(100, Math.floor(percent)));
        // "과목 :: 영상"
        int split = title.indexOf(" :: ");
        showDock(split < 0 ? title : title.substring(split + 4), Theme.INK,
                split < 0 ? "" : title.substring(0, split), Theme.MUTED);
        timeLabel.setText(formatClock(secondsLeft) + " 남음");
        timeLabel.setVisible(true);
        progressBar.setIndeterminate(false);
        progressBar.setValue(value);
        studyPage.setPlayingSecondsLeft(secondsLeft);
    }

    // 초 → 12:34 또는 1:02:03
    private static String formatClock(long totalSeconds) {
        long hours = totalSeconds / 3600;
        long minutes = (totalSeconds % 3600) / 60;
        long seconds = totalSeconds % 60;
        return hours > 0
                ? String.format("%d:%02d:%02d", hours, minutes, seconds)
                : String.format("%02d:%02d", minutes, seconds);
    }

    // ---------------------------------------------------------------- 종료

    private void onWindowClosing() {
        // 이미 종료하기로 했으면 정리가 끝나는 대로 닫힌다
        if (exitAfterStop) {
            return;
        }
        if (!running) {
            exitNow();
            return;
        }
        // 아직 보는 영상이 없으면 잃을 것이 없으므로 묻지 않는다
        if (studyPage.progress() != null && !confirmExit()) {
            return;
        }
        // 묻는 동안 수강이 끝났을 수 있다
        if (!running) {
            exitNow();
            return;
        }
        exitAfterStop = true;
        requestStop();
        // 드라이버 정리가 끝나지 않더라도 일정 시간 뒤에는 종료
        Timer fallback = new Timer(EXIT_WAIT_MILLIS, e -> exitNow());
        fallback.setRepeats(false);
        fallback.start();
    }

    private boolean confirmExit() {
        Object[] options = {"중지하고 종료", "계속 수강"};
        return JOptionPane.showOptionDialog(this, "수강을 중지하고 종료할까요?", "종료",
                JOptionPane.YES_NO_OPTION, JOptionPane.PLAIN_MESSAGE, null, options, options[1]) == 0;
    }

    // 창 위치 저장 등 정리 작업이 예외를 던져도 종료는 반드시 진행
    private void exitNow() {
        try {
            saveWindowBounds();
        } finally {
            dispose();
            System.exit(0);
        }
    }

    // ---------------------------------------------------------------- 창 크기·위치 기억

    private void restoreWindowBounds(Dimension packed) {
        int width = windowPrefs.getInt(KEY_WINDOW_WIDTH, -1);
        int height = windowPrefs.getInt(KEY_WINDOW_HEIGHT, -1);
        int x = windowPrefs.getInt(KEY_WINDOW_X, Integer.MIN_VALUE);
        int y = windowPrefs.getInt(KEY_WINDOW_Y, Integer.MIN_VALUE);

        Dimension minimum = getMinimumSize();
        if (width < minimum.width || height < minimum.height) {
            setSize(Math.max(packed.width, DEFAULT_WIDTH), packed.height);
            setLocationRelativeTo(null);
            fitToScreen();
            return;
        }
        setSize(width, height);
        Rectangle bounds = new Rectangle(x, y, width, height);
        if (x != Integer.MIN_VALUE && y != Integer.MIN_VALUE && isOnScreen(bounds)) {
            setLocation(x, y);
        } else {
            setLocationRelativeTo(null);
        }
        fitToScreen();
    }

    // 창이 화면(작업 표시줄·Dock 제외)보다 크면 줄이고 안쪽으로 옮긴다. 화면이 작거나 배율이 큰 노트북에서 아래가 잘리지 않게 한다.
    private void fitToScreen() {
        Rectangle bounds = getBounds();
        Rectangle usable = usableScreenArea(bounds);
        if (bounds.width <= usable.width && bounds.height <= usable.height) {
            return;
        }
        int width = Math.min(bounds.width, usable.width);
        int height = Math.min(bounds.height, usable.height);
        int x = Math.max(usable.x, Math.min(bounds.x, usable.x + usable.width - width));
        int y = Math.max(usable.y, Math.min(bounds.y, usable.y + usable.height - height));
        setBounds(x, y, width, height);
    }

    // 창이 가장 많이 걸쳐 있는 모니터에서 작업 표시줄·Dock을 뺀 영역
    private Rectangle usableScreenArea(Rectangle near) {
        GraphicsConfiguration best = getGraphicsConfiguration();
        long bestArea = 0;
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            GraphicsConfiguration config = device.getDefaultConfiguration();
            Rectangle visible = config.getBounds().intersection(near);
            long area = visible.isEmpty() ? 0 : (long) visible.width * visible.height;
            if (area > bestArea) {
                bestArea = area;
                best = config;
            }
        }
        Rectangle screen = best.getBounds();
        Insets insets = Toolkit.getDefaultToolkit().getScreenInsets(best);
        return new Rectangle(screen.x + insets.left, screen.y + insets.top,
                screen.width - insets.left - insets.right, screen.height - insets.top - insets.bottom);
    }

    // 모니터 구성이 바뀌어 화면 밖으로 나간 위치는 쓰지 않는다
    private boolean isOnScreen(Rectangle bounds) {
        for (GraphicsDevice device : GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            Rectangle screen = device.getDefaultConfiguration().getBounds();
            Rectangle visible = screen.intersection(bounds);
            if (visible.width >= 120 && visible.height >= 60) {
                return true;
            }
        }
        return false;
    }

    private void saveWindowBounds() {
        if ((getExtendedState() & MAXIMIZED_BOTH) != 0) {
            return;
        }
        Rectangle bounds = getBounds();
        // 레지스트리에 쓸 권한이 없으면(낮은 권한 실행) put에서 SecurityException이 나므로 put까지 감싼다
        try {
            windowPrefs.putInt(KEY_WINDOW_X, bounds.x);
            windowPrefs.putInt(KEY_WINDOW_Y, bounds.y);
            windowPrefs.putInt(KEY_WINDOW_WIDTH, bounds.width);
            windowPrefs.putInt(KEY_WINDOW_HEIGHT, bounds.height);
            windowPrefs.flush();
        } catch (Exception e) {
            System.err.println("창 위치를 저장하지 못했습니다: " + e);
        }
    }

    // ---------------------------------------------------------------- 실행 환경 확인

    // 앱이 낮은 권한(Low 무결성)으로 실행되면 임시 폴더·레지스트리에 쓰지 못해 브라우저 드라이버(Selenium Manager),
    // 자동 로그인(키체인), 설정 저장이 모두 실패한다. Low 무결성 레이블이 붙은 폴더에 압축을 풀면 그 안의 exe가 이렇게 실행된다.
    private boolean checkWritableEnvironment() {
        try {
            Files.deleteIfExists(Files.createTempFile("knou-auto-player-", ".tmp"));
            return true;
        } catch (IOException | SecurityException e) {
            String appPath = System.getProperty("jpackage.app-path", System.getProperty("user.dir"));
            log.error("임시 폴더에 쓸 수 없어 브라우저와 자동 로그인을 사용할 수 없습니다. ("
                    + e.getClass().getSimpleName() + ": " + e.getMessage() + ")");
            log.error("앱이 낮은 권한으로 실행되었을 수 있습니다. 앱 폴더를 다른 위치(예: 문서 폴더)에 새로 압축 풀어 실행하세요.");
            SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(this,
                    "임시 폴더에 쓸 수 없어 브라우저와 자동 로그인을 사용할 수 없습니다.\n"
                            + "앱이 낮은 권한으로 실행되었을 수 있습니다.\n"
                            + "앱 폴더를 다른 위치(예: 문서 폴더)에 새로 압축 풀어 실행하세요.\n\n"
                            + "현재 위치: " + appPath,
                    APP_NAME, JOptionPane.WARNING_MESSAGE));
            return false;
        }
    }

    // ---------------------------------------------------------------- 로그 복사·저장

    private void copyLog() {
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(log.getText()), null);
        log.info("기록을 복사했습니다.");
    }

    private void saveLog() {
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("기록 저장");
        chooser.setSelectedFile(new java.io.File("knou-auto-player-" + stamp + ".log"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        Path target = chooser.getSelectedFile().toPath();
        try {
            Files.writeString(target, log.getText(), StandardCharsets.UTF_8);
            log.info("기록을 저장했습니다: " + target);
        } catch (IOException e) {
            log.error("기록을 저장하지 못했습니다: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 수강 방식

    private List<JCheckBox> options() {
        return List.of(headlessCheckBox, muteAudioCheckBox, overLimitCheckBox, skipLecturePopupCheckBox);
    }

    private AutoLoginStore.Options selectedOptions() {
        return new AutoLoginStore.Options(headlessCheckBox.isSelected(), muteAudioCheckBox.isSelected(),
                overLimitCheckBox.isSelected(), skipLecturePopupCheckBox.isSelected(), selectedSpeed());
    }

    private PlaybackSpeed selectedSpeed() {
        return PlaybackSpeed.values()[speedChoice.getSelectedIndex()];
    }

    // 전에 바꾼 값이 있으면 그 값으로, 없으면 지금 화면의 처음 값 그대로
    private void loadOptions() {
        AutoLoginStore.Options saved = autoLoginStore.loadOptions(selectedOptions());
        loadingOptions = true;
        headlessCheckBox.setSelected(saved.headless());
        muteAudioCheckBox.setSelected(saved.muteAudio());
        overLimitCheckBox.setSelected(saved.overLimit());
        skipLecturePopupCheckBox.setSelected(saved.skipLecturePopup());
        speedChoice.setSelectedIndex(saved.speed().ordinal());
        loadingOptions = false;
    }

    private void saveOptions() {
        try {
            autoLoginStore.saveOptions(selectedOptions());
        } catch (Exception e) {
            log.error("수강 방식을 저장하지 못했습니다: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 자동 로그인

    // 저장된 자동 로그인 정보가 있으면 입력란을 채우고 바로 시작
    private void loadAutoLogin() {
        Optional<String> saved = autoLoginStore.loadUserId();
        if (saved.isEmpty()) {
            return;
        }

        String userId = saved.get();
        userIdField.setText(userId);
        autoLoginCheckBox.setSelected(true);

        try {
            passwordField.setText(autoLoginStore.loadPassword(userId));
        } catch (Exception e) {
            log.error("저장된 비밀번호를 불러오지 못했습니다: " + e.getMessage());
            return;
        }

        log.info("저장된 정보로 자동 시작합니다.");
        startedByAutoLogin = true;
        SwingUtilities.invokeLater(() -> {
            if (startButton.isEnabled()) {
                startButton.doClick();
            }
        });
    }

    // 저장된 로그인 정보가 틀린 경우: 다음 실행에서 같은 실패를 반복하지 않도록 자동 로그인 해제
    private void disableAutoLoginAfterFailure() {
        autoLoginCheckBox.setSelected(false);
        try {
            autoLoginStore.clear();
            log.warn("저장된 로그인 정보가 맞지 않아 자동 로그인을 해제했습니다.");
        } catch (Exception e) {
            log.error("자동 로그인 정보를 지우지 못했습니다: " + e.getMessage());
        }
    }

    private void saveSelectedLectures(List<String> titles) {
        try {
            autoLoginStore.saveSelectedLectures(titles);
        } catch (Exception e) {
            log.error("과목 선택을 저장하지 못했습니다: " + e.getMessage());
        }
    }

    private void saveAutoLogin(String userId, String password) {
        if (!autoLoginCheckBox.isSelected()) {
            return;
        }
        try {
            autoLoginStore.save(userId, password);
            log.info("자동 로그인 정보를 저장했습니다.");
        } catch (Exception e) {
            log.error("자동 로그인 정보를 저장하지 못했습니다: " + e.getMessage());
        }
    }

    // ---------------------------------------------------------------- 룩앤필

    /** 밝은 테마를 적용하고, 실패하면 시스템 룩앤필로 폴백. 어떤 창이든 만들기 전에 호출. */
    public static void setupLookAndFeel() {
        if (Theme.isMac()) {
            System.setProperty("apple.laf.useScreenMenuBar", "true");
            System.setProperty("apple.awt.application.name", APP_NAME);
            // 화면이 밝은 색 하나뿐이므로 제목 표시줄도 밝게 고정
            System.setProperty("apple.awt.application.appearance", "NSAppearanceNameAqua");
        }
        try {
            if (Theme.install()) {
                return;
            }
        } catch (Throwable e) {
            System.err.println("테마 적용 실패: " + e.getMessage());
        }
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception e) {
            System.err.println("시스템 룩앤필 적용 실패: " + e.getMessage());
        }
    }

    public static void main(String[] args) {
        setupLookAndFeel();
        SwingUtilities.invokeLater(() -> new GUI().setVisible(true));
    }
}
