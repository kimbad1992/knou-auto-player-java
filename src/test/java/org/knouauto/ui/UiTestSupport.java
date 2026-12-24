package org.knouauto.ui;

import org.knouauto.GUI;
import org.knouauto.settings.MemoryPreferencesFactory;

import javax.swing.AbstractButton;
import javax.swing.JLabel;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.GraphicsEnvironment;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

/** 화면 테스트 공통 도우미. 창을 띄우지 않고 만들어서 다룬다. */
final class UiTestSupport {

    private UiTestSupport() {
    }

    interface EdtTask {
        void run() throws Exception;
    }

    /** 화면이 있는 환경에서만 진행하고, 앱과 같은 테마를 적용한다. */
    static void prepare() throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "화면이 없는 환경에서는 건너뜁니다.");
        // 화면을 조작하면 설정이 바로 저장되므로, 실제 앱 설정을 쓰는 상태로는 돌리지 않는다
        assertTrue(MemoryPreferencesFactory.isActive(),
                "java.util.prefs.PreferencesFactory가 테스트용이 아닙니다. ./gradlew test로 실행해 주세요.");
        // 저장된 로그인 정보로 자동 시작하지 않게 한다
        System.setProperty("knou.skipAutoLogin", "true");
        SwingUtilities.invokeAndWait(GUI::setupLookAndFeel);
    }

    /** EDT에서 실행하고 끝날 때까지 기다린다. 앞서 EDT에 넘긴 일도 그 전에 모두 처리된다. */
    static void onEdt(EdtTask task) throws Exception {
        Throwable[] failure = new Throwable[1];
        SwingUtilities.invokeAndWait(() -> {
            try {
                task.run();
            } catch (Throwable e) {
                failure[0] = e;
            }
        });
        if (failure[0] instanceof Error error) {
            throw error;
        }
        if (failure[0] instanceof Exception exception) {
            throw exception;
        }
    }

    static Object field(Object target, String name) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(target);
    }

    static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    /** 수강 화면의 큰 제목과 그 아래 한 줄 */
    static String studyText(GUI gui, String label) throws Exception {
        return ((JLabel) field(field(gui, "studyPage"), label)).getText();
    }

    static JTextField text(Object target, String name) throws Exception {
        return (JTextField) field(target, name);
    }

    static AbstractButton button(Object target, String name) throws Exception {
        return (AbstractButton) field(target, name);
    }

    static void invoke(Object target, String name) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(target);
    }

    static void invoke(Object target, String name, Class<?> type, Object argument) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name, type);
        method.setAccessible(true);
        method.invoke(target, argument);
    }
}
