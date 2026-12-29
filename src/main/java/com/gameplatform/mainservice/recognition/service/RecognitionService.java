package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.recognition.dto.response.ScanResponse;
import com.gameplatform.mainservice.recognition.exception.RecognitionUnavailableException;
import net.sourceforge.tess4j.ITessAPI.TessPageSegMode;
import net.sourceforge.tess4j.TesseractException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;

@Service
public class RecognitionService {
    private static final List<String> LANGUAGES = List.of("eng", "rus", "jpn");

    private final Semaphore scanSlot = new Semaphore(1);
    private final ScreenshotReader reader;
    private final Path tessdata;

    public RecognitionService(ScreenshotReader reader, @Value("${app.recognition.tessdata-path}") String tessdata) {
        this.reader = reader;
        this.tessdata = Path.of(tessdata).toAbsolutePath();
    }

    public VisualTable.Page visual(MultipartFile file, VisualTable.Area area, List<String> gallery,
                                   java.util.Map<String,String> known, boolean samples) {
        if (!scanSlot.tryAcquire()) throw new RecognitionUnavailableException("Scanner busy");
        try {
            return new VisualTable(gallery, known, this::nickname, samples).read(reader.read(file), area, new ScoreReader(tessdata));
        } catch (LinkageError failure) {
            throw new RecognitionUnavailableException("OpenCV unavailable", failure);
        } finally {
            scanSlot.release();
        }
    }

    public List<String> nicknames(List<NicknameMask> masks) {
        if (!scanSlot.tryAcquire()) throw new RecognitionUnavailableException("Scanner busy");
        try {
            return masks.stream().map(NicknameMask::image).map(this::nickname).toList();
        } catch (LinkageError failure) {
            throw new RecognitionUnavailableException("OCR unavailable", failure);
        } finally {
            scanSlot.release();
        }
    }

    String nickname(BufferedImage image) {
        var engine = new net.sourceforge.tess4j.Tesseract();
        int width = image.getWidth(), height = image.getHeight();
        var padded = new BufferedImage(width+20,height+20,BufferedImage.TYPE_INT_RGB);
        var graphics = padded.createGraphics();
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0,0,width+20,height+20);
            for (int y=0;y<height;y++) for (int x=0;x<width;x++) {
                int rgb = image.getRGB(x,y);
                if (NicknameMask.isInk(rgb)) padded.setRGB(x+10,y+10,0);
            }
        } finally { graphics.dispose(); }
        engine.setDatapath(tessdata.toString());
        engine.setLanguage(String.join("+", LANGUAGES));
        engine.setPageSegMode(TessPageSegMode.PSM_SINGLE_LINE);
        try {
            return engine.doOCR(width+20, height+20, rgbPixels(padded), 24, null, List.of())
                    .strip().replaceAll("\\s+", " ");
        } catch (TesseractException | RuntimeException | LinkageError failure) {
            return "";
        }
    }

    public ScanResponse scan(MultipartFile file) {
        if (!scanSlot.tryAcquire()) {
            throw new RecognitionUnavailableException("Another scan is running. Please try again later.");
        }
        try {
            long start = System.nanoTime();
            BufferedImage image = reader.read(file);
            var engine = new PositionedTesseract();
            String text = recognize(image, engine);
            var rows = AttackTable.from(engine.words(), image, new ScoreReader(tessdata));
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            return new ScanResponse(file.getOriginalFilename(), image.getWidth(), image.getHeight(),
                    file.getSize(), "TESSERACT", LANGUAGES, elapsed, text, rows);
        } finally {
            scanSlot.release();
        }
    }

    String recognize(BufferedImage image, PositionedTesseract engine) {
        for (String language : LANGUAGES) {
            Path model = tessdata.resolve(language + ".traineddata");
            if (!Files.isRegularFile(model) || !Files.isReadable(model)) {
                throw new RecognitionUnavailableException("Missing OCR model: " + language);
            }
        }
        try {
            engine.setDatapath(tessdata.toString());
            engine.setLanguage(String.join("+", LANGUAGES));
            engine.setPageSegMode(TessPageSegMode.PSM_AUTO);
            // BufferedImage overload loads Lept4J separately. Let Tesseract use its own linked Leptonica.
            return engine.doOCR(image.getWidth(), image.getHeight(), rgbPixels(image), 24, null, List.of());
        } catch (TesseractException | LinkageError | RuntimeException ex) {
            throw new RecognitionUnavailableException("Tesseract could not scan the screenshot", ex);
        }
    }

    static ByteBuffer rgbPixels(BufferedImage image) {
        int width = image.getWidth();
        int height = image.getHeight();
        ByteBuffer pixels = ByteBuffer.allocateDirect(width * height * 3);
        int[] row = new int[width];
        for (int y = 0; y < height; y++) {
            image.getRGB(0, y, width, 1, row, 0, width);
            for (int argb : row) {
                pixels.put((byte) (argb >> 16));
                pixels.put((byte) (argb >> 8));
                pixels.put((byte) argb);
            }
        }
        return pixels.flip();
    }
}
