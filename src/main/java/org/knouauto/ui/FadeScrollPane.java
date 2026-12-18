package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import java.awt.Color;
import java.awt.Component;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Rectangle;

/**
 * 바탕 위에 바로 놓는 세로 스크롤 영역. 내용이 더 있는 쪽 가장자리에서 내용이 뚝 잘리지 않고 바탕색으로 서서히 사라진다.
 * (단색 바탕 위에서만 쓴다: 바탕색을 덧칠해서 흐려 보이게 한다)
 */
public class FadeScrollPane extends JScrollPane {

    private static final int FADE = 26;

    public FadeScrollPane(Component view) {
        super(view, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED, ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Theme.plainScroll(this);
    }

    @Override
    protected void paintChildren(Graphics g) {
        super.paintChildren(g);
        Component view = getViewport().getView();
        if (view == null) {
            return;
        }
        Rectangle area = getViewport().getBounds();
        int above = getViewport().getViewPosition().y;
        int below = view.getHeight() - above - area.height;
        int fade = UIScale.scale(FADE);
        Color solid = Theme.BACKGROUND;
        Color clear = new Color(solid.getRed(), solid.getGreen(), solid.getBlue(), 0);
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // 남은 내용이 적으면 그만큼만 흐린다 (끝까지 내리면 사라진다)
            if (above > 0) {
                int height = Math.min(fade, above);
                g2.setPaint(new GradientPaint(0, area.y, solid, 0, area.y + height, clear));
                g2.fillRect(area.x, area.y, area.width, height);
            }
            if (below > 0) {
                int height = Math.min(fade, below);
                int bottom = area.y + area.height;
                g2.setPaint(new GradientPaint(0, bottom - height, clear, 0, bottom, solid));
                g2.fillRect(area.x, bottom - height, area.width, height);
            }
        } finally {
            g2.dispose();
        }
    }
}
