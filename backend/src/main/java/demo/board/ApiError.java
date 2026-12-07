package demo.board;

import com.fasterxml.jackson.annotation.JsonInclude;

/** 오류 응답. correlationId 는 5xx 에만 붙는다. */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ApiError(Code code, String message, String correlationId) {

    public enum Code {
        INVALID_INPUT, LOGIN_FAILED, AUTH_REQUIRED, CSRF_INVALID, FORBIDDEN, NOT_FOUND, INTERNAL_ERROR
    }

    public static ApiError of(Code code, String message) {
        return new ApiError(code, message, null);
    }
}
