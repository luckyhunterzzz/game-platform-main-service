package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.publication.resolver.MediaUrlResolver;
import io.minio.GetObjectArgs;
import io.minio.MinioClient;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import nu.pattern.OpenCV;
import org.opencv.core.*;
import org.opencv.imgcodecs.Imgcodecs;
import org.opencv.imgproc.Imgproc;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.awt.image.BufferedImage;
import java.util.*;

@Service
@Slf4j
@RequiredArgsConstructor
public class DefenseLabService {
    private final HeroRepository heroes;
    private final MinioClient storage;
    private final MediaUrlResolver urls;
    private final ScreenshotReader reader;
    private final RecognitionService ocr;

    public record Progress(int loaded, int skipped, boolean ready) {}
    public record Match(long id, String ru, String en, boolean costume, Integer costumeIndex,
                        String url, double similarity) {}
    public record Slot(int x, int y, int width, int height, List<Match> matches) {}
    public record Defense(String nickname, int x, int y, int width, int height, List<Slot> slots, String signature) {}
    private record Reference(long id, String ru, String en, boolean costume, Integer index,
                             String bucket, String key, List<float[]> variants) {}
    private record Ranking(Reference hero, double score) {}

    private final List<Reference> catalog = new ArrayList<>();
    private long cursor;
    private int skipped;
    private boolean ready;

