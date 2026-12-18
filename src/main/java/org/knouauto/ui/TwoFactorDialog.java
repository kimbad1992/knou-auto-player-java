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
import java.awt.Color;
import java.awt.Component;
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
 * 버튼을 누르면 할 일을 작업 스레드로 넘기고 결과를 기다린다. (브라우저는 작업 스레드만 다룬다)
 * 화면에 관한 것은 모두 EDT에서 처리한다.
 */
public final class TwoFactorDialog implements TwoFactorPrompt {

    private static final int CONTENT_WIDTH = 380;
    private static final int MARGIN = 22;

    private static final String HINT_EMAIL = "'인증번호 받기'를 누르면 등록된 이메일로 번호를 보냅니다.";
    private static final String HINT_APP = "방송대 통합인증 앱에 표시된 인증번호를 입력하세요.";
    private static final String HINT_SENT = "이메일로 인증번호를 보냈습니다. 받은 번호를 입력해 주세요.";
    /** 남은 시간이 이보다 적으면 빨갛게 보인다 */
    private static final int HURRY_SECONDS = 30;

    private final Supplier<Window> owner;
    private final BlockingQueue<Action> actions = new LinkedBlockingQueue<>();

    // 아래는 EDT에서만 다룬다
    private JDialog dialog;
    private SegmentedControl methodChoice;
    private Card card;
    private JPanel emailRow;
    private JButton sendButton;
    private JTextField codeField;
    /** 인증번호 칸 안 오른쪽에 보이는 남은 시간 */
    private JLabel timerLabel;
    private WrapText statusText;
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
            startCountdown(secondsLeft);
            refresh();
            codeField.requestFocusInWindow();
        });
    }

    @Override
    public void failed(String message) {
        SwingUtilities.invokeLater(() -> {
            if (dialog == null || cancelling) {
                return;
            }
            busy = false;
            refresh();
            showStatus(message == null || message.isBlank() ? "요청을 처리하지 못했습니다." : message, Theme.BAD);
            codeField.requestFocusInWindow();
            codeField.selectAll();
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

        JLabel title = Theme.title("추가 인증", 20f);
        String account = userId == null || userId.isBlank() ? "" : userId.strip() + " 계정으로 ";
        WrapText intro = new WrapText(account + "로그인하려면 본인 확인이 필요합니다.\n"
                + "한 번 인증하면 이 프로그램에서는 6개월 동안 다시 묻지 않습니다.", width, Theme.MUTED);

        methodChoice = new SegmentedControl("이메일", "통합인증 앱");
        methodChoice.addChangeListener(this::onMethodChanged);

        JLabel email = new JLabel(maskedEmail == null || maskedEmail.isBlank() ? "등록된 이메일" : maskedEmail.strip());
        email.setForeground(Theme.MUTED);
        sendButton = new JButton("인증번호 받기");
        sendButton.setMargin(new Insets(4, 12, 4, 12));
        sendButton.addActionListener(e -> send());
        emailRow = Card.fieldRow("이메일", trailing(email, sendButton));

        codeField = new JTextField();
        Theme.styleField(codeField);
        codeField.setFont(Theme.font(15f));
        codeField.putClientProperty("JTextField.placeholderText", "받은 번호 입력");
        timerLabel = new JLabel();
        timerLabel.setFont(Theme.semibold(12.5f));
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
        card.addRow(emailRow);
        card.addRow(Card.fieldRow("인증번호", codeField));

        statusText = new WrapText(HINT_EMAIL, width, Theme.MUTED);

        confirmButton = new JButton("확인");
        confirmButton.addActionListener(e -> submit());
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
        content.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(18), margin, UIScale.scale(18), margin));
        addStacked(content, title, 6);
        addStacked(content, intro, 16);
        addStacked(content, methodChoice, 12);
        addStacked(content, card, 10);
        addStacked(content, statusText, 16);
        addStacked(content, buttons, 0);

        dialog.setContentPane(content);
        dialog.getRootPane().registerKeyboardAction(e -> cancel(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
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

    private void onMethodChanged() {
        refresh();
        showHint();
        dialog.pack();
        codeField.requestFocusInWindow();
    }

    private void send() {
        if (busy) {
            return;
        }
        busy = true;
        codeSent = false;
        stopCountdown();
        refresh();
        showStatus("인증번호를 보내는 중…", Theme.MUTED);
        actions.add(new SendEmail());
    }

    private void submit() {
        // 붙여 넣은 번호에 섞인 빈칸과 줄바꿈은 뺀다
        String code = codeField.getText().replaceAll("\\s+", "");
        if (busy || code.isEmpty() || (method() == Method.EMAIL && !codeSent)) {
            return;
        }
        Method chosen = method();
        busy = true;
        if (chosen == Method.APP) {
            // 앱 번호로 확인하면 사이트가 이메일로 보낸 번호를 버린다
            codeSent = false;
            stopCountdown();
        }
        refresh();
        showStatus("확인하는 중…", Theme.MUTED);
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
        showStatus("취소하는 중…", Theme.MUTED);
        actions.clear();
        actions.add(new Cancel());
    }

    // 지금 상태에 맞게 누를 수 있는 것을 정한다
    private void refresh() {
        boolean emailMethod = method() == Method.EMAIL;
        card.setRowVisible(emailRow, emailMethod);
        methodChoice.setEnabled(!busy);
        sendButton.setEnabled(!busy);
        sendButton.setText(sentBefore ? "다시 받기" : "인증번호 받기");
        codeField.setEnabled(!busy);
        boolean ready = !codeField.getText().isBlank() && (!emailMethod || codeSent);
        confirmButton.setEnabled(!busy && ready);
        cancelButton.setEnabled(!cancelling);
        // 지금 누를 버튼이 검정으로 보이고 Enter로 눌린다: 번호를 받기 전에는 '인증번호 받기', 그 뒤로는 '확인'
        JButton next = emailMethod && !codeSent ? sendButton : confirmButton;
        if (dialog.getRootPane().getDefaultButton() != next) {
            dialog.getRootPane().setDefaultButton(next);
        }
        showTimer();
    }

    private void showHint() {
        if (method() == Method.APP) {
            showStatus(HINT_APP, Theme.MUTED);
        } else if (codeSent) {
            showStatus(HINT_SENT, Theme.INK_2);
        } else {
            showStatus(HINT_EMAIL, Theme.MUTED);
        }
    }

    private void showStatus(String text, Color color) {
        int before = statusText.getPreferredSize().height;
        statusText.setForeground(color);
        statusText.setText(text);
        // 글이 길어져 줄이 늘면 창 높이를 맞춘다
        if (statusText.getPreferredSize().height != before) {
            dialog.pack();
        }
    }

    // ---------------------------------------------------------------- 남은 시간

    private void startCountdown(int secondsLeft) {
        stopCountdown();
        showStatus(HINT_SENT, Theme.INK_2);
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
                    showStatus("인증 시간이 지났습니다. 인증번호를 다시 받아 주세요.", Theme.BAD);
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
