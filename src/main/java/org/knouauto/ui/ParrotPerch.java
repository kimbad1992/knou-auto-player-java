package org.knouauto.ui;

import com.formdev.flatlaf.util.Animator;
import com.formdev.flatlaf.util.UIScale;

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
import java.awt.image.BufferedImage;
import java.awt.image.ConvolveOp;
import java.awt.image.Kernel;
import java.io.InputStream;
import java.util.Arrays;
import java.util.function.IntSupplier;

/**
 * 화면을 담고, 카드 뒤에서 내다보는 앵무새를 그린다. 이 앱에서 꾸밈은 이것 하나다.
 * <p>
 * 입체감은 효과가 아니라 앞뒤로 낸다: 머리는 카드 뒤에, 부리 끝만 카드 앞에 그려 카드를 물고 있는 것처럼 보인다.
 * 그늘은 카드와 닿는 곳에만 옅게 둔다. (카드 자체에는 그림자를 두지 않는다)
 * 그림 두 장(parrot.png, parrot-beak.png)은 icon.png의 흰 테두리를 벗기고 왼쪽을 보게 뒤집은 머리와, 거기서 부리만 오려낸 것이다.
 */
public final class ParrotPerch extends JPanel {

    /** 앵무새의 자세 */
    public enum Pose {
        HIDDEN(0, false),
        /** 눈만 내민다 */
        PEEK(34, false),
        /** 올라와 부리로 카드를 문다 */
        HOLD(73, true),
        /** 고개를 든다. 부리 끝까지 카드 위로 나온다 */
        UP(86, true);

        /** 카드 위로 올라온 높이 */
        final int rise;
        final boolean beakInFront;

        Pose(int rise, boolean beakInFront) {
            this.rise = rise;
            this.beakInFront = beakInFront;
        }
    }

    private static final int HEIGHT = 92;
    /** 카드 오른쪽 끝에서 띄우는 거리 */
    private static final int INSET = 22;
    /** 글과 이보다 가까워지면 앵무새를 숨긴다 */
    private static final int TEXT_GAP = 10;
    /** 부리 끝까지 카드 위로 나오는 높이. 여기까지 올라와야 부리를 카드 앞으로 걸칠 수 있다 */
    private static final int CLEAR_OF_CARD = 88;
    private static final int CLIMB_MILLIS = 420;
    private static final int MOVE_MILLIS = 280;
    private static final int SHADE_HEIGHT = 20;
    private static final Color SHADE = new Color(14, 18, 26, 92);
    private static final int SHADOW_MARGIN = 8;

