package com.slideshow.view;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.editor.SelectionListener;
import com.slideshow.editor.SessionListener;
import com.slideshow.geometry.Alignment;
import com.slideshow.geometry.ResizeCalculator;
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
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.GridLayout;
import java.awt.geom.Rectangle2D;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ButtonGroup;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JColorChooser;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JSpinner;
import javax.swing.JToggleButton;
import javax.swing.SpinnerNumberModel;

/**
 * Context-sensitive right property inspector wrapped in a {@link JScrollPane}.
 * Dynamically switches between Slide, Text, Shape, Line, and Image property editors
 * and commits every modification as a reversible {@link com.slideshow.command.Command}.
 */
public final class PropertyInspectorPanel extends JPanel {
    public static final String CARD_SLIDE = "SLIDE";
    public static final String CARD_TEXT = "TEXT";
    public static final String CARD_SHAPE = "SHAPE";
    public static final String CARD_LINE = "LINE";
    public static final String CARD_GROUP = "GROUP";
    public static final String CARD_IMAGE = "IMAGE";

    private final AppController controller;
    private final DocumentSession session;
    private final ActionRegistry actions;

    private final JLabel headerTitleLabel;
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel cardContainer = new JPanel(cardLayout) {
        @Override
        public Dimension getPreferredSize() {
            // The hidden font and geometry cards must not widen the scroll viewport.
            for (Component card : getComponents()) {
                if (card.isVisible()) {
                    return new Dimension(0, card.getPreferredSize().height);
                }
            }
            return super.getPreferredSize();
        }
    };
    private String activeCardName = CARD_SLIDE;

    private Presentation observedPresentation;
    private boolean updatingUi = false;

    // Slide card controls
    private JButton slideBgColorBtn;
    private JLabel slideDimsLabel;
    private JLabel slideElementCountLabel;

    // Text card controls
    private JComboBox<String> textFontFamilyCombo;
    private JSpinner textFontSizeSpinner;
    private JButton textColorBtn;
    private JToggleButton boldToggle;
    private JToggleButton italicToggle;
    private JToggleButton underlineToggle;
    private JToggleButton strikeToggle;
    private JToggleButton alignLeftBtn;
    private JToggleButton alignCenterBtn;
    private JToggleButton alignRightBtn;
    private GeometryControls textGeom;

    // Shape card controls
    private JLabel shapeTypeLabel;
    private JCheckBox shapeFillEnabledCheck;
    private JButton shapeFillColorBtn;
    private JCheckBox shapeStrokeEnabledCheck;
    private JButton shapeStrokeColorBtn;
    private JSpinner shapeStrokeWidthSpinner;
    private JComboBox<StrokeStyle> shapeStrokeStyleCombo;
    private GeometryControls shapeGeom;

    // Line card controls
    private JButton lineStrokeColorBtn;
    private JSpinner lineStrokeWidthSpinner;
    private JComboBox<StrokeStyle> lineStrokeStyleCombo;
    private JSpinner lineX1Spinner;
    private JSpinner lineY1Spinner;
    private JSpinner lineX2Spinner;
    private JSpinner lineY2Spinner;

    // Image card controls
    private JLabel imageNaturalSizeLabel;
    private JCheckBox imageKeepAspectCheck;
    private GeometryControls imageGeom;

    private final PresentationListener presentationListener = new PresentationListener() {
        @Override
        public void onPresentationChanged(Presentation p) {
            refreshFromModel();
        }
    };

    private final SelectionListener selectionListener = new SelectionListener() {
        @Override
        public void onSelectionChanged() {
            refreshFromModel();
        }
    };

    private final SessionListener sessionListener = new SessionListener() {
        @Override
        public void onPresentationReplaced(DocumentSession s, Presentation oldP, Presentation newP) {
            attachPresentationListener(newP);
            refreshFromModel();
        }
    };

