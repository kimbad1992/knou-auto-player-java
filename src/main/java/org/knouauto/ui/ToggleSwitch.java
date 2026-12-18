package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.CubicBezierEasing;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.JCheckBox;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 켜고 끄는 스위치. 동작은 체크박스 그대로이고 모양만 다르다. (꺼짐: 회색, 켜짐: 검정)
 */
public class ToggleSwitch extends JCheckBox {

    private static final int TRACK_WIDTH = 36;
    private static final int TRACK_HEIGHT = 22;
    private static final int KNOB_WIDTH = 19;
    private static final int KNOB_INSET = 3;
    // 키보드로 골랐을 때 바깥에 그리는 테두리의 자리
    private static final int FOCUS_MARGIN = 3;
    private static final int SLIDE_MILLIS = 140;

    // 0 = 꺼짐, 1 = 켜짐. 바뀔 때 잠깐 사이값을 지난다.
    private float position;
    private Animator animator;

    public ToggleSwitch() {
        setOpaque(false);
        setBorder(null);
        setFocusPainted(false);
        setRolloverEnabled(true);
        position = isSelected() ? 1f : 0f;
        addItemListener(e -> slideTo(isSelected() ? 1f : 0f));
    }

    private void slideTo(float target) {
        if (animator != null) {
            animator.stop();
        }
        // 화면에 보이지 않을 때(설정을 불러올 때 등)는 바로 바꾼다
        if (!isShowing() || !Animator.useAnimation()) {
            position = target;
            repaint();
            return;
        }
        float from = position;
        animator = new Animator(SLIDE_MILLIS, fraction -> {
            position = from + (target - from) * fraction;
            repaint();
        }, () -> {
            position = target;
            repaint();
        });
        animator.setInterpolator(CubicBezierEasing.EASE_IN_OUT);
        animator.start();
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(UIScale.scale(TRACK_WIDTH + FOCUS_MARGIN * 2), UIScale.scale(TRACK_HEIGHT + FOCUS_MARGIN * 2));
    }

    @Override
    public Dimension getMinimumSize() {
        return getPreferredSize();
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            float trackWidth = UIScale.scale((float) TRACK_WIDTH);
            float trackHeight = UIScale.scale((float) TRACK_HEIGHT);
            float x = (getWidth() - trackWidth) / 2f;
            float y = (getHeight() - trackHeight) / 2f;

            if (isFocusOwner() && isEnabled()) {
                float margin = UIScale.scale((float) FOCUS_MARGIN);
                g2.setColor(new Color(0x1D, 0x1D, 0x1F, 0x38));
                g2.fill(new RoundRectangle2D.Float(x - margin, y - margin, trackWidth + margin * 2,
                        trackHeight + margin * 2, trackHeight + margin * 2, trackHeight + margin * 2));
            }

            Color off = getModel().isRollover() && isEnabled() ? Theme.FILL_PRESSED : Theme.FILL_STRONG;
            Color track = mix(off, Theme.INK, position);
            if (!isEnabled()) {
                track = mix(track, Theme.SURFACE, 0.55f);
            }
            g2.setColor(track);
            g2.fill(new RoundRectangle2D.Float(x, y, trackWidth, trackHeight, trackHeight, trackHeight));

            float inset = UIScale.scale((float) KNOB_INSET);
            float knobWidth = UIScale.scale((float) KNOB_WIDTH);
            float knobHeight = trackHeight - inset * 2;
            float travel = trackWidth - inset * 2 - knobWidth;
            float knobX = x + inset + travel * position;
            // 손잡이 아래의 옅은 그림자
            g2.setColor(new Color(0, 0, 0, 0x26));
            g2.fill(new RoundRectangle2D.Float(knobX, y + inset + UIScale.scale(0.75f), knobWidth, knobHeight,
                    knobHeight, knobHeight));
            g2.setColor(Color.WHITE);
            g2.fill(new RoundRectangle2D.Float(knobX, y + inset, knobWidth, knobHeight, knobHeight, knobHeight));
        } finally {
            g2.dispose();
        }
    }

    private static Color mix(Color from, Color to, float amount) {
        float t = Math.max(0f, Math.min(1f, amount));
        return new Color(
                Math.round(from.getRed() + (to.getRed() - from.getRed()) * t),
                Math.round(from.getGreen() + (to.getGreen() - from.getGreen()) * t),
                Math.round(from.getBlue() + (to.getBlue() - from.getBlue()) * t));
    }
}
