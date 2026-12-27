package org.knouauto.model;

import java.util.ArrayList;
import java.util.List;

/**
 * 한 번의 실행이 어떻게 끝났는지. 기록의 마지막 줄과 아래 막대이 같은 말을 쓴다.
 *
 * @param headline 결과 한 문장
 * @param detail   본 개수와 걸린 시간. 본 것이 없으면 빈 문자열
 * @param kind     사용자가 확인해야 하는 결과인지, 모두 본 결과인지
 * @param cause    영상을 보기 전에 끝난 까닭. 따로 알려 줄 것이 없으면 빈 문자열
 */
public record RunResult(String headline, String detail, Kind kind, String cause) {

    private RunResult(String headline, String detail, Kind kind) {
        this(headline, detail, kind, "");
    }

    public RunResult withCause(String text) {
        return new RunResult(headline, detail, kind, text);
    }

    public enum Kind {
        /** 고른 과목의 영상을 빠짐없이 봤다 */
        COMPLETE,
        /** 중지, 한도처럼 문제없이 끝났지만 남은 영상이 있을 수 있다 */
        PARTIAL,
        /** 사용자가 확인해야 한다 (붉게 보인다) */
        PROBLEM
    }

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
            return new RunResult("시청할 영상이 없어 종료했습니다", "", Kind.PARTIAL);
        }
        String watched = (counts.watched() == counts.total() ? "" : counts.total() + "개 중 ") + counts.watched() + "개 시청";
        // 제목에서 말한 것은 되풀이하지 않는다
        if (counts.failed() > 0) {
            return new RunResult("영상 " + counts.failed() + "개를 보지 못했습니다",
                    detail(watched, 0, counts.skipped(), counts.unconfirmed(), duration), Kind.PROBLEM);
        }
        if (counts.unconfirmed() > 0) {
            return new RunResult("학습 종료 " + counts.unconfirmed() + "개를 확인하지 못했습니다",
                    detail(watched, 0, counts.skipped(), 0, duration), Kind.PROBLEM);
        }
        if (counts.skipped() > 0) {
            return new RunResult("영상 " + counts.skipped() + "개를 건너뛰었습니다",
                    detail(watched, 0, 0, 0, duration), Kind.PARTIAL);
        }
        return new RunResult("영상을 모두 시청했습니다", detail(watched, 0, 0, 0, duration), Kind.COMPLETE);
    }

    /** 도중에 끝난 경우(중지, 한도, 오류). 남은 영상이 있을 수 있으므로 전체 개수는 말하지 않는다. */
    public static RunResult endedEarly(String reason, boolean problem, Counts counts, String duration) {
        Kind kind = problem ? Kind.PROBLEM : Kind.PARTIAL;
        if (counts.watched() + counts.failed() == 0) {
            return new RunResult(reason, "", kind);
        }
        return new RunResult(reason, detail(counts.watched() + "개 시청", counts.failed(), counts.skipped(),
                counts.unconfirmed(), duration), kind);
    }

    private static String detail(String watched, int failed, int skipped, int unconfirmed, String duration) {
        List<String> parts = new ArrayList<>(List.of(watched));
        if (failed > 0) {
            parts.add(failed + "개 실패");
        }
        if (skipped > 0) {
            parts.add(skipped + "개 건너뜀");
        }
        if (unconfirmed > 0) {
            parts.add(unconfirmed + "개 종료 미확인");
        }
        return String.join(", ", parts) + " · " + duration;
    }

    public boolean problem() {
        return kind == Kind.PROBLEM;
    }

    public boolean complete() {
        return kind == Kind.COMPLETE;
    }

    /** 기록에 남길 한 줄 */
    public String logLine() {
        return detail.isEmpty() ? headline : headline + " · " + detail;
    }
}
