package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.geom.RoundRectangle2D;

/**
 * 모서리가 둥근 흰 카드. 줄({@link #addRow})을 넣으면 줄 사이에 가는 선을 긋는다.
 * 줄은 왼쪽에 이름, 오른쪽에 조작부를 둔다.
 */
public class Card extends JPanel {

    private static final int ROW_HEIGHT = 44;
    private static final int ROW_PADDING = 14;
    private static final int LABEL_WIDTH = 84;

    public Card() {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
    }

    /** 내용 하나로 꽉 채운 카드 (예: 로그) */
    public static Card wrapping(JComponent content) {
        Card card = new Card();
        card.setLayout(new BorderLayout());
        int inset = UIScale.scale(4);
        card.setBorder(BorderFactory.createEmptyBorder(inset, inset, inset, inset));
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    /** 줄을 추가한다. 앞 줄이 있으면 사이에 선을 긋는다. */
    public void addRow(JComponent row) {
        if (getComponentCount() > 0) {
            add(new Hairline());
        }
        row.setAlignmentX(LEFT_ALIGNMENT);
        add(row);
    }

    /** 줄을 보이거나 숨긴다. 줄 사이의 선도 함께 맞춘다. */
    public void setRowVisible(JComponent row, boolean visible) {
        row.setVisible(visible);
        boolean rowAbove = false;
        Component[] children = getComponents();
        for (int i = 0; i < children.length; i++) {
            if (children[i] instanceof Hairline) {
                boolean rowBelow = i + 1 < children.length && children[i + 1].isVisible();
                children[i].setVisible(rowAbove && rowBelow);
            } else if (children[i].isVisible()) {
                rowAbove = true;
            }
        }
        revalidate();
        repaint();
    }

    /** 이름 + 오른쪽 끝의 스위치. 줄 어디를 눌러도 스위치가 바뀐다. */
    public static JPanel switchRow(String label, JCheckBox toggle, String tooltip) {
        JLabel name = new JLabel(label);
        name.setForeground(Theme.INK);
        toggle.getAccessibleContext().setAccessibleName(label);

        JPanel row = rowPanel();
        row.add(name, BorderLayout.CENTER);
        row.add(toggle, BorderLayout.EAST);
        if (tooltip != null) {
            row.setToolTipText(tooltip);
            name.setToolTipText(tooltip);
            toggle.setToolTipText(tooltip);
        }

        MouseAdapter press = new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (toggle.isEnabled() && e.getButton() == MouseEvent.BUTTON1) {
                    toggle.requestFocusInWindow();
                    toggle.doClick(0);
                }
            }
        };
        row.addMouseListener(press);
        name.addMouseListener(press);
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return row;
    }

    /** 이름 + 나머지 너비를 채우는 입력란 */
    public static JPanel fieldRow(String label, JComponent field) {
        JLabel name = new JLabel(label);
        name.setForeground(Theme.INK);
        name.setLabelFor(field);
        name.setPreferredSize(new Dimension(UIScale.scale(LABEL_WIDTH), name.getPreferredSize().height));

        JPanel row = rowPanel();
        row.add(name, BorderLayout.WEST);
        row.add(centered(field), BorderLayout.CENTER);
        return row;
    }

    private static JPanel rowPanel() {
        JPanel row = new JPanel(new BorderLayout(UIScale.scale(12), 0)) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }

            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(size.width, Math.max(size.height, UIScale.scale(ROW_HEIGHT)));
            }
        };
        row.setOpaque(false);
        int padding = UIScale.scale(ROW_PADDING);
        row.setBorder(BorderFactory.createEmptyBorder(0, padding, 0, padding));
        return row;
    }

    // 줄 높이에 맞춰 늘어나지 않고 세로 가운데에 놓이게 한다
    private static JComponent centered(JComponent content) {
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setOpaque(false);
        GridBagConstraints c = new GridBagConstraints();
        c.weightx = 1;
        c.fill = GridBagConstraints.HORIZONTAL;
        holder.add(content, c);
        return holder;
    }

    @Override
    protected void paintComponent(Graphics g) {
        Graphics2D g2 = (Graphics2D) g.create();
        try {
            FlatUIUtils.setRenderingHints(g2);
            float arc = UIScale.scale(Theme.RADIUS_CARD * 2f);
            float w = getWidth();
            float h = getHeight();
            g2.setColor(Theme.LINE);
            g2.fill(new RoundRectangle2D.Float(0, 0, w, h, arc, arc));
            g2.setColor(Theme.SURFACE);
            g2.fill(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, arc - 2, arc - 2));
        } finally {
            g2.dispose();
        }
    }

    // 줄 사이의 가는 선 (왼쪽을 들여 긋는다)
    private static final class Hairline extends JComponent {
        Hairline() {
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getPreferredSize() {
            return new Dimension(0, 1);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 1);
        }

        @Override
        protected void paintComponent(Graphics g) {
            int inset = UIScale.scale(ROW_PADDING);
            g.setColor(Theme.LINE);
            g.fillRect(inset, 0, getWidth() - inset, 1);
        }
    }
}
