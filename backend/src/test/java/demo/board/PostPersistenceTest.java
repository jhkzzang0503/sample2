package demo.board;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.dao.DataIntegrityViolationException;

/** 임시 파일 DB 로 앱을 띄웠다 내리며 저장소 계층에서 확인한다. */
class PostPersistenceTest {

    @TempDir
    Path dir;

    private ConfigurableApplicationContext start() {
        return new SpringApplicationBuilder(BoardApplication.class).run(
                "--server.port=0",
                "--spring.datasource.url=jdbc:h2:file:" + dir.resolve("board").toAbsolutePath().toString().replace((char) 92, '/'),
                "--spring.datasource.username=sa",
                "--spring.datasource.password=");
    }

    @Test
    void 새_저장소는_비어_있고_첫_글을_쓸_수_있다() {
        try (var app = start()) {
            var posts = app.getBean(PostRepository.class);
            assertThat(posts.findAllByOrderByIdDesc()).isEmpty();

            Post first = posts.save(new Post("첫 글", "내용", "개발자"));

            assertThat(first.getId()).isNotNull();
            assertThat(posts.findAllByOrderByIdDesc()).extracting(Post::getId).containsExactly(first.getId());
        }
    }

    @Test
    void 재시작해도_ID와_내용이_유지된다() {
        Post before;
        try (var app = start()) {
            var posts = app.getBean(PostRepository.class);
            Long id = posts.save(new Post("가".repeat(255), "나".repeat(4000), "개발자")).getId();
            before = posts.findById(id).orElseThrow();
        }
        try (var app = start()) {
            var posts = app.getBean(PostRepository.class);
            assertThat(posts.count()).isEqualTo(1);
            assertThat(posts.findById(before.getId()).orElseThrow()).usingRecursiveComparison().isEqualTo(before);

            Long next = posts.save(new Post("다음 글", "내용", "개발자")).getId();
            assertThat(next).isGreaterThan(before.getId());
        }
    }

    @Test
    void 저장에_실패하면_불완전한_글이_남지_않는다() {
        try (var app = start()) {
            var posts = app.getBean(PostRepository.class);
            posts.save(new Post("정상 글", "내용", "개발자"));

            assertThatThrownBy(() -> posts.save(new Post("가".repeat(256), "내용", "개발자")))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> posts.save(new Post("제목", "나".repeat(4001), "개발자")))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> posts.save(new Post("제목", null, "개발자")))
                    .isInstanceOf(DataIntegrityViolationException.class);

            assertThat(posts.count()).isEqualTo(1);
        }
        try (var app = start()) {
            assertThat(app.getBean(PostRepository.class).findAllByOrderByIdDesc())
                    .extracting(Post::getTitle).containsExactly("정상 글");
        }
    }
}
