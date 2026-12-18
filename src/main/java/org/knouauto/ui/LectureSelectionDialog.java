package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.KeyStroke;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.Dialog;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Window;
import java.awt.event.KeyEvent;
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

        JPanel listPanel = new JPanel();
        listPanel.setLayout(new BoxLayout(listPanel, BoxLayout.Y_AXIS));
        listPanel.setBackground(Theme.SURFACE);
        listPanel.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(6), UIScale.scale(10),
                UIScale.scale(6), UIScale.scale(10)));
        for (String title : lectureTitles) {
            JCheckBox checkBox = new JCheckBox(title);
            checkBox.setOpaque(false);
            checkBox.setIconTextGap(UIScale.scale(10));
            checkBox.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(7), 0, UIScale.scale(7), 0));
            checkBox.setSelected(defaultSelected.contains(title));
            checkBoxes.add(checkBox);
            listPanel.add(checkBox);
        }
        JScrollPane scrollPane = new JScrollPane(listPanel);
        Theme.plainScroll(scrollPane);

        // 전체 선택: 개별 체크 상태에 따라 같이 맞춰 준다
        JCheckBox selectAllCheckBox = new JCheckBox("전체 선택");
        selectAllCheckBox.setOpaque(false);
        selectAllCheckBox.setIconTextGap(UIScale.scale(10));
        Runnable syncSelectAll = () -> {
            boolean all = !checkBoxes.isEmpty();
            for (JCheckBox checkBox : checkBoxes) {
                all &= checkBox.isSelected();
            }
            selectAllCheckBox.setSelected(all);
        };
        selectAllCheckBox.addActionListener(e -> {
            boolean selected = selectAllCheckBox.isSelected();
            for (JCheckBox checkBox : checkBoxes) {
                checkBox.setSelected(selected);
            }
        });
        for (JCheckBox checkBox : checkBoxes) {
            checkBox.addActionListener(e -> syncSelectAll.run());
        }
        syncSelectAll.run();

        JButton startButton = new JButton("시작");
        JButton cancelButton = new JButton("취소");
        startButton.addActionListener(e -> {
            confirmed = true;
            dialog.dispose();
        });
        cancelButton.addActionListener(e -> dialog.dispose());

        // macOS는 기본 버튼이 오른쪽, Windows는 왼쪽
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.RIGHT, UIScale.scale(8), 0));
        buttonPanel.setOpaque(false);
        buttonPanel.add(Theme.isMac() ? cancelButton : startButton);
        buttonPanel.add(Theme.isMac() ? startButton : cancelButton);

        JPanel bottom = new JPanel(new BorderLayout());
        bottom.setOpaque(false);
        // 목록의 체크박스와 같은 세로줄에 오도록 들여 쓴다
        bottom.setBorder(BorderFactory.createEmptyBorder(0, UIScale.scale(15), 0, 0));
        bottom.add(selectAllCheckBox, BorderLayout.WEST);
        bottom.add(buttonPanel, BorderLayout.EAST);

        JPanel header = new JPanel();
        header.setOpaque(false);
        header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        JComponent title = Theme.title("수강할 과목", 20f);
        JComponent hint = Theme.muted("수강할 과목을 체크하세요.");
        title.setAlignmentX(Component.LEFT_ALIGNMENT);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        header.add(title);
        header.add(Box.createVerticalStrut(UIScale.scale(4)));
        header.add(hint);

        JPanel content = new JPanel(new BorderLayout(0, UIScale.scale(14)));
        int margin = UIScale.scale(22);
        content.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(18), margin, UIScale.scale(18), margin));
        content.add(header, BorderLayout.NORTH);
        content.add(Card.wrapping(scrollPane), BorderLayout.CENTER);
        content.add(bottom, BorderLayout.SOUTH);

        dialog.setContentPane(content);
        dialog.getRootPane().setDefaultButton(startButton);
        dialog.getRootPane().registerKeyboardAction(e -> dialog.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        dialog.setSize(UIScale.scale(440), UIScale.scale(420));
        dialog.setMinimumSize(new Dimension(UIScale.scale(340), UIScale.scale(280)));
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
}
