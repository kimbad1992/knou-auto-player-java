package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.ButtonGroup;
import javax.swing.JPanel;
import javax.swing.JToggleButton;
import javax.swing.Timer;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * 둘 이상 중 하나를 고르는 조작부. 밑이 비치는 회색 캡슐 안에서 고른 쪽이 흰 캡슐로 떠 보인다.
 */
public class SegmentedControl extends JPanel {

    private static final int HEIGHT = 34;
    private static final int PADDING = 3;

    private static final int SLIDE_MILLIS = 200;

    private final List<JToggleButton> buttons = new ArrayList<>();
    // 흰 캡슐이 옮겨 가는 동안: 떠난 자리와 떠난 때
    private float slideFrom;
    private long slideStart;
    private float thumbX = Float.NaN;
    private final Timer slideTimer = new Timer(16, e -> repaint());
    private final List<Runnable> listeners = new ArrayList<>();

    public SegmentedControl(String... labels) {
        setOpaque(false);
        setLayout(new GridLayout(1, labels.length, 0, 0));
        int padding = UIScale.scale(PADDING);
        setBorder(BorderFactory.createEmptyBorder(padding, padding, padding, padding));

        ButtonGroup group = new ButtonGroup();
        for (String label : labels) {
            JToggleButton button = new Segment(label);
            group.add(button);
            buttons.add(button);
            add(button);
            button.addItemListener(e -> {
                repaint();
                if (button.isSelected()) {
                    if (isShowing() && !Float.isNaN(thumbX)) {
                        slideFrom = thumbX;
                        slideStart = System.nanoTime();
                        slideTimer.start();
                    }
                    listeners.forEach(Runnable::run);
                }
            });
        }
        if (!buttons.isEmpty()) {
            buttons.get(0).setSelected(true);
        }
    }

    public int getSelectedIndex() {
        for (int i = 0; i < buttons.size(); i++) {
            if (buttons.get(i).isSelected()) {
                return i;
            }
        }
        return -1;
    }

    public void setSelectedIndex(int index) {
        buttons.get(index).setSelected(true);
    }

    /** 고른 항목이 바뀌면 알린다. */
    public void addChangeListener(Runnable listener) {
        listeners.add(listener);
    }

    @Override
    public void setEnabled(boolean enabled) {
        super.setEnabled(enabled);
        buttons.forEach(button -> button.setEnabled(enabled));
        repaint();
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        return new Dimension(size.width, UIScale.scale(HEIGHT));
    }

    @Override
    public Dimension getMaximumSize() {
        return new Dimension(Integer.MAX_VALUE, UIScale.scale(HEIGHT));
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            float height = getHeight();
            g2.setColor(Theme.FILL);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), height, height, height));

            for (JToggleButton button : buttons) {
                if (!button.isSelected()) {
                    continue;
                }
                float x = button.getX();
                if (slideTimer.isRunning()) {
                    float t = (System.nanoTime() - slideStart) / (SLIDE_MILLIS * 1_000_000f);
                    if (t >= 1f) {
                        slideTimer.stop();
                    } else {
                        // 빠르게 출발해 부드럽게 멈춘다
                        float eased = 1f - (1f - t) * (1f - t) * (1f - t);
                        x = slideFrom + (x - slideFrom) * eased;
                    }
                }
                thumbX = x;
                float y = button.getY();
                float w = button.getWidth();
                float h = button.getHeight();
                // 떠 있는 느낌을 주는 그림자: 넓게 옅은 것과 가까이 짙은 것
                float spread = UIScale.scale(1f);
                g2.setColor(new Color(0, 0, 0, 0x0D));
                g2.fill(new RoundRectangle2D.Float(x - spread, y - spread + UIScale.scale(1.5f),
                        w + spread * 2, h + spread * 2, h + spread * 2, h + spread * 2));
                g2.setColor(new Color(0, 0, 0, 0x1C));
                g2.fill(new RoundRectangle2D.Float(x, y + UIScale.scale(1f), w, h, h, h));
                g2.setColor(Theme.SURFACE);
                g2.fill(new RoundRectangle2D.Float(x, y, w, h, h, h));
            }
        } finally {
            g2.dispose();
        }
    }

    // 글자만 그리는 버튼 (바탕은 SegmentedControl이 그린다)
    private static final class Segment extends JToggleButton {
        Segment(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder(0, UIScale.scale(16), 0, UIScale.scale(16)));
            setFont(Theme.semibold(13f));
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            try {
                FlatUIUtils.setRenderingHints(g2);
                if (isFocusOwner() && isEnabled()) {
                    float h = getHeight();
                    g2.setColor(new Color(0x1D, 0x1D, 0x1F, 0x70));
                    g2.draw(new RoundRectangle2D.Float(0.5f, 0.5f, getWidth() - 1f, h - 1f, h - 1f, h - 1f));
                }
                g2.setFont(isSelected() ? Theme.semibold(13f) : Theme.font(13f));
                if (!isEnabled()) {
                    g2.setColor(Theme.DISABLED);
                } else if (isSelected()) {
                    g2.setColor(Theme.INK);
                } else {
                    g2.setColor(getModel().isRollover() ? Theme.INK : Theme.MUTED);
                }
                FontMetrics metrics = g2.getFontMetrics();
                int x = (getWidth() - metrics.stringWidth(getText())) / 2;
                int y = (getHeight() - metrics.getHeight()) / 2 + metrics.getAscent();
                FlatUIUtils.drawString(this, g2, getText(), x, y);
            } finally {
                g2.dispose();
            }
        }
    }
}
