package org.knouauto.ui;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.knouauto.ui.ParrotPerch.Pose;

import javax.imageio.ImageIO;
import javax.swing.JFrame;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.knouauto.ui.UiTestSupport.onEdt;

/** 앵무새가 꾸밈에 머무는지: 글을 가리지 않고, 자리가 없으면 비켜난다. (창은 띄우지 않는다) */
class ParrotPerchTest {

    private static final int CARD_TOP = 100;
    /** 카드 윗변에서 첫 글자가 시작되는 곳까지 (카드 안쪽 여백 5 + 줄 여백 8) */
    private static final int FIRST_TEXT = 13;

    private JFrame frame;
    private JPanel card;
    private ParrotPerch perch;

    @BeforeAll
    static void setUp() throws Exception {
        UiTestSupport.prepare();
    }

    @BeforeEach
    void build() throws Exception {
        onEdt(() -> {
            JPanel page = new JPanel(null);
            page.setOpaque(false);
            card = new JPanel();
            card.setBackground(Color.WHITE);
            card.setBounds(20, CARD_TOP, 460, 300);
            page.add(card);
            page.setPreferredSize(new Dimension(500, 400));
            perch = new ParrotPerch(page);
            frame = new JFrame();
            frame.setContentPane(perch);
            frame.addNotify();
            frame.pack();
            frame.validate();
        });
    }

    @AfterEach
    void close() throws Exception {
        onEdt(() -> frame.dispose());
    }

    @Test
    void beakReachesOverCardButNotOverText() throws Exception {
        onEdt(() -> {
            perch.perch(card, Pose.HOLD, () -> 0);
            int covered = coveredBelowCardTop();
            assertTrue(covered >= 6, "부리가 카드 앞으로 걸친다: " + covered);
            assertTrue(covered <= FIRST_TEXT, "카드의 첫 글자를 가리지 않는다: " + covered);
        });
    }

    // 앞에 있는 부리에는 머리의 그늘이 지지 않는다. (지면 카드 윗변에서 밝기가 갈려 부리에 가로줄이 생긴다)
    @Test
    void beakInFrontIsNotShaded() throws Exception {
        BufferedImage original = ImageIO.read(ParrotPerch.class.getResource("/parrot-beak.png"));
        onEdt(() -> {
            perch.perch(card, Pose.HOLD, () -> 0);
            Rectangle bird = perch.parrotBounds();
            BufferedImage image = paint();
            // 카드 바로 위에서 부리의 붉은 부분
            int x = bird.x + Math.round(bird.width * 0.21f);
            int y = CARD_TOP - 2;
            double scale = original.getHeight() / (double) bird.height;
            int shown = brightness(image, x, y, 1);
            int expected = brightness(original, (int) ((x - bird.x) * scale), (int) ((y - bird.y) * scale), (int) scale);
            assertTrue(Math.abs(shown - expected) <= 8, "화면 " + shown + ", 원본 " + expected);
        });
    }

    // 한 변이 size인 네모의 평균 밝기
    private static int brightness(BufferedImage image, int left, int top, int size) {
        int sum = 0;
        for (int y = top; y < top + size; y++) {
            for (int x = left; x < left + size; x++) {
                Color color = new Color(image.getRGB(x, y));
                sum += color.getRed() + color.getGreen() + color.getBlue();
            }
        }
        return sum / (3 * size * size);
    }

    @Test
    void otherPosesStayBehindCard() throws Exception {
        onEdt(() -> {
            for (Pose pose : new Pose[]{Pose.PEEK, Pose.UP}) {
                perch.perch(card, pose, () -> 0);
                assertNotNull(perch.parrotBounds());
                assertEquals(0, coveredBelowCardTop(), pose.name());
            }
        });
    }

    @Test
    void parrotLeavesWhenTextNeedsTheRoom() throws Exception {
        onEdt(() -> {
            perch.perch(card, Pose.HOLD, () -> 300);
            Rectangle bird = perch.parrotBounds();
            assertNotNull(bird);
            assertTrue(bird.x >= 20 + 300, "글의 오른쪽에 있다");
            perch.perch(card, Pose.HOLD, () -> 330);
            assertNull(perch.parrotBounds());
            perch.perch(card, Pose.HIDDEN, () -> 0);
            assertNull(perch.parrotBounds());
        });
    }

    // 카드가 스크롤되어 윗변이 가려지면 앵무새도 숨고, 돌아오면 다시 보인다
    @Test
    void parrotHidesWhenCardScrollsAway() throws Exception {
        onEdt(() -> {
            JPanel tall = new JPanel(null);
            tall.setPreferredSize(new Dimension(500, 900));
            JPanel scrolledCard = new JPanel();
            scrolledCard.setBounds(20, 24, 460, 300);
            tall.add(scrolledCard);
            FadeScrollPane scroll = new FadeScrollPane(tall);
            ParrotPerch scrolling = new ParrotPerch(scroll);
            frame.setContentPane(scrolling);
            frame.validate();
            scrolling.perch(scrolledCard, Pose.PEEK, () -> 0);
            assertNotNull(scrolling.parrotBounds());
            scroll.getViewport().setViewPosition(new Point(0, 60));
            assertNull(scrolling.parrotBounds());
            scroll.getViewport().setViewPosition(new Point(0, 0));
            assertNotNull(scrolling.parrotBounds());
        });
    }

    private BufferedImage paint() {
        BufferedImage image = new BufferedImage(500, 400, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        perch.paint(g);
        g.dispose();
        return image;
    }

    // 카드가 하얗지 않게 된 가장 아래 줄 (카드 윗변부터)
    private int coveredBelowCardTop() {
        BufferedImage image = paint();
        int lowest = 0;
        for (int y = CARD_TOP; y < CARD_TOP + 60; y++) {
            for (int x = 40; x < 460; x++) {
                // 옅은 그늘은 글을 가리지 않으므로 뚜렷한 색만 센다
                if (new Color(image.getRGB(x, y)).getGreen() < 170) {
                    lowest = y - CARD_TOP + 1;
                }
            }
        }
        return lowest;
    }
}
