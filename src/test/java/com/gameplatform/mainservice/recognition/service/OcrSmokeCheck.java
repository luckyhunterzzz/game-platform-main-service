package com.gameplatform.mainservice.recognition.service;

import java.awt.image.BufferedImage;

// Run in the final Docker image with its native libraries, models and service user.
public class OcrSmokeCheck {
    public static void main(String[] args) {
        var service = new RecognitionService(new ScreenshotReader(), System.getenv("TESSDATA_PREFIX"));
        // A blank image exercises the native OCR call without fonts or user screenshots.
        service.recognize(new BufferedImage(320, 128, BufferedImage.TYPE_INT_RGB), new PositionedTesseract());
    }
}
