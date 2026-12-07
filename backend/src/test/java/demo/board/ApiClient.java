package demo.board;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.CookieManager;
import java.net.CookiePolicy;
import java.net.HttpCookie;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpHeaders;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.security.crypto.password.PasswordEncoder;

/** 실제 서버에 쿠키를 들고 요청하는 시험용 클라이언트. 브라우저 한 개에 해당한다. */
class ApiClient {

    private static final ObjectMapper JSON = new ObjectMapper();

    record Reply(int status, JsonNode body, HttpHeaders headers) {
        String code() {
            return body.path("code").asText();
        }
    }

    record Credentials(Long id, String loginId, String password, String displayName) {
    }

    private final CookieManager cookies = new CookieManager(null, CookiePolicy.ACCEPT_ALL);
    private final HttpClient http = HttpClient.newBuilder().cookieHandler(cookies).build();
    private final String base;

    ApiClient(int port) {
        this.base = "http://localhost:" + port;
    }

    /** 비밀번호는 실행할 때마다 새로 만든다. */
    static Credentials createUser(UserRepository users, PasswordEncoder encoder, UserRole role) {
        String loginId = "u" + UUID.randomUUID().toString().substring(0, 12);
        String password = UUID.randomUUID().toString();
        String displayName = "이름" + loginId.substring(1, 7);
        AppUser user = users.save(new AppUser(loginId, encoder.encode(password), displayName, role));
        return new Credentials(user.getId(), loginId, password, displayName);
    }

    String cookie(String name) {
        return cookies.getCookieStore().getCookies().stream()
                .filter(c -> c.getName().equals(name)).map(HttpCookie::getValue).findFirst().orElse(null);
    }

    Reply get(String path) throws Exception {
        return send("GET", path, null, null);
    }

    /** CSRF 토큰을 받아 헤더에 실은 쓰기 요청. */
    Reply write(String method, String path, Object body) throws Exception {
        if (cookie("XSRF-TOKEN") == null) {
            get("/api/auth/csrf");
        }
        return send(method, path, body, cookie("XSRF-TOKEN"));
    }

    Reply login(Credentials c) throws Exception {
        return write("POST", "/api/auth/login", Map.of("loginId", c.loginId(), "password", c.password()));
    }

    Reply send(String method, String path, Object body, String csrfToken) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(base + path))
                .header("Content-Type", "application/json")
                .method(method, body == null ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(
                                body instanceof String s ? s : JSON.writeValueAsString(body)));
        if (csrfToken != null) {
            request.header("X-XSRF-TOKEN", csrfToken);
        }
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        return new Reply(response.statusCode(), JSON.readTree(response.body()), response.headers());
    }
}
