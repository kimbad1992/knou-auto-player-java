package org.knouauto.ui;

import com.formdev.flatlaf.ui.FlatUIUtils;
import com.formdev.flatlaf.util.UIScale;
import org.knouauto.model.RunResult;
import org.knouauto.model.StudyItem;
import org.knouauto.model.StudyItem.State;
import org.knouauto.model.StudyProgress;

import javax.swing.BorderFactory;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.ScrollPaneConstants;
import javax.swing.Scrollable;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Insets;
import java.awt.GridBagLayout;
import java.awt.Rectangle;
import java.awt.geom.RoundRectangle2D;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * 수강 화면. 큰 제목 하나와 목록 카드로 되어 있고, 지금 할 일에 따라 내용이 바뀐다:
 * 안내 → 과목 고르기 → 볼 영상 목록 → 끝난 결과. EDT에서 쓴다.
 */
public final class StudyPage extends JPanel {

    private static final String TITLE_ITEMS = "볼 영상";
    private static final String TITLE_CHOICE = "수강할 과목";
    private static final String OPEN_LOG = "자세한 기록 ›";
    private static final String SEE_LOG = "자세한 기록에서 까닭을 확인해 주세요.";
    private static final String SELECT_ALL = "전체 선택";
    private static final String SELECT_NONE = "전체 해제";
    private static final String CARD_MESSAGE = "message";
    private static final String CARD_LIST = "list";
    private static final int MESSAGE_WIDTH = 340;
    // 끝나는 시각은 이보다 많이 어긋날 때만 고쳐 쓴다 (몇 초 차이로 숫자가 오락가락하지 않게)
    private static final int END_TOLERANCE_MINUTES = 3;

    private final Headline headline = new Headline();
    private final JLabel detail = Theme.muted("");
    private final JButton logButton = Theme.textButton(OPEN_LOG);
    private final CardLayout cards = new CardLayout();
    private final JPanel detailRow = Theme.clear(new JPanel());
    private final Card card;
    private final JPanel cardHolder = Theme.clear(new JPanel(cards));
    private final JPanel messageHolder = Theme.clear(new JPanel(new GridBagLayout()));
    private final ListBody list = new ListBody();

    // 과목 고르기
    private final JButton toggleAllButton = new JButton(SELECT_ALL);
    private final List<JCheckBox> choices = new ArrayList<>();
    private Runnable choiceChanged;

    // 볼 영상 목록. 아직 없으면 null
    private StudyProgress progress;
    private double playbackRate = 1;
    private final List<ItemRow> rows = new ArrayList<>();
    private final List<GroupRow> groups = new ArrayList<>();
    /** 화면에 적은 끝나는 때(1970년부터 센 분). 아직 적지 않았으면 -1 */
    private long endMinute = -1;

