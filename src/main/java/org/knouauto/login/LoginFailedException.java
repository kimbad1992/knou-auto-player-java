package org.knouauto.login;

/**
 * 로그인 실패. 원인({@link Reason})에 따라 저장된 로그인 정보를 지울지 결정한다.
 */
public class LoginFailedException extends Exception {

    public enum Reason {
        /** 사이트가 아이디/비밀번호를 거부했다. */
        REJECTED,
        /** 사용자가 추가 인증을 취소했다. */
        TWO_FACTOR_CANCELLED,
        /** 사이트가 제때 응답하지 않았다. */
        TIMEOUT,
        /** 로그인 화면이 예상과 다르다. (사이트 개편 등) */
        UNEXPECTED
    }

    private final Reason reason;

    public LoginFailedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public Reason getReason() {
        return reason;
    }
}
