package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;
import org.knouauto.login.TwoFactorPrompt;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Dialog;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.function.Supplier;

/**
 * 추가 인증 번호를 입력받는 창.
 * <p>
 * 지금 할 일 하나만 보여 준다: 이메일이면 번호를 받은 뒤에 인증번호 칸이 나오고, 검정 버튼이 그때마다 할 일을 맡는다.
 * 버튼을 누르면 할 일을 작업 스레드로 넘기고 결과를 기다린다. (브라우저는 작업 스레드만 다룬다)
 * 화면에 관한 것은 모두 EDT에서 처리한다.
 */
public final class TwoFactorDialog implements TwoFactorPrompt {

    private static final int CONTENT_WIDTH = 380;
    private static final int MARGIN = 22;

    private static final String INTRO = "한 번 인증하면 6개월 동안 다시 묻지 않습니다.";
    private static final String EXPIRED = "인증 시간이 지났습니다. 인증번호를 다시 받아 주세요.";
    private static final String UNKNOWN_FAILURE = "요청을 처리하지 못했습니다. 다시 시도해 주세요.";
    /** 남은 시간이 이보다 적으면 빨갛게 보인다 */
    private static final int HURRY_SECONDS = 30;

    private final Supplier<Window> owner;
    private final BlockingQueue<Action> actions = new LinkedBlockingQueue<>();

    // 아래는 EDT에서만 다룬다
    private JDialog dialog;
    private SegmentedControl methodChoice;
    private Card card;
    private JPanel emailRow;
    private JPanel codeRow;
    private JPanel errorRow;
    /** 번호를 이미 보낸 뒤의 '다시 받기' */
    private JButton sendButton;
    private JTextField codeField;
    /** 인증번호 칸 안 오른쪽에 보이는 남은 시간 */
    private JLabel timerLabel;
    private WrapText errorText;
    /** 지금 할 일: 인증번호 받기 또는 인증하기 */
    private JButton confirmButton;
    private JButton cancelButton;
    private Timer countdown;

    /** 요청을 넘기고 결과를 기다리는 중 */
    private boolean busy;
    private boolean cancelling;
    /** 이메일로 보낸 인증번호가 아직 유효함 */
    private boolean codeSent;
    private boolean sentBefore;
    private long expiresAtNanos;

    /** @param owner 창을 띄울 때의 부모 창을 알려 준다. (없으면 null) */
    public TwoFactorDialog(Supplier<Window> owner) {
        this.owner = owner;
    }

    // ---------------------------------------------------------------- 작업 스레드에서 호출

    @Override
    public void open(String userId, String maskedEmail) {
        actions.clear();
        SwingUtilities.invokeLater(() -> {
            JDialog built = build(owner.get(), userId, maskedEmail);
            built.setLocationRelativeTo(built.getOwner());
            // 모달: 닫힐 때까지 여기서 기다리지만, 그동안에도 화면 이벤트는 계속 처리된다
            built.setVisible(true);
        });
    }

    @Override
    public Action awaitAction() throws InterruptedException {
        return actions.take();
    }

    @Override
    public void emailSent(String message, int secondsLeft) {
        SwingUtilities.invokeLater(() -> {
            if (dialog == null || cancelling) {
                return;
            }
            busy = false;
            codeSent = true;
            sentBefore = true;
            // 새 번호를 보내면 전에 받은 번호는 쓸 수 없다
            codeField.setText("");
            startCountdown(secondsLeft);
            refresh();
            codeField.requestFocusInWindow();
        });
    }

    @Override
    public void codeRejected(String message) {
        showFailure(message, true);
    }

    @Override
    public void failed(String message) {
        showFailure(message, false);
    }

    private void showFailure(String message, boolean wrongCode) {
        SwingUtilities.invokeLater(() -> {
            if (dialog == null || cancelling) {
                return;
            }
            busy = false;
            refresh();
            showError(message == null || message.isBlank() ? UNKNOWN_FAILURE : withoutPrefix(message), wrongCode);
            if (codeField.isEnabled()) {
                codeField.requestFocusInWindow();
                codeField.selectAll();
            }
        });
    }

    @Override
    public void close() {
        SwingUtilities.invokeLater(() -> {
            stopCountdown();
            if (dialog != null) {
                dialog.dispose();
                dialog = null;
            }
        });
    }

    // ---------------------------------------------------------------- 화면 (EDT)