    private static final BufferedImage HEAD = load("/parrot.png");
    private static final BufferedImage BEAK = load("/parrot-beak.png");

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
    private double scale;
    private BufferedImage head;
    private BufferedImage beak;
    private BufferedImage beakShadow;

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
        boolean moves = this.card == card && isShowing() && Animator.useAnimation();
        if (this.card != card) {
            if (this.card != null) {
                this.card.removeHierarchyBoundsListener(follow);
            }
            card.addHierarchyBoundsListener(follow);
        }
        this.card = card;
        this.pose = pose;
        if (animator != null) {
            animator.stop();
            animator = null;
        }
        if (moves) {
            move(pose);
        } else {
            settle(pose);
        }
    }

    private void settle(Pose target) {
        rise = target.rise;
        beakInFront = target.beakInFront;
        repaint();
    }

    private void move(Pose target) {
        float from = rise;
        // 부리가 카드 뒤에 있으면 먼저 카드 위로 다 올라온 뒤에 내려오며 문다
        boolean climbs = target.beakInFront && !beakInFront;
        animator = new Animator(climbs ? CLIMB_MILLIS : MOVE_MILLIS, t -> {
            if (!climbs) {
                rise = from + (target.rise - from) * easeOut(t);
            } else if (t < 0.6f) {
                rise = from + (CLEAR_OF_CARD - from) * easeOut(t / 0.6f);
            } else {
                beakInFront = true;
                rise = CLEAR_OF_CARD + (target.rise - CLEAR_OF_CARD) * easeOut((t - 0.6f) / 0.4f);
            }
            repaint();
        }, () -> settle(target));
        animator.start();
    }

    private static float easeOut(float t) {
        return 1 - (1 - t) * (1 - t) * (1 - t);
    }

    @Override
    public void removeNotify() {
        if (animator != null) {
            animator.stop();
            animator = null;
            settle(pose);
        }
        super.removeNotify();
    }

    // ---------------------------------------------------------------- 그리기

    /** 지금 앵무새가 보일 자리. 보이지 않으면 null */
    Rectangle parrotBounds() {
        if (HEAD == null || BEAK == null || card == null || rise <= 0) {
            return null;
        }
        Point corner = SwingUtilities.convertPoint(card, 0, 0, this);
        int height = UIScale.scale(HEIGHT);
        int width = Math.round(height * HEAD.getWidth() / (float) HEAD.getHeight());
        int left = card.getWidth() - UIScale.scale(INSET) - width;
        // 글과 겹치거나, 스크롤되어 카드 윗변이 보이지 않으면 숨는다
        if (left < textRight.getAsInt() + UIScale.scale(TEXT_GAP) || card.getVisibleRect().y > 0) {
            return null;
        }
        return new Rectangle(corner.x + left, corner.y - Math.round(UIScale.scale(rise)), width, height);
    }

    @Override
    protected void paintChildren(Graphics graphics) {
        Rectangle bird = parrotBounds();
        if (bird == null) {
            super.paintChildren(graphics);
            return;
        }
        int edge = SwingUtilities.convertPoint(card, 0, 0, this).y;
        Graphics2D g = (Graphics2D) graphics.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            prepare(Math.max(1, g.getTransform().getScaleX()), bird);

            Graphics2D behind = (Graphics2D) g.create();
            behind.clipRect(0, 0, getWidth(), edge);
            behind.drawImage(shaded(bird, edge - bird.y), bird.x, bird.y, bird.width, bird.height, null);
            behind.dispose();

            super.paintChildren(graphics);

            if (beakInFront) {
                Graphics2D onCard = (Graphics2D) g.create();
                onCard.clipRect(0, edge, getWidth(), getHeight() - edge);
                int margin = UIScale.scale(SHADOW_MARGIN);
                onCard.drawImage(beakShadow, bird.x - margin + UIScale.scale(1), bird.y - margin + UIScale.scale(2),
                        bird.width + margin * 2, bird.height + margin * 2, null);
                onCard.dispose();
                // 부리는 카드 위쪽까지 통째로 다시 그린다. 앞에 있는 부리에는 머리의 그늘이 지지 않고, 카드 윗변에서 끊겨 보이지 않는다
                g.drawImage(beak, bird.x, bird.y, bird.width, bird.height, null);
            }
        } finally {
            g.dispose();
        }
    }

    private void prepare(double scale, Rectangle bird) {
        int width = (int) Math.round(bird.width * scale);
        int height = (int) Math.round(bird.height * scale);
        if (head != null && this.scale == scale && head.getWidth() == width && head.getHeight() == height) {
            return;
        }
        this.scale = scale;
        head = scaled(HEAD, width, height);
        beak = scaled(BEAK, width, height);
        beakShadow = shadow(beak, (int) Math.round(UIScale.scale(SHADOW_MARGIN) * scale));
    }

    // 카드에 가까울수록 살짝 어두워지는 머리. 뒤에 있다는 것이 드러난다
    private BufferedImage shaded(Rectangle bird, int visible) {
        BufferedImage image = new BufferedImage(head.getWidth(), head.getHeight(), BufferedImage.TYPE_INT_ARGB_PRE);
        Graphics2D g = image.createGraphics();
        try {
            g.drawImage(head, 0, 0, null);
            g.scale(scale, scale);
            g.setComposite(AlphaComposite.SrcAtop);
            int depth = UIScale.scale(SHADE_HEIGHT);
            g.setPaint(new GradientPaint(0, visible - depth, new Color(SHADE.getRGB() & 0xFFFFFF, true), 0, visible, SHADE));
            g.fillRect(0, visible - depth, bird.width, depth);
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
