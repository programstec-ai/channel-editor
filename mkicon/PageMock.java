import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Random;

/** A stand-in for the page background, drawn with the same numbers NightSky uses. */
public final class PageMock {
    public static void main(String[] a) throws Exception {
        int w = 1080, h = 1920;
        float density = 3f;
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setPaint(new GradientPaint(0, 0, new Color(0x1B, 0x2B, 0x35), 0, h, new Color(0x11, 0x19, 0x23)));
        g.fillRect(0, 0, w, h);
        Random r = new Random(20261204L);
        for (int i = 0; i < 64; i++) {
            float x = r.nextFloat(), y = r.nextFloat();
            float rad = (0.5f + r.nextFloat() * 0.9f) * density;
            int alpha = 12 + r.nextInt(18);
            g.setColor(new Color(255, 255, 255, alpha));
            g.fill(new Ellipse2D.Float(x * w - rad, y * h - rad, rad * 2, rad * 2));
        }
        float side = Math.min(w * 0.40f, 180f * density);
        float cx = side * 0.30f, cy = h - side * 0.55f;
        float u = side / 100f;
        int alpha = 26;
        AffineTransform old = g.getTransform();
        g.rotate(Math.toRadians(26), cx, cy);
        g.setColor(new Color(255, 255, 255, alpha));
        g.setStroke(new BasicStroke(3.6f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Arc2D.Float(cx - 22 * u, cy - 22 * u, 44 * u, 44 * u, 158, 224, Arc2D.OPEN));
        g.setStroke(new BasicStroke(2.2f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(cx - 20.4f * u, cy - 8.24f * u, cx + 20.4f * u, cy - 8.24f * u));
        float fx = cx, fy = cy - 27 * u;
        g.setStroke(new BasicStroke(2.6f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(cx, cy, fx, fy));
        g.fill(new Ellipse2D.Float(fx - 2.8f * u, fy - 2.8f * u, 5.6f * u, 5.6f * u));
        for (int i = 0; i < 2; i++) {
            float rad = (13f + i * 8.5f) * u;
            g.setColor(new Color(255, 255, 255, alpha - i * 8));
            g.setStroke(new BasicStroke(2.2f * u, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Arc2D.Float(fx - rad, fy - rad, rad * 2, rad * 2, 114, -58, Arc2D.OPEN));
        }
        g.setTransform(old);
        g.dispose();
        ImageIO.write(img, "png", new File(a.length > 0 ? a[0] : "/downloads/page-preview.png"));
        System.out.println("preview written");
    }
}
