package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.JLabel;
import javax.swing.SwingConstants;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Toolkit;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 화면에서 가장 먼저 볼 글. 남은 시간처럼 숫자가 주인공이면 숫자는 크게, 단위는 작게 쓴다.
 * 어느 쪽이든 높이가 같아서 아래의 카드가 움직이지 않는다.
 */
final class Headline extends JLabel {

    private static final int HEIGHT = 42;
    private static final int UNIT_GAP = 3;
    private static final int WORD_GAP = 9;
    private static final Pattern PART = Pattern.compile("(\\d+)|([^\\d\\s][^\\d]*)");

    private record Part(String text, boolean number) {
    }

    // 숫자를 크게 쓸 때의 조각. 보통 글이면 비어 있다
    private List<Part> parts = List.of();

    Headline() {
        setFont(Theme.semibold(Theme.SIZE_HEADLINE));
        setForeground(Theme.INK);
        setVerticalAlignment(SwingConstants.BOTTOM);
        // 글이 길면 창을 밀어내지 않고 말줄임표로 줄어든다
        setMinimumSize(new Dimension(0, UIScale.scale(HEIGHT)));
    }

    void showText(String text) {
        parts = List.of();
        setText(text);
        repaint();
    }

    /** 예) "1시간 30분 남음" → 1과 30은 크게, 나머지는 작게 */
    void showNumbers(String text) {
        List<Part> found = new ArrayList<>();
        Matcher matcher = PART.matcher(text);
        while (matcher.find()) {
            found.add(new Part(matcher.group().strip(), matcher.group(1) != null));
        }
        parts = found;
        setText(text);
        repaint();
    }

    private static Font font(Part part) {
        return Theme.semibold(part.number() ? Theme.SIZE_NUMBER : Theme.SIZE_TITLE);
    }

    private static int gapAfter(Part part) {
        return UIScale.scale(part.number() ? UNIT_GAP : WORD_GAP);
    }

    @Override
    public Dimension getPreferredSize() {
        Dimension size = super.getPreferredSize();
        if (!parts.isEmpty()) {
            int width = 0;
            for (Part part : parts) {
                width += getFontMetrics(font(part)).stringWidth(part.text()) + gapAfter(part);
            }
            size.width = width;
        }
        return new Dimension(size.width, UIScale.scale(HEIGHT));
    }

    @Override
    protected void paintComponent(Graphics graphics) {
        if (parts.isEmpty()) {
            super.paintComponent(graphics);
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            Object hints = Toolkit.getDefaultToolkit().getDesktopProperty("awt.font.desktophints");
            if (hints instanceof java.util.Map<?, ?> map) {
                g.addRenderingHints(map);
            }
            FlatUIUtils.setRenderingHints(g);
            // 큰 숫자는 왼쪽에 제 여백이 있어 1만큼 당겨야 아랫줄과 맞아 보인다
            int x = -UIScale.scale(1);
            int baseline = getHeight() - UIScale.scale(6);
            for (Part part : parts) {
                g.setFont(font(part));
                g.setColor(part.number() ? Theme.INK : Theme.INK_2);
                FlatUIUtils.drawString(this, g, part.text(), x, baseline);
                x += g.getFontMetrics().stringWidth(part.text()) + gapAfter(part);
            }
        } finally {
            g.dispose();
        }
    }
}
