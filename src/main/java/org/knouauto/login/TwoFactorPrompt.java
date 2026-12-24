package org.knouauto.login;

/**
 * 추가 인증 번호를 사용자에게 묻는 창.
 * <p>
 * 로그인은 작업 스레드에서 진행되고, 창은 사용자가 누른 것을 {@link #awaitAction()}으로 넘겨준다.
 * 브라우저 조작은 모두 작업 스레드({@link KnouLogin})가 하고, 그 결과를 다시 창에 알려 준다.
 * 모든 메서드는 작업 스레드에서 호출된다.
 */
public interface TwoFactorPrompt {

    /** 인증 방법 (사이트의 선택지와 같은 이름) */
    enum Method {
        /** 등록된 이메일로 받은 인증번호 */
        EMAIL,
        /** 방송대 통합인증 앱에 표시되는 번호 */
        APP
    }

    /** 사용자가 창에서 한 일 */
    sealed interface Action permits SendEmail, Submit, Cancel {
    }

    /** 이메일로 인증번호 보내기 */
    record SendEmail() implements Action {
    }

    /** 인증번호 확인 */
    record Submit(Method method, String code) implements Action {
    }

    /** 인증 그만두기 */
    record Cancel() implements Action {
    }

    /**
     * 창을 연다.
     *
     * @param maskedEmail 사이트가 보여 주는, 일부가 가려진 이메일 (없으면 빈 문자열)
     */
    void open(String userId, String maskedEmail);

    /** 사용자가 무언가 할 때까지 기다린다. */
    Action awaitAction() throws InterruptedException;

    /**
     * 이메일로 인증번호를 보냈다.
     *
     * @param secondsLeft 사이트가 표시하는 남은 입력 시간(초). 알 수 없으면 0 이하.
     */
    void emailSent(String message, int secondsLeft);

    /** 사이트가 인증번호를 받아들이지 않았다. 번호를 고쳐 다시 시도할 수 있다. */
    void codeRejected(String message);

    /** 방금 한 일이 다른 까닭으로 실패했다. (응답 없음, 보내지 못함 등) 다시 시도할 수 있다. */
    void failed(String message);

    /** 창을 닫는다. (성공·취소·중지 어느 경우든 마지막에 한 번 호출) */
    void close();
}
