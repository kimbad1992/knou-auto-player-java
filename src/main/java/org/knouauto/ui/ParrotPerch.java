package org.knouauto.ui;

import com.formdev.flatlaf.util.Animator;

import javax.imageio.ImageIO;
import javax.swing.JComponent;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import java.awt.AlphaComposite;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.awt.event.HierarchyBoundsAdapter;
import java.awt.event.HierarchyBoundsListener;
import java.awt.event.HierarchyEvent;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * 화면을 담고, 카드 뒤에서 내다보는 앵무새를 그린다. 이 앱에서 꾸밈은 이것 하나다.
 * <p>
 * 머리와 어깨는 카드 뒤에, 부리 끝과 그늘만 카드 앞에 놓는다.
 * 한 장의 사진에서 두 면을 만들어 고개를 숙일 때도 경계가 어긋나지 않게 한다.
 */
public final class ParrotPerch extends JPanel {

    /** 앵무새의 자세 */
    public enum Pose {
        HIDDEN(0),
        /** 눈만 내민다 */
        PEEK(39),
        /** 올라와 부리로 카드를 문다 */
        HOLD(71),
        /** 고개를 든다. 부리 끝까지 카드 위로 나온다 */
        UP(83);

        /** 카드 위로 올라온 높이 */
        final int rise;

        Pose(int rise) {
            this.rise = rise;
        }
    }

    // 제목 위 여백과 같은 논리 픽셀로 배치한다. 실제 화면 배율은 그림을 준비할 때만 적용한다.
    private static final int WIDTH = 128;
    /** 카드 오른쪽 끝에서 띄우는 거리 */
    private static final int INSET = 16;
    /** 글과 이보다 가까워지면 앵무새를 숨긴다 */
    private static final int TEXT_GAP = 10;
    /** 고개를 숙여도 남는 사진 왼쪽 투명 여백 */
    private static final int CLEAR_LEFT = 8;
    private static final double DIP = Math.toRadians(-6);
    private static final int CLIMB_MILLIS = 420;
    private static final int MOVE_MILLIS = 280;
    private static final int SHADOW_MARGIN = 8;

    private static final BufferedImage PHOTO = load("/parrot.png");

    // 카드가 스크롤되면 앵무새도 따라 움직인다. 앵무새는 스크롤 영역 밖까지 걸쳐 있으므로 전체를 다시 그린다
    private final HierarchyBoundsListener follow = new HierarchyBoundsAdapter() {
        @Override
        public void ancestorMoved(HierarchyEvent e) {
            repaint();
        }
    };

    private JComponent card;
    private Pose pose = Pose.HIDDEN;
    private IntSupplier textRight = () -> 0;
    private float rise;
    private boolean beakInFront;
    private Animator animator;

    // 화면 배율에 맞춰 줄여 둔 그림
    private BufferedImage body;
    private BufferedImage beak;
    private BufferedImage beakShadow;
    private BufferedImage holding;

    public ParrotPerch(JComponent content) {
        super(new BorderLayout());
        setOpaque(false);
        add(content, BorderLayout.CENTER);
    }

    private static BufferedImage load(String resource) {
        try (InputStream in = ParrotPerch.class.getResourceAsStream(resource)) {
            return in == null ? null : ImageIO.read(in);
        } catch (Exception e) {
            // 그림이 없어도 화면은 그대로 쓸 수 있다
            System.err.println("앵무새 그림을 읽지 못했습니다: " + e.getMessage());
            return null;
        }
    }

    /**
     * 앵무새가 앉을 카드와 자세를 정한다. 같은 카드에서 자세만 바뀌면 움직이고, 다른 화면의 카드로 옮길 때는 바로 바뀐다.
     *
     * @param card      앵무새가 뒤에 숨을 카드
     * @param textRight 카드 위에 놓인 글의 오른쪽 끝(카드 왼쪽 끝부터). 앵무새와 겹치면 앵무새를 숨긴다
     */
    public void perch(JComponent card, Pose pose, IntSupplier textRight) {
        this.textRight = textRight;
        if (this.card == card && this.pose == pose) {
            return;
        }
        boolean moves = this.card == card && pose != Pose.HIDDEN && this.pose != Pose.HIDDEN
                && isShowing() && Animator.useAnimation();
        if (this.card != card) {
            if (this.card != null) {
                this.card.removeHierarchyBoundsListener(follow);
            }
            card.addHierarchyBoundsListener(follow);
        }
        this.card = card;
        this.pose = pose;
        if (animator != null) {
            animator.cancel();
        }
        if (moves) {
            move(pose);
        } else {
            settle(pose);
        }
    }

