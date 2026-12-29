package com.gameplatform.mainservice.recognition.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

import static org.assertj.core.api.Assertions.assertThat;

class RecognitionServiceTest {
    @Test
    void deferredMaskPreservesOcrPixelsAcrossRowsAndPartialBytes() {
        var image = new BufferedImage(13, 3, BufferedImage.TYPE_INT_RGB);
        image.setRGB(7, 0, 0x9b5f73);
        image.setRGB(8, 0, 0x9a5f73);
        image.setRGB(12, 2, 0xffffff);
        var decoded = new NicknameMask(13, 3, NicknameMask.pack(image)).image();
        for (int i = 0; i < 39; i++) {
            assertThat(decoded.getRGB(i % 13, i / 13) & 0xffffff)
                    .isEqualTo(i == 7 || i == 38 ? 0xffffff : 0);
        }
    }

    @ParameterizedTest
    @ValueSource(ints = {BufferedImage.TYPE_3BYTE_BGR, BufferedImage.TYPE_4BYTE_ABGR, BufferedImage.TYPE_INT_RGB})
    void packsRgbRowsWithoutPadding(int type) {
        var image = new BufferedImage(3, 2, type);
        image.setRGB(0, 0, 3, 2, new int[]{
                0xffff0000, 0xff00ff00, 0xff0000ff,
                0xff000000, 0xffffffff, 0xff123456
        }, 0, 3);

        ByteBuffer pixels = RecognitionService.rgbPixels(image);

        assertThat(pixels.isDirect()).isTrue();
        assertThat(pixels).isEqualTo(ByteBuffer.wrap(new byte[]{
                -1, 0, 0, 0, -1, 0, 0, 0, -1,
                0, 0, 0, -1, -1, -1, 0x12, 0x34, 0x56
        }));
    }
}
