package org.knouauto.login;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * U-KNOU 캠퍼스 로그인(아이디 탭 + 추가 인증)과 강의실(강의 목록, 재생 창)을 흉내 내는 로컬 서버.
 * <p>
 * 서버 응답 형식은 실제 로그인 화면의 스크립트(fido-login.js)가 기대하는 형식을 따랐다.
 * 로그인 화면은 두 가지 중 하나를 쓴다.
 * <ul>
 *   <li>기본: 같은 요소 id와 동작을 가진 테스트용 화면 (mock-login.html)</li>
 *   <li>{@code -Dknou.mock.live=true}: 실제 사이트의 로그인 화면과 스크립트를 그대로 받아 와서 쓴다.
 *       사이트 화면이 바뀌었을 때 프로그램이 여전히 맞는지 확인하는 용도. (실제 계정 정보는 쓰지 않는다)</li>
 * </ul>
 */
public final class MockCampus implements AutoCloseable {

    public static final String LOGIN_PATH = "/ekp/user/login/retrieveULOLogin.do";
    public static final String STUDY_PATH = "/ekp/user/study/retrieveUMYStudy.sdo";
    public static final String MAIN_PATH = "/main.do";

    public static final String USER_ID = "tester01";
    public static final String PASSWORD = "mock-pass-1!";
    public static final String EMAIL_CODE = "135790";
    public static final String APP_CODE = "246802";
    public static final String MASKED_EMAIL = "te****@example.com";
    public static final String WRONG_PASSWORD_MESSAGE = "아이디 또는 비밀번호가 일치하지 않습니다.";

    private static final String REAL_SITE = "https://ucampus.knou.ac.kr";
    private static final String SESSION_COOKIE = "MOCKSESSION";
    private static final String SKIP_COOKIE = "MOCK_ADD_AUTH_SKIP";

    /** 아이디/비밀번호가 틀렸을 때 알리는 방식 */
    public enum Rejection {
        /** 로그인 화면의 안내창 (현재 사이트 방식) */
        PAGE_MESSAGE,
        /** 브라우저 기본 알림창 (예전 방식) */
        NATIVE_ALERT
    }

    /** 강의실에 보일 과목 */
    public record Course(String title, List<Clip> clips) {
    }

    /**
     * 과목 안의 영상.
     *
     * @param studied    목록에 "N분 / M분"으로 보일 학습 시간. 없으면 빈 문자열
     * @param afterStudy 학습을 마칠 때마다 차례로 바뀌는 학습 시간. "완료"가 들어 있으면 수강완료로도 표시한다
     */
    public record Clip(String title, ClipKind kind, String studied, List<String> afterStudy) {
        public Clip(String title, ClipKind kind, String studied) {
            this(title, kind, studied, List.of());
        }

        public Clip(String title, ClipKind kind) {
            this(title, kind, "");
        }
    }

    public enum ClipKind {
        /** 길이 2초. 재생 버튼을 누르면 재생되고, 학습 종료를 확인하는 창이 뜬다 */
        PLAYABLE,
        /** 길이 20분. 배속을 받아 주고, 다음에 열 때도 그 속도로 시작한다 */
        LONG,
        /** 길이 20분. 플레이어가 배속을 받아 주지 않는다 */
        LONG_FIXED_SPEED,
        /** 이미 수강을 마침 */
        WATCHED,
        /** 아직 열리지 않음 */
        WAITING,
        /** 재생 버튼이 나오지 않는다 */
        NO_PLAY_BUTTON,
        /** 재생은 되지만 학습 종료를 확인하는 창이 뜨지 않는다 */
        NO_END_CONFIRM,
        /** 하루 수강 한도를 넘었다는 알림이 뜬다 */
        OVER_LIMIT,
        /** 재생 창이 오래 비어 있다 (준비하는 중에 멈춘 상황) */
        NEVER_READY
    }

