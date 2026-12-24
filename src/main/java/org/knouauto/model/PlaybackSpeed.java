package org.knouauto.model;

/** 재생 속도. 1배가 아닌 것은 테스트 기능이다. */
public enum PlaybackSpeed {
    NORMAL(100, "1배"),
    FASTER(150, "1.5배"),
    DOUBLE(200, "2배");

    private final int percent;
    private final String label;

    PlaybackSpeed(int percent, String label) {
        this.percent = percent;
        this.label = label;
    }

    /** 저장된 값에서 찾는다. 모르는 값이면 1배 */
    public static PlaybackSpeed ofPercent(int percent) {
        for (PlaybackSpeed speed : values()) {
            if (speed.percent == percent) {
                return speed;
            }
        }
        return NORMAL;
    }

    public int percent() {
        return percent;
    }

    public double rate() {
        return percent / 100.0;
    }

    public String label() {
        return label;
    }
}