    // Bounded requests allow the admin to pause and resume without a background worker.
    public synchronized Progress prepare(boolean reset) {
        OpenCV.loadLocally();
        if (reset) {
            cursor = 0;
            skipped = 0;
            catalog.clear();
            ready = false;
        }
        if (!ready) {
            var page = heroes.findByIdGreaterThanAndPreviewBucketIsNotNullAndPreviewObjectKeyIsNotNullOrderByIdAsc(
                    cursor, PageRequest.of(0, 25));
            for (var hero : page) {
                String bucket = hero.getPreviewBucket(), key = hero.getPreviewObjectKey();
                try (var stream = storage.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())) {
                    var variants = descriptors(stream.readNBytes(5 * 1024 * 1024));
                    var name = hero.getNameJson();
                    catalog.add(new Reference(hero.getId(), name == null ? null : name.ru(),
                            name == null ? null : name.en(), hero.isCostume(), hero.getCostumeIndex(),
                            bucket, key, variants));
                } catch (Exception ex) {
                    skipped++;
                    log.warn("Cannot index hero {}: {}", hero.getId(), ex.getMessage());
                }
                cursor = hero.getId();
            }
            ready = page.size() < 25;
        }
        return new Progress(catalog.size(), skipped, ready);
    }

    private static List<float[]> descriptors(byte[] bytes) {
        MatOfByte source = new MatOfByte(bytes);
        Mat image = null;
        try {
            image = Imgcodecs.imdecode(source, Imgcodecs.IMREAD_COLOR);
            if (image.empty()) throw new IllegalArgumentException("Invalid preview");
            int w = image.cols(), h = image.rows();
            var variants = new ArrayList<float[]>();
            for (double zoom : new double[]{1, .9, .8}) {
                int width = Math.max(1,(int)(w*zoom)), height = Math.max(1,(int)(h*zoom));
                variants.add(describe(image, new Rect((w-width)/2,(h-height)/2,width,height)));
            }
            return variants;
        } finally {
            source.release();
            if (image != null) image.release();
        }
    }

    // Normalized cross-correlation on spatial BGR samples, independent of global brightness.
    private static float[] describe(Mat image, Rect box) {
        Mat region = image.submat(box), small = new Mat();
        try {
            Imgproc.resize(region, small, new Size(16, 20), 0, 0, Imgproc.INTER_AREA);
            byte[] pixels = new byte[16*20*3];
            small.get(0,0,pixels);
            float[] values = new float[pixels.length];
            float mean = 0;
            for (byte pixel : pixels) mean += pixel & 255;
            mean /= pixels.length;
            double norm = 0;
            for (int i=0; i<pixels.length; i++) {
                values[i] = (pixels[i]&255) - mean;
                norm += values[i]*values[i];
            }
            double scale = 1 / Math.sqrt(Math.max(1,norm));
            for (int i=0; i<values.length; i++) values[i] *= (float)scale;
            return values;
        } finally { region.release(); small.release(); }
    }

    private List<Match> rank(float[] query, List<Reference> refs) {
        var top = new PriorityQueue<Ranking>(Comparator.comparingDouble(Ranking::score));
        for (var ref : refs) {
            double best = -1;
            for (float[] candidate : ref.variants()) {
                double score = 0;
                for (int i=0; i<query.length; i++) score += query[i]*candidate[i];
                best = Math.max(best,score);
            }
            if (top.size() == 3 && top.element().score() >= best) continue;
            top.add(new Ranking(ref,best));
            if (top.size()>3) top.remove();
        }
        return top.stream().sorted(Comparator.comparingDouble(Ranking::score).reversed()).map(item -> {
            var ref = item.hero();
            return new Match(ref.id(), ref.ru(), ref.en(), ref.costume(), ref.index(),
                    urls.resolveUrl(ref.bucket(),ref.key()), Math.round(item.score()*1000)/1000.0);
        }).toList();
    }

    public List<Defense> scan(MultipartFile file) {
        return scan(file, Team.BLUE, null);
    }

    public List<Defense> scan(MultipartFile file, Team team, Set<Long> allowed) {
        List<Reference> refs;
        synchronized (this) {
            if (!ready || catalog.isEmpty()) throw new IllegalArgumentException("Prepare hero previews first");
            refs = catalog.stream().filter(r -> allowed == null || allowed.contains(r.id())).toList();
        }
        BufferedImage screenshot = reader.read(file);
        int width = screenshot.getWidth(), height = screenshot.getHeight();
        Mat image = new Mat(height,width,CvType.CV_8UC3);
        try {
            byte[] row = new byte[width*3];
            for (int y=0;y<height;y++) {
                for (int x=0;x<width;x++) {
                    int color = screenshot.getRGB(x,y);
                    for (int c=0;c<3;c++) row[3*x+c] = (byte)(color >> (8*c));
                }
                image.put(y,0,row);
            }
            var results = new ArrayList<Defense>();
            for (var bar : headers(image, team)) {
                int y = bar.y + (int)Math.round(bar.width*.237);
                int h = (int)Math.round(bar.width*.238);
                if (y+h>height) continue;
                var slots = new ArrayList<Slot>();
                for (int i=0;i<5;i++) {
                    int x = bar.x + (int)Math.round(bar.width*i/5.0) + 2;
                    int w = bar.width/5 - 4;
                    slots.add(new Slot(x,y,w,h,rank(describe(image,new Rect(x,y,w,h)),refs)));
                }
                int pad = bar.width/10;
                var label = screenshot.getSubimage(bar.x+pad,bar.y,bar.width-pad,bar.height);
                results.add(new Defense(ocr.nickname(label), bar.x,bar.y,bar.width,bar.height,slots,signature(label)));
            }
            return results;
        } finally { image.release(); }
    }

    private static String signature(BufferedImage label) {
        byte[] bits = new byte[96];
        for (int i=0; i<768; i++) {
            int rgb = label.getRGB((i%64)*label.getWidth()/64,(i/64)*label.getHeight()/12);
            if ((rgb & 255)>185 && (rgb>>8 & 255)>185 && (rgb>>16 & 255)>185)
                bits[i/8] |= (byte)(1 << (i%8));
        }
        return Base64.getEncoder().encodeToString(bits);
    }

    private static List<Rect> headers(Mat image, Team team) {
        Mat mask = new Mat(), labels = new Mat(), stats = new Mat(), centers = new Mat();
        try {
            if (team == Team.BLUE) Core.inRange(image,new Scalar(175,85,20),new Scalar(255,175,115),mask);
            else Core.inRange(image,new Scalar(5,0,85),new Scalar(105,65,215),mask);
            int count = Imgproc.connectedComponentsWithStats(mask,labels,stats,centers);
            var bars = new ArrayList<Rect>();
            for (int i=1;i<count;i++) {
                int[] s = new int[5];
                stats.get(i,0,s);
                int w = s[2], h = s[3];
                if (w < Math.max(60,image.cols()/14) || h < w*.14 || h > w*.25 ||
                        s[4] < w*h*.35 || s[0]==0 || s[0]+w>=image.cols()) continue;
                bars.add(new Rect(s[0],s[1],w,h));
            }
            bars.sort(Comparator.comparingInt((Rect bar) -> bar.y).thenComparingInt(bar -> bar.x));
            return bars.stream().limit(40).toList();
        } finally { mask.release(); labels.release(); stats.release(); centers.release(); }
    }
}
