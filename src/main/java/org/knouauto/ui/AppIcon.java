package org.knouauto.ui;

import javax.imageio.ImageIO;
import javax.swing.Icon;
import javax.swing.ImageIcon;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BaseMultiResolutionImage;
import java.awt.image.BufferedImage;
import java.net.URL;

/** 앱 아이콘(앵무새)을 화면에 넣을 크기로 줄인 그림. 고해상도 화면에서도 또렷하도록 배율별로 만든다. */
public final class AppIcon {

    private static final String RESOURCE = "/icon.png";

    private AppIcon() {
    }

    /**
     * @param height 그림 높이(화면 단위). 너비는 원본 비율을 따른다.
     * @return 아이콘. 그림을 읽지 못하면 null.
     */
    public static Icon ofHeight(int height) {
        try {
            URL url = AppIcon.class.getResource(RESOURCE);
            if (url == null) {
                return null;
            }
            BufferedImage source = ImageIO.read(url);
            if (source == null) {
                return null;
            }
            int width = Math.max(1, Math.round(height * (source.getWidth() / (float) source.getHeight())));
            Image[] variants = {
                    scaled(source, width, height),
                    scaled(source, width * 2, height * 2),
                    scaled(source, width * 3, height * 3)};
            return new ImageIcon(new BaseMultiResolutionImage(variants));
        } catch (Exception e) {
            System.err.println("아이콘 로딩 실패: " + e.getMessage());
            return null;
        }
    }

    // 한 번에 크게 줄이면 거칠어지므로 절반씩 줄여 나간다
    private static BufferedImage scaled(BufferedImage source, int width, int height) {
        BufferedImage current = source;
        int w = source.getWidth();
        int h = source.getHeight();
        while (w / 2 >= width && h / 2 >= height) {
            w /= 2;
            h /= 2;
            current = draw(current, w, h);
        }
        return draw(current, width, height);
    }

    private static BufferedImage draw(BufferedImage source, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return target;
    }
}
