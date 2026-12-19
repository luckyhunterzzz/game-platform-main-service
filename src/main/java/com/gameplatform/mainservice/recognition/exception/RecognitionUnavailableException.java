package com.gameplatform.mainservice.recognition.exception;

public class RecognitionUnavailableException extends RuntimeException {
    public RecognitionUnavailableException(String message) {
        super(message);
    }

    public RecognitionUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
