package com.gameplatform.mainservice.recognition.service;

import com.gameplatform.mainservice.recognition.model.Team;
import nu.pattern.OpenCV;
import org.opencv.core.*;
import org.opencv.imgproc.Imgproc;
import java.awt.image.BufferedImage;
import java.util.*;
import java.util.function.Function;

/** One page at a time. The caller owns the temporary roster, never the source pixels. */
public final class VisualTable {
    public record Area(double x, double y, double width, double height, Double scoreLeft, Double scoreRight) {
        public Area(double x, double y, double width, double height) { this(x,y,width,height,null,null); }
    }
    public record Player(Team team, String signature, String name, int x, int y, int width, int height,
                         Integer similar, String fingerprint, String ink) {}
    public record Hit(int left, Integer score, int right, boolean uncertain, int y, int height, boolean partial) {}
    public record Fragment(int y, int height) {}
    public record Page(List<Player> added, List<Hit> rows, List<Fragment> fragments) {}
    private record Template(int digit, double ratio, byte[] pixels) {}
    private record Band(int from, int to) {}
    private static final List<Template> DIGITS = new ArrayList<>();
    static {
        OpenCV.loadLocally();
        try (var scanner = new Scanner(Objects.requireNonNull(VisualTable.class.getResourceAsStream("/recognition/digits.txt")))) {
            scanner.useLocale(Locale.ROOT);
            while (scanner.hasNext()) DIGITS.add(new Template(scanner.nextInt(), scanner.nextDouble(), Base64.getDecoder().decode(scanner.next())));
        }
    }

    private final List<String> roster;
    private final Map<String,String> known;
    private final List<Player> added = new ArrayList<>();
    private final Function<BufferedImage,String> recognize;
    private final boolean samples;

    VisualTable(List<String> previous, Map<String,String> known, Function<BufferedImage,String> recognize, boolean samples) {
        this.samples = samples;
        this.roster = new ArrayList<>(previous);
        this.known = known;
        this.recognize = recognize;
    }

    private static List<Band> bands(byte[] mask, int width, int x1, int x2, int y1, int y2, boolean digits, int min) {
        var result = new ArrayList<Band>();
        int start = -1, end = digits ? x2 : y2;
        for (int i = digits ? x1 : y1; i <= end; i++) {
            boolean ink = false;
            if (i < end) for (int j = digits ? y1 : x1; j < (digits ? y2 : x2); j++) {
                if (mask[digits ? j * width + i : i * width + j] != 0) { ink = true; break; }
            }
            if (ink && start < 0) start = i;
            if (!ink && start >= 0) {
                if (i - start >= min) result.add(new Band(start,i));
                start = -1;
            }
        }
        return result;
    }

    private static byte[] normalize(byte[] mask, int stride, Rect rect, int w, int h) {
        Mat src = new Mat(rect.height, rect.width, CvType.CV_8U), dst = new Mat();
        try {
            for (int i = 0; i < rect.height; i++)
                src.put(i,0,mask,(rect.y+i)*stride+rect.x,rect.width);
            Imgproc.resize(src,dst,new Size(w,h),0,0,Imgproc.INTER_AREA);
            byte[] raw = new byte[w*h], bits = new byte[w*h/8];
            dst.get(0,0,raw);
            for (int i = 0; i < raw.length; i++) if ((raw[i]&255) >= 128) bits[i/8] |= (byte)(1 << (i%8));
            return bits;
        } finally { src.release(); dst.release(); }
    }

    private static double similarity(byte[] a, byte[] b) {
        int common = 0, count = 0;
        for (int i = 0; i < a.length; i++) {
            common += Integer.bitCount((a[i]&b[i]) & 255);
            count += Integer.bitCount(a[i]&255) + Integer.bitCount(b[i]&255);
        }
        return 2.0 * common / Math.max(1,count);
    }

    private static int digit(byte[] mask, int w, Rect box) {
        var bits = normalize(mask,w,box,24,32);
        double best = 0, second = 0;
        int result = -1;
        for (Template t : DIGITS) {
            if (Math.abs(Math.log((double)box.width / box.height / t.ratio)) > .2) continue;
            double score = similarity(bits,t.pixels);
            if (score > best) { second = best; best = score; result = t.digit; }
            else second = Math.max(second,score);
        }
        return best >= .86 && best - second >= .025 ? result : -1;
    }

