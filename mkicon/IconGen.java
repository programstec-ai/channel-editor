import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Draws the app icon once and writes every size the app ships:
 * the five legacy PNGs for Android 7 and the adaptive foreground for Android 8+.
 * Night sky, a dish with its feed and three signal arcs, and a small satellite.
 * No text anywhere, so nothing is cropped by a round launcher mask and nothing is Latin.
 */
public final class IconGen {

    static final Color SKY_TOP = new Color(0x16, 0x22, 0x2E);
    static final Color SKY_BOTTOM = new Color(0x0B, 0x12, 0x18);
    static final Color LINE = new Color(0xE8, 0xEE, 0xF1);

    public static void main(String[] a) throws Exception {
        String res = a.length > 0 ? a[0] : "/home/sandbox/proj/ce/res";
        String out = a.length > 1 ? a[1] : "/downloads";
        int[] dens = {48, 72, 96, 144, 192};
        String[] dirs = {"mdpi", "hdpi", "xhdpi", "xxhdpi", "xxxhdpi"};
        for (int i = 0; i < dens.length; i++) {
            BufferedImage img = legacy(dens[i]);
            File f = new File(res + "/mipmap-" + dirs[i] + "/ic_launcher.png");
            ImageIO.write(img, "png", f);
            System.out.println("wrote " + f + " " + img.getWidth());
        }
        BufferedImage fg = adaptiveForeground(1024);
        File ff = new File(res + "/drawable-nodpi/ic_launcher_foreground.png");
        ImageIO.write(fg, "png", ff);
        System.out.println("wrote " + ff + " " + fg.getWidth());

        // previews for a human to look at
        ImageIO.write(legacy(512), "png", new File(out + "/icon-preview-square.png"));
        ImageIO.write(composite(512, false), "png", new File(out + "/icon-preview-round.png"));
        System.out.println("previews written");
    }

    /** A full-bleed square icon with rounded corners, for Android 7 and older. */
    static BufferedImage legacy(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        Shape clip = new RoundRectangle2D.Double(0, 0, size, size, size * 0.22, size * 0.22);
        g.setClip(clip);
        sky(g, 0, 0, size, size);
        art(g, size * 0.06, size * 0.06, size * 0.88);
        g.dispose();
        return img;
    }

    /** The adaptive foreground: transparent, art kept inside the 66% safe circle. */
    static BufferedImage adaptiveForeground(int size) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
        stars(g, 0, 0, size, size);
        double box = size * 0.56;
        art(g, (size - box) / 2, (size - box) / 2, box);
        g.dispose();
        return img;
    }

    /** What a launcher shows on Android 8+: the sky behind, the foreground clipped to a circle. */
    static BufferedImage composite(int size, boolean square) {
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        Shape mask = square ? new RoundRectangle2D.Double(0, 0, size, size, size * 0.30, size * 0.30)
                : new Ellipse2D.Double(0, 0, size, size);
        g.setClip(mask);
        sky(g, 0, 0, size, size);
        BufferedImage fg = adaptiveForeground(size);
        g.drawImage(fg, 0, 0, null);
        g.dispose();
        return img;
    }

    static void sky(Graphics2D g, double x, double y, double w, double h) {
        g.setPaint(new GradientPaint((float) x, (float) y, SKY_TOP, (float) x, (float) (y + h), SKY_BOTTOM));
        g.fill(new Rectangle2D.Double(x, y, w, h));
        stars(g, x, y, w, h);
    }

    static void stars(Graphics2D g, double x, double y, double w, double h) {
        Random r = new Random(20261204L);
        for (int i = 0; i < 46; i++) {
            double sx = x + r.nextDouble() * w;
            double sy = y + r.nextDouble() * h;
            double rad = (0.6 + r.nextDouble() * 1.9) * (w / 512.0);
            int alpha = 26 + r.nextInt(46);
            g.setColor(new Color(255, 255, 255, alpha));
            g.fill(new Ellipse2D.Double(sx, sy, rad * 2, rad * 2));
        }
    }

    /** The dish, its feed arm, the three arcs and the satellite, in a box of side s. */
    static void art(Graphics2D g, double ox, double oy, double s) {
        double u = s / 100.0;   // one unit
        AffineTransform old = g.getTransform();

        // dish: an open bowl with its rim chord, tilted, with the feed arm reaching out of it
        g.translate(ox + 33 * u, oy + 63 * u);
        g.rotate(Math.toRadians(26));
        g.setColor(LINE);
        g.setStroke(new BasicStroke((float) (3.6 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Arc2D bowl = new Arc2D.Double(-22 * u, -22 * u, 44 * u, 44 * u, 158, 224, Arc2D.OPEN);
        g.draw(bowl);
        g.setStroke(new BasicStroke((float) (2.2 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        Point2D p1 = bowl.getStartPoint();
        Point2D p2 = bowl.getEndPoint();
        g.draw(new Line2D.Double(p1, p2));
        // feed arm out of the mouth of the bowl, and the feed itself
        double fx = 0, fy = -27 * u;
        g.setStroke(new BasicStroke((float) (2.6 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Double(0, 0, fx, fy));
        g.fill(new Ellipse2D.Double(fx - 2.8 * u, fy - 2.8 * u, 5.6 * u, 5.6 * u));
        // three arcs leaving the feed, in the dish's own tilted frame
        for (int i = 0; i < 3; i++) {
            double rad = (13 + i * 8.5) * u;
            g.setColor(new Color(0xE8, 0xEE, 0xF1, 160 - i * 30));
            g.setStroke(new BasicStroke((float) (2.2 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Double(fx - rad, fy - rad, rad * 2, rad * 2, 34, 40, Arc2D.OPEN));
        }
        g.setTransform(old);

        // satellite: body, two panels, antenna
        g.setColor(LINE);
        double bx = ox + 76 * u, by = oy + 20 * u;
        g.setStroke(new BasicStroke((float) (2.6 * u), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new RoundRectangle2D.Double(bx - 6.5 * u, by - 5 * u, 13 * u, 10 * u, 3.5 * u, 3.5 * u));
        g.fill(new Rectangle2D.Double(bx - 22 * u, by - 3.6 * u, 12 * u, 7.2 * u));
        g.fill(new Rectangle2D.Double(bx + 10 * u, by - 3.6 * u, 12 * u, 7.2 * u));
        g.draw(new Line2D.Double(bx - 6.5 * u, by, bx - 10 * u, by));
        g.draw(new Line2D.Double(bx + 6.5 * u, by, bx + 10 * u, by));
        g.draw(new Line2D.Double(bx, by - 5 * u, bx, by - 11 * u));
        g.fill(new Ellipse2D.Double(bx - 2.2 * u, by - 15 * u, 4.4 * u, 4.4 * u));
    }
}
