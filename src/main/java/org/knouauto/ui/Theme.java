package org.knouauto.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
import javax.swing.JViewport;
import javax.swing.UIManager;
import java.awt.Color;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.Insets;
import java.awt.Window;
import java.io.InputStream;
import java.util.Map;

/**
 * 화면 색·글꼴·모양.
 * <p>
 * 밝은 회색 단색 바탕 위에 바탕이 살짝 비치는 흰 카드를 놓는다. 조작부에는 색을 쓰지 않는다:
 * 누를 버튼·켜진 스위치·입력 중인 칸은 검정, 나머지는 밑이 비치는 회색이다.
 * 떠 있는 판({@link GlassPanel})만 밝은 가장자리와 그림자를 갖는다.
 * 색은 지금 재생 중인 것(진행 막대, 목록의 재생 표시)에만 쓰고, 앵무새에서 가져왔다.
 */
public final class Theme {

    // 바탕과 면
    public static final Color BACKGROUND = new Color(0xF5F5F7);
    public static final Color SURFACE = Color.WHITE;
    /** 카드: 바탕의 빛이 살짝 비치는 흰 면 */
    public static final Color CARD = new Color(255, 255, 255, 178);
    /** 떠 있는 판: 카드보다 조금 더 비친다 */
    public static final Color GLASS = new Color(255, 255, 255, 150);
    /** 줄 사이의 가는 선 */
    public static final Color LINE = new Color(60, 60, 67, 28);
    /** 조작부의 바탕: 입력란, 보조 버튼, 꺼진 스위치 (밑이 비치는 회색 12% / 20% / 30%) */
    public static final Color FILL = new Color(118, 118, 128, 31);
    public static final Color FILL_STRONG = new Color(118, 118, 128, 51);
    public static final Color FILL_PRESSED = new Color(118, 118, 128, 77);

    // 글자
    public static final Color INK = new Color(0x1D1D1F);
    public static final Color INK_2 = new Color(0x3A3A3C);
    public static final Color MUTED = new Color(0x636366);
    public static final Color FAINT = new Color(0x8E8E93);
    public static final Color DISABLED = new Color(0xAEAEB2);

    // 누를 버튼
    public static final Color ACT = new Color(0x111113);
    public static final Color ACT_HOVER = new Color(0x313135);
    public static final Color ACT_PRESSED = new Color(0x48484C);
    public static final Color ON_ACT = Color.WHITE;
    /** 아직 누를 수 없는 누를 버튼 */
    public static final Color ACT_FADED = new Color(17, 17, 19, 84);

    // 오류 안내
    public static final Color BAD = new Color(0xD1242F);

    /** 지금 재생 중인 것: 앵무새 부리(빨강)와 눈 테두리(호박색)의 사이. 오류의 빨강과 헷갈리지 않게 부리색을 그대로 쓰지 않는다 */
    public static final Color RUN = new Color(0xE8622C);

    // 글자 크기는 넷만 쓴다. 더 나눌 때는 굵기와 색으로
    /** 화면마다 하나 두는, 가장 먼저 볼 글 */
    public static final float SIZE_HEADLINE = 22f;
    /** 앱 이름과 창 제목 */
    public static final float SIZE_TITLE = 17f;
    public static final float SIZE_BODY = 14f;
    public static final float SIZE_SMALL = 13f;

    // 모서리 (지름이 아니라 반지름)
    public static final int RADIUS_FIELD = 9;
    public static final int RADIUS_CARD = 14;
    public static final int RADIUS_GLASS = 28;

    private static Font regular;
    private static Font semibold;

    private Theme() {
    }

    /** FlatLaf 밝은 테마 위에 색과 모양을 입힌다. 어떤 창이든 만들기 전에 호출. 실패하면 false. */
    public static boolean install() {
        FlatLaf.setGlobalExtraDefaults(Map.of(
                "@background", hex(BACKGROUND),
                "@foreground", hex(INK),
                "@accentColor", hex(INK),
                "@selectionBackground", "#d1d1d6",
                "@selectionForeground", hex(INK)));
        if (!FlatLightLaf.setup()) {
            return false;
        }
        loadFonts();
        applyDefaults();
        return true;
    }

    // 번들한 Pretendard를 기본 글꼴로. Windows/macOS에서 같은 글꼴로 보이게 한다. 실패하면 FlatLaf 기본 글꼴 유지.
    private static void loadFonts() {
        regular = loadFont("/fonts/Pretendard-Regular.otf");
        semibold = loadFont("/fonts/Pretendard-SemiBold.otf");
        if (regular == null) {
            return;
        }
        UIManager.put("defaultFont", regular.deriveFont(SIZE_BODY));
        if (semibold != null) {
            UIManager.put("semibold.font", semibold.deriveFont(SIZE_BODY));
            UIManager.put("h4.font", semibold.deriveFont(SIZE_BODY));
        }
    }

