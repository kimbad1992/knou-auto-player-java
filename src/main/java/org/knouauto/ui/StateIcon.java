package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;
import org.knouauto.model.StudyItem;

import javax.swing.Icon;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Component;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;

/** 영상 앞에 두는 상태 표시. 색이 아니라 모양으로 구분된다. */
record StateIcon(StudyItem.State state) implements Icon {

    private static final int SIZE = 18;

    @Override
    public int getIconWidth() {
        return UIScale.scale(SIZE);
    }

    @Override
    public int getIconHeight() {
        return UIScale.scale(SIZE);
    }

    @Override
    public void paintIcon(Component c, Graphics graphics, int x, int y) {
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            FlatUIUtils.setRenderingHints(g);
            g.translate(x, y);
            float scale = UIScale.scale(1f);
            g.scale(scale, scale);
            switch (state) {
                case DONE -> {
                    g.setColor(Theme.MUTED);
                    g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D.Float check = new Path2D.Float();
                    check.moveTo(5.2f, 9.4f);
                    check.lineTo(7.9f, 11.9f);
                    check.lineTo(12.8f, 6.7f);
                    g.draw(check);
                }
                case PLAYING -> {
                    g.setColor(Theme.RUN);
                    float[] heights = {8, 13, 6};
                    for (int i = 0; i < heights.length; i++) {
                        g.fill(new RoundRectangle2D.Float(3 + i * 4.6f, 15.5f - heights[i], 2.8f, heights[i], 2.4f, 2.4f));
                    }
                }
                case WAITING, LIMITED -> {
                    g.setColor(Theme.FAINT);
                    g.fill(new Ellipse2D.Float(6.5f, 6.5f, 5, 5));
                }
                case SKIPPED -> {
                    g.setColor(Theme.MUTED);
                    g.setStroke(new BasicStroke(1.7f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(5.5f, 9, 12.5f, 9));
                }
                case FAILED, UNCONFIRMED -> {
                    g.setColor(Theme.BAD);
                    g.fill(new Ellipse2D.Float(1, 1, 16, 16));
                    g.setColor(Color.WHITE);
                    g.setStroke(new BasicStroke(1.9f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    g.draw(new Line2D.Float(9, 5, 9, 9.6f));
                    g.fill(new Ellipse2D.Float(7.85f, 11.7f, 2.3f, 2.3f));
                }
            }
        } finally {
            g.dispose();
        }
    }
}
