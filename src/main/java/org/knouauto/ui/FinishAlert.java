package org.knouauto.ui;

import org.knouauto.model.RunResult;

import java.awt.Desktop;
import java.awt.Frame;
import java.awt.Image;
import java.awt.KeyboardFocusManager;
import java.awt.SystemTray;
import java.awt.Taskbar;
import java.awt.TrayIcon;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * 창을 보고 있지 않을 때 수강이 끝나면 운영체제의 알림으로 알린다. EDT에서 쓴다.
 * 알림을 놓치거나 꺼 두었어도 알 수 있게, 창으로 돌아올 때까지 메뉴 막대(Windows는 작업 표시줄 오른쪽)에 아이콘을 남긴다.
 */
public class FinishAlert {

    private final Frame window;
    private TrayIcon trayIcon;

    public FinishAlert(Frame window) {
        this.window = window;
        window.addWindowListener(new WindowAdapter() {
            @Override
            public void windowActivated(WindowEvent e) {
                clear();
            }

            @Override
            public void windowClosed(WindowEvent e) {
                clear();
            }
        });
    }

    public void onFinished(RunResult result) {
        // 보고 있으면 결과가 화면에 나오므로 알리지 않는다. (종료를 묻는 창처럼 이 앱의 다른 창을 보고 있어도 마찬가지)
        if (!window.isShowing()
                || KeyboardFocusManager.getCurrentKeyboardFocusManager().getActiveWindow() != null) {
            return;
        }
        try {
            show(result);
        } catch (Exception | Error e) {
            // 알림을 쓸 수 없는 환경이어도 결과는 창에 남아 있다
            System.err.println("알림을 띄우지 못했습니다: " + e);
        }
    }

    private void show(RunResult result) throws Exception {
        if (SystemTray.isSupported()) {
            clear();
            SystemTray tray = SystemTray.getSystemTray();
            Image image = window.getIconImage().getScaledInstance(
                    -1, tray.getTrayIconSize().height, Image.SCALE_SMOOTH);
            trayIcon = new TrayIcon(image, result.headline());
            // Windows는 알림을 누르면 action, macOS는 아이콘을 누르면 마우스 이벤트만 온다
            trayIcon.addActionListener(e -> bringBack());
            trayIcon.addMouseListener(new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    bringBack();
                }
            });
            tray.add(trayIcon);
            trayIcon.displayMessage(result.headline(), result.detail().isEmpty() ? result.cause() : result.detail(),
                    TrayIcon.MessageType.NONE);
        }
        if (Taskbar.isTaskbarSupported()) {
            Taskbar taskbar = Taskbar.getTaskbar();
            if (taskbar.isSupported(Taskbar.Feature.USER_ATTENTION)) {
                taskbar.requestUserAttention(true, false);
            } else if (taskbar.isSupported(Taskbar.Feature.USER_ATTENTION_WINDOW)) {
                taskbar.requestWindowUserAttention(window);
            }
        }
    }

    // 창이 앞으로 오면 windowActivated에서 아이콘을 치운다
    private void bringBack() {
        window.setExtendedState(window.getExtendedState() & ~Frame.ICONIFIED);
        if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.APP_REQUEST_FOREGROUND)) {
            Desktop.getDesktop().requestForeground(true);
        }
        window.toFront();
        window.requestFocus();
    }

    private void clear() {
        if (trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
            trayIcon = null;
        }
    }
}
