package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 가는 진행 막대. 화면에서 색을 쓰는 유일한 곳으로, 색은 막대 전체에 깔려 있고 진행한 만큼 드러난다.
 * 진행률을 알 수 없을 때는 짧은 토막이 좌우로 지나간다. (움직임은 그동안에만 그린다)
 */
public class RunBar extends JComponent {

    private static final int HEIGHT = 6;
    private static final int FRAME_MILLIS = 33;
    private static final long SWEEP_NANOS = 1_300_000_000L;
    private static final float SWEEP_PART = 0.35f;

    private int value;
    private boolean indeterminate;
    private long sweepStart;
    private final Timer sweepTimer = new Timer(FRAME_MILLIS, e -> repaint());

    /** @param value 0~100 */
    public void setValue(int value) {
        int clamped = Math.max(0, Math.min(100, value));
        if (clamped != this.value) {
            this.value = clamped;
            repaint();
        }
    }

    public void setIndeterminate(boolean indeterminate) {
        if (this.indeterminate == indeterminate) {
            return;
        }
        this.indeterminate = indeterminate;
        sweepStart = System.nanoTime();
        updateTimer();
        repaint();
    }

    // 창이 닫히거나 떼어지면 타이머를 멈춘다
    @Override
    public void addNotify() {
        super.addNotify();
        updateTimer();
    }

    @Override
    public void removeNotify() {
        sweepTimer.stop();
        super.removeNotify();
    }

    private void updateTimer() {
        if (indeterminate && isDisplayable()) {
            sweepTimer.start();
        } else {
            sweepTimer.stop();
        }
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(UIScale.scale(120), UIScale.scale(HEIGHT));
    }

    @Override
    public Dimension getMinimumSize() {
        return new Dimension(UIScale.scale(40), UIScale.scale(HEIGHT));
    }

    @Override
    protected void paintComponent(Graphics g) {
        float width = getWidth();
        float height = getHeight();
        if (width <= 0 || height <= 0) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            g2.setColor(Theme.FILL_STRONG);
            g2.fill(pill(0, width, height));

            float from;
            float to;
            if (indeterminate) {
                float phase = ((System.nanoTime() - sweepStart) % SWEEP_NANOS) / (float) SWEEP_NANOS;
                float eased = phase < 0.5f ? 2 * phase * phase : 1 - 2 * (1 - phase) * (1 - phase);
                float part = width * SWEEP_PART;
                from = -part + (width + part) * eased;
                to = from + part;
            } else {
                from = 0;
                to = width * value / 100f;
            }
            from = Math.max(0, from);
            to = Math.min(width, to);
            if (to - from < 0.5f) {
                return;
            }
            // 끝이 둥글게 보이려면 최소한 높이만큼은 그린다
            if (!indeterminate && to < height) {
                to = height;
            }
            g2.setPaint(new LinearGradientPaint(0, 0, width, 0, Theme.RUN_STOPS, Theme.RUN));
            g2.fill(pill(from, to - from, height));
            if (!indeterminate) {
                // 어디까지 왔는지 짚어 주는 밝은 점
                float dot = height * 0.42f;
                g2.setColor(new Color(255, 255, 255, 235));
                g2.fill(new Ellipse2D.Float(to - height / 2f - dot / 2f, (height - dot) / 2f, dot, dot));
            }
        } finally {
            g2.dispose();
        }
    }

    private static Shape pill(float x, float width, float height) {
        return new RoundRectangle2D.Float(x, 0, width, height, height, height);
    }
}
