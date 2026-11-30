package com.c0nnect.nutripick.global.error;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.ConstraintViolationException;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import tools.jackson.databind.DatabindException;

@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    // 커스텀 예외에 담긴 오류 코드와 추가 정보를 공통 오류 응답으로 변환
    @ExceptionHandler(CustomException.class)
    public ResponseEntity<ErrorResponse> handleCustomException(CustomException exception) {
        ErrorCode errorCode = exception.getErrorCode();
        return createResponse(errorCode, exception.getDetails());
    }

    // Bean Validation 제약 조건 위반을 공통 오류 응답으로 변환
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(
            ConstraintViolationException exception) {
        List<Map<String, String>> violations = exception.getConstraintViolations()
                .stream()
                .map(this::toConstraintViolation)
                .toList();

        return createResponse(
                ErrorCode.INVALID_REQUEST,
                Map.of("fieldErrors", violations)
        );
    }

    // 인증 상태에 맞는 401 또는 403 응답을 작성하도록 보안 필터에 처리를 위임합니다.
    @ExceptionHandler(AccessDeniedException.class)
    public void propagateAccessDenied(AccessDeniedException exception) {
        throw exception;
    }

    // 별도 처리기가 없는 예외를 기록하고 500 응답으로 변환
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedException(Exception exception) {
        log.error("Unhandled exception while processing request", exception);
        return createResponse(ErrorCode.INTERNAL_SERVER_ERROR, null);
    }

    // Spring MVC가 전달한 상태 코드와 헤더를 유지하면서 공통 오류 응답 본문을 반환
    @Override
    protected ResponseEntity<Object> handleExceptionInternal(
            Exception exception,
            Object body,
            HttpHeaders headers,
            HttpStatusCode statusCode,
            WebRequest request) {
        if (statusCode.is5xxServerError()) {
            log.error("Spring MVC request failed with a server error", exception);
        }

        ErrorResponse errorResponse = ErrorResponse.from(
                errorCodeFor(statusCode),
                detailsFor(exception)
        );

        return super.handleExceptionInternal(
                exception,
                errorResponse,
                headers,
                statusCode,
                request
        );
    }

    // Spring MVC의 HTTP 상태 코드에 맞는 NutriPick 오류 코드를 선택
    private ErrorCode errorCodeFor(HttpStatusCode statusCode) {
        return switch (statusCode.value()) {
            case 400 -> ErrorCode.INVALID_REQUEST;
            case 401 -> ErrorCode.UNAUTHORIZED;
            case 403 -> ErrorCode.FORBIDDEN;
            case 404 -> ErrorCode.NOT_FOUND;
            case 405 -> ErrorCode.METHOD_NOT_ALLOWED;
            case 406 -> ErrorCode.NOT_ACCEPTABLE;
            case 409 -> ErrorCode.DUPLICATE_RESOURCE;
            case 410 -> ErrorCode.EMAIL_VERIFICATION_TOKEN_EXPIRED;
            case 413 -> ErrorCode.PAYLOAD_TOO_LARGE;
            case 415 -> ErrorCode.UNSUPPORTED_MEDIA_TYPE;
            case 422 -> ErrorCode.UNPROCESSABLE_ENTITY;
            case 429 -> ErrorCode.RATE_LIMIT_EXCEEDED;
            case 500 -> ErrorCode.INTERNAL_SERVER_ERROR;
            case 502 -> ErrorCode.PUBLIC_API_ERROR;
            case 503 -> ErrorCode.SERVICE_UNAVAILABLE;
            default -> statusCode.is4xxClientError()
                    ? ErrorCode.INVALID_REQUEST
                    : ErrorCode.INTERNAL_SERVER_ERROR;
        };
    }

    // 요청 검증 예외의 필드·파라미터 정보를 details 형식으로 정리
    private Object detailsFor(Exception exception) {
        if (exception instanceof MethodArgumentNotValidException validationException) {
            List<Map<String, String>> fieldErrors = validationException.getBindingResult()
                    .getFieldErrors()
                    .stream()
                    .map(this::toFieldError)
                    .toList();
            return Map.of("fieldErrors", fieldErrors);
        }

        if (exception instanceof HttpMessageNotReadableException) { // json을 객체로 역직렬화 실패 or 요청 본문이 비어 있을 시
            DatabindException mappingException = findDatabindException(exception); // json 역직렬화 실패 에러 찾음
            if (mappingException == null || mappingException.getPath().isEmpty()) {
                return null;
            }

            String field = mappingException.getPath().stream() // 오류 발생 필드 경로 문자열 생성
                    .map(reference -> {
                        String fieldName = reference.getPropertyName(); // 배열,리스트 인덱스 부분은 필드명이 null
                        String index = reference.getIndex() >= 0 // 일반 객체 필드일 경우 -1, 배열/리스트면 0 이상 반환
                                ? "[" + reference.getIndex() + "]"
                                : "";
                        if (fieldName == null || fieldName.isBlank()) {
                            return index;
                        }
                        return fieldName + index;
                    })
                    .filter(pathPart -> !pathPart.isBlank())
                    .reduce((parent, child) -> child.startsWith("[")
                            ? parent + child
                            : parent + "." + child)
                    .orElse("");

            if (field.isBlank()) {
                return null;
            }

            return Map.of("fieldErrors", List.of(Map.of(
                    "field", field,
                    "message", "요청 값의 형식이 올바르지 않습니다."
            )));
        }

        if (exception instanceof HandlerMethodValidationException validationException) { // 컨트롤러 메서드 입력값, 반환값 검증에 실패한 경우
            if (validationException.isForReturnValue()) {
                return null;
            }

            List<Map<String, String>> fieldErrors =
                    validationException.getParameterValidationResults().stream()
                            .flatMap(result -> {
                                var parameter = result.getMethodParameter(); // 메서드 파라미터 메타데이터(이름, 타입, 어노테이션 등)
                                String parameterName = Objects.requireNonNullElse( // 변수명
                                        parameter.getParameterName(),
                                        "arg" + parameter.getParameterIndex()
                                );

                                return result.getResolvableErrors().stream()
                                        .map(error -> {
                                            String field = error instanceof FieldError fieldError // 객체 내부 특정 필드 오류일 경우
                                                    ? parameterName + "." + fieldError.getField() // 파라미터명.변수명
                                                    : parameterName; // 다른 오류면 그냥 파라미터명 반환

                                            return Map.of(
                                                    "field", field,
                                                    "message", Objects.requireNonNullElse(
                                                            error.getDefaultMessage(),
                                                            "값이 올바르지 않습니다."
                                                    )
                                            );
                                        });
                            })
                            .toList();
            return Map.of("fieldErrors", fieldErrors);
        }

        if (exception instanceof MissingServletRequestParameterException missingParameter) {
            return Map.of("fieldErrors", List.of(Map.of(
                    "field", missingParameter.getParameterName(),
                    "message", "필수 요청 파라미터입니다."
            )));
        }

        if (exception instanceof MethodArgumentTypeMismatchException typeMismatch) {
            return Map.of("fieldErrors", List.of(Map.of(
                    "field", typeMismatch.getName(),
                    "message", "요청 값의 형식이 올바르지 않습니다."
            )));
        }

        return null;
    }

    private DatabindException findDatabindException(Throwable exception) { // 데이터 바인드 오류 찾아서 반환
        Throwable cause = exception;
        while (cause != null) {
            if (cause instanceof DatabindException databindException) {
                return databindException;
            }
            cause = cause.getCause();
        }
        return null;
    }

    private Map<String, String> toFieldError(FieldError fieldError) {
        return Map.of(
                "field", fieldError.getField(),
                "message", Objects.requireNonNullElse(
                        fieldError.getDefaultMessage(), "값이 올바르지 않습니다."
                )
        );
    }

    private Map<String, String> toConstraintViolation(ConstraintViolation<?> violation) {
        return Map.of(
                "field", violation.getPropertyPath().toString(),
                "message", violation.getMessage()
        );
    }

    private ResponseEntity<ErrorResponse> createResponse(ErrorCode errorCode, Object details) {
        return ResponseEntity.status(errorCode.getHttpStatus())
                .body(ErrorResponse.from(errorCode, details));
    }
}
