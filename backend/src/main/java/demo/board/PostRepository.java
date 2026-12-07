package demo.board;

import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PostRepository extends JpaRepository<Post, Long> {

    List<Post> findAllByOrderByIdDesc();

    /** 제목 · 본문 · 작성자 검색. pattern 은 와일드카드를 '!' 로 이스케이프한 LIKE 패턴이다. */
    @Query("""
            select p from Post p
            where lower(p.title) like lower(:pattern) escape '!'
               or lower(p.content) like lower(:pattern) escape '!'
               or lower(p.author) like lower(:pattern) escape '!'
            """)
    Page<Post> search(@Param("pattern") String pattern, Pageable pageable);
}
