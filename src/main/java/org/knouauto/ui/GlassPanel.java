package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.JPanel;
import javax.swing.Timer;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.LayoutManager;
import java.awt.LinearGradientPaint;
import java.awt.RenderingHints;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;

/**
 * 화면 위에 떠 있는 판. 밑이 비치는 흰 면에 밝은 가장자리와 부드러운 그림자를 둔다.
 * <p>
 * 뒤에 놓인 것을 흐리게 하지는 않는다. 단색 바탕 위에만 놓는다.
 * 켜면({@link #setLit}) 판 밑으로 진행 막대의 색이 옅게 번진다. (일이 돌아가는 동안에만 색이 보인다)
 * 그림자가 그려질 자리만큼 바깥 여백을 스스로 갖는다: 좌우와 아래 {@link #MARGIN}, 위 {@link #MARGIN_TOP}.
 */
public class GlassPanel extends JPanel {

    public static final int MARGIN = 20;
    public static final int MARGIN_TOP = 5;

    // 그림자: 판에서 멀어질수록 옅어지는 여러 겹. 겹마다 1씩 넓어지고 그 0.6배만큼 아래로 내려간다.
    // (가장 넓은 겹도 위 여백 5, 아래 여백 20 안에 들어온다)
    private static final int[] SHADOW_ALPHAS = {3, 3, 3, 2, 2, 2, 2, 1, 1, 1, 1, 1};
    private static final float SHADOW_DROP = 0.6f;

    // 켜졌을 때 번지는 색 빛: 그림자와 같은 모양으로, 겹마다 더 옅게
    private static final int[] GLOW_ALPHAS = {13, 12, 11, 10, 9, 8, 7, 6, 5, 4, 3, 2};
    private static final int LIT_FRAME_MILLIS = 16;
    private static final float LIT_STEP = 0.07f;

    private BufferedImage shadow;
    private BufferedImage glow;
    private boolean lit;
    /** 0(꺼짐)~1(켜짐). 켜고 끌 때 잠깐 사이 값을 지난다 */
    private float litLevel;
    private final Timer litTimer = new Timer(LIT_FRAME_MILLIS, e -> stepLit());
    private int shadowWidth;
    private int shadowHeight;
    private double shadowScale;

    /** @param padding 판 안쪽의 여백 */
    public GlassPanel(LayoutManager layout, Insets padding) {
        super(layout);
        setOpaque(false);
        int margin = UIScale.scale(MARGIN);
        setBorder(BorderFactory.createEmptyBorder(
                UIScale.scale(MARGIN_TOP) + UIScale.scale(padding.top), margin + UIScale.scale(padding.left),
                margin + UIScale.scale(padding.bottom), margin + UIScale.scale(padding.right)));
    }

    /** 판 밑의 색 빛을 켜거나 끈다. 화면에 보이는 동안에는 부드럽게 바뀐다. */
    public void setLit(boolean lit) {
        if (this.lit == lit) {
            return;
        }
        this.lit = lit;
        if (isShowing()) {
            litTimer.start();
        } else {
            litLevel = lit ? 1f : 0f;
            repaint();
        }
    }

    private void stepLit() {
        float target = lit ? 1f : 0f;
        litLevel = lit ? Math.min(target, litLevel + LIT_STEP) : Math.max(target, litLevel - LIT_STEP);
        if (litLevel == target) {
            litTimer.stop();
        }
        repaint();
    }

    @Override
    public void removeNotify() {
        litTimer.stop();
        litLevel = lit ? 1f : 0f;
        super.removeNotify();
    }

