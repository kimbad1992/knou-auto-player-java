package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.Icon;
import javax.swing.JButton;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/**
 * 버튼 글자 앞에 두는 재생·정지 표시. 글꼴에 없는 기호라 직접 그린다. (운영체제마다 다른 글꼴로 바뀌어 보이지 않게)
 * 색은 버튼의 글자색을 따른다.
 */
public enum GlyphIcon implements Icon {
    PLAY, STOP;

    private static final int SIZE = 11;

    @Override
    public int getIconWidth() {
        return UIScale.scale(SIZE);
    }

    @Override
    public int getIconHeight() {
        return UIScale.scale(SIZE);
    }

    @Override
    public void paintIcon(Component c, Graphics g, int x, int y) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            g2.setColor(colorFor(c));
            float size = UIScale.scale((float) SIZE);
            if (this == PLAY) {
                // 무게중심이 가운데에 오도록 오른쪽으로 조금 민 둥근 세모
                Path2D.Float triangle = new Path2D.Float();
                triangle.moveTo(x + size * 0.14f, y);
                triangle.lineTo(x + size * 1.0f, y + size * 0.5f);
                triangle.lineTo(x + size * 0.14f, y + size);
                triangle.closePath();
                g2.fill(triangle);
            } else {
                float inset = size * 0.09f;
                float side = size - inset * 2;
                g2.fill(new RoundRectangle2D.Float(x + inset, y + inset, side, side, side * 0.3f, side * 0.3f));
            }
        } finally {
            g2.dispose();
        }
    }

    // 기본 버튼(검정) 위에서는 흰색, 그 밖에는 글자색
    private static Color colorFor(Component c) {
        if (c instanceof JButton button && button.isDefaultButton()) {
            return Theme.ON_ACT;
        }
        return c.isEnabled() ? Theme.INK : Theme.DISABLED;
    }
}
