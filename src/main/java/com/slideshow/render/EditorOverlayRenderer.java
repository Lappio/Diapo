package com.slideshow.render;

import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.HitTester;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.LineElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.SlideElement;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.Objects;

/**
 * Renders editor-only screen-space overlays (alignment grid, selection bounding boxes,
 * fixed 8x8px resize handles, and transient drag/resize/draw previews).
 *
 * <p>Kept strictly separate from {@link SlideRenderer} so thumbnails, fullscreen playback,
 * and PNG exports never contain editor chrome. Depends only on {@code model} and {@code geometry}.
 */
public final class EditorOverlayRenderer {
    public static final float SELECTION_STROKE_WIDTH_PX = 1.5f;
    public static final double HANDLE_SIZE_PX = HitTester.DEFAULT_HANDLE_SIZE_PX;
    public static final double DEFAULT_GRID_SPACING_WORLD = 20.0;

    private static final Color SELECTION_COLOR = new Color(0, 120, 215);
    private static final Color HANDLE_FILL_COLOR = Color.WHITE;
    private static final Color PREVIEW_STROKE_COLOR = new Color(0, 120, 215, 220);
    private static final Color PREVIEW_FILL_COLOR = new Color(0, 120, 215, 36);
    private static final Color GRID_MINOR_COLOR = new Color(160, 170, 185, 70);
    private static final Color GRID_MAJOR_COLOR = new Color(130, 145, 165, 115);

    /**
     * Renders an alignment grid clipped to the slide's screen rectangle.
     */
    public void renderGrid(Graphics2D g2, ViewportTransform viewport) {
        renderGrid(g2, viewport, DEFAULT_GRID_SPACING_WORLD);
    }

    /**
     * Renders an alignment grid with the given logical spacing (in world units) inside the slide bounds.
     */
    public void renderGrid(Graphics2D g2, ViewportTransform viewport, double gridSpacingWorld) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");
        if (!Double.isFinite(gridSpacingWorld) || gridSpacingWorld <= 0.0) {
            throw new IllegalArgumentException("gridSpacingWorld must be finite and positive: " + gridSpacingWorld);
        }

