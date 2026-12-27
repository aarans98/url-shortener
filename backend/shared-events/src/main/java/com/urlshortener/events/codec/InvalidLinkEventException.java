package com.urlshortener.events.codec;

public final class InvalidLinkEventException extends RuntimeException {

    public InvalidLinkEventException(String reason) {
        super(reason);
    }
}