    /** 창을 만들기만 하고 띄우지는 않는다. */
    JDialog build(Window parent, String userId, String maskedEmail) {
        dialog = new JDialog(parent, "추가 인증", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DO_NOTHING_ON_CLOSE);
        dialog.setResizable(false);
        Theme.styleWindow(dialog, dialog.getRootPane());
        dialog.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                cancel();
            }
        });

        int width = UIScale.scale(CONTENT_WIDTH);

        JLabel title = Theme.title("추가 인증", Theme.SIZE_TITLE);
        JLabel intro = Theme.muted(INTRO);

        methodChoice = new SegmentedControl("이메일", "통합인증 앱");
        methodChoice.addChangeListener(this::onMethodChanged);

        JLabel email = new JLabel(maskedEmail == null || maskedEmail.isBlank() ? "등록된 이메일" : maskedEmail.strip());
        email.setForeground(Theme.MUTED);
        sendButton = Theme.textButton("다시 받기");
        sendButton.addActionListener(e -> send());
        emailRow = Card.fieldRow("받는 곳", trailing(email, sendButton));

        codeField = new JTextField();
        Theme.styleField(codeField);
        timerLabel = new JLabel();
        timerLabel.setFont(Theme.semibold(Theme.SIZE_SMALL));
        timerLabel.setBorder(BorderFactory.createEmptyBorder(0, UIScale.scale(6), 0, UIScale.scale(10)));
        timerLabel.setVisible(false);
        codeField.putClientProperty("JTextField.trailingComponent", timerLabel);
        codeField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                refresh();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                refresh();
            }
        });

        card = new Card();
        codeRow = Card.fieldRow("인증번호", codeField);
        errorText = new WrapText("", Card.noteWidth(width), Theme.BAD);
        errorRow = Card.noteRow(errorText);
        errorRow.setVisible(false);
        card.addRow(emailRow);
        card.addRow(codeRow);
        card.addRow(errorRow);

        confirmButton = new JButton();
        confirmButton.addActionListener(e -> {
            if (needsCode()) {
                send();
            } else {
                submit();
            }
        });
        Theme.fadeWhenDisabled(confirmButton, true);
        cancelButton = new JButton("취소");
        cancelButton.addActionListener(e -> cancel());
        // 창 너비를 반씩 나눠 쓴다. 끝내는 버튼이 오른쪽
        JPanel buttons = new JPanel(new GridLayout(1, 2, UIScale.scale(8), 0));
        buttons.setOpaque(false);
        for (JButton button : new JButton[]{cancelButton, confirmButton}) {
            button.setMargin(new Insets(11, 16, 11, 16));
            buttons.add(button);
        }

        JPanel content = new JPanel();
        content.setLayout(new BoxLayout(content, BoxLayout.Y_AXIS));
        int margin = UIScale.scale(MARGIN);
        content.setBorder(BorderFactory.createEmptyBorder(
                Theme.titleBarHeight() + UIScale.scale(18), margin, UIScale.scale(18), margin));
        // 단계마다 내용이 달라져도 창 너비는 그대로
        addStacked(content, (JComponent) Box.createHorizontalStrut(width), 0);
        addStacked(content, title, 4);
        addStacked(content, intro, 16);
        addStacked(content, methodChoice, 12);
        addStacked(content, card, 16);
        addStacked(content, buttons, 0);

        dialog.setContentPane(content);
        dialog.getRootPane().registerKeyboardAction(e -> cancel(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.getRootPane().setDefaultButton(confirmButton);
        refresh();
        dialog.pack();
        return dialog;
    }

    private static void addStacked(JPanel content, JComponent child, int gapBelow) {
        child.setAlignmentX(Component.LEFT_ALIGNMENT);
        content.add(child);
        if (gapBelow > 0) {
            content.add(Box.createVerticalStrut(UIScale.scale(gapBelow)));
        }
    }

    // 왼쪽에 글, 오른쪽 끝에 버튼
    private static JPanel trailing(JComponent text, JComponent button) {
        JPanel panel = new JPanel(new BorderLayout(UIScale.scale(8), 0));
        panel.setOpaque(false);
        panel.add(text, BorderLayout.CENTER);
        panel.add(button, BorderLayout.EAST);
        return panel;
    }

    private Method method() {
        return methodChoice.getSelectedIndex() == 1 ? Method.APP : Method.EMAIL;
    }

    // 인증번호를 받아야 하는지: 이메일로 받은 번호가 없거나 시간이 지났다
    private boolean needsCode() {
        return method() == Method.EMAIL && !codeSent;
    }

    private void onMethodChanged() {
        hideError();
        // 이메일과 앱의 번호는 서로 다르다
        codeField.setText("");
        refresh();
        codeField.requestFocusInWindow();
    }

    private void send() {
        if (busy) {
            return;
        }
        busy = true;
        codeSent = false;
        stopCountdown();
        hideError();
        refresh();
        actions.add(new SendEmail());
    }

    private void submit() {
        // 붙여 넣은 번호에 섞인 빈칸과 줄바꿈은 뺀다
        String code = codeField.getText().replaceAll("\\s+", "");
        if (busy || code.isEmpty() || needsCode()) {
            return;
        }
        Method chosen = method();
        busy = true;
        if (chosen == Method.APP) {
            // 앱 번호로 확인하면 사이트가 이메일로 보낸 번호를 버린다
            codeSent = false;
            stopCountdown();
        }
        hideError();
        refresh();
        actions.add(new Submit(chosen, code));
    }

    private void cancel() {
        if (cancelling) {
            return;
        }
        cancelling = true;
        busy = true;
        stopCountdown();
        refresh();
        actions.clear();
        actions.add(new Cancel());
    }

    // 지금 상태에 맞게 보일 것과 누를 수 있는 것을 정한다
    private void refresh() {
        boolean emailMethod = method() == Method.EMAIL;
        boolean needsCode = needsCode();
        emailRow.setVisible(emailMethod);
        codeRow.setVisible(!emailMethod || sentBefore);
        methodChoice.setEnabled(!busy);
        sendButton.setVisible(emailMethod && codeSent);
        sendButton.setEnabled(!busy);
        codeField.setEnabled(!busy && !needsCode);
        codeField.putClientProperty("JTextField.placeholderText", emailMethod ? "받은 번호" : "앱에 표시된 번호");

        String next = needsCode ? sentBefore ? "인증번호 다시 받기" : "인증번호 받기" : "인증하기";
        boolean waiting = busy && !cancelling;
        confirmButton.setText(!waiting ? next : needsCode ? "보내는 중" : "확인하는 중");
        confirmButton.setEnabled(!busy && (needsCode || !codeField.getText().isBlank()));
        cancelButton.setText(cancelling ? "취소하는 중" : "취소");
        cancelButton.setEnabled(!cancelling);
        showTimer();
        fit();
    }

    // 줄이 늘거나 줄면 창 높이를 맞춘다
    private void fit() {
        // 바로 앞에서 잰 크기를 배치 관리자가 기억하고 있어, 새로 재게 한다
        dialog.getContentPane().invalidate();
        Dimension needed = dialog.getContentPane().getPreferredSize();
        if (needed.height != dialog.getContentPane().getHeight()) {
            dialog.pack();
        }
    }

    /** @param wrongCode 인증번호 칸을 고쳐야 하는지 */
    private void showError(String text, boolean wrongCode) {
        errorText.setText(text);
        errorRow.setVisible(true);
        Theme.styleField(codeField, wrongCode);
        codeField.getAccessibleContext().setAccessibleDescription(text);
        fit();
    }

    private void hideError() {
        errorRow.setVisible(false);
        Theme.styleField(codeField);
        codeField.getAccessibleContext().setAccessibleDescription(null);
    }

    // "인증 실패: 인증번호가 …"에서 앞머리를 뺀다. 무엇이 안 됐는지는 뒤에 나온다
    private static String withoutPrefix(String message) {
        return message.strip().replaceFirst("^[^:.]{1,12} 실패: *", "");
    }

    // ---------------------------------------------------------------- 남은 시간

    private void startCountdown(int secondsLeft) {
        stopCountdown();
        if (secondsLeft <= 0) {
            // 사이트가 남은 시간을 알려 주지 않았다
            expiresAtNanos = 0;
            return;
        }
        expiresAtNanos = System.nanoTime() + secondsLeft * 1_000_000_000L;
        countdown = new Timer(500, e -> onTick());
        countdown.start();
    }

    private void stopCountdown() {
        if (countdown != null) {
            countdown.stop();
            countdown = null;
        }
    }

    private void onTick() {
        if (remainingSeconds() <= 0) {
            stopCountdown();
            codeSent = false;
            if (!busy) {
                refresh();
                if (method() == Method.EMAIL) {
                    showError(EXPIRED, false);
                }
            }
            return;
        }
        showTimer();
    }

    // 보낸 번호가 살아 있는 동안 인증번호 칸 안에 남은 시간을 보인다. (사이트가 알려 주지 않았으면 보이지 않는다)
    private void showTimer() {
        boolean counting = codeSent && expiresAtNanos != 0 && method() == Method.EMAIL;
        if (counting) {
            long seconds = remainingSeconds();
            timerLabel.setText(String.format("%d:%02d", seconds / 60, seconds % 60));
            timerLabel.setForeground(seconds <= HURRY_SECONDS ? Theme.BAD : Theme.MUTED);
        }
        if (timerLabel.isVisible() != counting) {
            timerLabel.setVisible(counting);
            codeField.revalidate();
            codeField.repaint();
        }
    }

    private long remainingSeconds() {
        return Math.max(0, (expiresAtNanos - System.nanoTime() + 999_999_999L) / 1_000_000_000L);
    }
}
