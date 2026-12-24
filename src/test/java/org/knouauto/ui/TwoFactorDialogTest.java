package org.knouauto.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.knouauto.login.TwoFactorPrompt.Action;
import org.knouauto.login.TwoFactorPrompt.Cancel;
import org.knouauto.login.TwoFactorPrompt.Method;
import org.knouauto.login.TwoFactorPrompt.SendEmail;
import org.knouauto.login.TwoFactorPrompt.Submit;

import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextArea;
import java.awt.event.WindowEvent;
import java.util.Queue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.button;
import static org.knouauto.ui.UiTestSupport.field;
import static org.knouauto.ui.UiTestSupport.onEdt;
import static org.knouauto.ui.UiTestSupport.text;

/** 추가 인증 창의 동작: 무엇을 누를 수 있고, 누르면 무엇이 넘어가는지. (창은 띄우지 않는다) */
class TwoFactorDialogTest {

    private TwoFactorDialog prompt;
    private JDialog dialog;

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
    }

    @BeforeEach
    void build() throws Exception {
        prompt = new TwoFactorDialog(() -> null);
        onEdt(() -> dialog = prompt.build(null, "tester01", "te****@example.com"));
    }

    @AfterEach
    void close() throws Exception {
        prompt.close();
        onEdt(() -> {
        });
    }

    @Test
    void codeFieldAppearsAfterSending() throws Exception {
        onEdt(() -> {
            assertFalse(row("codeRow").isVisible(), "번호를 받기 전에는 할 일 하나만 보인다");
            assertFalse(button(prompt, "sendButton").isVisible());
            assertEquals("인증번호 받기", button(prompt, "confirmButton").getText());

            button(prompt, "confirmButton").doClick(0);
            assertEquals("보내는 중", button(prompt, "confirmButton").getText());
            assertFalse(button(prompt, "confirmButton").isEnabled(), "보내는 중에는 다시 누를 수 없다");
        });
        assertEquals(new SendEmail(), prompt.awaitAction());

        prompt.emailSent("등록된 이메일로 인증번호가 발송되었습니다.", 175);
        onEdt(() -> {
            assertTrue(row("codeRow").isVisible());
            assertTrue(button(prompt, "sendButton").isVisible(), "다시 받을 수 있다");
            assertEquals("인증하기", button(prompt, "confirmButton").getText());
            assertFalse(button(prompt, "confirmButton").isEnabled(), "번호를 넣기 전");
            assertTrue(timer().isVisible(), "남은 시간이 인증번호 칸에 보인다");
            assertTrue(timer().getText().startsWith("2:5"), timer().getText());

            text(prompt, "codeField").setText("135790");
            button(prompt, "confirmButton").doClick(0);
            assertEquals("확인하는 중", button(prompt, "confirmButton").getText());
            assertFalse(button(prompt, "confirmButton").isEnabled(), "확인하는 중");
            assertFalse(text(prompt, "codeField").isEnabled(), "확인하는 중");
        });
        assertEquals(new Submit(Method.EMAIL, "135790"), prompt.awaitAction());
        assertTrue(pending().isEmpty());
    }

    @Test
    void codeCanBeSentAgain() throws Exception {
        sendCode(175);
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        assertEquals(new SendEmail(), prompt.awaitAction());
        onEdt(() -> assertTrue(row("codeRow").isVisible(), "다시 보내는 동안 칸이 사라졌다 나타나지 않는다"));
    }

    @Test
    void appCodeNeedsNoSending() throws Exception {
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            assertFalse(row("emailRow").isVisible());
            assertTrue(row("codeRow").isVisible());
            text(prompt, "codeField").setText("  246 802\n");
            assertTrue(button(prompt, "confirmButton").isEnabled());
            button(prompt, "confirmButton").doClick(0);
        });
        assertEquals(new Submit(Method.APP, "246802"), prompt.awaitAction(), "섞여 들어온 빈칸은 뺀다");
    }

    @Test
    void enterPressesTheNextStep() throws Exception {
        onEdt(() -> assertEquals(button(prompt, "confirmButton"), dialog.getRootPane().getDefaultButton()));
        sendCode(175);
        onEdt(() -> {
            assertEquals(button(prompt, "confirmButton"), dialog.getRootPane().getDefaultButton());
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            assertEquals("인증하기", button(prompt, "confirmButton").getText());
            assertFalse(timer().isVisible(), "앱 인증에는 남은 시간이 없다");
        });
    }

    @Test
    void failureShowsReasonAndAllowsRetry() throws Exception {
        sendCode(175);
        onEdt(() -> {
            text(prompt, "codeField").setText("000000");
            button(prompt, "confirmButton").doClick(0);
        });
        prompt.awaitAction();

        prompt.codeRejected("인증 실패: 인증번호가 일치하지 않습니다.");
        onEdt(() -> {
            assertTrue(row("errorRow").getHeight() > 0, "창이 늘어나 까닭이 실제로 보인다");
            assertEquals("인증번호가 일치하지 않습니다.", error(), "까닭만 보인다");
            assertTrue(text(prompt, "codeField").isEnabled());
            assertTrue(button(prompt, "confirmButton").isEnabled(), "보낸 번호가 살아 있으므로 다시 확인할 수 있다");

            text(prompt, "codeField").setText("135790");
            button(prompt, "confirmButton").doClick(0);
            assertFalse(row("errorRow").isVisible(), "다시 확인하는 동안 지난 실패는 사라진다");
        });
        assertEquals(new Submit(Method.EMAIL, "135790"), prompt.awaitAction());
    }

    // 응답이 없었을 뿐이면 번호가 틀린 것처럼 표시하지 않는다
    @Test
    void onlyRejectedCodeIsMarkedWrong() throws Exception {
        sendCode(175);
        onEdt(() -> {
            text(prompt, "codeField").setText("135790");
            button(prompt, "confirmButton").doClick(0);
        });
        prompt.awaitAction();
        prompt.failed("인증 확인 응답이 없습니다. 다시 시도해 주세요.");
        onEdt(() -> {
            assertTrue(row("errorRow").getHeight() > 0);
            assertFalse(markedWrong());
            assertEquals("135790", text(prompt, "codeField").getText(), "그대로 다시 시도할 수 있다");
            button(prompt, "confirmButton").doClick(0);
        });
        prompt.awaitAction();
        prompt.codeRejected("인증 실패: 인증번호가 일치하지 않습니다.");
        onEdt(() -> assertTrue(markedWrong()));
    }

    // 새 번호를 받거나 방법을 바꾸면 전에 넣은 번호는 쓸 수 없다
    @Test
    void oldCodeIsClearedWhenItNoLongerApplies() throws Exception {
        sendCode(175);
        onEdt(() -> {
            text(prompt, "codeField").setText("111111");
            button(prompt, "sendButton").doClick(0);
        });
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 175);
        onEdt(() -> {
            assertEquals("", text(prompt, "codeField").getText());
            assertFalse(button(prompt, "confirmButton").isEnabled());
            text(prompt, "codeField").setText("222222");
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            assertEquals("", text(prompt, "codeField").getText());
        });
    }

    private boolean markedWrong() throws Exception {
        return String.valueOf(text(prompt, "codeField").getClientProperty("FlatLaf.style")).contains(Theme.hex(Theme.BAD));
    }

    @Test
    void failedSendingLetsUserSendAgain() throws Exception {
        onEdt(() -> button(prompt, "confirmButton").doClick(0));
        prompt.awaitAction();

        prompt.failed("인증번호 전송 실패: 메일을 보낼 수 없습니다.");
        onEdt(() -> {
            assertTrue(row("errorRow").getHeight() > 0, "창이 늘어나 까닭이 실제로 보인다");
            assertEquals("메일을 보낼 수 없습니다.", error());
            assertFalse(row("codeRow").isVisible(), "보낸 번호가 없다");
            assertEquals("인증번호 받기", button(prompt, "confirmButton").getText());
            assertTrue(button(prompt, "confirmButton").isEnabled());
        });
    }

    @Test
    void usingAppCodeDropsEmailCode() throws Exception {
        sendCode(175);
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            text(prompt, "codeField").setText("111111");
            button(prompt, "confirmButton").doClick(0);
        });
        assertEquals(new Submit(Method.APP, "111111"), prompt.awaitAction());

        // 사이트는 인증 방법을 바꾸면 이메일로 보낸 번호를 버린다: 이메일로 돌아오면 다시 받아야 한다
        prompt.codeRejected("인증 실패: 인증번호가 일치하지 않습니다.");
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(0);
            assertEquals("인증번호 다시 받기", button(prompt, "confirmButton").getText());
            assertTrue(button(prompt, "confirmButton").isEnabled());
        });
    }

    @Test
    void expiredCodeMustBeSentAgain() throws Exception {
        sendCode(1);
        onEdt(() -> {
            text(prompt, "codeField").setText("135790");
            assertTrue(button(prompt, "confirmButton").isEnabled());
        });

        Thread.sleep(2200);
        onEdt(() -> {
            assertEquals("인증번호 다시 받기", button(prompt, "confirmButton").getText(), "시간이 지난 번호로는 인증할 수 없다");
            assertFalse(text(prompt, "codeField").isEnabled());
            assertTrue(error().contains("지났습니다"), error());
            assertFalse(timer().isVisible());
        });
    }

    @Test
    void unknownRemainingTimeShowsNoCountdown() throws Exception {
        sendCode(0);
        onEdt(() -> {
            assertFalse(timer().isVisible(), "모르는 시간은 보이지 않는다");
            text(prompt, "codeField").setText("135790");
            assertTrue(button(prompt, "confirmButton").isEnabled());
        });
    }

    @Test
    void cancelIsPassedOnceAndLocksTheDialog() throws Exception {
        onEdt(() -> {
            button(prompt, "cancelButton").doClick(0);
            // 창 닫기 버튼을 또 눌러도 한 번만 넘어간다
            dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING));
            assertFalse(button(prompt, "cancelButton").isEnabled());
            assertFalse(button(prompt, "sendButton").isEnabled());
            assertFalse(button(prompt, "confirmButton").isEnabled());
        });
        assertEquals(new Cancel(), prompt.awaitAction());
        assertTrue(pending().isEmpty());
    }

    @Test
    void closingTheWindowCancels() throws Exception {
        onEdt(() -> dialog.dispatchEvent(new WindowEvent(dialog, WindowEvent.WINDOW_CLOSING)));
        assertEquals(new Cancel(), prompt.awaitAction());
    }

    @Test
    void closeDisposesDialogAndIgnoresLateResults() throws Exception {
        prompt.close();
        prompt.failed("늦게 도착한 결과");
        prompt.emailSent("늦게 도착한 결과", 100);
        onEdt(() -> {
            assertNull(field(prompt, "dialog"));
            assertFalse(dialog.isDisplayable());
        });
    }

    // 이메일로 번호를 받은 상태로 만든다
    private void sendCode(int secondsLeft) throws Exception {
        onEdt(() -> button(prompt, "confirmButton").doClick(0));
        assertEquals(new SendEmail(), prompt.awaitAction());
        prompt.emailSent("발송되었습니다.", secondsLeft);
        onEdt(() -> {
        });
    }

    private JPanel row(String name) throws Exception {
        return (JPanel) field(prompt, name);
    }

    private String error() throws Exception {
        return ((JTextArea) field(prompt, "errorText")).getText();
    }

    private JLabel timer() throws Exception {
        return (JLabel) field(prompt, "timerLabel");
    }

    @SuppressWarnings("unchecked")
    private Queue<Action> pending() throws Exception {
        return (Queue<Action>) field(prompt, "actions");
    }
}