    /** @param openLog '자세한 기록'을 누르면 할 일 */
    public StudyPage(Runnable openLog) {
        super(new BorderLayout(0, UIScale.scale(8)));
        setOpaque(false);
        detail.setMinimumSize(new Dimension(0, 0));

        toggleAllButton.setFont(Theme.semibold(Theme.SIZE_SMALL));
        toggleAllButton.setMargin(new Insets(4, 12, 4, 12));
        toggleAllButton.addActionListener(e -> toggleAll());
        logButton.addActionListener(e -> openLog.run());
        // 지난 선택 안내가 사라져도 전체 선택 버튼은 같은 자리에 둔다.
        detailRow.setLayout(new BoxLayout(detailRow, BoxLayout.X_AXIS));
        detailRow.add(toggleAllButton);
        detailRow.add(detail);
        detailRow.add(logButton);
        JPanel header = Theme.clear(new JPanel(new BorderLayout()));
        header.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(4), UIScale.scale(4), 0, 0));
        header.add(headline, BorderLayout.NORTH);
        header.add(detailRow, BorderLayout.CENTER);

        JScrollPane scrollPane = new JScrollPane(list, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        Theme.plainScroll(scrollPane);
        cardHolder.add(messageHolder, CARD_MESSAGE);
        cardHolder.add(scrollPane, CARD_LIST);
        // 창 높이는 설정 화면이 정하고, 목록은 남는 높이를 모두 쓴다
        cardHolder.setPreferredSize(new Dimension(0, UIScale.scale(120)));

        add(header, BorderLayout.NORTH);
        card = Card.wrapping(cardHolder);
        add(card, BorderLayout.CENTER);
        showMessage("수강을 시작하면 볼 영상이 여기에 나옵니다.");
    }

    // ---------------------------------------------------------------- 안내

    /** 목록 대신 안내 한마디를 보여 준다. */
    public void showMessage(String message) {
        clearContent();
        setHeader(TITLE_ITEMS, "");
        setMessage(message);
    }

    private void setMessage(String message) {
        messageHolder.removeAll();
        if (!message.isEmpty()) {
            Font font = Theme.font(Theme.SIZE_BODY);
            int width = Math.min(UIScale.scale(MESSAGE_WIDTH), getFontMetrics(font).stringWidth(message) + 2);
            WrapText text = new WrapText(message, width, Theme.MUTED);
            text.setFont(font);
            messageHolder.add(text);
        }
        messageHolder.revalidate();
        messageHolder.repaint();
        cards.show(cardHolder, CARD_MESSAGE);
    }

    private void setHeader(String title, String text) {
        headline.showText(title);
        setDetail(text);
    }

    private void setDetail(String text) {
        boolean selecting = choosing();
        toggleAllButton.setVisible(selecting);
        logButton.setVisible(!selecting);
        // 카드 위치는 유지하면서 제목과 버튼 사이에 여백을 둔다.
        headline.setBorder(selecting ? BorderFactory.createEmptyBorder(0, 0, UIScale.scale(4), 0) : null);
        detail.setBorder(selecting ? BorderFactory.createEmptyBorder(0, UIScale.scale(8), 0, 0) : null);
        detail.setText(text);
        detail.setVisible(!text.isEmpty());
        // 글이 없으면 버튼이 제목과 왼쪽을 맞춘다 (글자 버튼은 제 여백이 2 있다)
        logButton.setMargin(new Insets(4, text.isEmpty() ? -2 : 8, 4, 8));
        // 글의 길이에 따라 앵무새가 비켜나거나 돌아온다
        Component perch = SwingUtilities.getAncestorOfClass(ParrotPerch.class, this);
        if (perch != null) {
            perch.repaint();
        }
    }

    /** 앵무새가 뒤에 숨을 카드 */
    public JComponent card() {
        return card;
    }

    /** 카드 위에 놓인 글의 오른쪽 끝 (카드 왼쪽 끝부터) */
    public int textRight() {
        return detailRow.getX() + Math.max(headline.getPreferredSize().width, detailRow.getPreferredSize().width);
    }

    private void clearContent() {
        choices.clear();
        choiceChanged = null;
        progress = null;
        rows.clear();
        groups.clear();
        endMinute = -1;
        list.removeAll();
        list.revalidate();
        list.repaint();
    }

    // ---------------------------------------------------------------- 과목 고르기

    /**
     * 과목을 고르게 한다. 확정과 취소는 아래 막대의 버튼으로 한다.
     *
     * @param changed 고른 개수가 바뀔 때마다 알린다
     */
    public void showChoice(List<String> titles, List<String> preselected, Runnable changed) {
        clearContent();
        boolean any = false;
        for (String title : titles) {
            JCheckBox row = new ChoiceRow(title);
            row.setSelected(preselected.contains(title));
            any |= row.isSelected();
            row.addItemListener(e -> {
                detail.setVisible(false);
                onChoiceChanged();
            });
            choices.add(row);
            list.add(row);
        }
        choiceChanged = changed;
        setHeader(TITLE_CHOICE, any ? "지난번에 고른 과목을 불러왔습니다." : "");
        cards.show(cardHolder, CARD_LIST);
        onChoiceChanged();
        scrollToTop();
        if (!choices.isEmpty()) {
            choices.get(0).requestFocusInWindow();
        }
    }

    private boolean choosing() {
        return choiceChanged != null;
    }

    private void onChoiceChanged() {
        if (!choosing()) {
            return;
        }
        toggleAllButton.setText(selectedLectures().size() == choices.size() ? SELECT_NONE : SELECT_ALL);
        choiceChanged.run();
    }

    private void toggleAll() {
        boolean all = selectedLectures().size() < choices.size();
        choices.forEach(choice -> choice.setSelected(all));
    }

    public List<String> selectedLectures() {
        return choices.stream().filter(JCheckBox::isSelected).map(JCheckBox::getText).toList();
    }

    public int lectureCount() {
        return choices.size();
    }

    // ---------------------------------------------------------------- 볼 영상 목록

    public void showItems(List<StudyItem> items) {
        clearContent();
        progress = new StudyProgress(items);
        progress.playbackRate(playbackRate);
        String lecture = null;
        for (StudyItem item : items) {
            if (!item.lecture().equals(lecture)) {
                lecture = item.lecture();
                GroupRow group = new GroupRow(lecture, groups.isEmpty());
                groups.add(group);
                list.add(group);
            }
            ItemRow row = new ItemRow(item.title());
            rows.add(row);
            list.add(row);
        }
        for (int i = 0; i < rows.size(); i++) {
            rows.get(i).show(State.WAITING, null, progress.minutesLeft(i));
        }
        refreshSummary();
        cards.show(cardHolder, CARD_LIST);
        scrollToTop();
    }

    /** 앞으로 볼 영상의 재생 속도. 남은 시간을 다시 어림한다 */
    public void setPlaybackRate(double rate) {
        playbackRate = rate;
        if (progress == null) {
            return;
        }
        progress.playbackRate(rate);
        for (int i = 0; i < rows.size(); i++) {
            if (progress.state(i) == State.WAITING) {
                rows.get(i).show(State.WAITING, null, progress.minutesLeft(i));
            }
        }
        refreshSummary();
    }

    /** 영상 하나의 상태를 바꾼다. */
    public void mark(int index, State state, String note) {
        if (progress == null || index >= rows.size()) {
            return;
        }
        progress.mark(index, state);
        rows.get(index).show(state, note, progress.minutesLeft(index));
        refreshSummary();
        list.revalidate();
        if (state == State.PLAYING) {
            // 줄의 자리가 정해진 뒤에 지금 보는 영상이 보이게 한다. 앞뒤 한 줄씩 함께
            SwingUtilities.invokeLater(() -> {
                if (index < rows.size()) {
                    ItemRow row = rows.get(index);
                    row.scrollRectToVisible(new Rectangle(0, -row.getHeight(), 1, row.getHeight() * 3));
                }
            });
        }
    }

    /** 재생 중인 영상을 넘어갈 때까지 남은 시간(초) */
    public void setPlayingSecondsLeft(long seconds) {
        int index = progress == null ? -1 : progress.playing();
        if (index < 0) {
            return;
        }
        int before = progress.minutesLeft(index);
        progress.playingSecondsLeft(seconds);
        int after = progress.minutesLeft(index);
        if (before != after || !rows.get(index).timed) {
            rows.get(index).show(State.PLAYING, rows.get(index).reason, after);
            rows.get(index).timed = true;
            refreshSummary();
        }
    }

    // 남은 개수와 시간, 과목마다 남은 개수
    private void refreshSummary() {
        for (GroupRow group : groups) {
            group.count.setText(progress.complete(group.lecture) ? "모두 시청"
                    : progress.unwatched(group.lecture) == 0 ? ""
                    : progress.unwatched(group.lecture) + "개 남음");
        }
        int remaining = progress.remaining();
        if (remaining == 0) {
            // 마지막 영상을 끝내고 정리하는 동안: 곧 결과로 바뀐다. Chrome이 늦게 닫히면 몇 초 걸린다
            headline.showText("마무리하는 중");
            setDetail("");
            return;
        }
        int minutes = progress.totalMinutesLeft();
        if (minutes == StudyItem.UNKNOWN) {
            // 시간을 모르면 개수가 주인공이다
            headline.showNumbers("영상 " + remaining + "개 남음");
            setDetail("");
        } else {
            long now = System.currentTimeMillis() / 60_000;
            if (endMinute < 0 || Math.abs(now + minutes - endMinute) >= END_TOLERANCE_MINUTES) {
                endMinute = now + minutes;
            }
            // 자정을 넘기면 "내일"이 빠지도록 글은 그때그때 만든다
            headline.showNumbers(StudyProgress.roughDuration(minutes) + " 남음");
            setDetail("영상 " + remaining + "개 · "
                    + StudyProgress.roughEnd(LocalTime.now(), (int) Math.max(0, endMinute - now)));
        }
    }

    // ---------------------------------------------------------------- 끝난 결과

    /** 실행이 끝났다. 목록은 남기고 제목을 결과로 바꾼다. */
    public void showResult(RunResult result) {
        String cause = !result.cause().isEmpty() ? result.cause() : result.problem() ? SEE_LOG : "";
        String text = result.detail();
        if (progress == null || rows.isEmpty()) {
            clearContent();
            setMessage(cause);
        } else {
            if (progress.playing() >= 0) {
                // 보다가 멈춘 영상은 다음에 다시 볼 차례
                mark(progress.playing(), State.WAITING, null);
            }
            if (text.isEmpty()) {
                text = cause;
            }
        }
        setHeader(result.headline(), text);
    }

    /** 이번 실행의 목록. 아직 없으면 null */
    public StudyProgress progress() {
        return progress;
    }

    private void scrollToTop() {
        list.scrollRectToVisible(new Rectangle(0, 0, 1, 1));
    }

    // ---------------------------------------------------------------- 줄

    private static void padRow(JComponent row, int top, int bottom) {
        int side = UIScale.scale(12);
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setBorder(BorderFactory.createEmptyBorder(UIScale.scale(top), side, UIScale.scale(bottom), side));
    }

    // 창이 좁으면 밀어내지 않고 말줄임표로 줄어드는 글
    private static JLabel shrinking(JLabel label) {
        label.setMinimumSize(new Dimension(0, 0));
        label.setAlignmentX(Component.LEFT_ALIGNMENT);
        return label;
    }

    private static class Row extends JPanel {
        Row(int gap) {
            super(new BorderLayout(UIScale.scale(gap), 0));
        }

        @Override
        public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    // 과목 이름 + 남은 개수
    private static final class GroupRow extends Row {
        final String lecture;
        final JLabel count = Theme.muted("");

        GroupRow(String lecture, boolean first) {
            super(8);
            this.lecture = lecture;
            padRow(this, first ? 8 : 16, 4);
            add(shrinking(Theme.heading(lecture)), BorderLayout.CENTER);
            add(count, BorderLayout.EAST);
        }
    }

    // 상태 표시 + 영상 이름(밑에 까닭) + 남은 시간
    private static final class ItemRow extends Row {
        private final String title;
        private final JLabel icon = new JLabel();
        private final JLabel name;
        private final JLabel note = shrinking(Theme.muted(""));
        private final JLabel time = Theme.muted("");
        boolean timed;
        String reason;

        ItemRow(String title) {
            super(10);
            this.title = title;
            padRow(this, 7, 7);
            name = shrinking(new JLabel(title));
            JPanel text = Theme.clear(new JPanel());
            text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
            text.add(name);
            text.add(note);
            add(icon, BorderLayout.WEST);
            add(text, BorderLayout.CENTER);
            add(time, BorderLayout.EAST);
        }

        void show(State state, String reason, int minutes) {
            boolean problem = state == State.FAILED || state == State.UNCONFIRMED;
            timed = false;
            this.reason = reason;
            icon.setIcon(new StateIcon(state));
            icon.setVerticalAlignment(reason == null ? SwingConstants.CENTER : SwingConstants.TOP);
            name.setFont(state == State.PLAYING ? Theme.semibold(Theme.SIZE_BODY) : Theme.font(Theme.SIZE_BODY));
            name.setForeground(state == State.WAITING || state == State.PLAYING || problem ? Theme.INK : Theme.MUTED);
            note.setText(reason == null ? "" : reason);
            note.setForeground(problem ? Theme.BAD : Theme.MUTED);
            note.setVisible(reason != null);
            time.setForeground(state == State.PLAYING ? Theme.INK : Theme.MUTED);
            time.setText(switch (state) {
                case WAITING -> minutes == StudyItem.UNKNOWN ? "" : minutes + "분";
                case PLAYING -> minutes == StudyItem.UNKNOWN ? "재생 중" : minutes + "분 남음";
                case LIMITED -> "한도 도달";
                case SKIPPED -> "건너뜀";
                case DONE, UNCONFIRMED, FAILED -> "";
            });
            // 화면 낭독기에는 표시와 색 대신 말로 알린다
            getAccessibleContext().setAccessibleName(title + ", " + switch (state) {
                case WAITING -> "남음";
                case PLAYING -> "재생 중";
                case DONE -> "시청함";
                case UNCONFIRMED -> "종료 미확인";
                case FAILED -> "보지 못함";
                case SKIPPED -> "건너뜀";
                case LIMITED -> "한도 도달";
            });
        }
    }

    // 고를 과목 한 줄: 줄 어디를 눌러도 선택되고, 마우스를 올리면 옅게 표시된다
    private static final class ChoiceRow extends JCheckBox {
        ChoiceRow(String text) {
            super(text);
            setIcon(new CheckIcon());
            setIconTextGap(UIScale.scale(12));
            padRow(this, 9, 9);
            setFocusPainted(false);
            setRolloverEnabled(true);
            setForeground(Theme.INK);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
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

    // 스크롤 영역 안에서 너비는 창에 맞추고(긴 이름은 말줄임표) 높이만 스크롤되는 목록
    private static final class ListBody extends JPanel implements Scrollable {
        ListBody() {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        }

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
