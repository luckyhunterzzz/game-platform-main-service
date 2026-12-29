package com.gameplatform.mainservice.recognition.service;

import jakarta.validation.constraints.*;
import java.awt.image.BufferedImage;
import java.util.Base64;

/** Original-resolution ink for deferred OCR of the group's representative only. */
public record NicknameMask(@Min(1) @Max(4096) int width, @Min(1) @Max(304) int height,
                           @NotNull @Size(max = 207536) String ink) {
    static boolean isInk(int rgb) {
        return (rgb >> 16 & 255) >= 155 && (rgb >> 8 & 255) >= 95 && (rgb & 255) >= 115;
    }

    static String pack(BufferedImage image) {
        int w = image.getWidth(), count = w * image.getHeight();
        byte[] bits = new byte[(count + 7) / 8];
        for (int i = 0; i < count; i++) {
            if (isInk(image.getRGB(i % w, i / w))) bits[i / 8] |= (byte)(1 << (i % 8));
        }
        return Base64.getEncoder().encodeToString(bits);
    }

    BufferedImage image() {
        byte[] bits = Base64.getDecoder().decode(ink);
        if (bits.length != (width * height + 7) / 8) throw new IllegalArgumentException("Invalid nickname mask");
        var image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        for (int i = 0; i < width * height; i++) {
            if ((bits[i / 8] & (1 << (i % 8))) != 0) image.setRGB(i % width, i / width, 0xffffff);
        }
        return image;
    }
}
