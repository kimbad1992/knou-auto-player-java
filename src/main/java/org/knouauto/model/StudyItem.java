package org.knouauto.model;

/**
 * 이번 실행에서 볼 영상 하나.
 *
 * @param lecture     과목 이름
 * @param title       영상 이름
 * @param minutesLeft 넘어가는 기준까지 더 재생할 시간(분). 강의 목록에서 읽지 못했으면 {@link #UNKNOWN}
 */
public record StudyItem(String lecture, String title, int minutesLeft) {

    public static final int UNKNOWN = -1;

    public enum State {
        /** 아직 차례가 아님 */
        WAITING,
        PLAYING,
        /** 기준까지 봤고 학습 종료도 확인했다 */
        DONE,
        /** 기준까지 봤지만 학습 종료를 확인하지 못했다 */
        UNCONFIRMED,
        /** 열거나 재생하지 못했다 */
        FAILED,
        /** 기준이 더 높은 과목으로 보여 건너뛰었다 */
        SKIPPED,
        /** 하루 한도에 도달해 이번에는 보지 않는다 */
        LIMITED
    }
}
