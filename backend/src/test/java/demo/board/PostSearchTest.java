package demo.board;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PostSearchTest {

    @LocalServerPort
    int port;

    @Autowired
    PostRepository posts;

    @Autowired
    UserRepository users;

    @Autowired
    PasswordEncoder encoder;

    ApiClient client;

    @BeforeEach
    void 빈_저장소에서_로그인() throws Exception {
        posts.deleteAll();
        client = new ApiClient(port);
        assertThat(client.login(ApiClient.createUser(users, encoder, UserRole.USER)).status()).isEqualTo(200);
    }

    private Long save(String title, String content, String author) {
        return posts.save(new Post(title, content, author)).getId();
    }

    private ApiClient.Reply search(String q) throws Exception {
        return client.get("/api/posts?q=" + URLEncoder.encode(q, StandardCharsets.UTF_8));
    }

    private static List<Long> ids(ApiClient.Reply reply) {
        assertThat(reply.status()).isEqualTo(200);
        List<Long> ids = new ArrayList<>();
        reply.body().get("posts").forEach(post -> ids.add(post.get("id").asLong()));
        return ids;
    }

    @Test
    void 제목과_본문과_작성자로_찾고_최신순이다() throws Exception {
        Long byTitle = save("사과 소식", "내용", "개발자");
        Long byContent = save("제목", "오늘은 사과를 먹었다", "개발자");
        Long byAuthor = save("제목", "내용", "사과나무");
        save("배 소식", "내용", "개발자");

        var reply = search("사과");

        assertThat(ids(reply)).containsExactly(byAuthor, byContent, byTitle);
        assertThat(reply.body().get("totalElements").asLong()).isEqualTo(3);
        assertThat(reply.body().get("totalPages").asInt()).isEqualTo(1);
    }

    @Test
    void 대소문자와_검색어_앞뒤_공백은_무시한다() throws Exception {
        Long id = save("Spring Boot", "내용", "개발자");

        assertThat(ids(search("  spring BOOT  "))).containsExactly(id);
    }

    @Test
    void 검색어가_없거나_공백뿐이면_전체_글이다() throws Exception {
        Long first = save("첫 글", "내용", "개발자");
        Long second = save("둘째 글", "내용", "개발자");

        assertThat(ids(client.get("/api/posts"))).containsExactly(second, first);
        assertThat(ids(search("   "))).containsExactly(second, first);
    }

    @Test
    void 일치하는_글이_없으면_빈_목록이다() throws Exception {
        save("첫 글", "내용", "개발자");

        var reply = search("없는말");

        assertThat(ids(reply)).isEmpty();
        assertThat(reply.body().get("notices").isArray()).isTrue();
        assertThat(reply.body().get("notices")).isEmpty();
        assertThat(reply.body().get("page").asInt()).isZero();
        assertThat(reply.body().get("totalPages").asInt()).isZero();
        assertThat(reply.body().get("totalElements").asLong()).isZero();
    }

    @Test
    void LIKE_특수문자는_글자_그대로_찾는다() throws Exception {
        Long percent = save("할인 50%", "내용", "개발자");
        Long underscore = save("파일 a_b", "내용", "개발자");
        Long bang = save("주의!", "내용", "개발자");
        Long backslash = save("경로 c\\temp", "내용", "개발자");
        save("할인 500", "파일 axb", "개발자");

        assertThat(ids(search("%"))).containsExactly(percent);
        assertThat(ids(search("50%"))).containsExactly(percent);
        assertThat(ids(search("_"))).containsExactly(underscore);
        assertThat(ids(search("a_b"))).containsExactly(underscore);
        assertThat(ids(search("!"))).containsExactly(bang);
        assertThat(ids(search("\\"))).containsExactly(backslash);
    }

    @Test
    void 스물한_건은_20건과_1건으로_나뉜다() throws Exception {
        List<Long> newestFirst = new ArrayList<>();
        for (int i = 1; i <= 21; i++) {
            newestFirst.add(0, save("글 " + i, "내용", "개발자"));
        }

        var first = client.get("/api/posts");
        var second = client.get("/api/posts?page=1");
        var beyond = client.get("/api/posts?page=2");

        assertThat(ids(first)).containsExactlyElementsOf(newestFirst.subList(0, 20));
        assertThat(ids(second)).containsExactly(newestFirst.get(20));
        assertThat(ids(beyond)).isEmpty();
        for (var reply : List.of(first, second, beyond)) {
            assertThat(reply.body().get("totalPages").asInt()).isEqualTo(2);
            assertThat(reply.body().get("totalElements").asLong()).isEqualTo(21);
        }
        assertThat(second.body().get("page").asInt()).isEqualTo(1);
    }

    @Test
    void 검색_결과도_페이지로_나눈다() throws Exception {
        for (int i = 1; i <= 21; i++) {
            save("찾는 글 " + i, "내용", "개발자");
            save("다른 글 " + i, "내용", "개발자");
        }

        var second = client.get("/api/posts?page=1&q=" + URLEncoder.encode("찾는", StandardCharsets.UTF_8));

        assertThat(ids(second)).hasSize(1);
        assertThat(second.body().get("totalElements").asLong()).isEqualTo(21);
    }

    @Test
    void 검색어는_100자까지() throws Exception {
        assertThat(search("가".repeat(100)).status()).isEqualTo(200);

        var tooLong = search("가".repeat(101));
        assertThat(tooLong.status()).isEqualTo(400);
        assertThat(tooLong.code()).isEqualTo("INVALID_INPUT");
        assertThat(tooLong.body().get("message").asText()).isEqualTo("검색어는 100자까지 입력할 수 있습니다");
    }

    @Test
    void 잘못된_페이지_번호는_400() throws Exception {
        for (String page : new String[] {"-1", "abc", String.valueOf(Integer.MAX_VALUE)}) {
            var reply = client.get("/api/posts?page=" + page);
            assertThat(reply.status()).as(page).isEqualTo(400);
            assertThat(reply.code()).isEqualTo("INVALID_INPUT");
        }
        assertThat(client.get("/api/posts?page=" + Integer.MAX_VALUE / 20).status()).isEqualTo(200);
    }
}
