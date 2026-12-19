package com.gameplatform.mainservice.recognition.service;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;

import static org.assertj.core.api.Assertions.assertThat;

class RecognitionServiceTest {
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
