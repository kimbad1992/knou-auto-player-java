package org.knouauto.ui;

import javax.swing.JTextArea;
import javax.swing.text.View;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Insets;

/** 정해진 너비에서 줄을 바꿔 보여 주는 글. 높이는 글의 길이에 맞춰진다. */
public class WrapText extends JTextArea {

    private final int width;

    /** @param width 글이 차지할 너비 */
    public WrapText(String text, int width, Color color) {
        super(text);
        this.width = width;
        setEditable(false);
        setFocusable(false);
        setOpaque(false);
        setLineWrap(true);
        setWrapStyleWord(true);
        setBorder(null);
        setMargin(new Insets(0, 0, 0, 0));
        setFont(Theme.font(Theme.SIZE_SMALL));
        setForeground(color);
    }

    @Override
    public Dimension getPreferredSize() {
        Insets insets = getInsets();
        View view = getUI().getRootView(this);
        view.setSize(width - insets.left - insets.right, Integer.MAX_VALUE);
        int height = (int) Math.ceil(view.getPreferredSpan(View.Y_AXIS)) + insets.top + insets.bottom;
        return new Dimension(width, height);
    }

    @Override
    public Dimension getMaximumSize() {
        return getPreferredSize();
    }
}
