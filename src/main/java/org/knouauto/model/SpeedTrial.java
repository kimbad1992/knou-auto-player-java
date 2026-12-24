package org.knouauto.model;

/**
 * 배속으로 본 영상 하나를 사이트가 얼마나 인정했는지.
 * 사이트가 실제로 흐른 시간을 세는지, 영상의 시간을 세는지 알 수 없어서 강의 목록의 학습 시간이 늘어난 만큼으로 가려낸다.
 *
 * @param realMinutes    실제로 재생한 시간(분)
 * @param contentMinutes 그동안 지나간 영상의 길이(분). 2배속이면 실제의 두 배
 * @param before         보기 전 목록의 학습 시간(분)
 * @param after          본 뒤 목록의 학습 시간(분). 읽지 못했으면 음수
 * @param completed      본 뒤 목록에 수강완료로 나오는지
 */
public record SpeedTrial(double realMinutes, double contentMinutes, int before, int after, boolean completed) {

    // 목록의 분은 내림이라 1분쯤 어긋날 수 있다. 두 시간의 차이가 이보다 작으면 가려낼 수 없다
    private static final double MINIMUM_DIFFERENCE = 3;

    public enum Verdict {
        /** 영상의 시간만큼 인정했다 */
        ACCEPTED,
        /** 실제로 흐른 시간만큼만 인정했다 */
        REJECTED,
        /** 영상이 짧아 어느 쪽인지 가려낼 수 없다 */
        TOO_SHORT,
        /** 목록을 읽지 못했거나 아직 반영되지 않았다 */
        UNKNOWN
    }

    public int gained() {
        return after - before;
    }

    public boolean readable() {
        return after >= 0;
    }

    public Verdict verdict() {
        if (contentMinutes - realMinutes < MINIMUM_DIFFERENCE) {
            return Verdict.TOO_SHORT;
        }
        if (!readable()) {
            return Verdict.UNKNOWN;
        }
        if (gained() >= (realMinutes + contentMinutes) / 2) {
            return Verdict.ACCEPTED;
        }
        return gained() >= realMinutes / 2 ? Verdict.REJECTED : Verdict.UNKNOWN;
    }
}