    private static Rect bounds(byte[] mask, int w, int l, int r, int top, int bottom) {
        int x1 = r, x2 = l, y1 = bottom, y2 = top;
        for (int y = top; y < bottom; y++) for (int x = l; x < r; x++) {
            if (mask[y*w+x] == 0) continue;
            x1 = Math.min(x1,x); x2 = Math.max(x2,x+1);
            y1 = Math.min(y1,y); y2 = Math.max(y2,y+1);
        }
        if (x1 >= x2) throw new IllegalArgumentException("Incomplete nickname. Adjust the scan area");
        return new Rect(x1,y1,x2-x1,y2-y1);
    }

    private static Team color(byte[] mask, int w, Rect box) {
        int balance = 0;
        for (int y = box.y; y < box.y+box.height; y++)
            for (int x = box.x; x < box.x+box.width; x++) balance += mask[y*w+x];
        return balance > 0 ? Team.BLUE : Team.RED;
    }

    private int player(BufferedImage image, Team team, byte[] binary, Rect box) {
        int w = image.getWidth();
        var bits = normalize(binary,w,box,64,12);
        String signature = Base64.getEncoder().encodeToString(bits);
        double best = 0, runnerUp = 0;
        int match = -1;
        String prefix = team.name()+":";
        for (int i = 0; !samples && i < roster.size(); i++) {
            String entry = roster.get(i);
            if (!entry.startsWith(prefix)) continue;
            double score = similarity(bits,Base64.getDecoder().decode(entry.substring(prefix.length())));
            if (score > best) { runnerUp = best; best = score; match = i; }
            else runnerUp = Math.max(runnerUp,score);
        }
        if (best >= .80 && best - runnerUp >= .03) return match;
        if (roster.size() >= 500) throw new IllegalArgumentException("Too many names");
        String name = null;
        if (team == Team.BLUE) {
            double top = .90;
            for (var entry : known.entrySet()) {
                double score = similarity(bits,Base64.getDecoder().decode(entry.getKey()));
                if (score > top) { top = score; name = entry.getValue(); }
            }
        }
        // Keep the 64x12 database key separate from the transient 128x24 comparison mask.
        String fingerprint = null, ink = null;
        if (samples) {
            fingerprint = Base64.getEncoder().encodeToString(normalize(binary,w,box,128,24));
            if (name == null) {
                name = "";
                ink = NicknameMask.pack(image.getSubimage(box.x,box.y,box.width,box.height));
            }
        } else if (name == null) name = recognize.apply(image.getSubimage(box.x,box.y,box.width,box.height));
        added.add(new Player(team,signature,name,box.x,box.y,box.width,box.height,best >= .68 ? match : null,fingerprint,ink));
        roster.add(prefix+signature);
        return roster.size()-1;
    }

    // Find the two low-ink gutters flanking the score column. Ignore isolated noise.
    static int[] scoreBounds(byte[] mask, int w, int top, int bottom) {
        int[] sum = new int[w + 1];
        for (int x = w*39/100; x < w*61/100; x++) {
            int count = 0;
            for (int y=top; y<bottom; y++) if (mask[y*w+x]!=0) count++;
            sum[x+1] = sum[x] + count;
        }
        int center=w/2, half=(int)Math.round(w*.029), gutter=Math.max(2,w/140);
        double best=Double.NEGATIVE_INFINITY;
        for (int x=w*45/100; x<=w*55/100; x++) {
            int a=x-half, b=x+half;
            int noise=sum[a+gutter]-sum[a-gutter]+sum[b+gutter]-sum[b-gutter];
            double quality=sum[b]-sum[a]-4.0*noise-Math.abs(x-w/2)*.03*(bottom-top);
            if (quality>best) { best=quality; center=x; }
        }
        return new int[]{center-half,center+half};
    }

