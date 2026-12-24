package org.knouauto.settings;

import com.github.javakeyring.Keyring;
import com.github.javakeyring.PasswordAccessException;

import org.knouauto.model.PlaybackSpeed;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.prefs.Preferences;

/**
 * 자동 로그인 정보와 수강 방식 저장소
 * - 아이디: Preferences (Windows 레지스트리, macOS plist)
 * - 비밀번호: OS 자격 증명 저장소 (Windows 자격 증명 관리자, macOS 키체인)
 * - 수강 방식, 마지막으로 선택한 과목 목록: Preferences (자동 로그인과 별개로 유지)
 */
public class AutoLoginStore {

    private static final String KEYRING_SERVICE = "KNOU Auto Player";

    private static final String KEY_ENABLED = "autoLogin";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_HEADLESS = "headless";
    private static final String KEY_MUTE_AUDIO = "muteAudio";
    private static final String KEY_OVER_LIMIT = "overLimit";
    private static final String KEY_SKIP_LECTURE_POPUP = "skipLecturePopup";
    private static final String KEY_SPEED = "speedPercent";
    private static final String KEY_SELECTED_LECTURES = "selectedLectures";

    // 과목 제목 구분자 (제목에 들어갈 일이 없는 제어 문자)
    private static final String LECTURE_DELIMITER = "\u001F";

    private final Preferences prefs = Preferences.userNodeForPackage(AutoLoginStore.class);

    /** 수강 방식 */
    public record Options(boolean headless, boolean muteAudio, boolean overLimit, boolean skipLecturePopup,
                          PlaybackSpeed speed) {
    }

    /** @param defaults 아직 저장한 적이 없는 항목에 쓸 값 */
    public Options loadOptions(Options defaults) {
        return new Options(
                prefs.getBoolean(KEY_HEADLESS, defaults.headless()),
                prefs.getBoolean(KEY_MUTE_AUDIO, defaults.muteAudio()),
                prefs.getBoolean(KEY_OVER_LIMIT, defaults.overLimit()),
                prefs.getBoolean(KEY_SKIP_LECTURE_POPUP, defaults.skipLecturePopup()),
                PlaybackSpeed.ofPercent(prefs.getInt(KEY_SPEED, defaults.speed().percent())));
    }

    public void saveOptions(Options options) throws Exception {
        prefs.putBoolean(KEY_HEADLESS, options.headless());
        prefs.putBoolean(KEY_MUTE_AUDIO, options.muteAudio());
        prefs.putBoolean(KEY_OVER_LIMIT, options.overLimit());
        prefs.putBoolean(KEY_SKIP_LECTURE_POPUP, options.skipLecturePopup());
        prefs.putInt(KEY_SPEED, options.speed().percent());
        prefs.flush();
    }

    // 자동 로그인할 아이디. 자동 로그인이 설정되어 있지 않으면 empty
    public Optional<String> loadUserId() {
        String userId = prefs.get(KEY_USER_ID, null);
        return prefs.getBoolean(KEY_ENABLED, false) ? Optional.ofNullable(userId) : Optional.empty();
    }

    public String loadPassword(String userId) throws Exception {
        try (Keyring keyring = Keyring.create()) {
            return keyring.getPassword(KEYRING_SERVICE, userId);
        }
    }

    public void save(String userId, String password) throws Exception {
        String previousUserId = prefs.get(KEY_USER_ID, null);
        try (Keyring keyring = Keyring.create()) {
            keyring.setPassword(KEYRING_SERVICE, userId, password);
            // 아이디가 바뀌었으면 이전 아이디의 비밀번호는 삭제
            if (previousUserId != null && !previousUserId.equals(userId)) {
                deletePasswordQuietly(keyring, previousUserId);
            }
        }

        prefs.putBoolean(KEY_ENABLED, true);
        prefs.put(KEY_USER_ID, userId);
        prefs.flush();
    }

    // 자동 로그인 정보만 삭제 (수강 방식과 과목 선택 기억은 유지)
    public void clear() throws Exception {
        String userId = prefs.get(KEY_USER_ID, null);
        prefs.remove(KEY_ENABLED);
        prefs.remove(KEY_USER_ID);
        prefs.flush();

        if (userId != null) {
            try (Keyring keyring = Keyring.create()) {
                deletePasswordQuietly(keyring, userId);
            }
        }
    }

    // 마지막으로 고른 과목 제목 목록 (저장값 없으면 빈 목록)
    public List<String> loadSelectedLectures() {
        String raw = prefs.get(KEY_SELECTED_LECTURES, "");
        List<String> titles = new ArrayList<>();
        for (String title : raw.split(LECTURE_DELIMITER)) {
            if (!title.isBlank()) {
                titles.add(title.trim());
            }
        }
        return titles;
    }

    public void saveSelectedLectures(List<String> titles) throws Exception {
        List<String> cleaned = new ArrayList<>();
        for (String title : titles) {
            if (title != null && !title.isBlank()) {
                cleaned.add(title.trim());
            }
        }
        String joined = String.join(LECTURE_DELIMITER, cleaned);
        if (joined.length() > Preferences.MAX_VALUE_LENGTH) {
            throw new IllegalArgumentException("과목 목록이 너무 길어 저장할 수 없습니다.");
        }
        prefs.put(KEY_SELECTED_LECTURES, joined);
        prefs.flush();
    }

    // 저장된 비밀번호가 없어도 예외 없이 넘어감
    private void deletePasswordQuietly(Keyring keyring, String userId) {
        try {
            keyring.deletePassword(KEYRING_SERVICE, userId);
        } catch (PasswordAccessException ignored) {
        }
    }
}
