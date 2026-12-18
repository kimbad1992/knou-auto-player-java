package org.knouauto.settings;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Map;

/**
 * 프로그램 전용 Chrome 프로필 폴더.
 * <p>
 * 로그인 추가 인증을 통과하면 사이트가 "이 브라우저는 6개월간 추가 인증 생략" 쿠키를 준다.
 * 실행할 때마다 새 임시 프로필을 쓰면 이 쿠키가 사라지므로, 아이디별 폴더에 프로필을 남겨 둔다.
 * 평소 쓰는 Chrome의 프로필과는 별개다.
 * <ul>
 *   <li>macOS: ~/Library/Application Support/KNOU Auto Player/browser</li>
 *   <li>Windows: %LOCALAPPDATA%\KNOU Auto Player\browser</li>
 *   <li>그 외: $XDG_DATA_HOME(없으면 ~/.local/share)/knou-auto-player/browser</li>
 * </ul>
 */
public final class BrowserProfile {

    private static final String APP_FOLDER = "KNOU Auto Player";

    private BrowserProfile() {
    }

    /** 아이디에 해당하는 프로필 폴더를 만들고(없으면) 돌려준다. */
    public static Path directoryFor(String userId) throws IOException {
        Path directory = baseDirectory(System.getProperty("os.name", ""), System.getenv(),
                System.getProperty("user.home", ".")).resolve(folderName(userId));
        Files.createDirectories(directory);
        restrictToOwner(directory);
        return directory;
    }

    static Path baseDirectory(String osName, Map<String, String> env, String userHome) {
        String os = osName.toLowerCase();
        Path home = Path.of(userHome);
        if (os.contains("mac")) {
            return home.resolve("Library").resolve("Application Support").resolve(APP_FOLDER).resolve("browser");
        }
        if (os.contains("win")) {
            String localAppData = env.get("LOCALAPPDATA");
            Path root = isBlank(localAppData) ? home.resolve("AppData").resolve("Local") : Path.of(localAppData);
            return root.resolve(APP_FOLDER).resolve("browser");
        }
        String dataHome = env.get("XDG_DATA_HOME");
        Path root = isBlank(dataHome) ? home.resolve(".local").resolve("share") : Path.of(dataHome);
        return root.resolve("knou-auto-player").resolve("browser");
    }

    /**
     * 아이디를 폴더 이름으로 바꾼다. 대소문자만 다른 아이디는 같은 폴더를 쓴다.
     * 폴더 이름에 쓰기 곤란한 글자가 있으면 밑줄로 바꾸고, 서로 겹치지 않게 원래 값의 해시를 붙인다.
     */
    static String folderName(String userId) {
        String id = userId == null ? "" : userId.strip().toLowerCase();
        if (id.isEmpty()) {
            return "u-default";
        }
        String safe = id.replaceAll("[^a-z0-9._-]", "_");
        if (safe.length() > 40) {
            safe = safe.substring(0, 40);
        }
        if (safe.equals(id)) {
            return "u-" + safe;
        }
        return "u-" + safe + "-" + shortHash(id);
    }

    private static String shortHash(String value) {
        // FNV-1a 32비트: 폴더 이름 구분용이라 암호학적 강도는 필요 없다
        int hash = 0x811C9DC5;
        for (byte b : value.getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xFF);
            hash *= 0x01000193;
        }
        return String.format("%08x", hash);
    }

    // 로그인 쿠키가 들어 있으므로 다른 사용자가 읽지 못하게 한다 (Windows는 사용자 폴더 권한을 그대로 따른다)
    private static void restrictToOwner(Path directory) {
        try {
            Files.setPosixFilePermissions(directory, PosixFilePermissions.fromString("rwx------"));
        } catch (UnsupportedOperationException | IOException ignored) {
            // POSIX 권한이 없는 파일 시스템
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}