    Page read(BufferedImage image, Area area, ScoreReader fallback) {
        int w = image.getWidth(), h = image.getHeight();
        int top = (int)(area.y*h), bottom = (int)((area.y+area.height)*h);
        int left = (int)(area.x*w), right = (int)((area.x+area.width)*w);
        if (w < 300 || top < 0 || bottom > h || left < 0 || right > w || bottom <= top ||
                left >= w*.45 || right <= w*.55) throw new IllegalArgumentException("Select the full attack table");
        boolean manual = area.scoreLeft != null || area.scoreRight != null;
        if (manual && (area.scoreLeft == null || area.scoreRight == null ||
                !(area.scoreLeft >= .3 && area.scoreRight <= .7 && area.scoreLeft < area.scoreRight)))
            throw new IllegalArgumentException("Invalid score columns");
        byte[] mask = new byte[w*h];
        for (int y = top; y < bottom; y++) for (int x = left; x < right; x++) {
            if (!manual && x > w*.885 && (y-top < w*.05 || bottom-y < w*.05)) continue;
            int rgb = image.getRGB(x,y), red = rgb>>16&255, green = rgb>>8&255, blue = rgb&255;
            if (red >= 155 && green >= 95 && blue >= 115 && Math.abs(blue-red) >= 14)
                mask[y*w+x] = (byte)(blue > red ? 1 : -1);
        }
        int[] limits = manual ? new int[]{(int)Math.round(w*area.scoreLeft),(int)Math.round(w*area.scoreRight)}
                              : scoreBounds(mask,w,top,bottom);
        int l=limits[0], r=limits[1];
        if (l<=left || r>=right || r-l<2) throw new IllegalArgumentException("Invalid score columns");
        byte[] binary = new byte[mask.length];
        for (int i=0;i<mask.length;i++) if (mask[i]!=0) binary[i]=(byte)255;
        List<Hit> hits = new ArrayList<>();
        List<Fragment> fragments = new ArrayList<>();
        var candidates = bands(mask,w,l,r,top,bottom,false,Math.max(3,w/160));
        // The game clips the end rows at its own panel, not necessarily at the crop edge.
        var full = candidates.stream().filter(line -> line.to-line.from>=w/56).toList();
        var lines = candidates.stream().filter(line -> {
            if (line.to-line.from>=w/56 || line.from-top<w*.04 || bottom-line.to<w*.04) return true;
            if (full.isEmpty()) return false;
            Band first=full.getFirst(), last=full.getLast();
            int distance = line.to <= first.from ? first.from-line.to : line.from-last.to;
            return distance>=w*.01 && distance<=w*.04;
        }).toList();
        if (lines.isEmpty() || lines.size()>40) throw new IllegalArgumentException("Check the selected table area");
        for (Band line : lines) {
            int y = (line.from+line.to)/2, half = (int)Math.round(w*.0185);
            int a = Math.max(top,y-half), b = Math.min(bottom,y+half);
            var columns = bands(mask,w,l,r,line.from,line.to,true,2);
            Integer score = 0;
            for (Band col : columns) {
                int value = digit(binary,w,bounds(mask,w,col.from,col.to,line.from,line.to));
                if (value < 0) { score = null; break; }
                score = score*10+value;
            }
            boolean partial = line.to-line.from<w/56 || line.from<=top+1 || line.to>=bottom-1;
            boolean uncertain = partial || score == null || columns.isEmpty() || columns.size()>2;
            if (uncertain) score = fallback.read(image,(l+r)/2,y,line.to-line.from);
            Rect first, second;
            try {
                first=bounds(mask,w,left,l,a,b);
                second=bounds(mask,w,r,right,a,b);
            } catch (IllegalArgumentException incomplete) {
                if (!partial) throw incomplete;
                fragments.add(new Fragment(a,b-a));
                continue;
            }
            Team attacking=color(mask,w,first), defending=color(mask,w,second);
            if (attacking == defending) {
                if (!partial) throw new IllegalArgumentException("Cannot determine teams. Adjust the crop");
                fragments.add(new Fragment(a,b-a));
                continue;
            }
            int attacker = player(image,attacking,binary,first);
            int defender = player(image,defending,binary,second);
            hits.add(new Hit(attacker,score,defender,uncertain,a,b-a,partial));
        }
        return new Page(added,hits,fragments);
    }
}
