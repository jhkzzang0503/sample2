package demo.board;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PostControllerTest {

    @LocalServerPort
    int port;

    @Autowired
    PostRepository posts;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    ApiClient.Credentials me;
    ApiClient client;

    @BeforeEach
    void 로그인() throws Exception {
        me = ApiClient.createUser(users, encoder, UserRole.USER);
        client = new ApiClient(port);
        assertThat(client.login(me).status()).isEqualTo(200);
    }

    private ApiClient.Reply write(String title, String content) throws Exception {
        return client.write("POST", "/api/posts", Map.of("title", title, "content", content));
    }

    @Test
    void 글을_쓰고_목록에서_본다() throws Exception {
        var created = write("첫 글", "내용");
        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().get("id").isNumber()).isTrue();

        var list = client.get("/api/posts");
        assertThat(list.status()).isEqualTo(200);
        assertThat(list.body().get("posts").get(0).get("title").asText()).isEqualTo("첫 글");
    }

    @Test
    void 작성자는_서버가_채우고_본문의_작성자와_역할은_무시한다() throws Exception {
        var other = ApiClient.createUser(users, encoder, UserRole.ADMIN);
        var created = client.write("POST", "/api/posts", Map.of("title", "제목", "content", "내용",
                "author", "관리자", "authorId", other.id(), "role", "ADMIN"));

        assertThat(created.status()).isEqualTo(201);
        assertThat(created.body().get("author").asText()).isEqualTo(me.displayName());
        assertThat(created.body().get("authorId").asLong()).isEqualTo(me.id());
        assertThat(client.get("/api/auth/me").body().get("role").asText()).isEqualTo("USER");
    }

    @Test
    void 비로그인은_조회와_쓰기와_삭제가_모두_401() throws Exception {
        Post saved = posts.save(new Post("남는 글", "내용", me.displayName(), me.id()));
        long before = posts.count();
        var anonymous = new ApiClient(port);

        for (String path : new String[] {"/api/posts", "/api/posts/count", "/api/posts/" + saved.getId()}) {
            var reply = anonymous.get(path);
            assertThat(reply.status()).isEqualTo(401);
            assertThat(reply.code()).isEqualTo("AUTH_REQUIRED");
        }
        var create = anonymous.write("POST", "/api/posts", Map.of("title", "제목", "content", "내용"));
        assertThat(create.status()).isEqualTo(401);
        assertThat(anonymous.write("DELETE", "/api/posts/" + saved.getId(), null).status()).isEqualTo(401);
        assertThat(posts.count()).isEqualTo(before);
    }

    @Test
    void CSRF_토큰_없는_쓰기는_403() throws Exception {
        long before = posts.count();
        var reply = client.send("POST", "/api/posts", Map.of("title", "제목", "content", "내용"), null);
        assertThat(reply.status()).isEqualTo(403);
        assertThat(reply.code()).isEqualTo("CSRF_INVALID");
        assertThat(posts.count()).isEqualTo(before);
    }

    @Test
    void 남의_글은_관리자도_삭제할_수_없다() throws Exception {
        long id = write("내 글", "내용").body().get("id").asLong();

        for (UserRole role : UserRole.values()) {
            var other = new ApiClient(port);
            other.login(ApiClient.createUser(users, encoder, role));
            var reply = other.write("DELETE", "/api/posts/" + id, null);
            assertThat(reply.status()).isEqualTo(403);
            assertThat(reply.code()).isEqualTo("FORBIDDEN");
        }
        assertThat(posts.existsById(id)).isTrue();
    }

    @Test
    void 작성자_없는_글은_아무도_삭제할_수_없다() throws Exception {
        Post saved = posts.save(new Post("주인 없는 글", "내용", "관리자"));
        assertThat(client.write("DELETE", "/api/posts/" + saved.getId(), null).status()).isEqualTo(403);
        assertThat(posts.existsById(saved.getId())).isTrue();
    }

    @Test
    void 글_개수는_쓰면_늘고_지우면_준다() throws Exception {
        long before = posts.count();
        assertThat(client.get("/api/posts/count").body().get("count").asLong()).isEqualTo(before);

        long id = write("개수 확인", "내용").body().get("id").asLong();
        assertThat(client.get("/api/posts/count").body().get("count").asLong()).isEqualTo(before + 1);

        assertThat(client.write("DELETE", "/api/posts/" + id, null).status()).isEqualTo(204);
        assertThat(client.get("/api/posts/count").body().get("count").asLong()).isEqualTo(before);
    }

    @Test
    void 없는_글은_404() throws Exception {
        var read = client.get("/api/posts/999999");
        assertThat(read.status()).isEqualTo(404);
        assertThat(read.code()).isEqualTo("NOT_FOUND");
        assertThat(read.body().get("message").asText()).isEqualTo("글이 없습니다");
        assertThat(client.write("DELETE", "/api/posts/999999", null).status()).isEqualTo(404);
    }

    @Test
    void 제목_앞뒤_공백은_지운다() throws Exception {
        assertThat(write("  첫  글  ", "내용").body().get("title").asText()).isEqualTo("첫  글");
    }

    @Test
    void 빈_제목과_공백만_있는_제목은_400() throws Exception {
        assertThat(write("", "내용").status()).isEqualTo(400);
        var blank = write("   ", "내용");
        assertThat(blank.status()).isEqualTo(400);
        assertThat(blank.code()).isEqualTo("INVALID_INPUT");
    }

    @Test
    void 제목_255_내용_4000_까지() throws Exception {
        assertThat(write("가".repeat(255), "내용").status()).isEqualTo(201);
        assertThat(write("가".repeat(256), "내용").status()).isEqualTo(400);
        assertThat(write("제목", "나".repeat(4000)).status()).isEqualTo(201);
        assertThat(write("제목", "나".repeat(4001)).status()).isEqualTo(400);
    }
}
