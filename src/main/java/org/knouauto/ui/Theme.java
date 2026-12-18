package org.knouauto.ui;

import com.formdev.flatlaf.FlatClientProperties;
import com.formdev.flatlaf.FlatLaf;
import com.formdev.flatlaf.FlatLightLaf;

import javax.swing.BorderFactory;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JRootPane;
import javax.swing.JScrollPane;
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
 * 회색 바탕에 흰 카드, 색이 없는 조작부(누를 버튼·켜진 스위치·입력 중인 칸은 검정),
 * 색은 진행 막대에만 쓴다. 진행 막대의 색은 앱 아이콘(앵무새의 부리와 눈)에서 가져왔다.
 */
public final class Theme {

    // 바탕과 면
    public static final Color BACKGROUND = new Color(0xF5F5F7);
    public static final Color SURFACE = Color.WHITE;
    public static final Color LINE = new Color(0xE5E5EA);
    public static final Color LINE_STRONG = new Color(0xD1D1D6);
    /** 조작부의 바탕: 입력란, 보조 버튼, 꺼진 스위치 (흰 면 위 회색 12% / 20%) */
    public static final Color FILL = new Color(0xEFEFF0);
    public static final Color FILL_STRONG = new Color(0xE4E4E6);
    public static final Color FILL_PRESSED = new Color(0xD8D8DC);

    // 글자
    public static final Color INK = new Color(0x1D1D1F);
    public static final Color INK_2 = new Color(0x3A3A3C);
    public static final Color MUTED = new Color(0x636366);
    public static final Color FAINT = new Color(0x6E6E73);
    public static final Color DISABLED = new Color(0xAEAEB2);

    // 누를 버튼
    public static final Color ACT = new Color(0x111113);
    public static final Color ACT_HOVER = new Color(0x313135);
    public static final Color ACT_PRESSED = new Color(0x48484C);

    // 오류 안내
    public static final Color BAD = new Color(0xD1242F);

    // 진행 막대: 아이콘의 부리(빨강)에서 눈 테두리(호박색)까지
    public static final Color[] RUN = {new Color(0xD83A42), new Color(0xF0683A), new Color(0xF2A33C)};
    public static final float[] RUN_STOPS = {0f, 0.55f, 1f};

    // 모서리 (지름이 아니라 반지름)
    public static final int RADIUS_FIELD = 8;
    public static final int RADIUS_CARD = 12;

    private static final float BASE_SIZE = 13f;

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
                "@selectionBackground", hex(LINE_STRONG),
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
        UIManager.put("defaultFont", regular.deriveFont(BASE_SIZE));
        if (semibold != null) {
            UIManager.put("semibold.font", semibold.deriveFont(BASE_SIZE));
            UIManager.put("h4.font", semibold.deriveFont(BASE_SIZE));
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

        // 버튼: 테두리 없는 캡슐. 기본 버튼(누를 버튼)은 검정, 나머지는 회색 바탕.
        UIManager.put("Button.arc", 999);
        UIManager.put("Button.margin", new Insets(6, 16, 6, 16));
        UIManager.put("Button.minimumWidth", 76);
        UIManager.put("Button.borderWidth", 0);
        UIManager.put("Button.default.borderWidth", 0);
        UIManager.put("Button.background", FILL_STRONG);
        UIManager.put("Button.foreground", INK);
        UIManager.put("Button.hoverBackground", FILL_PRESSED);
        UIManager.put("Button.pressedBackground", LINE_STRONG);
        UIManager.put("Button.focusedBackground", FILL_STRONG);
        UIManager.put("Button.disabledBackground", FILL);
        UIManager.put("Button.disabledText", DISABLED);
        UIManager.put("Button.default.background", ACT);
        UIManager.put("Button.default.foreground", Color.WHITE);
        UIManager.put("Button.default.hoverBackground", ACT_HOVER);
        UIManager.put("Button.default.pressedBackground", ACT_PRESSED);
        UIManager.put("Button.default.focusedBackground", ACT);
        UIManager.put("Button.default.boldText", false);
        if (semibold != null) {
            UIManager.put("Button.font", semibold.deriveFont(BASE_SIZE));
        }
        UIManager.put("Button.toolbar.hoverBackground", FILL_STRONG);
        UIManager.put("Button.toolbar.pressedBackground", FILL_PRESSED);
        UIManager.put("Button.toolbar.margin", new Insets(3, 7, 3, 7));

        // 입력란: 테두리 없이 회색 바탕, 입력 중에는 흰 바탕에 검정 테두리
        UIManager.put("TextComponent.arc", RADIUS_FIELD * 2);
        UIManager.put("TextField.margin", new Insets(5, 9, 5, 9));
        UIManager.put("PasswordField.margin", new Insets(5, 9, 5, 9));
        for (String field : new String[]{"TextField", "PasswordField"}) {
            UIManager.put(field + ".background", FILL);
            UIManager.put(field + ".focusedBackground", SURFACE);
            UIManager.put(field + ".disabledBackground", FILL);
            UIManager.put(field + ".inactiveForeground", MUTED);
            UIManager.put(field + ".placeholderForeground", FAINT);
        }

        // 체크박스: 둥글고, 체크하면 검정
        UIManager.put("CheckBox.arc", 999);
        UIManager.put("CheckBox.icon.borderColor", LINE_STRONG);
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

        // 스크롤 막대: 가늘고 둥글게, 화살표 없이
        UIManager.put("ScrollBar.width", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.thumbInsets", new Insets(2, 2, 2, 2));
        UIManager.put("ScrollBar.showButtons", false);
        UIManager.put("ScrollBar.track", new Color(0, 0, 0, 0));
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

    /** 창마다 하나 두는 큰 제목 */
    public static JLabel title(String text, float size) {
        JLabel label = new JLabel(text);
        label.setFont(semibold(size));
        label.setForeground(INK);
        return label;
    }

    /** 카드 위에 두는 작은 제목 */
    public static JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setFont(semibold(BASE_SIZE));
        label.setForeground(INK_2);
        return label;
    }

    /** 보조 설명 */
    public static JLabel muted(String text) {
        JLabel label = new JLabel(text);
        label.setFont(font(12.5f));
        label.setForeground(MUTED);
        return label;
    }

    /** 흰 카드 안에 넣을 스크롤 영역: 테두리 없이 흰 바탕 */
    public static void plainScroll(JScrollPane scrollPane) {
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setBackground(SURFACE);
        scrollPane.getViewport().setBackground(SURFACE);
        scrollPane.getVerticalScrollBar().setBackground(SURFACE);
        scrollPane.getHorizontalScrollBar().setBackground(SURFACE);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
    }

    /** 입력 중인 칸에 검정 테두리와 옅은 테두리 번짐을 준다. */
    public static void styleField(JComponent field) {
        field.putClientProperty("FlatLaf.style",
                "borderColor: " + hex(FILL) + "; disabledBorderColor: " + hex(FILL)
                        + "; focusedBorderColor: " + hex(INK) + "; focusColor: #1d1d1f24"
                        + "; focusWidth: 2; innerFocusWidth: 0");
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

    /** macOS 여부 (버튼 순서, 제목 표시줄 처리에 쓴다) */
    public static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }
}