    @Override
    protected void paintComponent(Graphics g) {
        RoundRectangle2D.Float plate = plate();
        if (plate == null) {
            return;
        }
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            // 그림자는 한 번 그려 둔 그림을 쓴다. (크기나 화면 배율이 바뀔 때만 다시 그린다)
            double scale = Math.max(1, g2.getTransform().getScaleX());
            if (shadow == null || shadowWidth != getWidth() || shadowHeight != getHeight() || shadowScale != scale) {
                shadow = renderShadow(plate, getWidth(), getHeight(), scale, false);
                glow = null;
                shadowWidth = getWidth();
                shadowHeight = getHeight();
                shadowScale = scale;
            }
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(shadow, 0, 0, getWidth(), getHeight(), null);
            if (litLevel > 0f) {
                if (glow == null) {
                    glow = renderShadow(plate, getWidth(), getHeight(), scale, true);
                }
                Graphics2D light = (Graphics2D) g2.create();
                light.setComposite(AlphaComposite.SrcOver.derive(litLevel));
                light.drawImage(glow, 0, 0, getWidth(), getHeight(), null);
                light.dispose();
            }

            FlatUIUtils.setRenderingHints(g2);
            g2.setColor(Theme.GLASS);
            g2.fill(plate);

            // 가장자리: 바깥에 아주 옅은 어두운 선(밝은 바탕 위에서 윤곽이 남게), 안쪽에 위가 더 밝은 선
            float x = plate.x;
            float y = plate.y;
            float width = plate.width;
            float height = plate.height;
            float arc = plate.arcwidth;
            g2.setStroke(new BasicStroke(1f));
            g2.setColor(new Color(0, 0, 0, 14));
            g2.draw(new RoundRectangle2D.Float(x - 0.5f, y - 0.5f, width + 1f, height + 1f, arc + 1f, arc + 1f));
            g2.setPaint(new GradientPaint(0, y, new Color(255, 255, 255, 250),
                    0, y + height, new Color(255, 255, 255, 120)));
            g2.draw(new RoundRectangle2D.Float(x + 0.5f, y + 0.5f, width - 1f, height - 1f, arc - 1f, arc - 1f));
        } finally {
            g2.dispose();
        }
    }

    // 여백을 뺀 판의 모양. 그릴 자리가 없으면 null
    private RoundRectangle2D.Float plate() {
        float margin = UIScale.scale((float) MARGIN);
        float y = UIScale.scale((float) MARGIN_TOP);
        float width = getWidth() - margin * 2;
        float height = getHeight() - y - margin;
        if (width <= 0 || height <= 0) {
            return null;
        }
        float arc = Math.min(UIScale.scale(Theme.RADIUS_GLASS * 2f), height);
        return new RoundRectangle2D.Float(margin, y, width, height, arc, arc);
    }

    // 판 바깥에만 그림자가 남은 그림. (판 자리는 비워 둔다: 비치는 판이 그림자 때문에 어두워지지 않게)
    // colored면 검정 대신 진행 막대의 색으로 그린다.
    private static BufferedImage renderShadow(RoundRectangle2D.Float plate, int width, int height, double scale,
                                              boolean colored) {
        int[] alphas = colored ? GLOW_ALPHAS : SHADOW_ALPHAS;
        BufferedImage image = new BufferedImage((int) Math.ceil(width * scale), (int) Math.ceil(height * scale),
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            float step = UIScale.scale(1f);
            for (int i = 0; i < alphas.length; i++) {
                float spread = (i + 1) * step;
                if (colored) {
                    Color[] colors = new Color[Theme.RUN.length];
                    for (int c = 0; c < colors.length; c++) {
                        colors[c] = new Color(Theme.RUN[c].getRed(), Theme.RUN[c].getGreen(),
                                Theme.RUN[c].getBlue(), alphas[i]);
                    }
                    g.setPaint(new LinearGradientPaint(plate.x, 0, plate.x + plate.width, 0,
                            Theme.RUN_STOPS, colors));
                } else {
                    g.setColor(new Color(0, 0, 0, alphas[i]));
                }
                g.fill(new RoundRectangle2D.Float(plate.x - spread, plate.y - spread + spread * SHADOW_DROP,
                        plate.width + spread * 2, plate.height + spread * 2,
                        plate.arcwidth + spread * 2, plate.archeight + spread * 2));
            }
            g.setComposite(AlphaComposite.DstOut);
            g.setColor(Color.BLACK);
            g.fill(plate);
        } finally {
            g.dispose();
        }
        return image;
    }
}