    private static final class Session {
        String userId;
        boolean passwordChecked;
        boolean signedIn;
        String pendingChallenge;
        String pendingType;
        String optionType;
    }

    private final HttpServer server;
    private final ExecutorService executor = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "mock-campus");
        thread.setDaemon(true);
        return thread;
    });
    private final String loginPage;
    private final Map<String, Session> sessions = new ConcurrentHashMap<>();
    private final Set<String> skipTokens = ConcurrentHashMap.newKeySet();

    // 테스트가 바꾸는 동작
    public volatile Rejection rejection = Rejection.PAGE_MESSAGE;
    /** 로그인 요청을 받아도 아무 일도 일어나지 않는다 (응답 없음 상황) */
    public volatile boolean ignoreLogin = false;
    /** 처음 로그인할 때 추가 인증을 요구한다 */
    public volatile boolean twoFactorRequired = true;
    /** 강의실에 보일 과목 */
    public volatile List<Course> courses = List.of();
    /** 이메일 인증번호 전송이 실패한다 */
    public volatile boolean failSending = false;
    /** 비밀번호 확인 뒤, 추가 인증이 필요한지 묻는 요청이 서버 오류로 실패한다 */
    public volatile boolean failTwoFactorCheck = false;
    /** 로그인 화면이 열릴 때 실행할 스크립트. 화면 일부가 없어진 상황 등을 만든다. */
    public volatile String pageScript = "";
    /** 로그인을 마친 뒤 사이트가 보내는 곳 (기본: 같은 사이트의 메인 페이지) */
    public volatile String afterLoginUrl = MAIN_PATH;

    // 테스트가 확인하는 기록
    public final AtomicInteger loginRequests = new AtomicInteger();
    public final AtomicInteger emailsSent = new AtomicInteger();
    public final AtomicInteger skipCookiesIssued = new AtomicInteger();
    public final AtomicInteger twoFactorChecks = new AtomicInteger();
    public final AtomicInteger twoFactorSkipped = new AtomicInteger();
    /** 영상("과목 번호-영상 번호")마다 학습을 마친 수 */
    public final Map<String, Integer> studyEnds = new ConcurrentHashMap<>();
    /** 학습을 마칠 때 플레이어의 속도 (마친 순서대로) */
    public final List<String> endSpeeds = new CopyOnWriteArrayList<>();

    // 실제 로그인 화면은 테스트 실행당 한 번만 받는다 (학교 서버에 요청을 반복하지 않도록)
    private static String realLoginPage;

    private static synchronized String realLoginPage() throws IOException {
        if (realLoginPage == null) {
            realLoginPage = fetchRealLoginPage();
        }
        return realLoginPage;
    }

    public MockCampus() throws IOException {
        loginPage = Boolean.getBoolean("knou.mock.live") ? realLoginPage() : readResource("/mock-login.html");
        requirePlaceholders(loginPage);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", this::handle);
        server.setExecutor(executor);
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public String loginUrl() {
        return baseUrl() + LOGIN_PATH;
    }

    public String studyUrl() {
        return baseUrl() + STUDY_PATH;
    }

    /** 같은 서버를 다른 사이트 주소로 가리킨다. (통합 로그인·포털처럼 학습 사이트 밖의 페이지 흉내) */
    public String otherSiteUrl() {
        return "http://localhost:" + server.getAddress().getPort();
    }

    @Override
    public void close() {
        server.stop(0);
        executor.shutdownNow();
    }

    // ---------------------------------------------------------------- 요청 처리

    private void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod();
            Map<String, String> form = "POST".equals(method) ? readForm(exchange) : Map.of();
            Session session = session(exchange);

            switch (path) {
                case LOGIN_PATH -> {
                    if (session.signedIn) {
                        redirect(exchange, MAIN_PATH);
                    } else if (session.passwordChecked) {
                        html(exchange, loginPage(true, session.userId, ""));
                    } else {
                        html(exchange, loginPage(false, "", ""));
                    }
                }
                case "/ekp/user/login/fido/studentIdPassLogin.do" -> handlePassword(exchange, session, form);
                case "/ekp/user/login/fido/checkAddAuth.do" -> {
                    twoFactorChecks.incrementAndGet();
                    if (failTwoFactorCheck) {
                        byte[] body = "<html><body>Internal Server Error</body></html>".getBytes(StandardCharsets.UTF_8);
                        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=UTF-8");
                        exchange.sendResponseHeaders(500, body.length);
                        exchange.getResponseBody().write(body);
                    } else if (session.passwordChecked && (!twoFactorRequired || hasSkipCookie(exchange))) {
                        session.signedIn = true;
                        twoFactorSkipped.incrementAndGet();
                        json(exchange, "{\"needAdditionalAuth\":false}");
                    } else {
                        json(exchange, "{\"needAdditionalAuth\":true,\"email\":\"" + MASKED_EMAIL + "\"}");
                    }
                }
                case "/ekp/user/login/fido/option.do" -> {
                    session.optionType = form.getOrDefault("at", "");
                    json(exchange, "{\"challenge\":\"option-" + UUID.randomUUID() + "\"}");
                }
                case "/ekp/user/login/fido/auth.do" -> {
                    if ("23".equals(session.optionType) && failSending) {
                        json(exchange, "{\"result\":-1,\"description\":\"메일을 보낼 수 없습니다.\"}");
                    } else {
                        if ("23".equals(session.optionType)) {
                            emailsSent.incrementAndGet();
                        }
                        session.pendingChallenge = "auth-" + UUID.randomUUID();
                        session.pendingType = session.optionType;
                        json(exchange, "{\"result\":0,\"challenge\":\"" + session.pendingChallenge + "\"}");
                    }
                }
                case "/ekp/user/login/fido/result.do" -> {
                    String expected = "27".equals(session.pendingType) ? APP_CODE : EMAIL_CODE;
                    boolean matches = session.passwordChecked
                            && session.pendingChallenge != null
                            && session.pendingChallenge.equals(form.get("challenge"))
                            && expected.equals(form.get("otpCode"));
                    if (matches) {
                        session.signedIn = true;
                        json(exchange, "{\"result\":1,\"effectiveResult\":1}");
                    } else {
                        json(exchange, "{\"result\":-620,\"statusDescription\":\"인증번호가 일치하지 않습니다.\"}");
                    }
                }
                case "/ekp/user/login/fido/issueSkipCookie.do" -> {
                    if (session.signedIn) {
                        String token = UUID.randomUUID().toString();
                        skipTokens.add(token);
                        skipCookiesIssued.incrementAndGet();
                        // 6개월 유지되는 쿠키
                        exchange.getResponseHeaders().add("Set-Cookie",
                                SKIP_COOKIE + "=" + token + "; Max-Age=15552000; Path=/; HttpOnly");
                    }
                    json(exchange, "{\"success\":true}");
                }
                case MAIN_PATH -> {
                    if (session.signedIn) {
                        html(exchange, "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\">"
                                + "<title>메인</title></head><body><h1 id=\"main\">메인</h1></body></html>");
                    } else {
                        redirect(exchange, LOGIN_PATH);
                    }
                }
                case "/portal" -> html(exchange, "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\">"
                        + "<title>포털</title></head><body><h1 id=\"portal\">포털</h1></body></html>");
                case STUDY_PATH -> {
                    if (session.signedIn) {
                        html(exchange, studyPage());
                    } else {
                        redirect(exchange, LOGIN_PATH);
                    }
                }
                case "/mock/player" -> html(exchange, playerPage(clip(exchange), exchange.getRequestURI().getQuery()));
                case "/mock/end" -> {
                    Map<String, String> query = query(exchange);
                    studyEnds.merge(query.get("c") + "-" + query.get("v"), 1, Integer::sum);
                    endSpeeds.add(query.get("speed"));
                    json(exchange, "{}");
                }
                case "/mock/vod" -> html(exchange, vodPage(clip(exchange)));
                default -> {
                    // 실제 화면의 스크립트가 부르는 부가 요청(다국어 파일 등)은 없는 것으로 답한다
                    exchange.sendResponseHeaders(404, -1);
                }
            }
        }
    }

    private void handlePassword(HttpExchange exchange, Session session, Map<String, String> form) throws IOException {
        loginRequests.incrementAndGet();
        if (ignoreLogin) {
            html(exchange, loginPage(false, "", ""));
            return;
        }
        boolean matches = USER_ID.equals(form.get("username")) && PASSWORD.equals(form.get("password"));
        if (matches) {
            session.userId = USER_ID;
            session.passwordChecked = true;
            session.signedIn = false;
            redirect(exchange, LOGIN_PATH);
        } else if (rejection == Rejection.NATIVE_ALERT) {
            html(exchange, "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"></head><body><script>"
                    + "alert('" + WRONG_PASSWORD_MESSAGE + "'); location.href='" + LOGIN_PATH + "';"
                    + "</script></body></html>");
        } else {
            html(exchange, loginPage(false, "", WRONG_PASSWORD_MESSAGE));
        }
    }

    // ---------------------------------------------------------------- 강의실

    // 프로그램이 찾는 요소(LectureSelector, PlayerSelector)만 갖춘 화면
    private String studyPage() {
        StringBuilder page = new StringBuilder("<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\">"
                + "<title>강의실</title></head><body><h1 id=\"study\">강의실</h1>");
        List<Course> list = courses;
        for (int c = 0; c < list.size(); c++) {
            page.append("<div class=\"lecture-progress-item inactive\" id=\"lecture-").append(c)
                    .append("\"><span class=\"lecture-title\">").append(list.get(c).title()).append("</span>")
                    .append("<a id=\"btn-toggle-").append(c).append("\" href=\"#\" onclick=\"")
                    .append("var b=this.nextElementSibling;b.style.display=b.style.display?'':'none';return false\">펼치기</a>")
                    .append("<div class=\"lecture-progress-item-body\" style=\"display:none\"><ul class=\"lecture-list\">");
            List<Clip> clips = list.get(c).clips();
            for (int v = 0; v < clips.size(); v++) {
                Clip clip = clips.get(v);
                String studied = studied(clip, studyEnds.getOrDefault(c + "-" + v, 0));
                boolean watched = clip.kind() == ClipKind.WATCHED || studied.contains("완료");
                page.append("<li id=\"clip-").append(c).append('-').append(v).append("\"><span class=\"lecture-title\">")
                        .append(clip.title()).append("</span> <span>").append(studied).append("</span>")
                        .append("<a class=\"ch").append(watched ? " on" : "").append("\"></a>")
                        .append("<fieldset><a class=\"ch on\"></a></fieldset>")
                        .append(clip.kind() == ClipKind.WAITING ? "<span class=\"con-waiting\">대기</span>" : "")
                        .append("<a class=\"btn lecture-view\" href=\"#\" onclick=\"window.open('/mock/player?c=").append(c)
                        .append("&v=").append(v).append("','player','width=800,height=600');return false\">강의보기</a></li>");
            }
            page.append("</ul></div></div>");
        }
        return page.append("</body></html>").toString();
    }

    private static String studied(Clip clip, int ends) {
        return ends == 0 || clip.afterStudy().isEmpty() ? clip.studied()
                : clip.afterStudy().get(Math.min(ends, clip.afterStudy().size()) - 1);
    }

    private static String playerPage(Clip clip, String position) {
        String query = "/mock/vod?" + "kind=" + clip.kind();
        String frame = "<iframe id=\"ifrmVODPlayer_0\" width=\"600\" height=\"400\" src=\"" + query + "\"></iframe>";
        return "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"><title>재생</title></head><body>"
                + switch (clip.kind()) {
            case OVER_LIMIT -> "<script>setTimeout(function(){alert('일일 수강 한도를 초과하였습니다.')},50)</script>";
            case NEVER_READY -> "";
            default -> frame;
        } + "<script>function fnStudyEnd(){var x=new XMLHttpRequest();x.open('GET','/mock/end?" + position + "&speed='+(localStorage.speed||1),false);x.send();"
                + (clip.kind() == ClipKind.NO_END_CONFIRM ? "" : "alert('학습을 종료합니다.');") + "window.close();}</script>"
                + "</body></html>";
    }

    private static String vodPage(Clip clip) {
        String button = clip.kind() == ClipKind.NO_PLAY_BUTTON ? ""
                : "<button class=\"jw-icon-display2\" onclick=\"state='playing'\">재생</button>";
        boolean isLong = clip.kind() == ClipKind.LONG || clip.kind() == ClipKind.LONG_FIXED_SPEED;
        return "<!DOCTYPE html><html lang=\"ko\"><head><meta charset=\"UTF-8\"></head><body>" + button
                + "<button id=\"wp_elearning_seek\">이어보기</button>"
                + "<script>var state='idle',rate=Number(localStorage.speed)||1;function jwplayer(){return{getState:function(){return state},"
                + "getPosition:function(){return 1},getDuration:function(){return " + (isLong ? 1200 : 2) + "},"
                + "getPlaybackRate:function(){return rate},setPlaybackRate:function(r){"
                + (clip.kind() == ClipKind.LONG_FIXED_SPEED ? "" : "rate=localStorage.speed=r") + "},"
                + "play:function(){state='playing'},pause:function(){state='paused'}}}</script></body></html>";
    }

    private static Map<String, String> query(HttpExchange exchange) {
        Map<String, String> query = new HashMap<>();
        for (String pair : exchange.getRequestURI().getQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            query.put(parts[0], parts[1]);
        }
        return query;
    }

    private Clip clip(HttpExchange exchange) {
        Map<String, String> query = query(exchange);
        if (query.containsKey("kind")) {
            return new Clip("", ClipKind.valueOf(query.get("kind")));
        }
        return courses.get(Integer.parseInt(query.get("c"))).clips().get(Integer.parseInt(query.get("v")));
    }

    // ---------------------------------------------------------------- 로그인 화면

    // 사이트가 서버에서 값을 채워 주는 자리. 실제 화면과 테스트용 화면이 같은 형태를 쓴다.
    private static final String NEED_ADD_AUTH = "var needAddAuth = \"\";";
    private static final String SSO_USER_ID = "var ssoUserId = \"\";";
    private static final String SSO_REDIRECT_URL = "var ssoRedirectUrl = \"\";";
    private static final String RESULT_MESSAGE = "var resultMessage = \"\";";

    private static void requirePlaceholders(String page) {
        for (String placeholder : List.of(NEED_ADD_AUTH, SSO_USER_ID, SSO_REDIRECT_URL, RESULT_MESSAGE)) {
            if (!page.contains(placeholder)) {
                throw new IllegalStateException("로그인 화면에 '" + placeholder + "' 가 없습니다. 화면 구조가 바뀌었습니다.");
            }
        }
    }

    private String loginPage(boolean needAddAuth, String userId, String resultMessage) {
        String page = loginPage;
        if (needAddAuth) {
            page = page.replace(NEED_ADD_AUTH, "var needAddAuth = \"true\";")
                    .replace(SSO_USER_ID, "var ssoUserId = \"" + userId + "\";")
                    .replace(SSO_REDIRECT_URL, "var ssoRedirectUrl = \"" + afterLoginUrl + "\";");
        }
        if (!resultMessage.isEmpty()) {
            page = page.replace(RESULT_MESSAGE, "var resultMessage = \"" + resultMessage + "\";");
        }
        String script = pageScript;
        int bodyEnd = page.lastIndexOf("</body>");
        if (!script.isEmpty() && bodyEnd >= 0) {
            page = page.substring(0, bodyEnd) + "<script>" + script + "</script>" + page.substring(bodyEnd);
        }
        return page;
    }

    private static String readResource(String name) throws IOException {
        try (InputStream in = MockCampus.class.getResourceAsStream(name)) {
            if (in == null) {
                throw new IOException("테스트 리소스가 없습니다: " + name);
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    // 실제 로그인 화면(로그인 전 공개 페이지)을 받아 와서, 스크립트·스타일 주소만 실제 사이트를 가리키게 바꾼다.
    // 로그인 요청 등 나머지 요청은 모두 이 모의 서버로 온다.
    private static String fetchRealLoginPage() throws IOException {
        HttpRequest request = HttpRequest.newBuilder(URI.create(REAL_SITE + LOGIN_PATH))
                .timeout(Duration.ofSeconds(20))
                .header("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                        + "(KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36")
                .GET()
                .build();
        try {
            HttpResponse<String> response = HttpClient.newHttpClient()
                    .send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() != 200) {
                throw new IOException("실제 로그인 화면을 받지 못했습니다: HTTP " + response.statusCode());
            }
            return response.body()
                    .replace("src=\"/html/", "src=\"" + REAL_SITE + "/html/")
                    .replace("href=\"/html/", "href=\"" + REAL_SITE + "/html/");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("실제 로그인 화면을 받는 중 중단되었습니다.", e);
        }
    }

    // ---------------------------------------------------------------- HTTP 도우미

    private Session session(HttpExchange exchange) {
        String id = cookie(exchange, SESSION_COOKIE);
        if (id == null || !sessions.containsKey(id)) {
            id = UUID.randomUUID().toString();
            // 브라우저를 닫으면 사라지는 세션 쿠키
            exchange.getResponseHeaders().add("Set-Cookie", SESSION_COOKIE + "=" + id + "; Path=/; HttpOnly");
        }
        return sessions.computeIfAbsent(id, key -> new Session());
    }

    private boolean hasSkipCookie(HttpExchange exchange) {
        String token = cookie(exchange, SKIP_COOKIE);
        return token != null && skipTokens.contains(token);
    }

    private static String cookie(HttpExchange exchange, String name) {
        List<String> headers = exchange.getRequestHeaders().get("Cookie");
        if (headers == null) {
            return null;
        }
        for (String header : headers) {
            for (String pair : header.split(";")) {
                String[] parts = pair.strip().split("=", 2);
                if (parts.length == 2 && parts[0].equals(name)) {
                    return parts[1];
                }
            }
        }
        return null;
    }

    private static Map<String, String> readForm(HttpExchange exchange) throws IOException {
        String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
        Map<String, String> form = new HashMap<>();
        for (String pair : body.split("&")) {
            if (pair.isEmpty()) {
                continue;
            }
            String[] parts = pair.split("=", 2);
            form.put(URLDecoder.decode(parts[0], StandardCharsets.UTF_8),
                    parts.length > 1 ? URLDecoder.decode(parts[1], StandardCharsets.UTF_8) : "");
        }
        return form;
    }

    private static void html(HttpExchange exchange, String body) throws IOException {
        send(exchange, "text/html; charset=UTF-8", body);
    }

    private static void json(HttpExchange exchange, String body) throws IOException {
        send(exchange, "application/json; charset=UTF-8", body);
    }

    private static void send(HttpExchange exchange, String contentType, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", contentType);
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(200, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static void redirect(HttpExchange exchange, String location) throws IOException {
        exchange.getResponseHeaders().set("Location", location);
        exchange.sendResponseHeaders(302, -1);
    }
}
