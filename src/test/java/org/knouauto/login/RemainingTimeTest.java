package org.knouauto.login;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 사이트가 표시하는 남은 인증 시간 읽기 */
class RemainingTimeTest {

    @Test
    void siteFormatIsReadAsSeconds() {
        assertEquals(175, KnouLogin.parseSeconds("2분 55초"));
        assertEquals(5, KnouLogin.parseSeconds("0분 05초"));
    }

    @Test
    void otherCommonFormatsAreRead() {
        assertEquals(175, KnouLogin.parseSeconds("02:55"));
        assertEquals(45, KnouLogin.parseSeconds("45초"));
    }

    @Test
    void unreadableTextIsZero() {
        assertEquals(0, KnouLogin.parseSeconds(""));
        assertEquals(0, KnouLogin.parseSeconds(null));
        assertEquals(0, KnouLogin.parseSeconds("남은 시간"));
        assertEquals(0, KnouLogin.parseSeconds("1:02:03"));
    }
}
