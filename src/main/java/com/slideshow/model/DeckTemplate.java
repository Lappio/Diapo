package com.slideshow.model;

import java.awt.Color;

/** Templates are ordinary editable slide elements, including all cover artwork. */
public enum DeckTemplate {
    BLANK("空白演示文稿", "", 0xffffff, 0x272932, 0xc94a2c),
    PROPOSAL("项目提案", "PROJECT PROPOSAL", 0xfff1dc, 0x342321, 0xd84320),
    REPORT("季度报告", "QUARTERLY REVIEW", 0x152b4b, 0xffffff, 0x79e6cf),
    LESSON("课堂分享", "CLASS NOTES", 0xd9ebd1, 0x103e34, 0x16664f),
    RESEARCH("研究答辩", "RESEARCH STUDY", 0xe8e1fc, 0x2b2152, 0x6545c5),
    LAUNCH("产品发布", "PRODUCT LAUNCH", 0x2145bc, 0xffffff, 0xbce6ff),
    PORTFOLIO("个人作品集", "PORTFOLIO", 0xf2f1ee, 0x202020, 0x333333),
    EVENT("活动策划", "EVENT PLAN", 0x571c37, 0xfff7f4, 0xffb6bc);

    private final String title;
    private final String subtitle;
    private final int paper;
    private final int ink;
    private final int accent;

    DeckTemplate(String title, String subtitle, int paper, int ink, int accent) {
        this.title = title;
        this.subtitle = subtitle;
        this.paper = paper;
        this.ink = ink;
        this.accent = accent;
    }

    public String title() {
        return title;
    }

    public Presentation create() {
        if (this == BLANK) {
            return new Presentation("未命名演示文稿");
        }
        Presentation deck = new Presentation(title);
        Slide cover = deck.getSlide(0);
        cover.setBackgroundColor(new Color(paper));
        artwork(cover);
        rect(cover, 66, 62, 65, 10, accent);
        text(cover, 60, 184, 512, 79, ink, title);
        text(cover, 63, 301, 490, 24, accent, subtitle);
        text(cover, 63, 443, 470, 21, ink, "演讲者    /    日期");

        Slide content = deck.addBlankSlide();
        content.setBackgroundColor(new Color(paper));
        text(content, 58, 53, 790, 50, ink, "主要内容");
        rect(content, 64, 140, 832, 3, accent);
        String[] sections = switch (this) {
            case PROPOSAL -> new String[] { "项目背景", "解决方案", "实施计划" };
            case REPORT -> new String[] { "目标回顾", "关键数据", "下季重点" };
            case LESSON -> new String[] { "学习目标", "知识要点", "课堂练习" };
            case RESEARCH -> new String[] { "研究问题", "研究方法", "主要发现" };
            case LAUNCH -> new String[] { "用户需求", "核心功能", "上市计划" };
            case PORTFOLIO -> new String[] { "关于我", "代表作品", "创作历程" };
            case EVENT -> new String[] { "活动主题", "流程安排", "分工与预算" };
            case BLANK -> throw new IllegalStateException();
        };
        for (int i = 0; i < sections.length; i++) {
            int x = 60 + 286 * i;
            text(content, x, 199, 236, 50, accent, "0" + (i + 1));
            text(content, x, 290, 260, 33, ink, sections[i]);
            text(content, x, 365, 254, 22, ink, "双击添加说明");
        }
        Slide end = deck.addBlankSlide();
        end.setBackgroundColor(new Color(paper));
        artwork(end);
        text(end, 60, 190, 510, 76, ink, "谢谢聆听");
        text(end, 63, 304, 470, 24, accent, "THANK YOU");
        return deck;
    }

    private void artwork(Slide slide) {
        switch (this) {
            case PROPOSAL -> {
                disk(slide, 562, 55, 304, 0xf45432);
                rect(slide, 562, 208, 152, 270, 0xf9af34);
                disk(slide, 714, 327, 152, 0x302a2a);
                disk(slide, 562, 326, 152, 0xffd587);
                rect(slide, 714, 208, 152, 54, 0xaf2913);
            }
            case REPORT -> {
                for (int i = 0; i < 5; i++) {
                    int x = 530 + 76 * i;
                    int y = 345 - i * 66;
                    rect(slide, x, y, 53, 462 - y, i == 4 ? accent : 0x215580 + i * 0x08221a);
                    disk(slide, x, y - 26, 53, i == 4 ? accent : 0x215580 + i * 0x08221a);
                }
            }
            case LESSON -> {
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    disk(slide, 632 + 119 * Math.cos(angle), 183 + 119 * Math.sin(angle), 157, 0xffb82f);
                }
                disk(slide, 621, 172, 179, accent);
                disk(slide, 659, 210, 103, 0xfff5d6);
            }
            case EVENT -> {
                for (int i = 0; i < 3; i++) {
                    int x = 522 + 92 * i;
                    int y = 56 + 97 * i;
                    disk(slide, x, y, 220, i == 1 ? accent : 0xfe6069);
                    disk(slide, x + 34, y + 34, 152, paper);
                }
            }
            case RESEARCH -> {
                for (int i = 0; i < 10; i++) {
                    disk(slide, 540 + 26 * i, 71 + 18 * i, 398 - 36 * i, i % 2 == 0 ? accent : paper);
                }
            }
            case LAUNCH -> {
                for (int i = 0; i < 5; i++) {
                    rect(slide, 550 + 60 * i, 194 - 34 * i, 102, 291, 0x4a77df + i * 0x1b1b08);
                }
            }
            case PORTFOLIO -> {
                rect(slide, 581, 0, 379, 540, ink);
                disk(slide, 609, 96, 326, paper);
                rect(slide, 772, 96, 163, 326, ink);
                disk(slide, 772, 96, 163, 0xff5737);
            }
            case BLANK -> { }
        }
    }

    private static void text(Slide slide, int x, int y, int width, int size, int rgb, String value) {
        TextStyle style = TextStyle.defaultStyle().withFontSize(size).withBold(size >= 30).withColor(new Color(rgb));
        slide.addElement(ElementFactory.createText(x, y, width, size * 1.6 + 10, value, style));
    }

    private static ShapeStyle fill(int color) {
        return ShapeStyle.defaultShapeStyle().withStrokeEnabled(false).withFillColor(new Color(color));
    }

    private static void disk(Slide slide, double x, double y, int size, int color) {
        slide.addElement(ElementFactory.createCircle(x, y, size, fill(color)));
    }

    private static void rect(Slide slide, int x, int y, int width, int height, int color) {
        slide.addElement(ElementFactory.createRectangle(x, y, width, height, fill(color)));
    }
}
