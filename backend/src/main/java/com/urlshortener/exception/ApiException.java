package com.urlshortener.exception;

public final class ApiException extends RuntimeException {

    private final int status;
    private final String code;
    private final String entity;
    private final String reason;

    public ApiException(int status, String code, String entity, String reason) {
        super(reason);
        this.status = status;
        this.code = code;
        this.entity = entity;
        this.reason = reason;
    }

    public ApiException(int status, String code, String entity, String reason, Throwable cause) {
        super(reason, cause);
        this.status = status;
        this.code = code;
        this.entity = entity;
        this.reason = reason;
    }

    public int status() {
        return status;
    }

    public String code() {
        return code;
    }

    public String entity() {
        return entity;
    }

    public String reason() {
        return reason;
    }
}
