package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.geometry.HitTester;
import com.slideshow.geometry.ResizeCalculator;
import com.slideshow.geometry.ResizeHandle;
import com.slideshow.geometry.ViewportTransform;
import com.slideshow.model.ElementFactory;
import com.slideshow.model.ImageElement;
import com.slideshow.model.LineElement;
import com.slideshow.model.Presentation;
import com.slideshow.model.PresentationListener;
import com.slideshow.model.ShapeElement;
import com.slideshow.model.ShapeStyle;
import com.slideshow.model.ShapeType;
import com.slideshow.model.Slide;
import com.slideshow.model.SlideElement;
import com.slideshow.model.StrokeStyle;
import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import java.awt.Color;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class ModelGeometryTest {

    private static final double EPS = 1e-6;

    @ParameterizedTest
    @ValueSource(doubles = {0.25, 1.0, 2.5})
    void viewportTransformRoundTripsAcrossZoomLevels(double zoom) {
        ViewportTransform vt = ViewportTransform.centeredAtZoom(960.0, 540.0, 1280.0, 720.0, zoom, 24.0);
        assertEquals(zoom, vt.getZoomScale(), EPS);

        Point2D worldPt = new Point2D.Double(312.75, 198.25);
        Point2D screenPt = vt.worldToScreen(worldPt);
        Point2D roundTripPt = vt.screenToWorld(screenPt);
        assertEquals(worldPt.getX(), roundTripPt.getX(), EPS);
        assertEquals(worldPt.getY(), roundTripPt.getY(), EPS);

        AffineTransform tx = vt.getTransform();
        Point2D txPt = tx.transform(worldPt, null);
        assertEquals(screenPt.getX(), txPt.getX(), EPS);
        assertEquals(screenPt.getY(), txPt.getY(), EPS);

        Rectangle2D worldRect = new Rectangle2D.Double(100.0, 80.0, 240.0, 135.0);
        Rectangle2D screenRect = vt.worldToScreen(worldRect);
        Rectangle2D roundTripRect = vt.screenToWorld(screenRect);
        assertEquals(worldRect.getX(), roundTripRect.getX(), EPS);
        assertEquals(worldRect.getY(), roundTripRect.getY(), EPS);
        assertEquals(worldRect.getWidth(), roundTripRect.getWidth(), EPS);
        assertEquals(worldRect.getHeight(), roundTripRect.getHeight(), EPS);
    }

    @Test
    void viewportFitToViewportCentersSlideWithLetterboxing() {
        ViewportTransform vt = ViewportTransform.fitToViewport(960.0, 540.0, 1200.0, 900.0);
        assertEquals(1.25, vt.getZoomScale(), EPS);
        assertEquals(0.0, vt.getOffsetX(), EPS);
        assertEquals((900.0 - 540.0 * 1.25) / 2.0, vt.getOffsetY(), EPS);

        Rectangle2D slideBounds = vt.getSlideScreenBounds();
        assertEquals(1200.0, slideBounds.getWidth(), EPS);
        assertEquals(675.0, slideBounds.getHeight(), EPS);
    }

    @ParameterizedTest
    @ValueSource(doubles = {0.25, 1.0, 2.5})
    void lineHitToleranceStaysConstantInScreenPixelsAcrossZooms(double zoom) {
        ViewportTransform vt = ViewportTransform.of(960.0, 540.0, zoom, 40.0, 30.0);
        HitTester hitTester = new HitTester();
        LineElement line = ElementFactory.createLine(100.0, 200.0, 500.0, 200.0,
                ShapeStyle.defaultLineStyle().withStrokeWidth(2.0));

        Point2D midScreen = vt.worldToScreen(300.0, 200.0);
        // 5.5 px away in screen space -> must hit at every zoom level
        assertTrue(hitTester.hitTestElement(
                line, new Point2D.Double(midScreen.getX(), midScreen.getY() + 5.5), vt));
        // 6.5 px away in screen space -> must miss (strokeWidth/2 = 1.0 world unit <= 2.5 px at 2.5x)
        assertFalse(hitTester.hitTestElement(
                line, new Point2D.Double(midScreen.getX(), midScreen.getY() + 6.5), vt));
    }

    @Test
    void thickLineUsesHalfStrokeWidthWhenLargerThanScreenTolerance() {
        ViewportTransform vt = ViewportTransform.of(960.0, 540.0, 2.0, 0.0, 0.0);
        HitTester hitTester = new HitTester();
        // strokeWidth = 20 world units -> half = 10 world units = 20 screen px (> 6 px tolerance)
        LineElement thickLine = ElementFactory.createLine(
                100.0, 100.0, 400.0, 100.0,
                ShapeStyle.defaultLineStyle().withStrokeWidth(20.0));

        Point2D midScreen = vt.worldToScreen(250.0, 100.0);
        assertTrue(hitTester.hitTestElement(
                thickLine, new Point2D.Double(midScreen.getX(), midScreen.getY() + 18.0), vt));
        assertFalse(hitTester.hitTestElement(
                thickLine, new Point2D.Double(midScreen.getX(), midScreen.getY() + 22.0), vt));
    }

    @Test
    void zeroLengthLineSupportsBoundsAndHitTest() {
        ViewportTransform vt = ViewportTransform.of(960.0, 540.0, 1.0, 0.0, 0.0);
        HitTester hitTester = new HitTester();
        LineElement pointLine = ElementFactory.createLine(150.0, 180.0, 150.0, 180.0);

        Rectangle2D bounds = pointLine.getBounds();
        assertEquals(150.0, bounds.getX(), EPS);
        assertEquals(180.0, bounds.getY(), EPS);
        assertEquals(0.0, bounds.getWidth(), EPS);
        assertEquals(0.0, bounds.getHeight(), EPS);
        assertEquals(0.0, pointLine.getLength(), EPS);

        assertTrue(hitTester.hitTestElement(pointLine, new Point2D.Double(154.0, 180.0), vt));
        assertFalse(hitTester.hitTestElement(pointLine, new Point2D.Double(160.0, 180.0), vt));
    }

    @Test
    void hitTestReturnsTopMostElementAndHandlesInScreenSpace() {
        Slide slide = new Slide();
        ShapeElement bottom = ElementFactory.createRectangle(100.0, 100.0, 200.0, 120.0);
        ShapeElement top = ElementFactory.createRectangle(150.0, 120.0, 120.0, 80.0);
        slide.addElement(bottom);
        slide.addElement(top);

        ViewportTransform vt = ViewportTransform.of(960.0, 540.0, 0.5, 20.0, 10.0);
        HitTester hitTester = new HitTester();

        Optional<SlideElement> hitOverlap = hitTester.hitTestElement(slide, vt.worldToScreen(180.0, 150.0), vt);
        assertTrue(hitOverlap.isPresent());
        assertEquals(top.getId(), hitOverlap.get().getId());

        Optional<SlideElement> hitBottomOnly = hitTester.hitTestElement(slide, vt.worldToScreen(110.0, 110.0), vt);
        assertTrue(hitBottomOnly.isPresent());
        assertEquals(bottom.getId(), hitBottomOnly.get().getId());

        // Handle hit test in screen space remains 8x8 px regardless of 0.5x zoom
        Point2D seScreen = ResizeHandle.SE.getScreenCenter(top, vt);
        assertEquals(Optional.of(ResizeHandle.SE),
                hitTester.hitTestHandle(top, new Point2D.Double(seScreen.getX() + 3.5, seScreen.getY() - 3.5), vt));
        assertEquals(Optional.empty(),
                hitTester.hitTestHandle(top, new Point2D.Double(seScreen.getX() + 6.0, seScreen.getY()), vt));

        // Line endpoint handles
        LineElement line = ElementFactory.createLine(40.0, 50.0, 240.0, 150.0);
        Point2D endScreen = ResizeHandle.LINE_END.getScreenCenter(line, vt);
        assertEquals(Optional.of(ResizeHandle.LINE_END), hitTester.hitTestHandle(line, endScreen, vt));
    }

    @Test
    void resizeCalculatorHandlesReverseDragAndMinSize() {
        Rectangle2D orig = new Rectangle2D.Double(100.0, 100.0, 100.0, 80.0);

        // Drag SE handle far past NW anchor (100, 100) to (40, 20) -> flips around (100, 100)
        Rectangle2D flipped = ResizeCalculator.calculateBoxResize(
                orig, ResizeHandle.SE, new Point2D.Double(40.0, 20.0), false, 1.0);
        assertEquals(40.0, flipped.getX(), EPS);
        assertEquals(20.0, flipped.getY(), EPS);
        assertEquals(60.0, flipped.getWidth(), EPS);
        assertEquals(80.0, flipped.getHeight(), EPS);

        // Drag SE close to NW anchor -> clamped to MIN_SIZE (12)
        Rectangle2D clamped = ResizeCalculator.calculateBoxResize(
                orig, ResizeHandle.SE, new Point2D.Double(103.0, 102.0), false, 1.0);
        assertEquals(100.0, clamped.getX(), EPS);
        assertEquals(100.0, clamped.getY(), EPS);
        assertEquals(ResizeCalculator.MIN_SIZE, clamped.getWidth(), EPS);
        assertEquals(ResizeCalculator.MIN_SIZE, clamped.getHeight(), EPS);

        // Reverse drag on single edge E past W (anchor x=100)
        Rectangle2D flippedEdge = ResizeCalculator.calculateBoxResize(
                orig, ResizeHandle.E, new Point2D.Double(60.0, 140.0), false, 1.0);
        assertEquals(60.0, flippedEdge.getX(), EPS);
        assertEquals(100.0, flippedEdge.getY(), EPS);
        assertEquals(40.0, flippedEdge.getWidth(), EPS);
        assertEquals(80.0, flippedEdge.getHeight(), EPS);
    }

    @Test
    void resizeCalculatorEnforcesCircleSquareAndImageAspectLock() {
        ShapeElement circle = ElementFactory.createCircle(100.0, 100.0, 80.0);
        // Even with keepAspect=false, CIRCLE always stays square
        Rectangle2D resizedCircle = ResizeCalculator.calculateElementResize(
                circle, ResizeHandle.SE, new Point2D.Double(260.0, 150.0), false);
        assertEquals(resizedCircle.getWidth(), resizedCircle.getHeight(), EPS);
        assertEquals(160.0, resizedCircle.getWidth(), EPS);
        assertEquals(100.0, resizedCircle.getX(), EPS);
        assertEquals(100.0, resizedCircle.getY(), EPS);

        // Image with 2:1 natural aspect ratio
        ImageElement image = ElementFactory.createImage("abc123.png", 50.0, 60.0, 200.0, 100.0, 800, 400);
        Rectangle2D locked = ResizeCalculator.calculateElementResize(
                image, ResizeHandle.SE, new Point2D.Double(350.0, 180.0), true);
        assertEquals(2.0, locked.getWidth() / locked.getHeight(), EPS);
        assertTrue(locked.getWidth() >= ResizeCalculator.MIN_SIZE);
        assertTrue(locked.getHeight() >= ResizeCalculator.MIN_SIZE);

        // With keepAspect=false, image resizes freely
        Rectangle2D free = ResizeCalculator.calculateElementResize(
                image, ResizeHandle.SE, new Point2D.Double(350.0, 260.0), false);
        assertEquals(300.0, free.getWidth(), EPS);
        assertEquals(200.0, free.getHeight(), EPS);

        // Line endpoint resize and translate consistency
        LineElement line = ElementFactory.createLine(10.0, 20.0, 110.0, 70.0);
        ResizeCalculator.LineEndpoints updated = ResizeCalculator.calculateLineResize(
                line, ResizeHandle.LINE_START, new Point2D.Double(30.0, 40.0));
        line.setEndpoints(updated.x1(), updated.y1(), updated.x2(), updated.y2());
        assertEquals(30.0, line.getX1(), EPS);
        assertEquals(40.0, line.getY1(), EPS);
        assertEquals(110.0, line.getX2(), EPS);
        assertEquals(70.0, line.getY2(), EPS);
        assertEquals(new Rectangle2D.Double(30.0, 40.0, 80.0, 30.0), line.getBounds());

        line.translate(-10.0, 15.0);
        assertEquals(20.0, line.getX1(), EPS);
        assertEquals(55.0, line.getY1(), EPS);
        assertEquals(100.0, line.getX2(), EPS);
        assertEquals(85.0, line.getY2(), EPS);
    }

    @Test
    void snapshotCopyPreservesIdsWhileDuplicateWithNewIdGeneratesFreshIds() {
        Presentation pres = new Presentation("Demo");
        Slide slide = pres.getSlide(0);
        slide.setBackgroundColor(new Color(240, 245, 250));

        TextElement text = ElementFactory.createText(
                20.0, 30.0, 200.0, 60.0, "Hello",
                TextStyle.defaultStyle().withBold(true).withAlignment(TextStyle.TextAlignment.CENTER));
        ShapeElement shape = ElementFactory.createShape(
                ShapeType.ELLIPSE, 100.0, 120.0, 150.0, 90.0,
                ShapeStyle.defaultShapeStyle().withStrokeStyle(StrokeStyle.DASHED));
        LineElement line = ElementFactory.createLine(10.0, 10.0, 90.0, 40.0);
        ImageElement image = ElementFactory.createImage("img01.png", 300.0, 100.0, 160.0, 90.0, 1600, 900);

        slide.addElement(text);
        slide.addElement(shape);
        slide.addElement(line);
        slide.addElement(image);

        Presentation snapshot = pres.snapshotCopy();
        Slide snapSlide = snapshot.getSlide(0);
        assertEquals(slide.getId(), snapSlide.getId());
        assertEquals(4, snapSlide.getElementCount());
        for (int i = 0; i < 4; i++) {
            assertEquals(slide.getElement(i).getId(), snapSlide.getElement(i).getId());
        }

        // Mutating original does not affect snapshot
        text.setText("Changed");
        text.translate(50.0, 50.0);
        assertEquals("Hello", ((TextElement) snapSlide.getElement(0)).getText());
        assertEquals(20.0, snapSlide.getElement(0).getX(), EPS);

        // duplicateWithNewId generates distinct IDs for slide and all elements
        Slide duplicated = slide.duplicateWithNewId();
        assertNotEquals(slide.getId(), duplicated.getId());
        assertEquals(4, duplicated.getElementCount());
        for (int i = 0; i < 4; i++) {
            assertNotEquals(slide.getElement(i).getId(), duplicated.getElement(i).getId());
        }
    }

    @Test
    void presentationProtectsLastSlideRemovalAndNotifiesListeners() {
        Presentation pres = new Presentation();
        assertEquals(Presentation.DEFAULT_SLIDE_WIDTH, pres.getSlideWidth(), EPS);
        assertEquals(Presentation.DEFAULT_SLIDE_HEIGHT, pres.getSlideHeight(), EPS);
        assertEquals(1, pres.getSlideCount());
        assertFalse(pres.canRemoveSlide());
        assertThrows(IllegalStateException.class, () -> pres.removeSlide(0));

        List<String> events = new ArrayList<>();
        pres.addListener(new PresentationListener() {
            @Override
            public void onSlideAdded(Presentation p, Slide s, int index) {
                events.add("slideAdded:" + index);
            }

            @Override
            public void onSlideRemoved(Presentation p, Slide s, int oldIndex) {
                events.add("slideRemoved:" + oldIndex);
            }

            @Override
            public void onElementAdded(Presentation p, Slide s, SlideElement e, int index) {
                events.add("elementAdded:" + index);
            }
        });

        Slide second = pres.addBlankSlide();
        assertTrue(pres.canRemoveSlide());
        assertEquals(2, pres.getSlideCount());

        pres.addElement(second, ElementFactory.createRectangle(10.0, 10.0, 50.0, 50.0));
        pres.removeSlide(1);
        assertEquals(1, pres.getSlideCount());
        assertFalse(pres.canRemoveSlide());
        assertThrows(IllegalStateException.class, () -> pres.removeSlide(0));

        assertEquals(List.of("slideAdded:1", "elementAdded:0", "slideRemoved:1"), events);
    }
}
