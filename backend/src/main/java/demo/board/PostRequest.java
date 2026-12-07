package demo.board;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * 글쓰기 요청. 작성자는 받지 않고 서버가 로그인 사용자로 채운다.
 * 255 · 4000 은 저장 칸 크기다 (제목 100자 제한은 이번 범위가 아니다).
 */
public record PostRequest(
        @NotBlank @Size(max = 255) String title,
        @NotBlank @Size(max = 4000) String content) {
}
