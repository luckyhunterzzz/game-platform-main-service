package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.recognition.service.PositionedTesseract.Word;

import java.awt.image.BufferedImage;
import java.util.Base64;
import java.util.List;

record TextPixels(Team team, String pattern) {
    private static final int WIDTH = 64;
    private static final int HEIGHT = 12;

    static TextPixels read(BufferedImage image, List<Word> words) {
        if (words.isEmpty()) return new TextPixels(null, null);
        int left = image.getWidth(), top = image.getHeight(), right = 0, bottom = 0;
        for (Word word : words) {
            left = Math.min(left, word.left());
            top = Math.min(top, word.top());
            right = Math.max(right, word.right());
            bottom = Math.max(bottom, word.bottom());
        }
        int blue = 0, red = 0;
        for (int y = top; y < bottom; y++) {
            for (int x = left; x < right; x++) {
                int ink = ink(image.getRGB(x, y));
                if (ink > 0) blue++;
                if (ink < 0) red++;
            }
        }
        if (Math.max(blue, red) < 10 || Math.max(blue, red) < 2 * Math.min(blue, red)) {
            return new TextPixels(null, null);
        }
        Team team = blue > red ? Team.BLUE : Team.RED;
        // Keep only a small monochrome signature, never the screenshot.
        byte[] bits = new byte[WIDTH * HEIGHT / 8];
        for (int row = 0; row < HEIGHT; row++) {
            int y = top + (2 * row + 1) * (bottom - top) / (2 * HEIGHT);
            for (int col = 0; col < WIDTH; col++) {
                int x = left + (2 * col + 1) * (right - left) / (2 * WIDTH);
                if (ink(image.getRGB(x, y)) != 0) bits[row * WIDTH / 8 + col / 8] |= (byte) (1 << (col % 8));
            }
        }
        return new TextPixels(team, Base64.getEncoder().encodeToString(bits));
    }

    private static int ink(int rgb) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        if (r < 145 || g < 92 || b < 110) return 0;
        if (b - r >= 15 && g > r) return 1;
        if (r - b >= 35 && r > g) return -1;
        return 0;
    }
}
