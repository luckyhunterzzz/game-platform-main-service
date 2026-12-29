package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.hero.repository.HeroRepository;
import com.gameplatform.mainservice.hero.repository.ElementRepository;
import com.gameplatform.mainservice.recognition.model.Team;
import com.gameplatform.mainservice.recognition.exception.RecognitionUnavailableException;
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
import java.util.concurrent.Semaphore;

@Service
@Slf4j
@RequiredArgsConstructor
public class DefenseLabService {
    private final HeroRepository heroes;
    private final MinioClient storage;
    private final MediaUrlResolver urls;
    private final ScreenshotReader reader;
    private final RecognitionService ocr;
    private final ElementRepository elements;
    private final Semaphore defenseSlot = new Semaphore(1);
    private final Map<Long,Integer> colors = new HashMap<>();

    public record Progress(int loaded, int skipped, boolean ready) {}
    public record Match(long id, String ru, String en, boolean costume, Integer costumeIndex,
                        String url, double similarity) {}
    public record Slot(int x, int y, int width, int height, List<Match> matches) {}
    public record Defense(String nickname, int x, int y, int width, int height, List<Slot> slots, String signature) {}
    private record Reference(long id, String ru, String en, boolean costume, Integer index,
                             String bucket, String key, List<Variant> variants) {}
    private record Variant(float[] original, float[] tinted, byte[] detail, byte[] alpha) {}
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
            if (cursor==0) {
                colors.clear();
                for (var element : elements.findAll()) {
                    var name=element.getNameJson();
                    if (name!=null) colors.put(element.getId(),background(name.en()+" "+name.ru()));
                }
            }
            var page = heroes.findByIdGreaterThanAndPreviewBucketIsNotNullAndPreviewObjectKeyIsNotNullOrderByIdAsc(
                    cursor, PageRequest.of(0, 25));
            for (var hero : page) {
                String bucket = hero.getPreviewBucket(), key = hero.getPreviewObjectKey();
                try (var stream = storage.getObject(GetObjectArgs.builder().bucket(bucket).object(key).build())) {
                    var variants = descriptors(stream.readNBytes(5 * 1024 * 1024),colors.getOrDefault(hero.getElementId(),0));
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

    private static int background(String label) {
        String s=label.toLowerCase(Locale.ROOT);
        if (s.contains("holy") || s.contains("свят") || s.contains("желт") || s.contains("жёлт")) return 0xffdc32;
        if (s.contains("ice") || s.contains("лед") || s.contains("лёд")) return 0x54bced;
        if (s.contains("fire") || s.contains("огонь")) return 0xe43937;
        if (s.contains("nature") || s.contains("природ")) return 0x6ccd38;
        if (s.contains("dark") || s.contains("тьм") || s.contains("тём")) return 0x963cbe;
        return 0;
    }

    private static List<Variant> descriptors(byte[] bytes, int color) {
        MatOfByte source = new MatOfByte(bytes);
        Mat image = null, rgba=null, alpha=new Mat(), tinted=new Mat();
        try {
            image = Imgcodecs.imdecode(source, Imgcodecs.IMREAD_COLOR);
            if (image.empty()) throw new IllegalArgumentException("Invalid preview");
            int w = image.cols(), h = image.rows();
            rgba=Imgcodecs.imdecode(source,Imgcodecs.IMREAD_UNCHANGED);
            if (rgba.type()==CvType.CV_8UC4 && rgba.cols()==w && rgba.rows()==h) {
                Core.extractChannel(rgba,alpha,3);
                if (color!=0 && Core.minMaxLoc(alpha).minVal<255) {
                    tinted.create(h,w,CvType.CV_8UC3);
                    byte[] row=new byte[w*3], opacity=new byte[w];
                    for(int y=0;y<h;y++) {
                        image.get(y,0,row);
                        alpha.get(y,0,opacity);
                        double light=.55+.45*y/Math.max(1,h-1);
                        for(int i=0;i<row.length;i++) {
                            int a=opacity[i/3]&255;
                            double bg=((color >> (8*(i%3)))&255)*light;
                            row[i]=(byte)Math.round(((row[i]&255)*a+bg*(255-a))/255);
                        }
                        tinted.put(y,0,row);
                    }
                }
            }
            var variants = new ArrayList<Variant>();
            for (double zoom : new double[]{1, .9, .8}) {
                int width = Math.max(1,(int)(w*zoom)), height = Math.max(1,(int)(h*zoom));
                var box=new Rect((w-width)/2,(h-height)/2,width,height);
                variants.add(new Variant(describe(image,box),tinted.empty()?null:describe(tinted,box),
                        sample(tinted.empty()?image:tinted,box,24,30),alpha.empty()?null:sample(alpha,box,24,30)));
            }
            return variants;
        } finally {
            source.release();
            if(rgba!=null) rgba.release();
            alpha.release();
            tinted.release();
            if (image != null) image.release();
        }
    }

    private static byte[] sample(Mat image,Rect box,int width,int height) {
        Mat region = image.submat(box), small = new Mat();
        try {
            Imgproc.resize(region, small, new Size(width,height), 0, 0, Imgproc.INTER_AREA);
            byte[] pixels = new byte[width*height*image.channels()];
            small.get(0,0,pixels);
            return pixels;
        } finally { region.release(); small.release(); }
    }

    private static float[] describe(Mat image, Rect box) {
            byte[] pixels=sample(image,box,16,20);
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
    }

    private static double dot(float[] a,float[] b) {
        double score=0;
        for(int i=0;i<a.length;i++) score+=a[i]*b[i];
        return score;
    }

    private static double coarse(float[] query, Variant v) {
        double original=dot(query,v.original());
        return v.tinted()==null?original:Math.max(original,dot(query,v.tinted()));
    }

    // Compare opaque pixels and signed horizontal/vertical edges on the shortlist only.
    private static double refine(byte[] query,Variant v,double base) {
        byte[] ref=v.detail(), mask=v.alpha();
        double sumX=0,sumY=0,xx=0,yy=0,xy=0,dx=0,dy=0,dxy=0;
        int n=0;
        for(int p=0;p<24*30;p++) {
            if(mask!=null && (mask[p]&255)<192) continue;
            for(int i=p*3;i<p*3+3;i++) {
                int x=query[i]&255,y=ref[i]&255;
                n++; sumX+=x; sumY+=y; xx+=x*x; yy+=y*y; xy+=x*y;
                for(int step=1;step<=24;step*=24) {
                    if((step==1 && p%24==0) || p<step || (mask!=null && (mask[p-step]&255)<192)) continue;
                    int a=x-(query[i-3*step]&255),b=y-(ref[i-3*step]&255);
                    dx+=a*a; dy+=b*b; dxy+=a*b;
                }
            }
        }
        if(n<360 || dx==0 || dy==0) return base;
        double norm=Math.sqrt(Math.max(1,(xx-sumX*sumX/n)*(yy-sumY*sumY/n)));
        double portrait=(xy-sumX*sumY/n)/norm;
        return .72*base+.20*portrait+.08*dxy/Math.sqrt(dx*dy);
    }

    private List<Match> rank(Mat image, Rect box, List<Reference> refs) {
        float[] query=describe(image,box);
        byte[] detail=sample(image,box,24,30);
        var top = new PriorityQueue<Ranking>(Comparator.comparingDouble(Ranking::score));
        for (var ref : refs) {
            double best = -1;
            for (var candidate : ref.variants()) best=Math.max(best,coarse(query,candidate));
            if (top.size() == 24 && top.element().score() >= best) continue;
            top.add(new Ranking(ref,best));
            if (top.size()>24) top.remove();
        }
        return top.stream().map(item -> {
            double best=-1;
            for(var v:item.hero().variants()) best=Math.max(best,refine(detail,v,coarse(query,v)));
            return new Ranking(item.hero(),best);
        }).sorted(Comparator.comparingDouble(Ranking::score).reversed()).limit(3).map(item -> {
            var ref = item.hero();
            return new Match(ref.id(), ref.ru(), ref.en(), ref.costume(), ref.index(),
                    urls.resolveUrl(ref.bucket(),ref.key()), Math.round(item.score()*1000)/1000.0);
        }).toList();
    }

    public List<Defense> scan(MultipartFile file) {
        return scan(file, Team.BLUE, null);
    }

    public List<Defense> scan(MultipartFile file, Team team, Set<Long> allowed) {
        if (!defenseSlot.tryAcquire()) throw new RecognitionUnavailableException.Busy();
        try {
            return scanLocked(file, team, allowed);
        } finally {
            defenseSlot.release();
        }
    }

    private List<Defense> scanLocked(MultipartFile file, Team team, Set<Long> allowed) {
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
                    slots.add(new Slot(x,y,w,h,rank(image,new Rect(x,y,w,h),refs)));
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
