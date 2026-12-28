package com.yugao.controller.open;

import com.yugao.enums.ResultCodeEnum;
import com.yugao.exception.BusinessException;
import com.yugao.service.business.open.OpenApi;
import com.yugao.service.limiter.Limits;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MultipartException;

/** 开放接口出错时回什么。网站自己的错误格式在 GlobalExceptionHandler，两边互不影响。 */
@Slf4j
@Order(Ordered.HIGHEST_PRECEDENCE)
@RestControllerAdvice(basePackageClasses = OpenController.class)
public class OpenExceptions {

    private static ResponseEntity<OpenErrors.Body> answer(HttpStatus status, OpenErrors.Body body) {
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(BusinessException.class)
    ResponseEntity<OpenErrors.Body> business(BusinessException e) {
        ResponseEntity.BodyBuilder response = ResponseEntity.status(OpenErrors.of(e.getResultCode()).status());
        if (e.getData() instanceof Limits.Wait wait)
            response.header(HttpHeaders.RETRY_AFTER, String.valueOf(wait.seconds()));
        return response.body(OpenErrors.body(e.getResultCode(), e.getData()));
    }

    @ExceptionHandler(OpenApi.Refused.class)
    ResponseEntity<OpenErrors.Body> refused(OpenApi.Refused e) {
        return answer(HttpStatus.BAD_REQUEST, OpenErrors.body("invalid_request", e.getMessage()));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<OpenErrors.Body> denied() {
        return answer(HttpStatus.FORBIDDEN, OpenErrors.body(ResultCodeEnum.TOKEN_SCOPE, null));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<OpenErrors.Body> invalid(MethodArgumentNotValidException e) {
        FieldError first = e.getBindingResult().getFieldError();
        return answer(HttpStatus.BAD_REQUEST, OpenErrors.body("invalid_request", first == null ? "Invalid request" : first.getDefaultMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class, ServletRequestBindingException.class, MultipartException.class})
    ResponseEntity<OpenErrors.Body> unreadable(Exception e) {
        String message = e instanceof MethodArgumentTypeMismatchException type ? type.getName() + " has the wrong type"
                : e instanceof ServletRequestBindingException missing ? missing.getMessage() : "The request body could not be read";
        return answer(HttpStatus.BAD_REQUEST, OpenErrors.body("invalid_request", message));
    }

    @ExceptionHandler(HttpMediaTypeException.class)
    ResponseEntity<OpenErrors.Body> mediaType(HttpMediaTypeException e) {
        return answer(HttpStatus.UNSUPPORTED_MEDIA_TYPE, OpenErrors.body("invalid_request", e.getMessage()));
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<OpenErrors.Body> other(Exception e) {
        log.error("开放接口出错", e);
        return answer(HttpStatus.INTERNAL_SERVER_ERROR, OpenErrors.body("server_error", "Something went wrong on our side"));
    }
}
