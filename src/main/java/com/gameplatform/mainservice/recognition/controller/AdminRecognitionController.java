package com.gameplatform.mainservice.recognition.controller;

import com.gameplatform.mainservice.exception.model.ErrorResponse;
import com.gameplatform.mainservice.recognition.dto.response.ScanResponse;
import com.gameplatform.mainservice.recognition.exception.RecognitionUnavailableException;
import com.gameplatform.mainservice.recognition.service.RecognitionService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.multipart.MultipartHttpServletRequest;

import java.time.OffsetDateTime;

@Slf4j
@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/admin/recognition")
public class AdminRecognitionController {
    private final RecognitionService recognitionService;

    @PostMapping(value = "/scan", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ScanResponse scan(@RequestPart(value = "file", required = false) MultipartFile file,
                             MultipartHttpServletRequest request) {
        if (file == null || request.getFileMap().size() != 1 || request.getFiles("file").size() != 1) {
            throw new IllegalArgumentException("Upload exactly one screenshot in the file field");
        }
        return recognitionService.scan(file);
    }

    @ExceptionHandler(RecognitionUnavailableException.class)
    @ResponseStatus(HttpStatus.SERVICE_UNAVAILABLE)
    public ErrorResponse handleUnavailable(RecognitionUnavailableException ex, HttpServletRequest request) {
        log.warn("OCR unavailable: {}", ex.getMessage(), ex.getCause());
        HttpStatus status = HttpStatus.SERVICE_UNAVAILABLE;
        return new ErrorResponse(OffsetDateTime.now(), status.value(), status.getReasonPhrase(),
                ex.getMessage(), request.getRequestURI());
    }
}
