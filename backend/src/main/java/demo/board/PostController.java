package demo.board;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/posts")
public class PostController {

    private final PostRepository posts;

    public PostController(PostRepository posts) {
        this.posts = posts;
    }

    /** 목록. 페이지 나누기는 일부러 없다 — 시연 이슈로 남겨 둔다. */
    @GetMapping
    public List<Post> list() {
        return posts.findAllByOrderByIdDesc();
    }

    /** 전체 글 수. */
    @GetMapping("/count")
    public Map<String, Long> count() {
        return Map.of("count", posts.count());
    }

    @GetMapping("/{id}")
    public Post get(@PathVariable Long id) {
        return posts.findById(id).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "글이 없습니다"));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Post create(@Valid @RequestBody PostRequest req, @AuthenticationPrincipal BoardUser user) {
        // 제목 앞뒤 공백은 지운다 (#45). 공백만 있으면 @NotBlank 가 400 으로 막는다
        return posts.save(new Post(req.title().strip(), req.content(), user.getDisplayName(), user.getId()));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id, @AuthenticationPrincipal BoardUser user) {
        Post post = get(id);
        // 삭제는 작성자만. 관리자도 남의 글은 지울 수 없다
        if (!user.getId().equals(post.getAuthorId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "작성자만 삭제할 수 있습니다");
        }
        posts.delete(post);
    }
}
