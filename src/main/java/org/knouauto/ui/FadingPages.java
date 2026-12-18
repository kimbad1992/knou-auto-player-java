package org.knouauto.ui;

import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Graphics;

/**
 * 여러 화면 중 하나를 보여 주는 자리. 화면을 바꾸면 새 화면이 바탕에서 짧게 떠오른다.
 * (단색 바탕 위에서만 쓴다: 바탕색을 덧칠했다가 걷어 낸다)
 */
public class FadingPages extends JPanel {

    private static final int FADE_MILLIS = 170;

    private String current;
    private long fadeStart;
    private final Timer fadeTimer = new Timer(16, e -> repaint());

    public FadingPages() {
        super(new CardLayout());
        setOpaque(false);
    }

    /** 이름으로 화면을 바꾼다. 이미 그 화면이면 아무것도 하지 않는다. */
    public void show(String name) {
        if (name.equals(current)) {
            return;
        }
        boolean first = current == null;
        current = name;
        ((CardLayout) getLayout()).show(this, name);
        if (!first && isShowing()) {
            fadeStart = System.nanoTime();
            fadeTimer.start();
        }
    }

    @Override
    public void removeNotify() {
        fadeTimer.stop();
        super.removeNotify();
    }

    @Override
    protected void paintChildren(Graphics g) {
        super.paintChildren(g);
        if (!fadeTimer.isRunning()) {
            return;
        }
        float t = (System.nanoTime() - fadeStart) / (FADE_MILLIS * 1_000_000f);
        if (t >= 1f) {
            fadeTimer.stop();
            return;
        }
        Color background = Theme.BACKGROUND;
        float veil = (1f - t) * (1f - t);
        g.setColor(new Color(background.getRed(), background.getGreen(), background.getBlue(), Math.round(255 * veil)));
        g.fillRect(0, 0, getWidth(), getHeight());
    }
}
