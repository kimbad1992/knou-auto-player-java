package org.knouauto.model;

import org.knouauto.model.StudyItem.State;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** 볼 영상 목록이 어디까지 왔는지. 남은 개수와 시간을 센다. (한 스레드에서만 쓴다) */
public final class StudyProgress {

    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN);
    private static final int MINUTES_PER_DAY = 24 * 60;

    private final List<StudyItem> items;
    private final State[] states;
    /** 재생 중인 영상의 남은 시간(초). 아직 모르면 -1 */
    private long playingSecondsLeft = -1;
    private double playbackRate = 1;

    public StudyProgress(List<StudyItem> items) {
        this.items = List.copyOf(items);
        this.states = new State[items.size()];
        Arrays.fill(states, State.WAITING);
    }

    public List<StudyItem> items() {
        return items;
    }

    public State state(int index) {
        return states[index];
    }

    public void mark(int index, State state) {
        states[index] = state;
        playingSecondsLeft = -1;
    }

    public void playingSecondsLeft(long seconds) {
        playingSecondsLeft = seconds;
    }

    /** 아직 차례가 오지 않은 영상을 볼 속도 */
    public void playbackRate(double rate) {
        playbackRate = rate;
    }

    /** 재생 중인 영상의 자리. 없으면 -1 */
    public int playing() {
        return Arrays.asList(states).indexOf(State.PLAYING);
    }

    /** 이번 실행에서 더 볼 영상 수 (재생 중인 것 포함) */
    public int remaining() {
        return (int) Arrays.stream(states).filter(StudyProgress::isRemaining).count();
    }

    /** 차례가 오지 않았거나 한도 때문에 다음으로 미룬 영상이 있는지 */
    public boolean anyLeftForLater() {
        List<State> all = Arrays.asList(states);
        return remaining() > 0 || all.contains(State.LIMITED);
    }

    /** 과목에서 아직 보지 못한 영상 수 */
    public int unwatched(String lecture) {
        int count = 0;
        for (int i = 0; i < states.length; i++) {
            if (items.get(i).lecture().equals(lecture) && states[i] != State.DONE && states[i] != State.UNCONFIRMED) {
                count++;
            }
        }
        return count;
    }

    /** 과목의 영상을 빠짐없이 봤고 학습 종료도 모두 확인했는지 */
    public boolean complete(String lecture) {
        for (int i = 0; i < states.length; i++) {
            if (items.get(i).lecture().equals(lecture) && states[i] != State.DONE) {
                return false;
            }
        }
        return true;
    }

    /** 보지 못한 영상이 있는 과목 */
    public Set<String> failedLectures() {
        Set<String> lectures = new LinkedHashSet<>();
        for (int i = 0; i < states.length; i++) {
            if (states[i] == State.FAILED) {
                lectures.add(items.get(i).lecture());
            }
        }
        return lectures;
    }

    public List<StudyItem> failed() {
        List<StudyItem> failed = new ArrayList<>();
        for (int i = 0; i < states.length; i++) {
            if (states[i] == State.FAILED) {
                failed.add(items.get(i));
            }
        }
        return failed;
    }

    /** 한 영상을 넘어갈 때까지 남은 시간(분). 모르면 {@link StudyItem#UNKNOWN} */
    public int minutesLeft(int index) {
        if (states[index] == State.PLAYING && playingSecondsLeft >= 0) {
            return (int) Math.ceil(playingSecondsLeft / 60.0);
        }
        int minutes = items.get(index).minutesLeft();
        return minutes == StudyItem.UNKNOWN ? minutes : (int) Math.ceil(minutes / playbackRate);
    }

    /** 모두 볼 때까지 남은 시간(분). 하나라도 모르면 {@link StudyItem#UNKNOWN} */
    public int totalMinutesLeft() {
        int total = 0;
        for (int i = 0; i < states.length; i++) {
            if (!isRemaining(states[i])) {
                continue;
            }
            int minutes = minutesLeft(i);
            if (minutes == StudyItem.UNKNOWN) {
                return StudyItem.UNKNOWN;
            }
            total += minutes;
        }
        return total;
    }

    private static boolean isRemaining(State state) {
        return state == State.WAITING || state == State.PLAYING;
    }

    /** 어림한 시간: 10분부터는 5분 단위로 올린다. 예) 89 → "1시간 30분" */
    public static String roughDuration(int minutes) {
        int rounded = minutes < 10 ? Math.max(1, minutes) : (minutes + 4) / 5 * 5;
        int hours = rounded / 60;
        int rest = rounded % 60;
        return hours == 0 ? rest + "분" : rest == 0 ? hours + "시간" : hours + "시간 " + rest + "분";
    }

    /** 끝나는 시각을 5분 단위로 어림한다. 예) "오후 5:20쯤 끝남", 자정을 넘기면 "내일 오전 1:05쯤 끝남" */
    public static String roughEnd(LocalTime now, int minutes) {
        int end = now.getHour() * 60 + now.getMinute() + minutes;
        int rounded = (end + 4) / 5 * 5;
        String day = switch (rounded / MINUTES_PER_DAY) {
            case 0 -> "";
            case 1 -> "내일 ";
            default -> rounded / MINUTES_PER_DAY + "일 뒤 ";
        };
        return day + clock(LocalTime.MIDNIGHT.plusMinutes(rounded % MINUTES_PER_DAY)) + "쯤 끝남";
    }

    /** 예) "오후 5:42" */
    public static String clock(LocalTime time) {
        return time.format(CLOCK);
    }
}
