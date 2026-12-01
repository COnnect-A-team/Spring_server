package com.c0nnect.nutripick.global.error;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public class CustomException extends RuntimeException {
    private final ErrorCode errorCode;
    private final Object details;

    public CustomException(ErrorCode errorCode) {
        this(errorCode, null);
    }

    public CustomException(ErrorCode errorCode, Object details) {
        super(Objects.requireNonNull(errorCode, "errorCode must not be null").getMessage());
        this.errorCode = errorCode;
        this.details = details;
    }

    public static CustomException forField(ErrorCode errorCode, String field, String message) {
        return new CustomException(errorCode, Map.of("fieldErrors", List.of(Map.of(
                "field", field,
                "message", message
        ))));
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }

    public Object getDetails() {
        return details;
    }
}
