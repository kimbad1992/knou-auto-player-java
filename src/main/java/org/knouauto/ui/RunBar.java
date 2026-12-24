package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.JComponent;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 아래 막대의 윗선. 쉬는 동안에는 가는 선이고, 실행 중에는 진행한 만큼 색이 차오른다.
 * 차오른 끝은 둥글고, 그쪽으로 갈수록 앵무새 눈 테두리의 호박색으로 밝아진다.
 * 진행률을 알 수 없을 때는 꼬리가 옅어지는 토막이 지나간다. (움직임은 달라지는 동안에만 그린다)
 */
public class RunBar extends JComponent {

    private static final int HEIGHT = 4;
    private static final int FRAME_MILLIS = 33;
    private static final long SWEEP_NANOS = 1_600_000_000L;
    private static final float SWEEP_PART = 0.35f;
    private static final long FILL_NANOS = 450_000_000L;
    // 앞쪽 절반쯤에서만 밝아진다
    private static final float[] STOPS = {0f, 0.45f, 1f};
    private static final Color[] FILL_COLORS = {Theme.RUN, Theme.RUN, Theme.RUN_TIP};
    private static final Color[] SWEEP_COLORS = {
            new Color(Theme.RUN.getRed(), Theme.RUN.getGreen(), Theme.RUN.getBlue(), 0), Theme.RUN, Theme.RUN_TIP};

    private int value;
    // 늘어나는 동안: 떠난 자리와 떠난 때 (0이면 멈춰 있다)
    private float fillFrom;
    private long fillStart;
    private boolean active;
    private boolean indeterminate;
    private long sweepStart;
    private final Timer timer = new Timer(FRAME_MILLIS, e -> tick());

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
            // 늘어날 때만 차오르고, 다음 영상으로 넘어가 줄어들 때는 바로 바뀐다
            boolean grows = clamped > this.value && isShowing();
            fillFrom = shownValue();
            fillStart = grows ? System.nanoTime() : 0;
            this.value = clamped;
            updateTimer();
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
        timer.stop();
        super.removeNotify();
    }

    private void updateTimer() {
        if (active && (indeterminate || fillStart != 0) && isDisplayable()) {
            timer.start();
        } else {
            timer.stop();
        }
    }

    private void tick() {
        if (fillStart != 0 && System.nanoTime() - fillStart >= FILL_NANOS) {
            fillStart = 0;
            updateTimer();
        }
        repaint();
    }

    // 지금 그릴 진행률. 빠르게 출발해 부드럽게 멈춘다
    private float shownValue() {
        float t = fillStart == 0 ? 1 : (System.nanoTime() - fillStart) / (float) FILL_NANOS;
        if (t >= 1) {
            return value;
        }
        float left = 1 - t;
        return fillFrom + (value - fillFrom) * (1 - left * left * left);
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
            float to = width * shownValue() / 100f;
            if (indeterminate) {
                float phase = ((System.nanoTime() - sweepStart) % SWEEP_NANOS) / (float) SWEEP_NANOS;
                float eased = phase < 0.5f ? 2 * phase * phase : 1 - 2 * (1 - phase) * (1 - phase);
                float part = width * SWEEP_PART;
                from = -part + (width + part) * eased;
                to = from + part;
            }
            if (to - from < 1) {
                return;
            }
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setPaint(new LinearGradientPaint(from, 0, to, 0, STOPS, indeterminate ? SWEEP_COLORS : FILL_COLORS));
            // 앞쪽 끝만 둥글다. 왼쪽 끝은 창 밖에서 시작한다
            float start = indeterminate ? from : from - height;
            g2.fill(new RoundRectangle2D.Float(start, 0, to - start, height, height, height));
        } finally {
            g2.dispose();
        }
    }
}
