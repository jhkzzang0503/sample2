package demo.board;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/posts")
public class PostController {

    private static final int PAGE_SIZE = 20;
    private static final int MAX_QUERY_LENGTH = 100;
    /** 이보다 크면 건너뛸 행 수가 int 범위를 넘는다. */
    private static final int MAX_PAGE = Integer.MAX_VALUE / PAGE_SIZE;

    private final PostRepository posts;

    public PostController(PostRepository posts) {
        this.posts = posts;
    }

    /** 목록 · 검색. q 가 비어 있으면 전체 글이다. */
    @GetMapping
    public PostPage list(@RequestParam(defaultValue = "") String q, @RequestParam(defaultValue = "0") int page) {
        String keyword = q.strip();
        if (keyword.length() > MAX_QUERY_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "검색어는 100자까지 입력할 수 있습니다");
        }
        if (page < 0 || page > MAX_PAGE) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "페이지 번호를 확인하세요");
        }
        Page<Post> found = posts.search(containsPattern(keyword),
                PageRequest.of(page, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "id")));
        // 공지 구분은 아직 없어 notices 는 비워 둔다
        return new PostPage(List.of(), found.getContent(), page, found.getTotalPages(), found.getTotalElements());
    }

    /** 검색어의 LIKE 특수문자를 글자 그대로 찾도록 이스케이프한다. */
    private static String containsPattern(String keyword) {
        return "%" + keyword.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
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
