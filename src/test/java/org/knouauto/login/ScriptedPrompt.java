package org.knouauto.login;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** 미리 정한 순서대로 답하는 추가 인증 창. 받은 알림을 기록한다. */
final class ScriptedPrompt implements TwoFactorPrompt {

    private final Deque<Action> script = new ArrayDeque<>();

    final List<String> sentMessages = new ArrayList<>();
    final List<Integer> sentSecondsLeft = new ArrayList<>();
    final List<String> failures = new ArrayList<>();
    String openedUserId;
    String openedEmail;
    int opened;
    int closed;
    /** 그중 인증번호가 틀려서 실패한 수 */
    int rejections;
    /** true면 인증번호를 기다리는 동안 중지 버튼이 눌린 것처럼 동작 */
    boolean interruptOnAwait;

    ScriptedPrompt(Action... actions) {
        script.addAll(List.of(actions));
    }

    @Override
    public void open(String userId, String maskedEmail) {
        opened++;
        openedUserId = userId;
        openedEmail = maskedEmail;
    }

    @Override
    public Action awaitAction() throws InterruptedException {
        if (interruptOnAwait) {
            throw new InterruptedException();
        }
        Action next = script.poll();
        if (next == null) {
            throw new AssertionError("추가 인증 창이 예상보다 더 많이 물었습니다. 실패 알림: " + failures);
        }
        return next;
    }

    @Override
    public void emailSent(String message, int secondsLeft) {
        sentMessages.add(message);
        sentSecondsLeft.add(secondsLeft);
    }

    @Override
    public void codeRejected(String message) {
        failures.add(message);
        rejections++;
    }

    @Override
    public void failed(String message) {
        failures.add(message);
    }

    @Override
    public void close() {
        closed++;
    }

    boolean scriptFinished() {
        return script.isEmpty();
    }
}
