package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;

/**
 * 아래 막대의 윗선. 쉬는 동안에는 가는 선이고, 실행 중에는 진행한 만큼 색이 차오른다.
 * 진행률을 알 수 없을 때는 짧은 토막이 좌우로 지나간다. (움직임은 그동안에만 그린다)
 */
public class RunBar extends JComponent {

    private static final int HEIGHT = 3;
    private static final int FRAME_MILLIS = 33;
    private static final long SWEEP_NANOS = 1_600_000_000L;
    private static final float SWEEP_PART = 0.3f;

    private int value;
    private boolean active;
    private boolean indeterminate;
    private long sweepStart;
    private final Timer sweepTimer = new Timer(FRAME_MILLIS, e -> repaint());

    /** 실행 중인지. 아니면 가는 선만 보인다 */
    public void setActive(boolean active) {
        this.active = active;
        updateTimer();
        repaint();
    }

    /** @param value 0~100 */
    public void setValue(int value) {
        int clamped = Math.max(0, Math.min(100, value));
        if (clamped != this.value) {
            this.value = clamped;
            repaint();
        }
    }

    public int getValue() {
        return value;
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
        if (active && indeterminate && isDisplayable()) {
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
    protected void paintComponent(Graphics g) {
        float width = getWidth();
        float height = getHeight();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            if (!active) {
                g2.setColor(Theme.LINE);
                g2.fill(new Rectangle2D.Float(0, 0, width, UIScale.scale(1f)));
                return;
            }
            g2.setColor(Theme.FILL_STRONG);
            g2.fill(new Rectangle2D.Float(0, 0, width, height));

            float from = 0;
            float to = width * value / 100f;
            if (indeterminate) {
                float phase = ((System.nanoTime() - sweepStart) % SWEEP_NANOS) / (float) SWEEP_NANOS;
                float eased = phase < 0.5f ? 2 * phase * phase : 1 - 2 * (1 - phase) * (1 - phase);
                float part = width * SWEEP_PART;
                from = -part + (width + part) * eased;
                to = from + part;
            }
            g2.setColor(Theme.RUN);
            g2.fill(new Rectangle2D.Float(Math.max(0, from), 0, Math.min(width, to) - Math.max(0, from), height));
        } finally {
            g2.dispose();
        }
    }
}
