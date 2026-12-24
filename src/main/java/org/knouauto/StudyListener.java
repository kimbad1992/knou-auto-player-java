package org.knouauto;

import org.knouauto.model.StudyItem;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** 과목 고르기와 볼 영상 목록을 화면에 보여 주는 쪽(GUI)이 구현한다. 모두 EDT에서 부른다. */
public interface StudyListener {

    /**
     * 수강할 과목을 골라야 한다. 작업은 답이 올 때까지 기다린다.
     *
     * @param preselected 처음부터 골라 둘 과목 (이전에 고른 과목)
     * @param answer      고른 과목 이름으로 완료한다. 취소하면 null
     */
    void onChooseLectures(List<String> titles, List<String> preselected, CompletableFuture<List<String>> answer);

    /** 이번 실행에서 볼 영상이 정해졌다. (볼 차례대로) */
    void onStudyItems(List<StudyItem> items);

    /** 앞으로 볼 영상의 재생 속도. 남은 시간을 어림하는 데 쓴다 */
    void onPlaybackRate(double rate);

    /**
     * 영상 하나의 상태가 바뀌었다.
     *
     * @param index 목록에서의 자리
     * @param note  영상 밑에 보일 까닭. 없으면 null
     */
    void onStudyItem(int index, StudyItem.State state, String note);
}
