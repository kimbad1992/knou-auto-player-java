package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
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
 * 모서리가 둥근 흰 카드. 테두리와 그림자는 없다.
 * 줄({@link #addRow}) 사이는 선이 아니라 간격으로 나눈다. 줄은 왼쪽에 이름, 오른쪽에 조작부를 둔다.
 */
public class Card extends JPanel {

    private static final int FIELD_ROW_HEIGHT = 46;
    private static final int ROW_HEIGHT = 42;
    private static final int ROW_PADDING = 16;
    private static final int ROW_PADDING_VERTICAL = 6;
    private static final int LABEL_WIDTH = 72;

    public Card() {
        setOpaque(false);
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        int edge = UIScale.scale(5);
        setBorder(BorderFactory.createEmptyBorder(edge, 0, edge, 0));
    }

    /** 내용 하나로 꽉 채운 카드 (예: 기록). 둥근 모서리가 가려지지 않게 안쪽으로 들인다. */
    public static Card wrapping(JComponent content) {
        Card card = new Card();
        card.setLayout(new BorderLayout());
        int inset = UIScale.scale(5);
        card.setBorder(BorderFactory.createEmptyBorder(inset, inset, inset, inset));
        card.add(content, BorderLayout.CENTER);
        return card;
    }

    /** 줄을 추가한다. */
    public void addRow(JComponent row) {
        row.setAlignmentX(LEFT_ALIGNMENT);
        add(row);
    }

    /**
     * 이름과 설명 + 오른쪽 끝의 스위치. 줄 어디를 눌러도 스위치가 바뀐다.
     *
     * @param description 이름 아래에 작게 보일 한 줄 설명. 이름만으로 알 수 있으면 null
     */
    public static JPanel switchRow(String label, String description, JCheckBox toggle) {
        JLabel name = new JLabel(label);
        name.setForeground(Theme.INK);
        toggle.getAccessibleContext().setAccessibleName(label);
        toggle.getAccessibleContext().setAccessibleDescription(description);
        // 스위치를 잠그면 이름도 흐리게 해서 누를 수 없음을 보인다
        toggle.addPropertyChangeListener("enabled",
                e -> name.setForeground(toggle.isEnabled() ? Theme.INK : Theme.MUTED));

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(name);
        if (description != null) {
            JLabel detail = Theme.muted(description);
            // 창이 좁으면 줄을 밀어내지 않고 말줄임표로 줄어든다
            detail.setMinimumSize(new Dimension(0, detail.getPreferredSize().height));
            detail.setAlignmentX(Component.LEFT_ALIGNMENT);
            text.add(Box.createVerticalStrut(UIScale.scale(2)));
            text.add(detail);
        }

        JPanel row = rowPanel(ROW_HEIGHT);
        row.add(centered(text), BorderLayout.CENTER);
        row.add(toggle, BorderLayout.EAST);

        row.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (toggle.isEnabled() && e.getButton() == MouseEvent.BUTTON1) {
                    toggle.requestFocusInWindow();
                    toggle.doClick(0);
                }
            }
        });
        row.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggle.addPropertyChangeListener("enabled", e -> row.setCursor(
                Cursor.getPredefinedCursor(toggle.isEnabled() ? Cursor.HAND_CURSOR : Cursor.DEFAULT_CURSOR)));
        return row;
    }

    /** 이름과 설명 + 오른쪽 끝에서 여럿 중 하나 고르기 */
    public static JPanel choiceRow(String label, String description, SegmentedControl choice) {
        JLabel name = new JLabel(label);
        name.setForeground(Theme.INK);
        JLabel detail = Theme.muted(description);
        detail.setMinimumSize(new Dimension(0, detail.getPreferredSize().height));
        choice.getAccessibleContext().setAccessibleName(label);
        choice.getAccessibleContext().setAccessibleDescription(description);
        choice.addPropertyChangeListener("enabled",
                e -> name.setForeground(choice.isEnabled() ? Theme.INK : Theme.MUTED));

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        name.setAlignmentX(Component.LEFT_ALIGNMENT);
        detail.setAlignmentX(Component.LEFT_ALIGNMENT);
        text.add(name);
        text.add(Box.createVerticalStrut(UIScale.scale(2)));
        text.add(detail);

        JPanel row = rowPanel(ROW_HEIGHT);
        row.add(centered(text), BorderLayout.CENTER);
        // 스위치와 오른쪽 끝을 맞춘다 (스위치는 바깥 테두리 자리만큼 안쪽에 그려진다)
        JComponent end = centered(choice);
        end.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, UIScale.scale(ToggleSwitch.FOCUS_MARGIN)));
        row.add(end, BorderLayout.EAST);
        return row;
    }

    /** 이름 + 나머지 너비를 채우는 입력란 */
    public static JPanel fieldRow(String label, JComponent field) {
        JLabel name = new JLabel(label);
        name.setForeground(Theme.INK);
        name.setLabelFor(field);
        name.setPreferredSize(new Dimension(UIScale.scale(LABEL_WIDTH), name.getPreferredSize().height));

        JPanel row = rowPanel(FIELD_ROW_HEIGHT);
        row.add(name, BorderLayout.WEST);
        row.add(centered(field), BorderLayout.CENTER);
        return row;
    }

    /** 입력란 바로 밑에 붙는 글 (무엇을 고칠지). 입력란과 왼쪽을 맞춘다 */
    public static JPanel noteRow(JComponent note) {
        JPanel row = rowPanel(0);
        // 입력란의 테두리 자리(2)까지 들인다
        int left = UIScale.scale(ROW_PADDING + LABEL_WIDTH + 12 + 2);
        row.setBorder(BorderFactory.createEmptyBorder(0, left, UIScale.scale(6), UIScale.scale(ROW_PADDING)));
        row.add(note, BorderLayout.CENTER);
        return row;
    }

    /** {@link #noteRow}의 글이 차지할 수 있는 너비 */
    public static int noteWidth(int cardWidth) {
        return cardWidth - UIScale.scale(ROW_PADDING * 2 + LABEL_WIDTH + 12 + 2);
    }

    private static JPanel rowPanel(int minimumHeight) {
        JPanel row = new JPanel(new BorderLayout(UIScale.scale(12), 0)) {
            @Override
            public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }

            @Override
            public Dimension getPreferredSize() {
                Dimension size = super.getPreferredSize();
                return new Dimension(size.width, Math.max(size.height, UIScale.scale(minimumHeight)));
            }
        };
        row.setOpaque(false);
        int side = UIScale.scale(ROW_PADDING);
        int vertical = UIScale.scale(ROW_PADDING_VERTICAL);
        row.setBorder(BorderFactory.createEmptyBorder(vertical, side, vertical, side));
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
            g2.setColor(Theme.CARD);
            g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc));
        } finally {
            g2.dispose();
        }
    }
}
