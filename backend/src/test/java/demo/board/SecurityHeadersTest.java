package demo.board;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.Filter;
import jakarta.servlet.http.HttpServletResponse;
import java.net.http.HttpHeaders;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SecurityHeadersTest {

    private static final Map<String, String> EXPECTED = Map.of(
            "X-Content-Type-Options", "nosniff",
            "X-Frame-Options", "DENY",
            "X-XSS-Protection", "0",
            "Cache-Control", "no-cache, no-store, max-age=0, must-revalidate",
            "Pragma", "no-cache",
            "Expires", "0");

    @LocalServerPort
    int port;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    @Autowired
    @Qualifier("springSecurityFilterChain")
    Filter securityFilter;

    /** CVE-2026-22732 우회 설정: 응답을 쓰기 전에, 요청을 넘기는 시점에 이미 헤더가 있어야 한다. */
    @Test
    void 보안_헤더는_요청_처리_전에_기록된다() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/auth/csrf");
        request.setServletPath("/api/auth/csrf");
        var seen = new HashMap<String, String>();

        securityFilter.doFilter(request, new MockHttpServletResponse(), (req, res) ->
                EXPECTED.keySet().forEach(name -> seen.put(name, ((HttpServletResponse) res).getHeader(name))));

        assertThat(seen).isEqualTo(EXPECTED);
    }

    @Test
    void 정상_401_403_응답에_보안_헤더가_붙는다() throws Exception {
        var client = new ApiClient(port);

        var anonymous = client.get("/api/auth/me");
        assertThat(anonymous.status()).isEqualTo(401);
        assertSecurityHeaders(anonymous.headers());

        var noCsrfToken = client.send("POST", "/api/auth/logout", null, null);
        assertThat(noCsrfToken.status()).isEqualTo(403);
        assertSecurityHeaders(noCsrfToken.headers());

        var login = client.login(ApiClient.createUser(users, encoder, UserRole.USER));
        assertThat(login.status()).isEqualTo(200);
        assertSecurityHeaders(login.headers());

        var me = client.get("/api/auth/me");
        assertThat(me.status()).isEqualTo(200);
        assertSecurityHeaders(me.headers());
    }

    /** 값이 하나씩인지도 본다 (중복 기록 방지). */
    private static void assertSecurityHeaders(HttpHeaders headers) {
        EXPECTED.forEach((name, value) -> assertThat(headers.allValues(name)).as(name).containsExactly(value));
    }
}
