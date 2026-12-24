package org.knouauto.settings;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.prefs.AbstractPreferences;
import java.util.prefs.BackingStoreException;
import java.util.prefs.Preferences;
import java.util.prefs.PreferencesFactory;

/**
 * 테스트가 이 컴퓨터에 저장된 실제 앱 설정(자동 로그인, 과목 선택, 창 위치)을 읽거나 바꾸지 않게 메모리에만 저장한다.
 * build.gradle의 test 태스크가 java.util.prefs.PreferencesFactory로 지정한다.
 */
public final class MemoryPreferencesFactory implements PreferencesFactory {

    private static final Preferences USER = new MemoryPreferences(null, "");
    private static final Preferences SYSTEM = new MemoryPreferences(null, "");

    @Override
    public Preferences userRoot() {
        return USER;
    }

    @Override
    public Preferences systemRoot() {
        return SYSTEM;
    }

    /** 지금 쓰는 저장소가 메모리인지 */
    public static boolean isActive() {
        return Preferences.userRoot() == USER;
    }

    private static final class MemoryPreferences extends AbstractPreferences {
        private final Map<String, String> values = new TreeMap<>();
        private final Map<String, MemoryPreferences> children = new HashMap<>();

        MemoryPreferences(AbstractPreferences parent, String name) {
            super(parent, name);
        }

        @Override
        protected void putSpi(String key, String value) {
            values.put(key, value);
        }

        @Override
        protected String getSpi(String key) {
            return values.get(key);
        }

        @Override
        protected void removeSpi(String key) {
            values.remove(key);
        }

        @Override
        protected void removeNodeSpi() throws BackingStoreException {
            values.clear();
        }

        @Override
        protected String[] keysSpi() {
            return values.keySet().toArray(String[]::new);
        }

        @Override
        protected String[] childrenNamesSpi() {
            return children.keySet().toArray(String[]::new);
        }

        @Override
        protected AbstractPreferences childSpi(String name) {
            return children.computeIfAbsent(name, key -> new MemoryPreferences(this, key));
        }

        @Override
        protected void syncSpi() {
        }

        @Override
        protected void flushSpi() {
        }
    }
}
