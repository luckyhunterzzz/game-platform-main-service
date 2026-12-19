package com.gameplatform.mainservice.recognition.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.mock.web.MockMultipartFile;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ScreenshotReaderTest {
    private final ScreenshotReader reader = new ScreenshotReader();

    @ParameterizedTest
    @ValueSource(strings = {"png", "jpeg"})
    void readsOriginalDimensions(String format) throws IOException {
        var image = reader.read(screenshot(format, 100, 250));
        assertThat(image.getWidth()).isEqualTo(100);
        assertThat(image.getHeight()).isEqualTo(250);
    }

    @Test
    void rejectsInvalidContent() throws IOException {
        byte[] png = screenshot("png", 16, 16).getBytes();
        for (var file : new MockMultipartFile[]{
                new MockMultipartFile("file", "empty.png", "image/png", new byte[0]),
                new MockMultipartFile("file", "fake.png", "image/png", new byte[]{1, 2}),
                new MockMultipartFile("file", "wrong.jpg", "image/jpeg", png),
                new MockMultipartFile("file", "other.gif", "image/gif", png)
        }) {
            assertThatThrownBy(() -> reader.read(file)).isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void rejectsOversizedDimensions() throws IOException {
        var file = screenshot("png", 8193, 10);
        assertThatThrownBy(() -> reader.read(file)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void missingModelsDoNotBlockFurtherScans(@TempDir Path empty) throws IOException {
        var service = new RecognitionService(reader, empty.toString());
        var file = screenshot("png", 16, 16);
        for (int i = 0; i < 2; i++) {
            assertThatThrownBy(() -> service.scan(file)).hasMessage("Missing OCR model: eng");
        }
    }

    private MockMultipartFile screenshot(String format, int width, int height) throws IOException {
        var output = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB), format, output);
        return new MockMultipartFile("file", "test." + format, "image/" + format, output.toByteArray());
    }
}