    private static Font loadFont(String resource) {
        try (InputStream in = Theme.class.getResourceAsStream(resource)) {
            if (in == null) {
                return null;
            }
            Font font = Font.createFont(Font.TRUETYPE_FONT, in);
            GraphicsEnvironment.getLocalGraphicsEnvironment().registerFont(font);
            return font;
        } catch (Exception e) {
            System.err.println("글꼴 로딩 실패 (" + resource + "): " + e.getMessage());
            return null;
        }
    }

    private static void applyDefaults() {
        UIManager.put("Component.arrowType", "chevron");
        UIManager.put("Label.disabledForeground", MUTED);

        // 버튼: 테두리 없는 캡슐. 기본 버튼(지금 누를 버튼)은 검정, 나머지는 밑이 비치는 회색.
        // 키보드로 고른 버튼은 한 단계 짙게 보인다.
        UIManager.put("Button.arc", 999);
        UIManager.put("Button.margin", new Insets(7, 16, 7, 16));
        UIManager.put("Button.minimumWidth", 76);
        UIManager.put("Button.borderWidth", 0);
        UIManager.put("Button.default.borderWidth", 0);
        UIManager.put("Button.background", FILL_STRONG);
        UIManager.put("Button.foreground", INK);
        UIManager.put("Button.hoverBackground", FILL_PRESSED);
        UIManager.put("Button.pressedBackground", new Color(118, 118, 128, 102));
        UIManager.put("Button.focusedBackground", FILL_PRESSED);
        UIManager.put("Button.disabledBackground", FILL);
        UIManager.put("Button.disabledText", DISABLED);
        UIManager.put("Button.default.background", ACT);
        UIManager.put("Button.default.foreground", ON_ACT);
        UIManager.put("Button.default.hoverBackground", ACT_HOVER);
        UIManager.put("Button.default.pressedBackground", ACT_PRESSED);
        UIManager.put("Button.default.focusedBackground", ACT_HOVER);
        UIManager.put("Button.default.boldText", false);
        if (semibold != null) {
            UIManager.put("Button.font", semibold.deriveFont(SIZE_BODY));
        }
        UIManager.put("Button.toolbar.hoverBackground", FILL);
        UIManager.put("Button.toolbar.pressedBackground", FILL_STRONG);

        // 입력란: 테두리 없이 밑이 비치는 회색, 입력 중에는 흰 바탕에 검정 테두리
        UIManager.put("TextComponent.arc", RADIUS_FIELD * 2);
        UIManager.put("TextField.margin", new Insets(7, 11, 7, 11));
        UIManager.put("PasswordField.margin", new Insets(7, 11, 7, 11));
        for (String field : new String[]{"TextField", "PasswordField"}) {
            UIManager.put(field + ".background", FILL);
            UIManager.put(field + ".focusedBackground", SURFACE);
            UIManager.put(field + ".disabledBackground", FILL);
            UIManager.put(field + ".inactiveForeground", MUTED);
            UIManager.put(field + ".placeholderForeground", FAINT);
        }
        // 다시 확인할 칸: 붉은 테두리
        UIManager.put("Component.error.borderColor", new Color(0xD1, 0x24, 0x2F, 0x73));
        UIManager.put("Component.error.focusedBorderColor", BAD);
        // 비밀번호: 눈 모양 버튼으로 입력한 글자를 잠깐 확인할 수 있다
        UIManager.put("PasswordField.showRevealButton", true);
        UIManager.put("PasswordField.revealIconColor", FAINT);

        // 체크박스: 둥글고, 체크하면 검정
        UIManager.put("CheckBox.arc", 999);
        UIManager.put("CheckBox.icon.borderColor", new Color(0xD1D1D6));
        UIManager.put("CheckBox.icon.background", SURFACE);
        UIManager.put("CheckBox.icon.selectedBorderColor", INK);
        UIManager.put("CheckBox.icon.selectedBackground", INK);
        UIManager.put("CheckBox.icon.checkmarkColor", Color.WHITE);
        UIManager.put("CheckBox.icon.hoverBorderColor", FAINT);
        UIManager.put("CheckBox.icon.hoverBackground", SURFACE);
        UIManager.put("CheckBox.icon.focusedBackground", SURFACE);

        // 풍선 도움말: 흰 면에 가는 테두리
        UIManager.put("ToolTip.background", SURFACE);
        UIManager.put("ToolTip.foreground", INK_2);

        // 스크롤 막대: 가늘고 둥글게, 화살표와 바탕 없이
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.track", new Color(0, 0, 0, 0));
        UIManager.put("ScrollBar.thumb", FILL_PRESSED);
        UIManager.put("ScrollBar.hoverThumbColor", new Color(118, 118, 128, 128));
        UIManager.put("ScrollBar.pressedThumbColor", new Color(118, 118, 128, 166));
    }