    private void settle(Pose target) {
        rise = target.rise;
        beakInFront = target == Pose.HOLD;
        animator = null;
        repaint();
    }

    /** 다음 영상이 시작되면 카드를 문 채 고개만 살짝 들었다 놓는다. */
    public void nod() {
        if (pose != Pose.HOLD || animator != null || !isShowing() || !Animator.useAnimation() || parrotBounds() == null) {
            return;
        }
        animator = new Animator(MOVE_MILLIS, t -> {
            rise = Pose.HOLD.rise + 3 * (float) Math.sin(Math.PI * t);
            repaintPerch();
        }, () -> settle(Pose.HOLD));
        animator.start();
    }

    private void move(Pose target) {
        float from = rise;
        // 카드를 물 때도 놓을 때도 부리 끝이 윗변을 넘은 뒤에 앞뒤를 바꾼다.
        boolean grip = target == Pose.HOLD;
        boolean crosses = target != Pose.UP && from < Pose.UP.rise && grip != beakInFront;
        float peak = crosses ? (grip ? 0.6f : 0.4f) : 0;
        animator = new Animator(crosses ? CLIMB_MILLIS : MOVE_MILLIS, t -> {
            if (t < peak) {
                rise = from + (Pose.UP.rise - from) * easeOut(t / peak);
            } else {
                if (target != Pose.UP) {
                    beakInFront = grip;
                }
                float start = crosses ? Pose.UP.rise : from;
                rise = start + (target.rise - start) * easeOut((t - peak) / (1 - peak));
            }
            repaintPerch();
        }, () -> settle(target));
        animator.start();
    }

