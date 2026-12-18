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
    void emailCodeCanBeConfirmedOnlyAfterSending() throws Exception {
        onEdt(() -> {
            assertFalse(button(prompt, "confirmButton").isEnabled(), "번호를 넣기 전");
            text(prompt, "codeField").setText("135790");
            assertFalse(button(prompt, "confirmButton").isEnabled(), "이메일을 보내기 전");
            assertEquals("인증번호 받기", button(prompt, "sendButton").getText());

            button(prompt, "sendButton").doClick(0);
            assertFalse(button(prompt, "sendButton").isEnabled(), "보내는 중에는 다시 누를 수 없다");
        });
        assertEquals(new SendEmail(), prompt.awaitAction());

        prompt.emailSent("등록된 이메일로 인증번호가 발송되었습니다.", 175);
        onEdt(() -> {
            assertTrue(button(prompt, "confirmButton").isEnabled());
            assertEquals("다시 받기", button(prompt, "sendButton").getText());
            assertTrue(status().contains("보냈습니다"), status());
            assertTrue(timer().isVisible(), "남은 시간이 인증번호 칸에 보인다");
            assertTrue(timer().getText().startsWith("2:5"), timer().getText());

            button(prompt, "confirmButton").doClick(0);
            assertFalse(button(prompt, "confirmButton").isEnabled(), "확인하는 중");
            assertFalse(text(prompt, "codeField").isEnabled(), "확인하는 중");
        });
        assertEquals(new Submit(Method.EMAIL, "135790"), prompt.awaitAction());
        assertTrue(pending().isEmpty());
    }

    @Test
    void appCodeNeedsNoSending() throws Exception {
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            assertTrue(status().contains("통합인증 앱"), status());
            text(prompt, "codeField").setText("  246 802\n");
            assertTrue(button(prompt, "confirmButton").isEnabled());
            button(prompt, "confirmButton").doClick(0);
        });
        assertEquals(new Submit(Method.APP, "246802"), prompt.awaitAction(), "섞여 들어온 빈칸은 뺀다");
    }

    @Test
    void enterPressesTheNextStep() throws Exception {
        onEdt(() -> {
            assertEquals(button(prompt, "sendButton"), dialog.getRootPane().getDefaultButton(), "번호를 받기 전");
            button(prompt, "sendButton").doClick(0);
        });
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 175);
        onEdt(() -> {
            assertEquals(button(prompt, "confirmButton"), dialog.getRootPane().getDefaultButton(), "번호를 받은 뒤");
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            assertEquals(button(prompt, "confirmButton"), dialog.getRootPane().getDefaultButton(), "앱 인증");
            assertFalse(timer().isVisible(), "앱 인증에는 남은 시간이 없다");
        });
    }

    @Test
    void failureShowsReasonAndAllowsRetry() throws Exception {
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 175);
        onEdt(() -> {
            text(prompt, "codeField").setText("000000");
            button(prompt, "confirmButton").doClick(0);
        });
        prompt.awaitAction();

        prompt.failed("인증 실패: 인증번호가 일치하지 않습니다.");
        onEdt(() -> {
            assertEquals("인증 실패: 인증번호가 일치하지 않습니다.", status());
            assertTrue(text(prompt, "codeField").isEnabled());
            assertTrue(button(prompt, "confirmButton").isEnabled(), "보낸 번호가 살아 있으므로 다시 확인할 수 있다");

            text(prompt, "codeField").setText("135790");
            button(prompt, "confirmButton").doClick(0);
        });
        assertEquals(new Submit(Method.EMAIL, "135790"), prompt.awaitAction());
    }

    @Test
    void failedSendingLetsUserSendAgain() throws Exception {
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        prompt.awaitAction();

        prompt.failed("인증번호 전송 실패: 메일을 보낼 수 없습니다.");
        onEdt(() -> {
            assertTrue(button(prompt, "sendButton").isEnabled());
            text(prompt, "codeField").setText("135790");
            assertFalse(button(prompt, "confirmButton").isEnabled(), "보낸 번호가 없다");
        });
    }

    @Test
    void usingAppCodeDropsEmailCode() throws Exception {
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 175);
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(1);
            text(prompt, "codeField").setText("111111");
            button(prompt, "confirmButton").doClick(0);
        });
        assertEquals(new Submit(Method.APP, "111111"), prompt.awaitAction());

        // 사이트는 인증 방법을 바꾸면 이메일로 보낸 번호를 버린다: 이메일로 돌아오면 다시 받아야 한다
        prompt.failed("인증 실패: 인증번호가 일치하지 않습니다.");
        onEdt(() -> {
            ((SegmentedControl) field(prompt, "methodChoice")).setSelectedIndex(0);
            assertFalse(button(prompt, "confirmButton").isEnabled());
            assertTrue(button(prompt, "sendButton").isEnabled());
        });
    }

    @Test
    void expiredCodeMustBeSentAgain() throws Exception {
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 1);
        onEdt(() -> {
            text(prompt, "codeField").setText("135790");
            assertTrue(button(prompt, "confirmButton").isEnabled());
        });

        Thread.sleep(2200);
        onEdt(() -> {
            assertFalse(button(prompt, "confirmButton").isEnabled(), "시간이 지난 번호로는 확인할 수 없다");
            assertTrue(status().contains("지났습니다"), status());
            assertFalse(timer().isVisible());
            assertEquals(button(prompt, "sendButton"), dialog.getRootPane().getDefaultButton(), "다시 받아야 한다");
        });
    }

    @Test
    void unknownRemainingTimeShowsNoCountdown() throws Exception {
        onEdt(() -> button(prompt, "sendButton").doClick(0));
        prompt.awaitAction();
        prompt.emailSent("발송되었습니다.", 0);
        onEdt(() -> {
            assertFalse(timer().isVisible(), "모르는 시간은 보이지 않는다");
            assertTrue(status().contains("보냈습니다"), status());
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

    private String status() throws Exception {
        return ((JTextArea) field(prompt, "statusText")).getText();
    }

    private JLabel timer() throws Exception {
        return (JLabel) field(prompt, "timerLabel");
    }

    @SuppressWarnings("unchecked")
    private Queue<Action> pending() throws Exception {
        return (Queue<Action>) field(prompt, "actions");
    }
}
