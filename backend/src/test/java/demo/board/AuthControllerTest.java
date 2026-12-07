package demo.board;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UserDetailsService;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ExtendWith(OutputCaptureExtension.class)
class AuthControllerTest {

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    ApplicationContext context;

    @Test
    void 로그인하면_서버가_사용자와_역할을_식별한다(CapturedOutput output) throws Exception {
        for (UserRole role : UserRole.values()) {
            var credentials = ApiClient.createUser(users, encoder, role);
            var client = new ApiClient(port);

            var login = client.login(credentials);
            assertThat(login.status()).isEqualTo(200);
            var me = client.get("/api/auth/me");
            assertThat(me.status()).isEqualTo(200);
            assertThat(me.body()).isEqualTo(login.body());
            assertThat(me.body().get("id").asLong()).isEqualTo(credentials.id());
            assertThat(me.body().get("loginId").asText()).isEqualTo(credentials.loginId());
            assertThat(me.body().get("role").asText()).isEqualTo(role.name());
            assertThat(me.body().size()).isEqualTo(4);
            assertThat(output.getAll()).doesNotContain(credentials.password());
        }
    }

    @Test
    void 자동_생성_계정은_없다() {
        assertThat(context.getBeansOfType(UserDetailsService.class).values())
                .singleElement().isInstanceOf(BoardUserDetailsService.class);
    }

    @Test
    void 로그아웃하면_이전_세션_쿠키로는_식별되지_않는다() throws Exception {
        var client = new ApiClient(port);
        client.login(ApiClient.createUser(users, encoder, UserRole.USER));
        String session = client.cookie("JSESSIONID");
        assertThat(statusWithSession(session)).isEqualTo(200);

        assertThat(client.write("POST", "/api/auth/logout", null).status()).isEqualTo(204);

        assertThat(client.get("/api/auth/me").status()).isEqualTo(401);
        assertThat(statusWithSession(session)).isEqualTo(401);
    }

    @Test
    void 비로그인_로그아웃은_401() throws Exception {
        var reply = new ApiClient(port).write("POST", "/api/auth/logout", null);
        assertThat(reply.status()).isEqualTo(401);
        assertThat(reply.code()).isEqualTo("AUTH_REQUIRED");
    }

    @Test
    void 로그인하면_세션_ID_와_CSRF_토큰이_바뀐다() throws Exception {
        var client = new ApiClient(port);
        client.login(ApiClient.createUser(users, encoder, UserRole.USER));
        String session = client.cookie("JSESSIONID");
        client.get("/api/auth/csrf");
        String token = client.cookie("XSRF-TOKEN");

        client.login(ApiClient.createUser(users, encoder, UserRole.USER));
        client.get("/api/auth/csrf");

        assertThat(client.cookie("JSESSIONID")).isNotNull().isNotEqualTo(session);
        assertThat(client.cookie("XSRF-TOKEN")).isNotNull().isNotEqualTo(token);
        assertThat(statusWithSession(session)).isEqualTo(401);
    }

    @Test
    void 쿠키_속성() throws Exception {
        var client = new ApiClient(port);
        var csrf = client.get("/api/auth/csrf");
        assertThat(csrf.status()).isEqualTo(204);
        assertThat(csrf.headers().allValues("set-cookie")).anySatisfy(c ->
                assertThat(c).startsWith("XSRF-TOKEN=").contains("SameSite=Lax").doesNotContain("HttpOnly"));

        var login = client.login(ApiClient.createUser(users, encoder, UserRole.USER));
        assertThat(login.headers().allValues("set-cookie")).anySatisfy(c ->
                assertThat(c).startsWith("JSESSIONID=").contains("HttpOnly").contains("SameSite=Lax"));
    }

    @Test
    void 잘못된_자격_증명은_같은_401() throws Exception {
        var known = ApiClient.createUser(users, encoder, UserRole.USER);
        var client = new ApiClient(port);

        var wrongPassword = client.write("POST", "/api/auth/login",
                Map.of("loginId", known.loginId(), "password", known.password() + "x"));
        var unknownUser = client.write("POST", "/api/auth/login",
                Map.of("loginId", "nobody-here", "password", known.password()));

        assertThat(wrongPassword.status()).isEqualTo(401);
        assertThat(wrongPassword.code()).isEqualTo("LOGIN_FAILED");
        assertThat(unknownUser.status()).isEqualTo(401);
        assertThat(unknownUser.body()).isEqualTo(wrongPassword.body());
        assertThat(client.get("/api/auth/me").status()).isEqualTo(401);
    }

    @Test
    void 로그인_입력_한도() throws Exception {
        var client = new ApiClient(port);
        for (var body : new Object[] {
                Map.of("loginId", "abc", "password", "x"),
                Map.of("loginId", "a".repeat(31), "password", "x"),
                Map.of("loginId", "abcd", "password", "x".repeat(73)),
                Map.of("loginId", "abcd", "password", "가".repeat(25)),   // 75바이트
                Map.of("loginId", "abcd"),
                "not json"}) {
            var reply = client.write("POST", "/api/auth/login", body);
            assertThat(reply.status()).isEqualTo(400);
            assertThat(reply.code()).isEqualTo("INVALID_INPUT");
        }
        // 72바이트는 형식 검사를 통과해 자격 증명 확인까지 간다
        for (String password : new String[] {"x".repeat(72), "가".repeat(24)}) {
            assertThat(client.write("POST", "/api/auth/login", Map.of("loginId", "abcd", "password", password))
                    .status()).isEqualTo(401);
        }
    }

    @Test
    void CSRF_토큰이_없거나_틀리면_403() throws Exception {
        var credentials = ApiClient.createUser(users, encoder, UserRole.USER);
        var client = new ApiClient(port);
        var body = Map.of("loginId", credentials.loginId(), "password", credentials.password());

        var login = client.send("POST", "/api/auth/login", body, null);
        assertThat(login.status()).isEqualTo(403);
        assertThat(login.code()).isEqualTo("CSRF_INVALID");

        client.login(credentials);
        client.get("/api/auth/csrf");
        var logout = client.send("POST", "/api/auth/logout", null, "wrong");
        assertThat(logout.status()).isEqualTo(403);
        assertThat(logout.code()).isEqualTo("CSRF_INVALID");
        assertThat(client.get("/api/auth/me").status()).isEqualTo(200);
    }

    private int statusWithSession(String sessionId) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/auth/me"))
                .header("Cookie", "JSESSIONID=" + sessionId).build();
        return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
    }
}