    private static float easeOut(float t) {
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    // 자세가 바뀌는 동안에는 머리부터 카드 위 부리 그림자까지의 영역만 갱신한다.
    private void repaintPerch() {
        Point right = SwingUtilities.convertPoint(card, card.getWidth(), 0, this);
        int above = Pose.UP.rise;
        repaint(right.x - WIDTH - INSET, right.y - above, WIDTH, above + 24);
    }

    @Override
    public void removeNotify() {
        if (animator != null) {
            animator.cancel();
            settle(pose);
        }
        super.removeNotify();
    }

    // ---------------------------------------------------------------- 그리기

    /** 지금 앵무새가 보일 자리. 보이지 않으면 null */
    Rectangle parrotBounds() {
        if (PHOTO == null || card == null || rise <= 0) {
            return null;
        }
        Point corner = SwingUtilities.convertPoint(card, 0, 0, this);
        int height = Math.round(WIDTH * PHOTO.getHeight() / (float) PHOTO.getWidth());
        int left = card.getWidth() - INSET - WIDTH;
        int top = corner.y - Math.round(rise);
        // 글과 겹치거나, 스크롤로 머리나 카드 윗변이 잘리면 숨는다.
        if (top < 0 || left + CLEAR_LEFT < textRight.getAsInt() + TEXT_GAP || card.getVisibleRect().y > 0) {
            return null;
        }
        return new Rectangle(corner.x + left, top, WIDTH, height);
    }

    @Override
    protected void paintChildren(Graphics graphics) {
        super.paintChildren(graphics);
        Rectangle bird = parrotBounds();
        if (bird == null || !graphics.hitClip(bird.x, bird.y, bird.width, bird.height)) {
            return;
        }
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            if (getComponent(0) instanceof FadingPages pages && pages.opacity() < 1f) {
                g.setComposite(AlphaComposite.SrcOver.derive(pages.opacity()));
            }
            prepare(Math.max(1, g.getTransform().getScaleX()), bird);
            g.translate(bird.x, bird.y);
            if (beakInFront && rise == Pose.HOLD.rise) {
                // 수강 중에는 자세가 그대로이므로 고개를 기울이고 부리까지 합친 결과를 재사용한다.
                if (holding == null) {
                    holding = new BufferedImage(body.getWidth(), body.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
                    Graphics2D layer = holding.createGraphics();
                    layer.scale(holding.getWidth() / (double) bird.width, holding.getHeight() / (double) bird.height);
                    drawPose(layer, bird.width, bird.height);
                    layer.dispose();
                }
                g.drawImage(holding, 0, 0, bird.width, bird.height, null);
            } else {
                drawPose(g, bird.width, bird.height);
            }
        } finally {
            g.dispose();
        }
    }

    private void drawPose(Graphics2D g, int width, int height) {
        // 목을 중심으로 사진 전체를 함께 기울인다. 카드의 수평선은 고정한다.
        int edge = Math.round(rise);
        double angle = beakInFront ? DIP * (Pose.UP.rise - rise) / (Pose.UP.rise - Pose.HOLD.rise) : 0;
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        Graphics2D behind = (Graphics2D) g.create();
        behind.clipRect(0, 0, width, edge);
        behind.rotate(angle, width / 2.0, height / 2.0);
        behind.drawImage(body, 0, 0, width, height, null);
        behind.dispose();

        if (beakInFront) {
            g.clipRect(0, edge, width, height - edge);
            g.rotate(angle, width / 2.0, height / 2.0);
            int margin = SHADOW_MARGIN;
            g.drawImage(beakShadow, -margin + 1, -margin + 2,
                    width + margin * 2, height + margin * 2, null);
            g.drawImage(beak, 0, 0, width, height, null);
        }
    }

    private void prepare(double scale, Rectangle bird) {
        int width = (int) Math.round(bird.width * scale);
        int height = (int) Math.round(bird.height * scale);
        if (body != null && body.getWidth() == width && body.getHeight() == height) {
            return;
        }
        body = scaled(PHOTO, width, height);
        holding = null;
        beak = cutBeak(body);
        beakShadow = shadow(beak, (int) Math.round(SHADOW_MARGIN * scale));
        // 어깨로 갈수록 바탕에 살짝 스며들게 한다.
        Graphics2D g = body.createGraphics();
        g.setComposite(AlphaComposite.DstIn);
        g.setPaint(new GradientPaint(width * .55f, 0, Color.WHITE, width, 0, new Color(255, 255, 255, 166)));
        g.fillRect(0, 0, width, height);
        g.dispose();
    }

    // parrot.png 원본(384×358)에서 가슴과 맞닿는 부리 안쪽 곡선만 따면 바깥 윤곽은 사진의 투명도가 맡는다.
    private static BufferedImage cutBeak(BufferedImage body) {
        Path2D tip = new Path2D.Double();
        tip.moveTo(0, 160);
        tip.lineTo(119, 160);
        tip.curveTo(120, 199, 94, 188, 119, 235);
        tip.lineTo(0, 235);
        tip.closePath();

        BufferedImage image = new BufferedImage(body.getWidth(), body.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(body.getWidth() / 384.0, body.getHeight() / 358.0);
            g.fill(tip);
            g.setComposite(AlphaComposite.SrcIn);
            g.drawImage(body, 0, 0, 384, 358, null);
        } finally {
            g.dispose();
        }
        return image;
    }

    // 부리가 카드에 닿는 곳의 옅은 그늘
    private static BufferedImage shadow(BufferedImage shape, int margin) {
        BufferedImage image = new BufferedImage(shape.getWidth() + margin * 2, shape.getHeight() + margin * 2,
                BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        g.drawImage(shape, margin, margin, null);
        g.setComposite(AlphaComposite.SrcIn);
        g.setColor(new Color(20, 26, 38, 105));
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.dispose();

        float[] kernel = new float[Math.max(1, margin / 3) * 2 + 1];
        Arrays.fill(kernel, 1f / kernel.length);
        ConvolveOp across = new ConvolveOp(new Kernel(kernel.length, 1, kernel), ConvolveOp.EDGE_ZERO_FILL, null);
        ConvolveOp down = new ConvolveOp(new Kernel(1, kernel.length, kernel), ConvolveOp.EDGE_ZERO_FILL, null);
        for (int i = 0; i < 2; i++) {
            image = down.filter(across.filter(image, null), null);
        }
        return image;
    }

    // 한 번에 크게 줄이면 거칠어지므로 절반씩 줄여 나간다
    private static BufferedImage scaled(BufferedImage source, int width, int height) {
        BufferedImage current = source;
        while (current.getHeight() / 2 >= height) {
            current = draw(current, current.getWidth() / 2, current.getHeight() / 2);
        }
        return draw(current, width, height);
    }

    private static BufferedImage draw(BufferedImage source, int width, int height) {
        BufferedImage target = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = target.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g.drawImage(source, 0, 0, width, height, null);
        } finally {
            g.dispose();
        }
        return target;
    }
}
