package demo.board;

import java.util.List;

/**
 * 목록 응답. page 는 0부터이고 posts 는 공지를 뺀 글만 최신순이다.
 * totalPages · totalElements 도 posts 기준이며, notices 는 첫 페이지에만 담는다.
 */
public record PostPage(List<Post> notices, List<Post> posts, int page, int totalPages, long totalElements) {
}
