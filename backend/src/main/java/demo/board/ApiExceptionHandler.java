package demo.board;

import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

@RestControllerAdvice
public class ApiExceptionHandler extends ResponseEntityExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    /** 표준 MVC 예외와 ResponseStatusException 을 모두 같은 모양으로 바꾼다. */
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception ex, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        if (status.is5xxServerError()) {
            return new ResponseEntity<>(serverError(ex), headers, status);
        }
        ApiError.Code code = switch (status.value()) {
            case 401 -> ApiError.Code.LOGIN_FAILED;   // 컨트롤러에서 401 을 던지는 곳은 로그인뿐
            case 403 -> ApiError.Code.FORBIDDEN;
            case 404 -> ApiError.Code.NOT_FOUND;
            default -> ApiError.Code.INVALID_INPUT;
        };
        // 업무 사유는 직접 쓴 문구만 내린다. 그 밖의 예외 메시지는 응답에 넣지 않는다
        String message = ex instanceof ResponseStatusException rse && rse.getReason() != null
                ? rse.getReason()
                : status.value() == HttpStatus.NOT_FOUND.value() ? "대상이 없습니다" : "입력값을 확인하세요";
        return new ResponseEntity<>(ApiError.of(code, message), headers, status);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> unexpected(Exception ex) {
        return ResponseEntity.internalServerError().body(serverError(ex));
    }

    private ApiError serverError(Exception ex) {
        String correlationId = UUID.randomUUID().toString();
        log.error("서버 오류 correlationId={}", correlationId, ex);
        return new ApiError(ApiError.Code.INTERNAL_ERROR, "서버 오류가 발생했습니다", correlationId);
    }
}
