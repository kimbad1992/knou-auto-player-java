package org.knouauto.model;

/**
 * 한 번의 실행이 어떻게 끝났는지. 기록의 마지막 줄과 아래 판이 같은 말을 쓴다.
 *
 * @param headline 결과 한 문장
 * @param detail   본 개수와 걸린 시간. 본 것이 없으면 빈 문자열
 * @param problem  사용자가 확인해야 하는 결과인지 (붉게 보인다)
 */
public record RunResult(String headline, String detail, boolean problem) {

    /**
     * 이번 실행에서 다룬 영상 수.
     *
     * @param watched     기준까지 본 영상
     * @param failed      열거나 재생하지 못한 영상
     * @param skipped     기준이 더 높은 과목으로 보여 건너뛴 영상
     * @param unconfirmed 기준까지 봤지만 사이트의 학습 종료를 확인하지 못한 영상 (watched에 포함)
     */
    public record Counts(int watched, int failed, int skipped, int unconfirmed) {
        int total() {
            return watched + failed + skipped;
        }
    }

    /** 고른 과목의 영상을 끝까지 다룬 경우. 빠짐없이 봤을 때만 모두 시청했다고 한다. */
    public static RunResult finished(Counts counts, String duration) {
        if (counts.total() == 0) {
            return new RunResult("볼 영상이 없어 종료했습니다", "", false);
        }
        String watched = (counts.watched() == counts.total() ? "" : counts.total() + "개 중 ")
                + counts.watched() + "개 시청 · " + duration;
        if (counts.failed() > 0) {
            return new RunResult("영상 " + counts.failed() + "개를 보지 못했습니다", watched, true);
        }
        if (counts.unconfirmed() > 0) {
            return new RunResult("학습 종료 " + counts.unconfirmed() + "개를 확인하지 못했습니다", watched, true);
        }
        if (counts.skipped() > 0) {
            return new RunResult("영상 " + counts.skipped() + "개를 건너뛰었습니다", watched, false);
        }
        return new RunResult("영상을 모두 시청했습니다", watched, false);
    }

    /** 도중에 끝난 경우(중지, 한도, 오류). 남은 영상이 있을 수 있으므로 전체 개수는 말하지 않는다. */
    public static RunResult endedEarly(String reason, boolean problem, Counts counts, String duration) {
        if (counts.watched() + counts.failed() == 0) {
            return new RunResult(reason, "", problem);
        }
        String detail = counts.watched() + "개 시청"
                + (counts.failed() > 0 ? ", " + counts.failed() + "개 실패" : "") + " · " + duration;
        return new RunResult(reason, detail, problem);
    }

    /** 기록에 남길 한 줄 */
    public String logLine() {
        return detail.isEmpty() ? headline : headline + " · " + detail;
    }
}