        Graphics2D g = (Graphics2D) g2.create();
        try {
            Rectangle2D slideScreen = viewport.getSlideScreenBounds();
            g.clip(slideScreen);
            g.setStroke(new BasicStroke(1.0f));

            double slideW = viewport.getSlideWidth();
            double slideH = viewport.getSlideHeight();
            double step = gridSpacingWorld;
            // Avoid overly dense grid lines when zoomed far out.
            while (viewport.worldDistanceToScreen(step) < 6.0) {
                step *= 2.0;
            }

            int col = 1;
            for (double wx = step; wx < slideW; wx += step, col++) {
                double sx = viewport.worldToScreen(wx, 0.0).getX();
                g.setColor(col % 5 == 0 ? GRID_MAJOR_COLOR : GRID_MINOR_COLOR);
                g.draw(new Line2D.Double(sx, slideScreen.getMinY(), sx, slideScreen.getMaxY()));
            }
            int row = 1;
            for (double wy = step; wy < slideH; wy += step, row++) {
                double sy = viewport.worldToScreen(0.0, wy).getY();
                g.setColor(row % 5 == 0 ? GRID_MAJOR_COLOR : GRID_MINOR_COLOR);
                g.draw(new Line2D.Double(slideScreen.getMinX(), sy, slideScreen.getMaxX(), sy));
            }
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders the screen-space selection outline (1.5px) and fixed 8x8px resize handles
     * (8 handles for box elements, 2 endpoint handles for {@link LineElement}).
     */
    public void renderSelection(Graphics2D g2, SlideElement selectedElement, ViewportTransform viewport) {
        renderSelection(g2, selectedElement, viewport, true);
    }

    public void renderSelection(Graphics2D g2, SlideElement selectedElement, ViewportTransform viewport,
            boolean handles) {
        if (selectedElement == null) {
            return;
        }

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            if (selectedElement instanceof LineElement line) {
                Point2D p1 = viewport.worldToScreen(line.getX1(), line.getY1());
                Point2D p2 = viewport.worldToScreen(line.getX2(), line.getY2());
                g.setColor(SELECTION_COLOR);
                g.setStroke(new BasicStroke(
                        SELECTION_STROKE_WIDTH_PX,
                        BasicStroke.CAP_BUTT,
                        BasicStroke.JOIN_MITER,
                        10.0f,
                        new float[] { 5.0f, 3.0f },
                        0.0f));
                g.draw(new Line2D.Double(p1, p2));
            } else {
                Rectangle2D screenBounds = viewport.worldToScreen(selectedElement.getBounds());
                g.setColor(SELECTION_COLOR);
                g.setStroke(new BasicStroke(SELECTION_STROKE_WIDTH_PX));
                g.draw(screenBounds);
            }

            if (!handles) {
                return;
            }
            for (ResizeHandle handle : ResizeHandle.getHandlesFor(selectedElement)) {
                Rectangle2D handleRect = handle.getScreenBounds(selectedElement, viewport, HANDLE_SIZE_PX);
                drawHandleSquare(g, handleRect);
            }
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders a dashed rectangular preview overlay (used during move, resize, or text-box creation).
     */
    public void renderBoxPreview(Graphics2D g2, Rectangle2D worldBounds, ViewportTransform viewport) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(worldBounds, "worldBounds must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Rectangle2D screenRect = viewport.worldToScreen(worldBounds);
        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(PREVIEW_FILL_COLOR);
            g.fill(screenRect);
            g.setColor(PREVIEW_STROKE_COLOR);
            g.setStroke(new BasicStroke(
                    SELECTION_STROKE_WIDTH_PX,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_MITER,
                    10.0f,
                    new float[] { 6.0f, 4.0f },
                    0.0f));
            g.draw(screenRect);
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders a semi-transparent preview of a closed shape ({@link ShapeType#RECTANGLE},
     * {@link ShapeType#CIRCLE}, or {@link ShapeType#ELLIPSE}) during drag-creation or resize.
     */
    public void renderShapePreview(
            Graphics2D g2,
            ShapeType shapeType,
            Rectangle2D worldBounds,
            ShapeStyle style,
            ViewportTransform viewport) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(shapeType, "shapeType must not be null");
        Objects.requireNonNull(worldBounds, "worldBounds must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Rectangle2D screenRect = viewport.worldToScreen(worldBounds);
        Shape previewShape = switch (shapeType) {
            case RECTANGLE -> screenRect;
            case CIRCLE, ELLIPSE -> new Ellipse2D.Double(
                    screenRect.getX(), screenRect.getY(), screenRect.getWidth(), screenRect.getHeight());
        };

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.55f));
            if (style != null) {
                if (style.isFillEnabled() && style.getFillColor().getAlpha() > 0) {
                    g.setColor(style.getFillColor());
                    g.fill(previewShape);
                }
                if (style.isStrokeEnabled() && style.getStrokeColor().getAlpha() > 0) {
                    g.setColor(style.getStrokeColor());
                    double scaledWidth = Math.max(1.0, viewport.worldDistanceToScreen(style.getStrokeWidth()));
                    g.setStroke(ShapeRenderer.createStroke(scaledWidth, style.getStrokeStyle()));
                    g.draw(previewShape);
                }
            } else {
                g.setColor(PREVIEW_FILL_COLOR);
                g.fill(previewShape);
            }

            g.setComposite(AlphaComposite.SrcOver);
            g.setColor(PREVIEW_STROKE_COLOR);
            g.setStroke(new BasicStroke(
                    SELECTION_STROKE_WIDTH_PX,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_MITER,
                    10.0f,
                    new float[] { 6.0f, 4.0f },
                    0.0f));
            g.draw(screenRect);
        } finally {
            g.dispose();
        }
    }

    /**
     * Renders a line preview using {@link ResizeCalculator.LineEndpoints} during drawing or endpoint dragging.
     */
    public void renderLinePreview(
            Graphics2D g2,
            ResizeCalculator.LineEndpoints worldEndpoints,
            ShapeStyle style,
            ViewportTransform viewport) {
        Objects.requireNonNull(worldEndpoints, "worldEndpoints must not be null");
        renderLinePreview(
                g2,
                worldEndpoints.x1(),
                worldEndpoints.y1(),
                worldEndpoints.x2(),
                worldEndpoints.y2(),
                style,
                viewport);
    }

    /**
     * Renders a line preview in screen space with endpoint handle squares.
     */
    public void renderLinePreview(
            Graphics2D g2,
            double x1World,
            double y1World,
            double x2World,
            double y2World,
            ShapeStyle style,
            ViewportTransform viewport) {
        Objects.requireNonNull(g2, "g2 must not be null");
        Objects.requireNonNull(viewport, "viewport must not be null");

        Point2D p1 = viewport.worldToScreen(x1World, y1World);
        Point2D p2 = viewport.worldToScreen(x2World, y2World);

        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (style != null && style.isStrokeEnabled() && style.getStrokeColor().getAlpha() > 0) {
                g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.7f));
                g.setColor(style.getStrokeColor());
                double scaledWidth = Math.max(1.0, viewport.worldDistanceToScreen(style.getStrokeWidth()));
                g.setStroke(ShapeRenderer.createStroke(scaledWidth, style.getStrokeStyle()));
                g.draw(new Line2D.Double(p1, p2));
                g.setComposite(AlphaComposite.SrcOver);
            }

            g.setColor(PREVIEW_STROKE_COLOR);
            g.setStroke(new BasicStroke(
                    SELECTION_STROKE_WIDTH_PX,
                    BasicStroke.CAP_BUTT,
                    BasicStroke.JOIN_MITER,
                    10.0f,
                    new float[] { 5.0f, 3.0f },
                    0.0f));
            g.draw(new Line2D.Double(p1, p2));

            double half = HANDLE_SIZE_PX / 2.0;
            drawHandleSquare(g, new Rectangle2D.Double(p1.getX() - half, p1.getY() - half, HANDLE_SIZE_PX, HANDLE_SIZE_PX));
            drawHandleSquare(g, new Rectangle2D.Double(p2.getX() - half, p2.getY() - half, HANDLE_SIZE_PX, HANDLE_SIZE_PX));
        } finally {
            g.dispose();
        }
    }

    public void renderGuides(Graphics2D g2, ViewportTransform viewport, Alignment.Snap snap) {
        if (snap == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g2.create();
        try {
            Rectangle2D bounds = viewport.getSlideScreenBounds();
            g.setColor(new Color(221, 42, 136));
            g.setStroke(new BasicStroke(1.2f));
            if (snap.guideX() != null) {
                double x = viewport.worldToScreen(snap.guideX(), 0).getX();
                g.draw(new Line2D.Double(x, bounds.getMinY(), x, bounds.getMaxY()));
            }
            if (snap.guideY() != null) {
                double y = viewport.worldToScreen(0, snap.guideY()).getY();
                g.draw(new Line2D.Double(bounds.getMinX(), y, bounds.getMaxX(), y));
            }
        } finally {
            g.dispose();
        }
    }

    private static void drawHandleSquare(Graphics2D g, Rectangle2D rect) {
        g.setColor(HANDLE_FILL_COLOR);
        g.fill(rect);
        g.setColor(SELECTION_COLOR);
        g.setStroke(new BasicStroke(SELECTION_STROKE_WIDTH_PX));
        g.draw(rect);
    }
}
