package com.gameplatform.mainservice.recognition.service;

import net.sourceforge.tess4j.ITessAPI.TessPageSegMode;
import net.sourceforge.tess4j.Tesseract;
import net.sourceforge.tess4j.TesseractException;

import java.awt.image.BufferedImage;
import java.nio.file.Path;

/** Retry ambiguous center cells without exposing names to the numeric recognizer. */
final class ScoreReader {
    private final Path models;
    private int remaining = 24;

    ScoreReader(Path models) {
        this.models = models;
    }

    Integer read(BufferedImage source, int x, int y, int height) {
        if (height < 5 || height > 240 || remaining-- <= 0) return null;
        int left = Math.max(0, x - height);
        int top = Math.max(0, y - height * 2 / 3);
        int width = Math.min(source.getWidth(), x + height) - left;
        int rows = Math.min(source.getHeight(), y + height * 2 / 3) - top;
        if (width <= 0 || rows <= 0) return null;
        var cell = new BufferedImage(width * 3 + 32, rows * 3 + 32, BufferedImage.TYPE_INT_RGB);
        var g = cell.createGraphics();
        try {
            g.setColor(java.awt.Color.WHITE);
            g.fillRect(0, 0, cell.getWidth(), cell.getHeight());
            g.setColor(java.awt.Color.BLACK);
            for (int j = 0; j < rows; j++) {
                for (int i = 0; i < width; i++) {
                    int pixel = source.getRGB(left + i, top + j);
                    if ((pixel >> 16 & 255) >= 145 && (pixel >> 8 & 255) >= 92 && (pixel & 255) >= 110) {
                        g.fillRect(16 + i * 3, 16 + j * 3, 3, 3);
                    }
                }
            }
        } finally {
            g.dispose();
        }
        try {
            var engine = new Tesseract();
            engine.setDatapath(models.toString());
            engine.setLanguage("eng");
            engine.setPageSegMode(TessPageSegMode.PSM_SINGLE_WORD);
            engine.setVariable("tessedit_char_whitelist", "0123456789");
            String text = engine.doOCR(cell.getWidth(), cell.getHeight(), RecognitionService.rgbPixels(cell), 24, null, null).strip();
            if (text.matches("[0-9]{1,2}")) return Integer.valueOf(text);
        } catch (TesseractException | RuntimeException | LinkageError ignored) {
            remaining = 0;
        }
        return null;
    }
}
