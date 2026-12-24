package org.knouauto.ui;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.onEdt;

class HeadlineTest {

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
    }

    // 큰 숫자든 보통 글이든 높이가 같아 아래 카드가 움직이지 않고, 화면 낭독기는 온전한 문장을 읽는다
    @Test
    void heightStaysAndTextIsWhole() throws Exception {
        onEdt(() -> {
            Headline headline = new Headline();
            headline.showText("영상을 모두 시청했습니다");
            int height = headline.getPreferredSize().height;
            headline.showNumbers("1시간 30분 남음");
            assertEquals(height, headline.getPreferredSize().height);
            assertEquals("1시간 30분 남음", headline.getText());
            assertEquals("1시간 30분 남음", headline.getAccessibleContext().getAccessibleName());
            int shorter = headline.getPreferredSize().width;
            headline.showNumbers("영상 12개 남음");
            assertTrue(headline.getPreferredSize().width > 0 && headline.getPreferredSize().width != shorter);
        });
    }
}
