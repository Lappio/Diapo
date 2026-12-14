package com.slideshow;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.slideshow.model.TextElement;
import com.slideshow.model.TextStyle;
import com.slideshow.render.TextRenderer;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class TextLayoutRenderTest {
    private final TextRenderer renderer = new TextRenderer();

    @Test
    void rendersMixedChineseAndEnglishWrappingInsideBounds() {
        TextStyle style = TextStyle.defaultStyle()
                .withFontSize(22.0)
                .withColor(Color.BLACK)
                .withAlignment(TextStyle.TextAlignment.LEFT);
        TextElement element = new TextElement(
                40,
                30,
                220,
                160,
                "你好世界 Hello World，这是一段中英文混排自动换行测试文本 wrapping test 12345。",
                style);

        BufferedImage canvas = createWhiteCanvas(400, 260);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.renderText(g2, element));
        } finally {
            g2.dispose();
        }

        int inkInside = countNonWhitePixels(canvas, 40, 30, 220, 160);
        int inkOutsideRight = countNonWhitePixels(canvas, 262, 0, 138, 260);
        int inkOutsideBottom = countNonWhitePixels(canvas, 0, 192, 400, 68);

        assertTrue(inkInside > 50, "Expected visible wrapped Chinese/English text pixels inside box");
        assertEquals(0, inkOutsideRight, "Text must not spill beyond right edge of clip box");
        assertEquals(0, inkOutsideBottom, "Text must not spill beyond bottom edge of clip box");
    }

    @Test
    void rendersEmptyTextSafelyWithoutDrawingPixels() {
        TextElement element = new TextElement(20, 20, 200, 80, "", TextStyle.defaultStyle());
        BufferedImage canvas = createWhiteCanvas(300, 150);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.renderText(g2, element));
        } finally {
            g2.dispose();
        }
        assertEquals(0, countNonWhitePixels(canvas, 0, 0, 300, 150));
    }

    @Test
    void rendersVeryLongSingleLineAndClipsVerticalOverflow() {
        String veryLong = "Supercalifragilisticexpialidocious".repeat(12) + "中文超长连续无空格文本测试".repeat(10);
        TextElement element = new TextElement(
                20,
                20,
                140,
                55,
                veryLong,
                TextStyle.defaultStyle().withFontSize(18.0).withColor(new Color(20, 40, 80)));

        BufferedImage canvas = createWhiteCanvas(300, 200);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.renderText(g2, element));
        } finally {
            g2.dispose();
        }

        assertTrue(countNonWhitePixels(canvas, 20, 20, 140, 55) > 50);
        assertEquals(0, countNonWhitePixels(canvas, 0, 77, 300, 123), "Overflow below box must be clipped");
    }

    @Test
    void rendersMultiLineParagraphsIncludingBlankLines() {
        TextElement element = new TextElement(
                20,
                20,
                260,
                200,
                "第一行 First line\n\n第三行 Third line\r\n第四行 Fourth line",
                TextStyle.defaultStyle().withFontSize(20.0).withColor(Color.DARK_GRAY));

        BufferedImage canvas = createWhiteCanvas(320, 240);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.renderText(g2, element));
        } finally {
            g2.dispose();
        }

        int topBandInk = countNonWhitePixels(canvas, 20, 20, 260, 45);
        int lowerBandInk = countNonWhitePixels(canvas, 20, 75, 260, 140);
        assertTrue(topBandInk > 20, "First paragraph should draw near top");
        assertTrue(lowerBandInk > 20, "Subsequent paragraphs after newline should draw lower");
    }

    @Test
    void rendersBoldItalicUnderlineStrikethroughAndAllAlignments() {
        for (TextStyle.TextAlignment alignment : TextStyle.TextAlignment.values()) {
            TextStyle styled = TextStyle.defaultStyle()
                    .withFontSize(24.0)
                    .withColor(new Color(180, 30, 30))
                    .withBold(true)
                    .withItalic(true)
                    .withUnderline(true)
                    .withStrikethrough(true)
                    .withAlignment(alignment);
            TextElement element = new TextElement(20, 20, 300, 90, "Styled 样式文本", styled);

            BufferedImage canvas = createWhiteCanvas(360, 140);
            Graphics2D g2 = canvas.createGraphics();
            try {
                assertDoesNotThrow(() -> renderer.renderText(g2, element));
            } finally {
                g2.dispose();
            }

            assertTrue(
                    countNonWhitePixels(canvas, 20, 20, 300, 90) > 40,
                    "Styled text should render visible pixels for alignment " + alignment);
        }
    }

    @Test
    void cachedTextMatchesFreshLayoutAfterMoveResizeRestyleAndZoom() {
        var element = new TextElement(4, 6, 120, 36, "换行测试\r\n\r第二段 Sample text", TextStyle.defaultStyle());
        pixels(renderer, element, 1);
        element.translate(22.5, 10);
        assertFreshLayout(element, 1);
        element.setBounds(26.5, 16, 120, 170);
        assertFreshLayout(element, 1);
        element.setBounds(26.5, 16, 200, 170);
        assertFreshLayout(element, 1);
        element.setTextStyle(element.getTextStyle().withColor(Color.BLUE).withBold(true)
                .withAlignment(TextStyle.TextAlignment.RIGHT));
        assertFreshLayout(element, 1);
        element.setText("新内容 New text");
        assertFreshLayout(element, 1);
        assertFreshLayout(element, 1.5);
        element.setText("超长段落 long text\n".repeat(200));
        assertFreshLayout(element, 1.5);
    }

    private void assertFreshLayout(TextElement element, double scale) {
        assertArrayEquals(pixels(new TextRenderer(), element, scale), pixels(renderer, element, scale));
    }

    private static int[] pixels(TextRenderer renderer, TextElement element, double scale) {
        BufferedImage image = createWhiteCanvas(360, 300);
        Graphics2D g = image.createGraphics();
        try {
            g.scale(scale, scale);
            renderer.renderText(g, element);
        } finally {
            g.dispose();
        }
        return image.getRGB(0, 0, 360, 300, null, 0, 360);
    }

    @Test
    void fallsBackToSansSerifWhenFontFamilyIsMissing() {
        String missingFont = "NonExistent_Font_Family_XYZ_99999";
        assertEquals(Font.SANS_SERIF, TextRenderer.resolveFontFamily(missingFont));
        assertEquals(Font.SANS_SERIF, TextRenderer.resolveFontFamily("   "));
        assertEquals(Font.SANS_SERIF, TextRenderer.resolveFontFamily(null));

        TextStyle style = TextStyle.defaultStyle()
                .withFontFamily(missingFont)
                .withFontSize(22.0)
                .withColor(Color.BLACK);
        TextElement element = new TextElement(20, 20, 260, 80, "Fallback 回退测试", style);

        BufferedImage canvas = createWhiteCanvas(320, 120);
        Graphics2D g2 = canvas.createGraphics();
        try {
            assertDoesNotThrow(() -> renderer.renderText(g2, element));
        } finally {
            g2.dispose();
        }
        assertTrue(countNonWhitePixels(canvas, 20, 20, 260, 80) > 30);
    }

    private static BufferedImage createWhiteCanvas(int width, int height) {
        BufferedImage img = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = img.createGraphics();
        try {
            g2.setColor(Color.WHITE);
            g2.fillRect(0, 0, width, height);
        } finally {
            g2.dispose();
        }
        return img;
    }

    private static int countNonWhitePixels(BufferedImage img, int x, int y, int w, int h) {
        int whiteRgb = Color.WHITE.getRGB();
        int count = 0;
        int maxX = Math.min(img.getWidth(), x + w);
        int maxY = Math.min(img.getHeight(), y + h);
        for (int py = Math.max(0, y); py < maxY; py++) {
            for (int px = Math.max(0, x); px < maxX; px++) {
                if (img.getRGB(px, py) != whiteRgb) {
                    count++;
                }
            }
        }
        return count;
    }
}
