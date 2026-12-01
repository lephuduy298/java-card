package vn.transport.backend.common;
import org.springframework.http.*;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.AuthenticationException;
import org.slf4j.*;
@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(vn.transport.backend.issuance.IssuanceFailure.class)
    ResponseEntity<ApiError> issuance(vn.transport.backend.issuance.IssuanceFailure ex) {
        return ResponseEntity.status(ex.status).body(new ApiError(ex.code,ex.getMessage()));
    }
    private static final Logger LOG = LoggerFactory.getLogger(ApiExceptionHandler.class);
    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
        org.springframework.web.method.annotation.MethodArgumentTypeMismatchException.class,
        org.springframework.web.bind.MissingServletRequestParameterException.class})
    ResponseEntity<ApiError> validation(Exception ex) {
        return ResponseEntity.badRequest().body(new ApiError("INVALID_REQUEST", "Dữ liệu gửi lên không hợp lệ."));
    }
    @ExceptionHandler(AuthenticationException.class)
    ResponseEntity<ApiError> unauthorized(AuthenticationException ex) {
        return ResponseEntity.status(401).body(new ApiError("INVALID_CREDENTIALS", "Tên đăng nhập hoặc mật khẩu không đúng."));
    }
    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    ResponseEntity<ApiError> status(org.springframework.web.server.ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatusCode()).body(new ApiError("INVALID_REQUEST", "Tham số yêu cầu không hợp lệ."));
    }
    @ExceptionHandler(org.springframework.web.servlet.resource.NoResourceFoundException.class)
    ResponseEntity<ApiError> missing(Exception ex) {
        return ResponseEntity.status(404).body(new ApiError("NOT_FOUND", "Chức năng chưa được cung cấp."));
    }
    @ExceptionHandler(org.springframework.web.HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> method(Exception ex) {
        return ResponseEntity.status(405).body(new ApiError("METHOD_NOT_ALLOWED", "Phương thức yêu cầu không được hỗ trợ."));
    }
    @ExceptionHandler(org.springframework.web.HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> media(Exception ex) {
        return ResponseEntity.status(415).body(new ApiError("UNSUPPORTED_MEDIA_TYPE", "Định dạng yêu cầu không được hỗ trợ."));
    }
    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> failure(Exception ex) {
        // Do not include request bodies, passwords or exception SQL parameters.
        LOG.error("API failure: {}", ex.getClass().getSimpleName());
        return ResponseEntity.status(500).body(new ApiError("INTERNAL_ERROR", "Không thể xử lý yêu cầu. Vui lòng thử lại."));
    }
}
