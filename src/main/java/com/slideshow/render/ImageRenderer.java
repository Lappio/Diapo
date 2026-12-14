package com.slideshow.render;

import com.slideshow.model.ImageElement;
import com.slideshow.model.MediaStore;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.Objects;

/**
 * Renders {@link ImageElement} using images cached in {@link MediaStore}, drawing a clear
 * non-crashing placeholder box whenever the referenced media asset is unavailable.
 */
public final class ImageRenderer {
    private static final Color PLACEHOLDER_BG = new Color(246, 238, 238);
    private static final Color PLACEHOLDER_BORDER = new Color(196, 77, 77);
    private static final Color PLACEHOLDER_CROSS = new Color(214, 130, 130);
    private static final Color PLACEHOLDER_TEXT = new Color(150, 48, 48);

    public void renderImage(Graphics2D g2, ImageElement element, RenderContext context) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(element, "element must not be null");
        Objects.requireNonNull(context, "context must not be null");

        Rectangle2D bounds = element.getBounds();
        if (bounds.getWidth() <= 0.0 || bounds.getHeight() <= 0.0) {
            return;
        }

        MediaStore mediaStore = context.getMediaStore();
        BufferedImage image = mediaStore == null ? null : mediaStore.getImage(element.getMediaId());

        Graphics2D g = (Graphics2D) g2.create();
        try {
            if (image != null && image.getWidth() > 0 && image.getHeight() > 0) {
                AffineTransform tx = new AffineTransform();
                tx.translate(bounds.getX(), bounds.getY());
                tx.scale(bounds.getWidth() / image.getWidth(), bounds.getHeight() / image.getHeight());
                g.drawImage(image, tx, null);
            } else {
                renderMissingPlaceholder(g, bounds, element.getMediaId());
            }
        } finally {
            g.dispose();
        }
    }

    private static void renderMissingPlaceholder(Graphics2D g, Rectangle2D bounds, String mediaId) {
        double x = bounds.getX();
        double y = bounds.getY();
        double w = bounds.getWidth();
        double h = bounds.getHeight();

        g.clip(bounds);
        g.setColor(PLACEHOLDER_BG);
        g.fill(bounds);

        g.setColor(PLACEHOLDER_CROSS);
        g.setStroke(new BasicStroke(1.5f));
        g.draw(new Line2D.Double(x, y, x + w, y + h));
        g.draw(new Line2D.Double(x + w, y, x, y + h));

        g.setColor(PLACEHOLDER_BORDER);
        g.setStroke(new BasicStroke(
                2.0f,
                BasicStroke.CAP_BUTT,
                BasicStroke.JOIN_MITER,
                10.0f,
                new float[] { 6.0f, 4.0f },
                0.0f));
        g.draw(new Rectangle2D.Double(x + 1.0, y + 1.0, Math.max(0.0, w - 2.0), Math.max(0.0, h - 2.0)));

        if (w >= 48.0 && h >= 24.0) {
            float fontSize = (float) Math.max(10.0, Math.min(16.0, Math.min(w / 9.0, h / 3.5)));
            Font font = new Font(Font.SANS_SERIF, Font.BOLD, Math.round(fontSize));
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics();
            String label = "Missing Image";
            int textW = fm.stringWidth(label);
            int textH = fm.getHeight();

            double pillW = Math.min(w - 8.0, textW + 12.0);
            double pillH = Math.min(h - 6.0, textH + 4.0);
            double pillX = x + (w - pillW) / 2.0;
            double pillY = y + (h - pillH) / 2.0;

            g.setColor(new Color(255, 255, 255, 220));
            g.fill(new Rectangle2D.Double(pillX, pillY, pillW, pillH));

            g.setColor(PLACEHOLDER_TEXT);
            float drawX = (float) (x + (w - textW) / 2.0);
            float drawY = (float) (y + (h - textH) / 2.0 + fm.getAscent());
            g.drawString(label, drawX, drawY);
        }
    }
}
