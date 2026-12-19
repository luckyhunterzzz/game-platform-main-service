package com.gameplatform.mainservice.recognition.dto.response;

import java.util.List;

public record ScanResponse(
        String fileName,
        int width,
        int height,
        long fileSizeBytes,
        String engine,
        List<String> languages,
        long processingTimeMs,
        String rawText,
        List<AttackRow> rows
) {}