    // ---------------------------------------------------------------- 글꼴과 꾸밈

    /** 본문 글꼴 */
    public static Font font(float size) {
        return base(regular).deriveFont(Font.PLAIN, size);
    }

    /** 제목·버튼용 굵은 글꼴 */
    public static Font semibold(float size) {
        if (semibold != null) {
            return semibold.deriveFont(size);
        }
        return base(null).deriveFont(Font.BOLD, size);
    }

    private static Font base(Font preferred) {
        if (preferred != null) {
            return preferred;
        }
        Font fallback = UIManager.getFont("Label.font");
        return fallback != null ? fallback : new Font(Font.SANS_SERIF, Font.PLAIN, 13);
    }

    /** 제목 */
    public static JLabel title(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(semibold(size));
        label.setForeground(INK);
        return label;
    }

    /** 카드 위에 두는 작은 제목 */
    public static JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(semibold(SIZE_SMALL));
        label.setForeground(INK_2);
        return label;
    }

    /** 바탕 없이 글자만 있는 버튼: 가장 덜 중요한 일에 쓴다 */
    public static JButton textButton(String text) {
        JButton button = new JButton(text);
        button.putClientProperty("JButton.buttonType", "toolBarButton");
        button.putClientProperty("JComponent.minimumWidth", 0);
        button.setMargin(new Insets(4, 8, 4, 8));
        button.setFont(font(SIZE_SMALL));
        button.setForeground(MUTED);
        return button;
    }

    /** 보조 설명 */
    public static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(SIZE_SMALL));
        label.setForeground(MUTED);
        return label;
    }

    /** 바탕이 비치도록 자기 바탕을 칠하지 않게 한다. */
    public static <T extends JComponent> T clear(T component) {
        component.setOpaque(false);
        return component;
    }

    /** 카드 안에 넣을 스크롤 영역: 테두리와 바탕 없이 카드의 면이 그대로 보인다. */
    public static void plainScroll(JScrollPane scrollPane) {
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setOpaque(false);
        scrollPane.getViewport().setOpaque(false);
        // 바탕을 칠하지 않는 내용은 옮겨 그리지 않고 다시 그려야 잔상이 남지 않는다
        scrollPane.getViewport().setScrollMode(JViewport.SIMPLE_SCROLL_MODE);
        scrollPane.getVerticalScrollBar().setOpaque(false);
        scrollPane.getHorizontalScrollBar().setOpaque(false);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
    }

    /** 입력 중인 칸에 검정 테두리와 옅은 테두리 번짐을 준다. */
    public static void styleField(JComponent field) {
        field.putClientProperty("FlatLaf.style",
                "borderColor: #0000; disabledBorderColor: #0000"
                        + "; focusedBorderColor: " + hex(INK) + "; focusColor: #1d1d1f24"
                        + "; focusWidth: 2; innerFocusWidth: 0");
    }

    /**
     * 기본 버튼이 아직 눌리지 않는 동안 회색 대신 옅은 검정으로 보이게 한다. (무엇이 눌릴 버튼인지는 알 수 있게)
     *
     * @param faded false면 다른 버튼과 같은 회색으로 되돌린다
     */
    public static void fadeWhenDisabled(JButton button, boolean faded) {
        button.putClientProperty("FlatLaf.style", faded
                ? "disabledBackground: " + hexWithAlpha(ACT_FADED) + "; disabledText: " + hex(ON_ACT)
                : null);
    }

    /** 키보드로 고른 조작부 둘레에 그리는 옅은 테두리 */
    public static Color focusRing() {
        return new Color(0x1D, 0x1D, 0x1F, 0x38);
    }

    /**
     * 창의 제목 표시줄을 바탕과 같은 색으로 하고 제목 글자를 숨긴다. (제목은 창 안에 크게 쓴다)
     * 창을 화면에 띄우기 전에 호출. 지원하지 않는 환경에서는 운영체제의 제목 표시줄이 그대로 쓰인다.
     */
    public static void styleWindow(Window window, JRootPane rootPane) {
        window.setBackground(BACKGROUND);
        if (isMac()) {
            rootPane.putClientProperty("apple.awt.transparentTitleBar", true);
            rootPane.putClientProperty("apple.awt.windowTitleVisible", false);
        } else {
            rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_TITLE, false);
            rootPane.putClientProperty(FlatClientProperties.TITLE_BAR_SHOW_ICON, false);
        }
    }

    /** 색을 "#rrggbb" 로 */
    public static String hex(Color color) {
        return String.format("#%02x%02x%02x", color.getRed(), color.getGreen(), color.getBlue());
    }

    // 색을 "#rrggbbaa" 로
    private static String hexWithAlpha(Color color) {
        return String.format("%s%02x", hex(color), color.getAlpha());
    }

    /** macOS 여부 (제목 표시줄 처리에 쓴다) */
    public static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }
}
