package org.knouauto.settings;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BrowserProfileTest {

    @Test
    void plainIdIsUsedAsFolderName() {
        assertEquals("u-student01", BrowserProfile.folderName("student01"));
        assertEquals("u-abc_123.x-y", BrowserProfile.folderName("abc_123.x-y"));
    }

    @Test
    void idsDifferingOnlyByCaseOrSpacesShareFolder() {
        assertEquals(BrowserProfile.folderName("student01"), BrowserProfile.folderName(" Student01 "));
    }

    @Test
    void unsafeCharactersAreReplacedWithoutCollisions() {
        String slash = BrowserProfile.folderName("a/b");
        String backslash = BrowserProfile.folderName("a\\b");
        String korean = BrowserProfile.folderName("홍길동");

        assertTrue(slash.matches("u-[a-z0-9._-]+"), slash);
        assertTrue(backslash.matches("u-[a-z0-9._-]+"), backslash);
        assertTrue(korean.matches("u-[a-z0-9._-]+"), korean);
        assertNotEquals(slash, backslash);
    }

    @Test
    void relativePathTricksStayInsideBaseFolder() {
        String name = BrowserProfile.folderName("../../etc");
        assertTrue(name.startsWith("u-"), name);
        assertEquals(-1, name.indexOf('/'), name);
        // 접두어가 붙으므로 ".." 도 평범한 폴더 이름이 된다
        assertEquals("u-..", BrowserProfile.folderName(".."));
    }

    @Test
    void emptyIdHasFallbackFolder() {
        assertEquals("u-default", BrowserProfile.folderName(""));
        assertEquals("u-default", BrowserProfile.folderName(null));
    }

    @Test
    void veryLongIdIsShortened() {
        String name = BrowserProfile.folderName("a".repeat(200));
        assertTrue(name.length() <= 60, name);
    }

    @Test
    void macUsesApplicationSupport() {
        Path base = BrowserProfile.baseDirectory("Mac OS X", Map.of(), "/Users/me");
        assertEquals(Path.of("/Users/me/Library/Application Support/KNOU Auto Player/browser"), base);
    }

    @Test
    void windowsUsesLocalAppData() {
        Path base = BrowserProfile.baseDirectory("Windows 11", Map.of("LOCALAPPDATA", "local"), "home");
        assertEquals(Path.of("local", "KNOU Auto Player", "browser"), base);

        Path fallback = BrowserProfile.baseDirectory("Windows 11", Map.of(), "home");
        assertEquals(Path.of("home", "AppData", "Local", "KNOU Auto Player", "browser"), fallback);
    }

    @Test
    void otherSystemsUseDataHome() {
        Path base = BrowserProfile.baseDirectory("Linux", Map.of("XDG_DATA_HOME", "/data"), "/home/me");
        assertEquals(Path.of("/data/knou-auto-player/browser"), base);

        Path fallback = BrowserProfile.baseDirectory("Linux", Map.of(), "/home/me");
        assertEquals(Path.of("/home/me/.local/share/knou-auto-player/browser"), fallback);
    }
}
