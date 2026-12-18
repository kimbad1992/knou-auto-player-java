package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.AbstractButton;
import javax.swing.ButtonModel;
import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;

/** 목록에서 여러 개를 고를 때 쓰는 둥근 체크 표시. 고르면 검정으로 채워진다. */
final class CheckIcon implements Icon {

    private static final int SIZE = 22;
    // 키보드로 골랐을 때 바깥에 그리는 테두리의 두께
    private static final int FOCUS_MARGIN = 3;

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
        ButtonModel model = ((AbstractButton) c).getModel();
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            float size = UIScale.scale((float) SIZE);

            if (c.isFocusOwner() && c.isEnabled()) {
                float margin = UIScale.scale((float) FOCUS_MARGIN);
                g2.setColor(Theme.focusRing());
                g2.fill(new Ellipse2D.Float(x - margin, y - margin, size + margin * 2, size + margin * 2));
            }

            Color fill;
            if (!c.isEnabled()) {
                fill = model.isSelected() ? Theme.ACT_FADED : Theme.FILL;
            } else if (model.isSelected()) {
                fill = Theme.ACT;
            } else {
                fill = model.isRollover() ? Theme.FILL_PRESSED : Theme.FILL_STRONG;
            }
            g2.setColor(fill);
            g2.fill(new Ellipse2D.Float(x, y, size, size));

            g2.setColor(Color.WHITE);
            g2.setStroke(new BasicStroke(size * 0.095f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            Path2D.Float check = new Path2D.Float();
            check.moveTo(x + size * 0.29f, y + size * 0.52f);
            check.lineTo(x + size * 0.44f, y + size * 0.66f);
            check.lineTo(x + size * 0.71f, y + size * 0.37f);
            g2.draw(check);
        } finally {
            g2.dispose();
        }
    }
}