    public PropertyInspectorPanel(AppController controller, ActionRegistry actions) {
        this.controller = Objects.requireNonNull(controller, "controller must not be null");
        this.session = controller.getSession();
        this.actions = Objects.requireNonNull(actions, "actions must not be null");

        setLayout(new BorderLayout());
        setBackground(UiTheme.PANEL_BG);
        setPreferredSize(new Dimension(280, 600));
        setMinimumSize(new Dimension(245, 200));
        setBorder(BorderFactory.createMatteBorder(0, 1, 0, 0, UiTheme.BORDER_COLOR));

        // Header
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(UiTheme.PANEL_BG);
        header.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(12, 16, 12, 16)));
        headerTitleLabel = new JLabel("幻灯片属性");
        headerTitleLabel.setFont(UiTheme.UI_FONT_BOLD);
        headerTitleLabel.setForeground(UiTheme.TEXT_PRIMARY);
        header.add(headerTitleLabel, BorderLayout.WEST);
        add(header, BorderLayout.NORTH);

        cardContainer.setBackground(UiTheme.PANEL_BG);
        cardContainer.add(wrapTopAligned(buildGroupCard()), CARD_GROUP);
        cardContainer.add(wrapTopAligned(buildSlideCard()), CARD_SLIDE);
        cardContainer.add(wrapTopAligned(buildTextCard()), CARD_TEXT);
        cardContainer.add(wrapTopAligned(buildShapeCard()), CARD_SHAPE);
        cardContainer.add(wrapTopAligned(buildLineCard()), CARD_LINE);
        cardContainer.add(wrapTopAligned(buildImageCard()), CARD_IMAGE);

        JScrollPane scrollPane = new JScrollPane(cardContainer);
        scrollPane.setBorder(BorderFactory.createEmptyBorder());
        scrollPane.setHorizontalScrollBarPolicy(JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        scrollPane.getVerticalScrollBar().setUnitIncrement(16);
        scrollPane.getViewport().setBackground(UiTheme.PANEL_BG);
        add(scrollPane, BorderLayout.CENTER);

        attachPresentationListener(session.getPresentation());
        session.addListener(sessionListener);
        session.getSelectionModel().addListener(selectionListener);

        refreshFromModel();
    }

    public void dispose() {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
            observedPresentation = null;
        }
        session.removeListener(sessionListener);
        session.getSelectionModel().removeListener(selectionListener);
    }

    public String getActiveCardName() {
        return activeCardName;
    }

    public void refreshFromModel() {
        updatingUi = true;
        try {
            Presentation presentation = session.getPresentation();
            Slide slide = session.getCurrentSlide();
            Optional<SlideElement> selectedOpt = session.getSelectionModel().getSelectedElement(presentation);

            int count = session.getSelectionModel().getSelectedIds().size();
            if (count > 1) {
                showCard(CARD_GROUP, "已选 " + count + " 个元素");
                return;
            }
            if (selectedOpt.isEmpty()) {
                showCard(CARD_SLIDE, "幻灯片属性");
                updateColorButton(slideBgColorBtn, slide.getBackgroundColor());
                slideDimsLabel.setText(String.format(
                        "%.0f × %.0f (16:9)", presentation.getSlideWidth(), presentation.getSlideHeight()));
                slideElementCountLabel.setText(slide.getElementCount() + " 个元素");
                return;
            }

            SlideElement selected = selectedOpt.get();
            if (selected instanceof TextElement textEl) {
                showCard(CARD_TEXT, "文本框属性");
                TextStyle st = textEl.getTextStyle();
                ensureComboContains(textFontFamilyCombo, st.getFontFamily());
                textFontFamilyCombo.setSelectedItem(st.getFontFamily());
                textFontSizeSpinner.setValue(clampDouble(st.getFontSize(), 12.0, 96.0));
                updateColorButton(textColorBtn, st.getColor());
                boldToggle.setSelected(st.isBold());
                italicToggle.setSelected(st.isItalic());
                underlineToggle.setSelected(st.isUnderline());
                strikeToggle.setSelected(st.isStrikethrough());
                alignLeftBtn.setSelected(st.getAlignment() == TextStyle.TextAlignment.LEFT);
                alignCenterBtn.setSelected(st.getAlignment() == TextStyle.TextAlignment.CENTER);
                alignRightBtn.setSelected(st.getAlignment() == TextStyle.TextAlignment.RIGHT);
                textGeom.setBounds(textEl.getBounds());
            } else if (selected instanceof ShapeElement shapeEl) {
                String label = switch (shapeEl.getShapeType()) {
                    case RECTANGLE -> "矩形属性";
                    case CIRCLE -> "正圆属性";
                    case ELLIPSE -> "椭圆属性";
                };
                showCard(CARD_SHAPE, label);
                shapeTypeLabel.setText(label.replace("属性", ""));
                ShapeStyle st = shapeEl.getShapeStyle();
                shapeFillEnabledCheck.setSelected(st.isFillEnabled());
                updateColorButton(shapeFillColorBtn, st.getFillColor());
                shapeFillColorBtn.setEnabled(st.isFillEnabled());
                shapeStrokeEnabledCheck.setSelected(st.isStrokeEnabled());
                updateColorButton(shapeStrokeColorBtn, st.getStrokeColor());
                shapeStrokeColorBtn.setEnabled(st.isStrokeEnabled());
                shapeStrokeWidthSpinner.setValue(clampDouble(st.getStrokeWidth(), 1.0, 12.0));
                shapeStrokeWidthSpinner.setEnabled(st.isStrokeEnabled());
                shapeStrokeStyleCombo.setSelectedItem(st.getStrokeStyle());
                shapeStrokeStyleCombo.setEnabled(st.isStrokeEnabled());
                shapeGeom.setBounds(shapeEl.getBounds());
            } else if (selected instanceof LineElement lineEl) {
                showCard(CARD_LINE, "直线属性");
                ShapeStyle st = lineEl.getShapeStyle();
                updateColorButton(lineStrokeColorBtn, st.getStrokeColor());
                lineStrokeWidthSpinner.setValue(clampDouble(st.getStrokeWidth(), 1.0, 12.0));
                lineStrokeStyleCombo.setSelectedItem(st.getStrokeStyle());
                lineX1Spinner.setValue(clampDouble(lineEl.getX1(), -2000.0, 4000.0));
                lineY1Spinner.setValue(clampDouble(lineEl.getY1(), -2000.0, 4000.0));
                lineX2Spinner.setValue(clampDouble(lineEl.getX2(), -2000.0, 4000.0));
                lineY2Spinner.setValue(clampDouble(lineEl.getY2(), -2000.0, 4000.0));
            } else if (selected instanceof ImageElement imgEl) {
                showCard(CARD_IMAGE, "图片属性");
                imageNaturalSizeLabel.setText(imgEl.getNaturalWidth() + " × " + imgEl.getNaturalHeight() + " px");
                imageGeom.setBounds(imgEl.getBounds());
            }
        } finally {
            updatingUi = false;
        }
    }

    private void showCard(String cardName, String title) {
        this.activeCardName = cardName;
        this.headerTitleLabel.setText(title);
        this.cardLayout.show(cardContainer, cardName);
        cardContainer.revalidate();
    }

    // -------------------------------------------------------------------------
    // Card builders
    // -------------------------------------------------------------------------

    private JPanel buildGroupCard() {
        JPanel root = createVerticalStack();
        JPanel section = createSection("相对选区对齐");
        JPanel grid = new JPanel(new GridLayout(2, 3, 4, 6));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        for (Alignment alignment : Alignment.values()) {
            String label = switch (alignment) {
                case LEFT -> "左对齐";
                case CENTER_X -> "水平居中";
                case RIGHT -> "右对齐";
                case TOP -> "顶对齐";
                case CENTER_Y -> "垂直居中";
                case BOTTOM -> "底对齐";
            };
            JButton button = new JButton(label);
            button.setFont(UiTheme.UI_FONT);
            button.setMargin(new java.awt.Insets(4, 1, 4, 1));
            button.addActionListener(e -> controller.alignSelection(alignment));
            grid.add(button);
        }
        section.add(grid);
        root.add(section);
        JPanel tips = createSection("多选操作");
        JPanel operations = new JPanel(new GridLayout(1, 2, 4, 0));
        operations.setOpaque(false);
        operations.setAlignmentX(Component.LEFT_ALIGNMENT);
        operations.add(createActionButton(actions.copyAction, "复制选区"));
        JButton delete = createActionButton(actions.deleteElementAction, "删除选区");
        delete.setForeground(UiTheme.DANGER);
        operations.add(delete);
        tips.add(operations);
        tips.add(Box.createVerticalStrut(10));
        tips.add(new JLabel("Shift + 单击增减选中元素"));
        tips.add(Box.createVerticalStrut(6));
        tips.add(new JLabel("按住 Alt 拖动可暂停吸附"));
        root.add(tips);
        return root;
    }

    private JPanel buildSlideCard() {
        JPanel root = createVerticalStack();

        JPanel bgSection = createSection("背景填充");
        slideBgColorBtn = createColorButton(Color.WHITE, "选择幻灯片背景色", () -> {
            Color chosen = JColorChooser.showDialog(
                    controller.getOwnerWindow(), "选择幻灯片背景颜色", session.getCurrentSlide().getBackgroundColor());
            if (chosen != null) {
                controller.changeCurrentSlideBackground(chosen);
            }
        });
        bgSection.add(labeledRow("背景颜色", slideBgColorBtn));
        bgSection.add(Box.createVerticalStrut(6));
        bgSection.add(createSwatchGrid(color -> controller.changeCurrentSlideBackground(color)));
        root.add(bgSection);

        JPanel infoSection = createSection("页面信息");
        slideDimsLabel = new JLabel("960 × 540 (16:9)");
        slideDimsLabel.setForeground(UiTheme.TEXT_PRIMARY);
        slideElementCountLabel = new JLabel("0 个元素");
        slideElementCountLabel.setForeground(UiTheme.TEXT_PRIMARY);
        infoSection.add(labeledRow("逻辑尺寸", slideDimsLabel));
        infoSection.add(Box.createVerticalStrut(4));
        infoSection.add(labeledRow("元素数量", slideElementCountLabel));
        root.add(infoSection);

        return root;
    }

    private JPanel buildTextCard() {
        JPanel root = createVerticalStack();

        // Quick edit button section
        JPanel quickSection = createSection("文字内容");
        JButton editTextBtn = new JButton("编辑文字");
        editTextBtn.setFocusPainted(false);
        editTextBtn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        editTextBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        editTextBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        editTextBtn.addActionListener(e -> {
            controller.getSelectedElement().ifPresent(el -> {
                if (el instanceof TextElement te) {
                    controller.requestInlineEdit(te);
                }
            });
        });
        quickSection.add(editTextBtn);
        root.add(quickSection);

        // Text style section
        JPanel styleSection = createSection("文字样式");
        textFontFamilyCombo = new JComboBox<>(buildFontFamilyList());
        textFontFamilyCombo.setMaximumSize(new Dimension(Integer.MAX_VALUE, 26));
        textFontFamilyCombo.addActionListener(e -> applyTextStyleChange(st -> {
            Object sel = textFontFamilyCombo.getSelectedItem();
            return sel == null ? st : st.withFontFamily(sel.toString());
        }));
        styleSection.add(labeledRow("字体", textFontFamilyCombo));
        styleSection.add(Box.createVerticalStrut(6));

        textFontSizeSpinner = new JSpinner(new SpinnerNumberModel(24.0, 12.0, 96.0, 1.0));
        textFontSizeSpinner.addChangeListener(e -> applyTextStyleChange(st ->
                st.withFontSize(((Number) textFontSizeSpinner.getValue()).doubleValue())));
        styleSection.add(labeledRow("字号 (12-96)", textFontSizeSpinner));
        styleSection.add(Box.createVerticalStrut(6));

        textColorBtn = createColorButton(TextStyle.DEFAULT_COLOR, "选择文字颜色", () -> {
            Color initial = controller.getSelectedElement()
                    .filter(TextElement.class::isInstance)
                    .map(el -> ((TextElement) el).getTextStyle().getColor())
                    .orElse(TextStyle.DEFAULT_COLOR);
            Color chosen = JColorChooser.showDialog(controller.getOwnerWindow(), "选择文字颜色", initial);
            if (chosen != null) {
                applyTextStyleChange(st -> st.withColor(chosen));
            }
        });
        styleSection.add(labeledRow("文字颜色", textColorBtn));
        styleSection.add(Box.createVerticalStrut(6));
        styleSection.add(createSwatchGrid(c -> applyTextStyleChange(st -> st.withColor(c))));
        styleSection.add(Box.createVerticalStrut(8));

        // 5 styles: Normal (reset) + Bold / Italic / Underline / Strikethrough
        JLabel styleRowLabel = new JLabel("字形");
        styleRowLabel.setFont(UiTheme.UI_FONT_SMALL);
        styleRowLabel.setForeground(UiTheme.TEXT_SECONDARY);
        styleRowLabel.setAlignmentX(Component.LEFT_ALIGNMENT);
        styleSection.add(styleRowLabel);
        styleSection.add(Box.createVerticalStrut(4));

        JPanel toggleRow = new JPanel(new GridLayout(1, 5, 4, 0));
        toggleRow.setOpaque(false);
        toggleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        toggleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));

        JButton normalBtn = new JButton("常规");
        normalBtn.setBorder(BorderFactory.createEmptyBorder(3, 1, 3, 1));
        normalBtn.setFont(UiTheme.UI_FONT_SMALL);
        normalBtn.setMargin(new java.awt.Insets(2, 2, 2, 2));
        normalBtn.setToolTipText("重置为常规风格");
        normalBtn.setFocusPainted(false);
        normalBtn.addActionListener(e -> applyTextStyleChange(st ->
                st.withBold(false).withItalic(false).withUnderline(false).withStrikethrough(false)));

        boldToggle = createStyleToggle("B", "加粗", Font.BOLD);
        boldToggle.addActionListener(e -> applyTextStyleChange(st -> st.withBold(boldToggle.isSelected())));

        italicToggle = createStyleToggle("I", "斜体", Font.ITALIC);
        italicToggle.addActionListener(e -> applyTextStyleChange(st -> st.withItalic(italicToggle.isSelected())));

        underlineToggle = createStyleToggle("U", "下划线", Font.PLAIN);
        underlineToggle.addActionListener(e -> applyTextStyleChange(st -> st.withUnderline(underlineToggle.isSelected())));

        strikeToggle = createStyleToggle("S", "删除线", Font.PLAIN);
        strikeToggle.addActionListener(e -> applyTextStyleChange(st -> st.withStrikethrough(strikeToggle.isSelected())));

        toggleRow.add(normalBtn);
        toggleRow.add(boldToggle);
        toggleRow.add(italicToggle);
        toggleRow.add(underlineToggle);
        toggleRow.add(strikeToggle);
        styleSection.add(toggleRow);
        styleSection.add(Box.createVerticalStrut(8));

        // Alignment
        JPanel alignRow = new JPanel(new GridLayout(1, 3, 4, 0));
        alignRow.setOpaque(false);
        alignRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        alignRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        ButtonGroup alignGroup = new ButtonGroup();
        alignLeftBtn = createAlignToggle("左对齐", TextStyle.TextAlignment.LEFT, alignGroup);
        alignCenterBtn = createAlignToggle("居中", TextStyle.TextAlignment.CENTER, alignGroup);
        alignRightBtn = createAlignToggle("右对齐", TextStyle.TextAlignment.RIGHT, alignGroup);
        alignRow.add(alignLeftBtn);
        alignRow.add(alignCenterBtn);
        alignRow.add(alignRightBtn);
        styleSection.add(alignRow);

        root.add(styleSection);

        textGeom = new GeometryControls(false);
        root.add(textGeom.panel);
        root.add(createLayeringSection());
        return root;
    }

    private JPanel buildShapeCard() {
        JPanel root = createVerticalStack();

        JPanel styleSection = createSection("图形外观");
        shapeTypeLabel = new JLabel("矩形");
        shapeTypeLabel.setFont(UiTheme.UI_FONT_BOLD);
        shapeTypeLabel.setForeground(UiTheme.TEXT_PRIMARY);
        styleSection.add(labeledRow("图形类型", shapeTypeLabel));
        styleSection.add(Box.createVerticalStrut(6));

        shapeFillEnabledCheck = new JCheckBox("启用填充");
        shapeFillEnabledCheck.setOpaque(false);
        shapeFillEnabledCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        shapeFillEnabledCheck.addActionListener(e ->
                applyShapeStyleChange(st -> st.withFillEnabled(shapeFillEnabledCheck.isSelected())));
        styleSection.add(shapeFillEnabledCheck);
        styleSection.add(Box.createVerticalStrut(4));

        shapeFillColorBtn = createColorButton(ShapeStyle.DEFAULT_FILL_COLOR, "选择填充颜色", () -> {
            Color initial = controller.getSelectedElement()
                    .filter(ShapeElement.class::isInstance)
                    .map(el -> ((ShapeElement) el).getShapeStyle().getFillColor())
                    .orElse(ShapeStyle.DEFAULT_FILL_COLOR);
            Color chosen = JColorChooser.showDialog(controller.getOwnerWindow(), "选择图形填充颜色", initial);
            if (chosen != null) {
                applyShapeStyleChange(st -> st.withFillEnabled(true).withFillColor(chosen));
            }
        });
        styleSection.add(labeledRow("填充颜色", shapeFillColorBtn));
        styleSection.add(Box.createVerticalStrut(6));
        styleSection.add(createSwatchGrid(c -> applyShapeStyleChange(st -> st.withFillEnabled(true).withFillColor(c))));
        styleSection.add(Box.createVerticalStrut(10));

        shapeStrokeEnabledCheck = new JCheckBox("启用边框");
        shapeStrokeEnabledCheck.setOpaque(false);
        shapeStrokeEnabledCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        shapeStrokeEnabledCheck.addActionListener(e ->
                applyShapeStyleChange(st -> st.withStrokeEnabled(shapeStrokeEnabledCheck.isSelected())));
        styleSection.add(shapeStrokeEnabledCheck);
        styleSection.add(Box.createVerticalStrut(4));

        shapeStrokeColorBtn = createColorButton(ShapeStyle.DEFAULT_STROKE_COLOR, "选择边框颜色", () -> {
            Color initial = controller.getSelectedElement()
                    .filter(ShapeElement.class::isInstance)
                    .map(el -> ((ShapeElement) el).getShapeStyle().getStrokeColor())
                    .orElse(ShapeStyle.DEFAULT_STROKE_COLOR);
            Color chosen = JColorChooser.showDialog(controller.getOwnerWindow(), "选择图形边框颜色", initial);
            if (chosen != null) {
                applyShapeStyleChange(st -> st.withStrokeEnabled(true).withStrokeColor(chosen));
            }
        });
        styleSection.add(labeledRow("边框颜色", shapeStrokeColorBtn));
        styleSection.add(Box.createVerticalStrut(6));
        styleSection.add(createSwatchGrid(c -> applyShapeStyleChange(st -> st.withStrokeEnabled(true).withStrokeColor(c))));
        styleSection.add(Box.createVerticalStrut(6));

        shapeStrokeWidthSpinner = new JSpinner(new SpinnerNumberModel(2.0, 1.0, 12.0, 0.5));
        shapeStrokeWidthSpinner.addChangeListener(e -> applyShapeStyleChange(st ->
                st.withStrokeWidth(((Number) shapeStrokeWidthSpinner.getValue()).doubleValue())));
        styleSection.add(labeledRow("边框线宽", shapeStrokeWidthSpinner));
        styleSection.add(Box.createVerticalStrut(6));

        shapeStrokeStyleCombo = createStrokeStyleCombo();
        shapeStrokeStyleCombo.addActionListener(e -> applyShapeStyleChange(st -> {
            StrokeStyle sel = (StrokeStyle) shapeStrokeStyleCombo.getSelectedItem();
            return sel == null ? st : st.withStrokeStyle(sel);
        }));
        styleSection.add(labeledRow("边框线型", shapeStrokeStyleCombo));
        root.add(styleSection);

        shapeGeom = new GeometryControls(false);
        root.add(shapeGeom.panel);
        root.add(createLayeringSection());
        return root;
    }

    private JPanel buildLineCard() {
        JPanel root = createVerticalStack();

        JPanel styleSection = createSection("线条样式");
        lineStrokeColorBtn = createColorButton(ShapeStyle.DEFAULT_STROKE_COLOR, "选择线条颜色", () -> {
            Color initial = controller.getSelectedElement()
                    .filter(LineElement.class::isInstance)
                    .map(el -> ((LineElement) el).getShapeStyle().getStrokeColor())
                    .orElse(ShapeStyle.DEFAULT_STROKE_COLOR);
            Color chosen = JColorChooser.showDialog(controller.getOwnerWindow(), "选择线条颜色", initial);
            if (chosen != null) {
                applyShapeStyleChange(st -> st.withStrokeEnabled(true).withStrokeColor(chosen));
            }
        });
        styleSection.add(labeledRow("线条颜色", lineStrokeColorBtn));
        styleSection.add(Box.createVerticalStrut(6));
        styleSection.add(createSwatchGrid(c -> applyShapeStyleChange(st -> st.withStrokeEnabled(true).withStrokeColor(c))));
        styleSection.add(Box.createVerticalStrut(6));

        lineStrokeWidthSpinner = new JSpinner(new SpinnerNumberModel(2.0, 1.0, 12.0, 0.5));
        lineStrokeWidthSpinner.addChangeListener(e -> applyShapeStyleChange(st ->
                st.withStrokeWidth(((Number) lineStrokeWidthSpinner.getValue()).doubleValue())));
        styleSection.add(labeledRow("线宽 (1-12)", lineStrokeWidthSpinner));
        styleSection.add(Box.createVerticalStrut(6));

        lineStrokeStyleCombo = createStrokeStyleCombo();
        lineStrokeStyleCombo.addActionListener(e -> applyShapeStyleChange(st -> {
            StrokeStyle sel = (StrokeStyle) lineStrokeStyleCombo.getSelectedItem();
            return sel == null ? st : st.withStrokeStyle(sel);
        }));
        styleSection.add(labeledRow("线型", lineStrokeStyleCombo));
        root.add(styleSection);

        JPanel endpointsSection = createSection("端点坐标");
        lineX1Spinner = createCoordSpinner(-2000.0, 4000.0);
        lineY1Spinner = createCoordSpinner(-2000.0, 4000.0);
        lineX2Spinner = createCoordSpinner(-2000.0, 4000.0);
        lineY2Spinner = createCoordSpinner(-2000.0, 4000.0);

        javax.swing.event.ChangeListener epListener = e -> {
            if (updatingUi) {
                return;
            }
            controller.updateSelectedLineEndpoints(new ResizeCalculator.LineEndpoints(
                    ((Number) lineX1Spinner.getValue()).doubleValue(),
                    ((Number) lineY1Spinner.getValue()).doubleValue(),
                    ((Number) lineX2Spinner.getValue()).doubleValue(),
                    ((Number) lineY2Spinner.getValue()).doubleValue()));
        };
        lineX1Spinner.addChangeListener(epListener);
        lineY1Spinner.addChangeListener(epListener);
        lineX2Spinner.addChangeListener(epListener);
        lineY2Spinner.addChangeListener(epListener);

        JPanel grid = new JPanel(new GridLayout(2, 2, 6, 6));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.add(compactField("X1", lineX1Spinner));
        grid.add(compactField("Y1", lineY1Spinner));
        grid.add(compactField("X2", lineX2Spinner));
        grid.add(compactField("Y2", lineY2Spinner));
        endpointsSection.add(grid);
        root.add(endpointsSection);

        root.add(createLayeringSection());
        return root;
    }

    private JPanel buildImageCard() {
        JPanel root = createVerticalStack();

        JPanel infoSection = createSection("图片信息");
        imageNaturalSizeLabel = new JLabel("-");
        imageNaturalSizeLabel.setForeground(UiTheme.TEXT_PRIMARY);
        infoSection.add(labeledRow("原始尺寸", imageNaturalSizeLabel));
        infoSection.add(Box.createVerticalStrut(6));

        imageKeepAspectCheck = new JCheckBox("修改宽高时锁定原始比例", true);
        imageKeepAspectCheck.setOpaque(false);
        imageKeepAspectCheck.setFont(UiTheme.UI_FONT_SMALL);
        imageKeepAspectCheck.setAlignmentX(Component.LEFT_ALIGNMENT);
        infoSection.add(imageKeepAspectCheck);
        infoSection.add(Box.createVerticalStrut(4));

        JLabel hint = new JLabel("提示：画布拖拽控制点时按住 Shift 可锁定比例");
        hint.setFont(UiTheme.UI_FONT_SMALL);
        hint.setForeground(UiTheme.TEXT_MUTED);
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        infoSection.add(hint);
        root.add(infoSection);

        imageGeom = new GeometryControls(true);
        root.add(imageGeom.panel);
        root.add(createLayeringSection());
        return root;
    }

    private JPanel createLayeringSection() {
        JPanel section = createSection("图层与操作");
        JPanel row1 = new JPanel(new GridLayout(2, 2, 5, 5));
        row1.setOpaque(false);
        row1.setAlignmentX(Component.LEFT_ALIGNMENT);
        row1.setMaximumSize(new Dimension(Integer.MAX_VALUE, 60));
        row1.add(createActionButton(actions.bringToFrontAction, "置于顶层"));
        row1.add(createActionButton(actions.bringForwardAction, "上移一层"));
        row1.add(createActionButton(actions.sendBackwardAction, "下移一层"));
        row1.add(createActionButton(actions.sendToBackAction, "置于底层"));
        section.add(row1);
        section.add(Box.createVerticalStrut(8));

        JButton deleteBtn = createActionButton(actions.deleteElementAction, "删除选中元素");
        deleteBtn.setForeground(UiTheme.DANGER);
        deleteBtn.setAlignmentX(Component.LEFT_ALIGNMENT);
        deleteBtn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 30));
        section.add(deleteBtn);
        return section;
    }

    // -------------------------------------------------------------------------
    // Model mutation helpers
    // -------------------------------------------------------------------------

    private void applyTextStyleChange(java.util.function.UnaryOperator<TextStyle> updater) {
        if (updatingUi) {
            return;
        }
        controller.getSelectedElement().ifPresent(el -> {
            if (el instanceof TextElement textEl) {
                TextStyle next = updater.apply(textEl.getTextStyle());
                controller.updateSelectedTextStyle(next);
            }
        });
    }

    private void applyShapeStyleChange(java.util.function.UnaryOperator<ShapeStyle> updater) {
        if (updatingUi) {
            return;
        }
        controller.getSelectedElement().ifPresent(el -> {
            if (el instanceof ShapeElement shapeEl) {
                ShapeStyle next = updater.apply(shapeEl.getShapeStyle());
                controller.updateSelectedShapeStyle(next);
            } else if (el instanceof LineElement lineEl) {
                ShapeStyle next = updater.apply(lineEl.getShapeStyle());
                controller.updateSelectedShapeStyle(next);
            }
        });
    }

    // -------------------------------------------------------------------------
    // Shared UI builder helpers
    // -------------------------------------------------------------------------

    private JPanel wrapTopAligned(JPanel content) {
        JPanel wrapper = new JPanel(new BorderLayout());
        wrapper.setBackground(UiTheme.PANEL_BG);
        wrapper.add(content, BorderLayout.NORTH);
        return wrapper;
    }

    private JPanel createVerticalStack() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBackground(UiTheme.PANEL_BG);
        return p;
    }

    private JPanel createSection(String title) {
        JPanel section = new JPanel();
        section.setLayout(new BoxLayout(section, BoxLayout.Y_AXIS));
        section.setBackground(UiTheme.PANEL_BG);
        section.setBorder(UiTheme.createSectionBorder(title));
        section.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(UiTheme.UI_FONT_SECTION);
        titleLbl.setForeground(UiTheme.TEXT_PRIMARY);
        titleLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        section.add(titleLbl);
        section.add(Box.createVerticalStrut(10));
        return section;
    }

    private JPanel labeledRow(String labelText, JComponent control) {
        JPanel row = new JPanel(new BorderLayout(8, 0));
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 28));
        JLabel label = new JLabel(labelText);
        label.setFont(UiTheme.UI_FONT_SMALL);
        label.setForeground(UiTheme.TEXT_SECONDARY);
        row.add(label, BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    private JPanel compactField(String labelText, JComponent control) {
        JPanel row = new JPanel(new BorderLayout(4, 0));
        row.setOpaque(false);
        JLabel label = new JLabel(labelText);
        label.setFont(UiTheme.UI_FONT_SMALL);
        label.setForeground(UiTheme.TEXT_SECONDARY);
        label.setPreferredSize(new Dimension(18, 22));
        row.add(label, BorderLayout.WEST);
        row.add(control, BorderLayout.CENTER);
        return row;
    }

    private JButton createColorButton(Color initial, String tooltip, Runnable onClick) {
        JButton btn = new JButton();
        btn.setToolTipText(tooltip);
        btn.setHorizontalAlignment(JButton.LEFT);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setMargin(new java.awt.Insets(2, 6, 2, 6));
        updateColorButton(btn, initial);
        btn.addActionListener(e -> {
            if (!updatingUi) {
                onClick.run();
            }
        });
        return btn;
    }

    private void updateColorButton(JButton btn, Color color) {
        btn.setIcon(UiTheme.createColorSwatchIcon(color, 14));
        btn.setText(UiTheme.toHexString(color));
    }

    private JPanel createSwatchGrid(Consumer<Color> onPick) {
        JPanel grid = new JPanel(new GridLayout(2, 8, 4, 4));
        grid.setOpaque(false);
        grid.setAlignmentX(Component.LEFT_ALIGNMENT);
        grid.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        for (Color color : UiTheme.QUICK_PALETTE) {
            JButton swatch = new JButton(UiTheme.createColorSwatchIcon(color, 18));
            swatch.setBorder(BorderFactory.createEmptyBorder(1, 1, 1, 1));
            swatch.setContentAreaFilled(false);
            swatch.setFocusPainted(false);
            swatch.setToolTipText(UiTheme.toHexString(color));
            swatch.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            swatch.addActionListener(e -> {
                if (!updatingUi) {
                    onPick.accept(color);
                }
            });
            grid.add(swatch);
        }
        return grid;
    }

    private JToggleButton createStyleToggle(String text, String tooltip, int fontStyle) {
        JToggleButton btn = new JToggleButton(text);
        btn.setFont(new Font(UiTheme.UI_FONT_FAMILY, fontStyle, 12));
        btn.setToolTipText(tooltip);
        btn.setFocusPainted(false);
        btn.setMargin(new java.awt.Insets(2, 4, 2, 4));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private JToggleButton createAlignToggle(
            String text,
            TextStyle.TextAlignment alignment,
            ButtonGroup group) {
        JToggleButton btn = new JToggleButton(text);
        btn.setFont(UiTheme.UI_FONT_SMALL);
        btn.setFocusPainted(false);
        btn.setMargin(new java.awt.Insets(2, 4, 2, 4));
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        group.add(btn);
        btn.addActionListener(e -> applyTextStyleChange(st -> st.withAlignment(alignment)));
        return btn;
    }

    private JComboBox<StrokeStyle> createStrokeStyleCombo() {
        JComboBox<StrokeStyle> combo = new JComboBox<>(StrokeStyle.values());
        combo.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(
                    JList<?> list, Object value, int index, boolean isSelected, boolean cellHasFocus) {
                super.getListCellRendererComponent(list, value, index, isSelected, cellHasFocus);
                if (value instanceof StrokeStyle style) {
                    setText(switch (style) {
                        case SOLID -> "实线 (Solid)";
                        case DASHED -> "虚线 (Dashed)";
                        case DOTTED -> "点线 (Dotted)";
                        case DASH_DOT -> "点划线 (Dash-Dot)";
                    });
                }
                return this;
            }
        });
        return combo;
    }

    private JButton createActionButton(javax.swing.Action action, String label) {
        JButton btn = new JButton(action);
        btn.setText(label);
        btn.setIcon(null);
        btn.setFont(UiTheme.UI_FONT_SMALL);
        btn.setFocusPainted(false);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return btn;
    }

    private static JSpinner createCoordSpinner(double min, double max) {
        double initial = clampDouble(0.0, min, max);
        JSpinner spinner = new JSpinner(new SpinnerNumberModel(initial, min, max, 1.0));
        spinner.setEditor(new JSpinner.NumberEditor(spinner, "0.#"));
        return spinner;
    }

    private static String[] buildFontFamilyList() {
        Set<String> families = new LinkedHashSet<>();
        families.add(TextStyle.DEFAULT_FONT_FAMILY);
        families.add(Font.SERIF);
        families.add(Font.MONOSPACED);
        families.add(UiTheme.UI_FONT_FAMILY);
        try {
            for (String f : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
                if (f != null && !f.isBlank()) {
                    families.add(f);
                }
            }
        } catch (Throwable ignored) {
            // Keep logical fonts in minimal headless environments.
        }
        return families.toArray(String[]::new);
    }

    private static void ensureComboContains(JComboBox<String> combo, String value) {
        if (value == null || value.isBlank()) {
            return;
        }
        for (int i = 0; i < combo.getItemCount(); i++) {
            if (value.equals(combo.getItemAt(i))) {
                return;
            }
        }
        combo.addItem(value);
    }

    private static double clampDouble(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private void attachPresentationListener(Presentation presentation) {
        if (observedPresentation != null) {
            observedPresentation.removeListener(presentationListener);
        }
        observedPresentation = presentation;
        if (observedPresentation != null) {
            observedPresentation.addListener(presentationListener);
        }
    }

    /**
     * Reusable X / Y / W / H spinner block for rectangular elements.
     */
    private final class GeometryControls {
        final JPanel panel;
        final JSpinner xSpinner;
        final JSpinner ySpinner;
        final JSpinner wSpinner;
        final JSpinner hSpinner;

        GeometryControls(boolean imageAspectAware) {
            panel = createSection("位置与尺寸");
            xSpinner = createCoordSpinner(-2000.0, 4000.0);
            ySpinner = createCoordSpinner(-2000.0, 4000.0);
            wSpinner = createCoordSpinner(ResizeCalculator.MIN_SIZE, 4000.0);
            hSpinner = createCoordSpinner(ResizeCalculator.MIN_SIZE, 4000.0);

            xSpinner.addChangeListener(e -> commit(false, false, imageAspectAware));
            ySpinner.addChangeListener(e -> commit(false, false, imageAspectAware));
            wSpinner.addChangeListener(e -> commit(true, false, imageAspectAware));
            hSpinner.addChangeListener(e -> commit(false, true, imageAspectAware));

            JPanel grid = new JPanel(new GridLayout(2, 2, 6, 6));
            grid.setOpaque(false);
            grid.setAlignmentX(Component.LEFT_ALIGNMENT);
            grid.add(compactField("X", xSpinner));
            grid.add(compactField("Y", ySpinner));
            grid.add(compactField("W", wSpinner));
            grid.add(compactField("H", hSpinner));
            panel.add(grid);
        }

        void setBounds(Rectangle2D bounds) {
            xSpinner.setValue(clampDouble(bounds.getX(), -2000.0, 4000.0));
            ySpinner.setValue(clampDouble(bounds.getY(), -2000.0, 4000.0));
            wSpinner.setValue(clampDouble(bounds.getWidth(), ResizeCalculator.MIN_SIZE, 4000.0));
            hSpinner.setValue(clampDouble(bounds.getHeight(), ResizeCalculator.MIN_SIZE, 4000.0));
        }

        private void commit(boolean widthEdited, boolean heightEdited, boolean imageAspectAware) {
            if (updatingUi) {
                return;
            }
            double x = ((Number) xSpinner.getValue()).doubleValue();
            double y = ((Number) ySpinner.getValue()).doubleValue();
            double w = Math.max(ResizeCalculator.MIN_SIZE, ((Number) wSpinner.getValue()).doubleValue());
            double h = Math.max(ResizeCalculator.MIN_SIZE, ((Number) hSpinner.getValue()).doubleValue());

            Optional<SlideElement> selectedOpt = controller.getSelectedElement();
            if (selectedOpt.isEmpty()) {
                return;
            }
            SlideElement selected = selectedOpt.get();
            if (selected instanceof ShapeElement shape && shape.getShapeType() == ShapeType.CIRCLE) {
                if (widthEdited) {
                    h = w;
                } else if (heightEdited) {
                    w = h;
                }
            } else if (imageAspectAware && selected instanceof ImageElement img
                    && imageKeepAspectCheck != null && imageKeepAspectCheck.isSelected()) {
                double ratio = img.getNaturalAspectRatio();
                if (widthEdited) {
                    h = Math.max(ResizeCalculator.MIN_SIZE, w / ratio);
                } else if (heightEdited) {
                    w = Math.max(ResizeCalculator.MIN_SIZE, h * ratio);
                }
            }
            controller.updateSelectedElementBounds(new Rectangle2D.Double(x, y, w, h));
        }
    }
}
