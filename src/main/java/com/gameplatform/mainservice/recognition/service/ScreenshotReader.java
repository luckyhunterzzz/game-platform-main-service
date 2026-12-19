package com.gameplatform.mainservice.recognition.service;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;

@Component
public class ScreenshotReader {
    private static final long MAX_PIXELS = 12_000_000;
    private static final int MAX_SIDE = 8192;

    public BufferedImage read(MultipartFile file) {
        if (file.isEmpty()) {
            throw new IllegalArgumentException("Screenshot must not be empty");
        }
        String type = file.getContentType();
        if (!MediaType.IMAGE_PNG_VALUE.equals(type) && !MediaType.IMAGE_JPEG_VALUE.equals(type)) {
            throw new IllegalArgumentException("Only PNG and JPEG screenshots are supported");
        }

        try (InputStream input = file.getInputStream();
             var stream = new MemoryCacheImageInputStream(input)) {
            Iterator<ImageReader> readers = ImageIO.getImageReaders(stream);
            if (!readers.hasNext()) {
                throw new IllegalArgumentException("Invalid screenshot");
            }
            ImageReader reader = readers.next();
            try {
                String expected = MediaType.IMAGE_PNG_VALUE.equals(type) ? "PNG" : "JPEG";
                if (!expected.equalsIgnoreCase(reader.getFormatName())) {
                    throw new IllegalArgumentException("Screenshot format does not match the content type");
                }
                reader.setInput(stream, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if (width > MAX_SIDE || height > MAX_SIDE || (long) width * height > MAX_PIXELS) {
                    throw new IllegalArgumentException("Screenshot exceeds 12 megapixels or 8192 pixels per side");
                }
                return reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new IllegalArgumentException("Cannot decode screenshot", ex);
        }
    }
}
