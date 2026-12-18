package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import javax.swing.Scrollable;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.List;

/** 수강할 과목을 고르는 창. EDT에서 쓴다. */
public final class LectureSelectionDialog {

    private final JDialog dialog;
    private final List<JCheckBox> checkBoxes = new ArrayList<>();
    private boolean confirmed;

    /**
     * 창을 띄우고 닫힐 때까지 기다린다.
     *
     * @param defaultSelected 처음부터 체크해 둘 과목 (이전에 고른 과목)
     * @return 시작으로 확정한 과목 제목 목록, 취소하면 null
     */
    public static List<String> choose(Window owner, List<String> lectureTitles, List<String> defaultSelected) {
        LectureSelectionDialog selection = new LectureSelectionDialog(owner, lectureTitles, defaultSelected);
        selection.dialog.setLocationRelativeTo(owner);
        selection.dialog.setVisible(true); // 모달: 닫힐 때까지 대기
        return selection.confirmed ? selection.selected() : null;
    }

    /** 창을 만들기만 하고 띄우지는 않는다. (화면 확인용) */
    static JDialog build(Window owner, List<String> lectureTitles, List<String> defaultSelected) {
        return new LectureSelectionDialog(owner, lectureTitles, defaultSelected).dialog;
    }

    private LectureSelectionDialog(Window owner, List<String> lectureTitles, List<String> defaultSelected) {
        dialog = new JDialog(owner, "수강할 과목 선택", Dialog.ModalityType.APPLICATION_MODAL);
        dialog.setDefaultCloseOperation(JDialog.DISPOSE_ON_CLOSE);
        Theme.styleWindow(dialog, dialog.getRootPane());

        JPanel listPanel = new ListBody();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setOpaque(false);
        boolean anyPreselected = false;
        for (String title : lectureTitles) {
            JCheckBox checkBox = new CheckRow(title);
            checkBox.setSelected(defaultSelected.contains(title));
            anyPreselected |= checkBox.isSelected();
            checkBoxes.add(checkBox);
            listPanel.add(checkBox);
        }
        JScrollPane scrollPane = new JScrollPane(listPanel);
        Theme.plainScroll(scrollPane);

        // 목록 위에 고정된 줄: 전체 선택과 고른 개수
        JCheckBox selectAllCheckBox = new CheckRow("전체 선택");
        selectAllCheckBox.setFont(Theme.semibold(14f));
        JLabel countLabel = Theme.muted("");
        countLabel.setBorder(BorderFactory.createEmptyBorder(0, 0, 0, UIScale.scale(14)));
        JPanel selectAllRow = new JPanel(new BorderLayout());
        selectAllRow.setOpaque(false);
        selectAllRow.add(selectAllCheckBox, BorderLayout.CENTER);
        selectAllRow.add(countLabel, BorderLayout.EAST);
        JPanel listHeader = new JPanel(new BorderLayout(0, UIScale.scale(4)));
        listHeader.setOpaque(false);
        listHeader.setBorder(BorderFactory.createEmptyBorder(0, 0, UIScale.scale(4), 0));
        listHeader.add(selectAllRow, BorderLayout.CENTER);
        listHeader.add(new Divider(), BorderLayout.SOUTH);

        JPanel list = new JPanel(new BorderLayout());
        list.setOpaque(false);
        list.add(listHeader, BorderLayout.NORTH);
        list.add(scrollPane, BorderLayout.CENTER);

        // 누르면 무엇이 시작되는지 버튼에 적는다. 고른 과목이 없으면 누를 수 없다.
        JButton startButton = new JButton();
        JButton cancelButton = new JButton("취소");
        Insets tall = new Insets(11, 16, 11, 16);
        startButton.setMargin(tall);
        cancelButton.setMargin(tall);
        Theme.fadeWhenDisabled(startButton, true);
        startButton.addActionListener(e -> {
            confirmed = true;
            dialog.dispose();
        });
        cancelButton.addActionListener(e -> dialog.dispose());

        Runnable sync = () -> {
            int count = 0;
            for (JCheckBox checkBox : checkBoxes) {
                if (checkBox.isSelected()) {
                    count++;
                }
            }
            selectAllCheckBox.setSelected(!checkBoxes.isEmpty() && count == checkBoxes.size());
            countLabel.setText(count + " / " + checkBoxes.size());
            startButton.setEnabled(count > 0);
            startButton.setText(count > 0 ? count + "개 과목 수강 시작" : "과목을 선택해 주세요");
        };
        selectAllCheckBox.addActionListener(e -> {
            boolean selected = selectAllCheckBox.isSelected();
            for (JCheckBox checkBox : checkBoxes) {
                checkBox.setSelected(selected);
            }
            sync.run();
        });
        for (JCheckBox checkBox : checkBoxes) {
            checkBox.addActionListener(e -> sync.run());
        }
        sync.run();

        JPanel buttons = new JPanel(new GridLayout(1, 2, UIScale.scale(8), 0));
        buttons.setOpaque(false);
        buttons.add(cancelButton);
        buttons.add(startButton);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JComponent title = Theme.title("수강할 과목", 20f);
        JComponent hint = Theme.muted(anyPreselected
                ? "지난번에 고른 과목이 선택되어 있습니다."
                : "수강할 과목을 선택해 주세요.");
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(title);
        header.add(Box.createVerticalStrut(UIScale.scale(5)));
        header.add(hint);

        JPanel content = new JPanel(new BorderLayout(0, UIScale.scale(14)));
        int margin = UIScale.scale(22);
        content.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(18), margin, UIScale.scale(18), margin));
        content.add(header, BorderLayout.NORTH);
        content.add(Card.wrapping(list), BorderLayout.CENTER);
        content.add(buttons, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(startButton);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setSize(UIScale.scale(420), UIScale.scale(470));
        dialog.setMinimumSize(new Dimension(UIScale.scale(340), UIScale.scale(300)));
    }

    private List<String> selected() {
        List<String> selected = new ArrayList<>();
        for (JCheckBox checkBox : checkBoxes) {
            if (checkBox.isSelected()) {
                selected.add(checkBox.getText().trim());
            }
        }
        return selected;
    }

    // 목록의 한 줄: 줄 어디를 눌러도 체크되고, 마우스를 올리면 옅게 표시된다
    private static final class CheckRow extends JCheckBox {
        CheckRow(String text) {
            super(text);
            setOpaque(false);
            setIcon(new CheckIcon());
            setIconTextGap(UIScale.scale(12));
            int side = UIScale.scale(12);
            int vertical = UIScale.scale(9);
            setBorder(BorderFactory.createEmptyBorder(vertical, side, vertical, side));
            setFocusPainted(false);
            setRolloverEnabled(true);
            setForeground(Theme.INK);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            setAlignmentX(Component.LEFT_ALIGNMENT);
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override
        protected void paintComponent(Graphics g) {
            if (getModel().isRollover() && isEnabled()) {
                Graphics2D g2 = (Graphics2D) g.create();
                try {
                    FlatUIUtils.setRenderingHints(g2);
                    float arc = UIScale.scale(Theme.RADIUS_FIELD * 2f);
                    g2.setColor(Theme.FILL);
                    g2.fill(new RoundRectangle2D.Float(0, 0, getWidth(), getHeight(), arc, arc));
                } finally {
                    g2.dispose();
                }
            }
            super.paintComponent(g);
        }
    }

    // 전체 선택 줄과 목록을 가르는 가는 선
    private static final class Divider extends JComponent {
        @Override
        public Dimension getPreferredSize() {
            return new Dimension(0, 1);
        }

        @Override
        protected void paintComponent(Graphics g) {
            int inset = UIScale.scale(12);
            g.setColor(Theme.LINE);
            g.fillRect(inset, 0, getWidth() - inset * 2, 1);
        }
    }

    // 스크롤 영역 안에서 너비는 창에 맞추고(긴 제목은 말줄임표) 높이만 스크롤되는 목록
    private static final class ListBody extends JPanel implements Scrollable {
        @Override
        public Dimension getPreferredScrollableViewportSize() {
            return getPreferredSize();
        }

        @Override
        public int getScrollableUnitIncrement(Rectangle visible, int orientation, int direction) {
            return UIScale.scale(20);
        }

        @Override
        public int getScrollableBlockIncrement(Rectangle visible, int orientation, int direction) {
            return Math.max(UIScale.scale(20), visible.height - UIScale.scale(20));
        }

        @Override
        public boolean getScrollableTracksViewportWidth() {
            return true;
        }

        @Override
        public boolean getScrollableTracksViewportHeight() {
            return false;
        }
    }
}
