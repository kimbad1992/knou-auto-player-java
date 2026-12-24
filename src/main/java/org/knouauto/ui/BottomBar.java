package org.knouauto.ui;

import com.formdev.flatlaf.util.UIScale;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.Graphics;

/**
 * 창 아래에 붙은 막대. 창 너비를 다 쓰고, 윗선이 진행 표시({@link RunBar})를 겸한다.
 * 카드와 같은 면이라 모서리나 그림자를 따로 두지 않는다. 내용이 바뀌어도 높이는 그대로다.
 */
public class BottomBar extends JPanel {

    private static final int HEIGHT = 72;

    /**
     * @param line    윗선
     * @param text    왼쪽: 지금 상태
     * @param actions 오른쪽: 누를 버튼
     */
    public BottomBar(RunBar line, JComponent text, JComponent actions) {
        super(new BorderLayout());
        setOpaque(false);
        JPanel content = Theme.clear(new JPanel(new BorderLayout(UIScale.scale(16), 0)));
        // 글은 화면 제목과, 버튼은 카드 오른쪽 끝과 줄을 맞춘다
        content.setBorder(BorderFactory.createEmptyBorder(0, UIScale.scale(24), 0, UIScale.scale(20)));
        content.add(text, BorderLayout.CENTER);
        content.add(actions, BorderLayout.EAST);
        add(line, BorderLayout.NORTH);
        add(content, BorderLayout.CENTER);
    }

    @Override
    public Dimension getPreferredSize() {
        return new Dimension(super.getPreferredSize().width, UIScale.scale(HEIGHT));
    }

    @Override
    protected void paintComponent(Graphics g) {
        g.setColor(Theme.CARD);
        g.fillRect(0, 0, getWidth(), getHeight());
    }
}
