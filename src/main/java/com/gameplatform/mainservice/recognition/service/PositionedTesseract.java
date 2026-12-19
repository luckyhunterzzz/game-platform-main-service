package com.gameplatform.mainservice.recognition.service;

import net.sourceforge.tess4j.Tesseract;

import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static net.sourceforge.tess4j.ITessAPI.TessPageIteratorLevel.RIL_WORD;

final class PositionedTesseract extends Tesseract {
    private final List<Word> words = new ArrayList<>();

    record Word(String text, float confidence, int left, int top, int right, int bottom) {
        int x() { return (left + right) / 2; }
        int y() { return (top + bottom) / 2; }
        int height() { return bottom - top; }
    }

    List<Word> words() {
        return words;
    }

    // Tess4J disposes the native handle when doOCR returns. Read positions before that happens.
    @Override
    protected String getOCRText(String filename, int page) {
        String rawText = super.getOCRText(filename, page);
        if (rawText.isBlank()) return rawText;

        var api = getAPI();
        var iterator = api.TessBaseAPIGetIterator(getHandle());
        if (iterator == null) return rawText;
        try {
            var layout = api.TessResultIteratorGetPageIterator(iterator);
            var left = IntBuffer.allocate(1);
            var top = IntBuffer.allocate(1);
            var right = IntBuffer.allocate(1);
            var bottom = IntBuffer.allocate(1);
            do {
                if (api.TessPageIteratorBoundingBox(layout, RIL_WORD, left, top, right, bottom) == 0) continue;
                var pointer = api.TessResultIteratorGetUTF8Text(iterator, RIL_WORD);
                if (pointer == null) continue;
                try {
                    String text = pointer.getString(0, StandardCharsets.UTF_8.name()).strip();
                    if (!text.isEmpty() && right.get(0) > left.get(0) && bottom.get(0) > top.get(0)) {
                        words.add(new Word(text, api.TessResultIteratorConfidence(iterator, RIL_WORD),
                                left.get(0), top.get(0), right.get(0), bottom.get(0)));
                    }
                } finally {
                    api.TessDeleteText(pointer);
                }
            } while (api.TessResultIteratorNext(iterator, RIL_WORD) != 0);
        } finally {
            api.TessResultIteratorDelete(iterator);
        }
        return rawText;
    }
}
