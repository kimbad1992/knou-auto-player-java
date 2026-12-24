package org.knouauto.ui;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 진행 막대: 진행한 만큼만 색이 차고, 앞쪽 끝으로 갈수록 밝아지는지 */
class RunBarTest {

    private static final int WIDTH = 400;
    private final RunBar bar = new RunBar();

    @BeforeEach
    void size() {
        bar.setSize(WIDTH, bar.getPreferredSize().height);
        bar.setActive(true);
    }

    @Test
    void fillEndsWhereTheProgressIs() {
        for (int value : new int[]{1, 25, 71, 100}) {
            bar.setValue(value);
            BufferedImage image = paint();
            int end = WIDTH * value / 100;
            assertTrue(colored(image, end - 3), value + "%: 끝까지 찬다");
            if (value < 100) {
                assertTrue(!colored(image, end + 1), value + "%: 넘어가지 않는다");
            }
        }
    }

    @Test
    void fillStartsInTheRunColourAndBrightensToTheTip() {
        bar.setValue(80);
        BufferedImage image = paint();
        assertEquals(Theme.RUN, at(image, 0), "창 끝은 둥글지 않고, 재생 표시와 같은 색이다");
        assertEquals(Theme.RUN, at(image, 100));
        assertTrue(at(image, 200).getGreen() > Theme.RUN.getGreen());
        assertTrue(at(image, 310).getGreen() > at(image, 200).getGreen());
    }

    @Test
    void nothingIsFilledAtZeroOrAtRest() {
        assertTrue(!colored(paint(), 0));
        bar.setValue(50);
        bar.setActive(false);
        assertTrue(!colored(paint(), 0));
    }

    private BufferedImage paint() {
        BufferedImage image = new BufferedImage(WIDTH, bar.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, WIDTH, bar.getHeight());
        bar.paint(g);
        g.dispose();
        return image;
    }

    private static Color at(BufferedImage image, int x) {
        return new Color(image.getRGB(x, image.getHeight() / 2));
    }

    private static boolean colored(BufferedImage image, int x) {
        Color color = at(image, x);
        return color.getRed() - color.getBlue() > 60;
    }
}
