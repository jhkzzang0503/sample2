package demo.board;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;

public record LoginRequest(
        @NotBlank @Size(min = 4, max = 30) String loginId,
        @NotBlank String password) {

    /** BCrypt 는 72바이트까지만 본다. */
    @AssertTrue
    public boolean isPasswordWithinLimit() {
        return password == null || password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    /** 비밀번호가 로그에 섞이지 않게 한다 (SEC-016). */
    @Override
    public String toString() {
        return "LoginRequest[***]";
    }
}
