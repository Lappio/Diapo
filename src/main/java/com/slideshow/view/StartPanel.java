package com.slideshow.view;

import com.slideshow.controller.AppController;
import com.slideshow.editor.RecentDocuments.Entry;
import com.slideshow.editor.RecentDocuments;
import com.slideshow.model.DeckTemplate;
import com.slideshow.render.RenderContext;
import com.slideshow.render.SlideRenderer;
import com.slideshow.view.FlatButton.Style;
import com.slideshow.view.UiTheme.IconKind;
import java.awt.BasicStroke;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.Graphics;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import javax.swing.AbstractAction;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComponent;
import javax.swing.JLabel;
import javax.swing.JMenuItem;
import javax.swing.JPanel;
import javax.swing.JPopupMenu;
import javax.swing.JScrollPane;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingConstants;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.plaf.basic.BasicTextFieldUI;

/** Home, template gallery and local file library share a single application window. */
final class StartPanel extends JPanel {
    private enum Page { HOME, NEW, RECENT }

    private final AppController controller;
    private final RecentDocuments documents;
    private final Runnable resume;
    private final Map<Page, FlatButton> navigation = new EnumMap<>(Page.class);
    private final Map<DeckTemplate, BufferedImage> previews = new EnumMap<>(DeckTemplate.class);
    private final JPanel body = panel();
    private final JLabel heading = label("开始", 28, true);
    private final JLabel status = label("", 12, false);
    private final JTextField search = new JTextField();
    private final JButton back;
    private Page page = Page.HOME;
    private boolean favorites;
    private boolean ascending;
    private boolean collapsed;

    StartPanel(AppController controller, ActionRegistry actions, RecentDocuments documents, Runnable resume) {
        super(new BorderLayout());
        this.controller = controller;
        this.resume = resume;
        this.documents = documents;
        setBackground(Color.WHITE);
        back = button("返回编辑", IconKind.BACK, Style.OUTLINE, resume);
        add(sidebar(actions), BorderLayout.WEST);

        JPanel main = panel();
        main.setBorder(BorderFactory.createEmptyBorder(30, 38, 16, 38));
        JPanel header = panel();
        header.add(heading, BorderLayout.WEST);
        header.add(searchBox(), BorderLayout.EAST);
        header.setBorder(BorderFactory.createEmptyBorder(0, 0, 24, 0));
        main.add(header, BorderLayout.NORTH);
        main.add(body, BorderLayout.CENTER);
        status.setForeground(UiTheme.TEXT_MUTED);
        main.add(status, BorderLayout.SOUTH);
        add(main, BorderLayout.CENTER);

        int shortcut = Toolkit.getDefaultToolkit().getMenuShortcutKeyMaskEx();
        bind(KeyEvent.VK_N, shortcut, () -> create(DeckTemplate.BLANK));
        bind(KeyEvent.VK_O, shortcut, this::open);
        bind(KeyEvent.VK_F, shortcut, () -> {
            search.requestFocusInWindow();
            search.selectAll();
        });
        bind(KeyEvent.VK_ESCAPE, 0, () -> {
            if (!search.getText().isEmpty()) {
                search.setText("");
            } else if (page != Page.HOME) {
                navigate(Page.HOME);
            } else if (back.isVisible()) {
                resume.run();
            }
        });
    }

    void enter(boolean editing) {
        back.setVisible(editing);
        status.setText("");
        navigate(Page.HOME);
    }

    void setStatus(String message) {
        status.setText(message);
    }

    private JPanel sidebar(ActionRegistry actions) {
        JPanel rail = new JPanel();
        rail.setLayout(new BoxLayout(rail, BoxLayout.Y_AXIS));
        rail.setBackground(new Color(0xF5F5F7));
        rail.setPreferredSize(new Dimension(182, 0));
        rail.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 0, 1, UiTheme.BORDER_SUBTLE),
                BorderFactory.createEmptyBorder(31, 14, 20, 14)));
        JLabel logo = label("SlideShow", 19, true);
        logo.setIcon(UiTheme.createIcon(IconKind.LOGO, 32, UiTheme.ACCENT));
        logo.setIconTextGap(9);
        logo.setBorder(BorderFactory.createEmptyBorder(0, 7, 0, 0));
        rail.add(logo);
        rail.add(Box.createVerticalStrut(41));
        addNav(rail, Page.HOME, "开始", IconKind.HOME);
        addNav(rail, Page.NEW, "新建", IconKind.PLUS);
        addNav(rail, Page.RECENT, "最近使用", IconKind.CLOCK);
        addRailButton(rail, button("打开文件", IconKind.OPEN_FILE, Style.PLAIN, this::open));
        rail.add(Box.createVerticalGlue());
        addRailButton(rail, back);
        addRailButton(rail, button("快捷键", IconKind.HELP, Style.PLAIN,
                () -> actions.shortcutsHelpAction.actionPerformed(new ActionEvent(this, 0, "help"))));
        return rail;
    }

    private void addNav(JPanel rail, Page target, String name, IconKind icon) {
        FlatButton item = button(name, icon, Style.PLAIN, () -> navigate(target));
        item.setSelectedIcon(UiTheme.createIcon(icon, 19, UiTheme.ACCENT));
        navigation.put(target, item);
        addRailButton(rail, item);
    }

    private static void addRailButton(JPanel rail, JButton item) {
        item.setMaximumSize(new Dimension(164, 45));
        item.setPreferredSize(new Dimension(150, 45));
        item.setHorizontalAlignment(SwingConstants.LEFT);
        item.setAlignmentX(LEFT_ALIGNMENT);
        item.setIconTextGap(15);
        item.setFont(UiTheme.UI_FONT.deriveFont(15f));
        rail.add(item);
        rail.add(Box.createVerticalStrut(6));
    }

    private JPanel searchBox() {
        JPanel box = new JPanel(new BorderLayout(9, 0)) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0xF5F5F7));
                g.fillRoundRect(0, 0, getWidth(), getHeight(), 16, 16);
                g.dispose();
            }
        };
        box.setPreferredSize(new Dimension(260, 40));
        box.setBorder(BorderFactory.createEmptyBorder(0, 13, 0, 10));
        box.add(new JLabel(UiTheme.createIcon(IconKind.SEARCH, 17, UiTheme.TEXT_MUTED)), BorderLayout.WEST);
        search.setUI(new BasicTextFieldUI());
        search.setOpaque(false);
        search.setBorder(BorderFactory.createEmptyBorder());
        search.setFont(UiTheme.UI_FONT.deriveFont(14f));
        search.getAccessibleContext().setAccessibleName("搜索文稿");
        JLabel hint = label("搜索文稿", 14, false);
        hint.setForeground(UiTheme.TEXT_MUTED);
        search.setLayout(new BorderLayout());
        search.add(hint);
        FlatButton clear = new FlatButton("×", Style.PLAIN, () -> search.setText(""));
        clear.setBorder(BorderFactory.createEmptyBorder(0, 5, 0, 5));
        clear.setFont(UiTheme.UI_FONT.deriveFont(18f));
        clear.setToolTipText("清空搜索");
        clear.setVisible(false);
        box.add(clear, BorderLayout.EAST);
        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { changed(); }
            @Override public void removeUpdate(DocumentEvent e) { changed(); }
            @Override public void changedUpdate(DocumentEvent e) { changed(); }

            private void changed() {
                boolean empty = search.getText().isEmpty();
                hint.setVisible(empty);
                clear.setVisible(!empty);
                refresh();
            }
        });
        search.addActionListener(e -> {
            if (search.getText().isBlank()) {
                return;
            }
            List<Entry> matches = documents.find(search.getText(), favorites);
            if (!matches.isEmpty()) {
                openRecent(ascending ? matches.getLast() : matches.getFirst());
            }
        });
        box.add(search, BorderLayout.CENTER);
        return box;
    }

    private void navigate(Page target) {
        page = target;
        favorites = false;
        search.setText("");
        navigation.forEach((key, item) -> {
            item.setSelected(key == target);
            item.setForeground(key == target ? UiTheme.ACCENT : UiTheme.TEXT_SECONDARY);
        });
        refresh();
    }

    private void refresh() {
        boolean searching = !search.getText().isBlank();
        heading.setText(searching ? "搜索结果" : switch (page) {
            case HOME -> "开始";
            case NEW -> "新建演示文稿";
            case RECENT -> "我的文稿";
        });
        body.removeAll();
        if (!searching && page == Page.NEW) {
            body.add(scroll(gallery(true)), BorderLayout.CENTER);
        } else {
            if (!searching && page == Page.HOME) {
                body.add(gallery(false), BorderLayout.NORTH);
            }
            body.add(library(), BorderLayout.CENTER);
        }
        body.revalidate();
        body.repaint();
    }

    private JPanel gallery(boolean all) {
        JPanel panel = panel();
        if (!all) {
            JPanel title = panel();
            JPanel shortcuts = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
            shortcuts.setOpaque(false);
            FlatButton toggle = button("新建演示文稿", collapsed ? IconKind.NEXT : IconKind.DOWN, Style.PLAIN, () -> {
                collapsed = !collapsed;
                refresh();
            });
            toggle.setFont(UiTheme.UI_FONT_BOLD.deriveFont(17f));
            toggle.setBorder(BorderFactory.createEmptyBorder(4, 0, 4, 6));
            toggle.setToolTipText(collapsed ? "展开模板" : "收起模板");
            shortcuts.add(toggle);
            if (collapsed) {
                shortcuts.add(Box.createHorizontalStrut(14));
                shortcuts.add(button("空白演示文稿", IconKind.PLUS, Style.OUTLINE,
                        () -> create(DeckTemplate.BLANK)));
            }
            title.add(shortcuts, BorderLayout.WEST);
            FlatButton more = button("全部模板", IconKind.NEXT, Style.PLAIN, () -> navigate(Page.NEW));
            more.setHorizontalTextPosition(SwingConstants.LEFT);
            more.setForeground(UiTheme.TEXT_SECONDARY);
            more.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 4));
            title.add(more, BorderLayout.EAST);
            title.setBorder(BorderFactory.createEmptyBorder(0, 0, 12, 0));
            panel.add(title, BorderLayout.NORTH);
            if (collapsed) {
                return panel;
            }
        }
        JPanel grid = new JPanel(new GridLayout(0, 4, 18, 20)) {
            @Override
            public Dimension getPreferredSize() {
                int w = Math.max(640, body.getWidth());
                int rowHeight = Math.min(210, (w - 54) * 9 / 64 + 42);
                return new Dimension(0, all ? 2 * rowHeight + 20 : rowHeight);
            }
        };
        grid.setOpaque(false);
        for (DeckTemplate template : DeckTemplate.values()) {
            grid.add(tile(template));
            if (!all && grid.getComponentCount() == 4) {
                break;
            }
        }
        panel.add(grid, all ? BorderLayout.NORTH : BorderLayout.CENTER);
        panel.setBorder(BorderFactory.createEmptyBorder(0, 0, 27, 0));
        return panel;
    }

    private JButton tile(DeckTemplate template) {
        BufferedImage cover = previews.computeIfAbsent(template, key -> {
            var deck = key.create();
            return new SlideRenderer().renderToImage(deck.getSlide(0),
                    RenderContext.forPresentation(deck, RenderContext.RenderMode.EDIT), 640, 360);
        });
        JButton tile = new JButton(template.title()) {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                    int w = Math.min(getWidth() - 6, (getHeight() - 40) * 16 / 9);
                    int h = w * 9 / 16;
                    int x = (getWidth() - w) / 2;
                    if (w < 1) {
                        return;
                    }
                    boolean active = hasFocus() || getModel().isRollover();
                    var bounds = new RoundRectangle2D.Double(x, 3, w, h, 14, 14);
                    g.setColor(new Color(0, 0, 0, 13));
                    g.fillRoundRect(x, 5, w, h, 14, 14);
                    var clip = g.getClip();
                    g.clip(bounds);
                    g.drawImage(cover, x, 3, w, h, null);
                    g.setClip(clip);
                    if (template == DeckTemplate.BLANK) {
                        UiTheme.createIcon(IconKind.PLUS, 32, UiTheme.ACCENT)
                                .paintIcon(this, g, x + w / 2 - 16, h / 2 - 13);
                    }
                    g.setColor(active ? UiTheme.ACCENT : UiTheme.BORDER_COLOR);
                    g.setStroke(new BasicStroke(active ? 2 : 1));
                    g.draw(bounds);
                    g.setColor(active ? UiTheme.ACCENT : UiTheme.TEXT_PRIMARY);
                    g.setFont(UiTheme.UI_FONT.deriveFont(14f));
                    g.drawString(getText(), x + 1, h + 28);
                } finally {
                    g.dispose();
                }
            }
        };
        tile.setContentAreaFilled(false);
        tile.setOpaque(false);
        tile.setBorderPainted(false);
        tile.setRolloverEnabled(true);
        tile.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        tile.addActionListener(e -> create(template));
        return tile;
    }

    private JPanel library() {
        JPanel library = panel();
        JPanel controls = panel();
        JPanel tabs = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
        tabs.setOpaque(false);
        tabs.add(tab("最近使用", false));
        tabs.add(Box.createHorizontalStrut(24));
        tabs.add(tab("收藏夹", true));
        controls.add(tabs, BorderLayout.NORTH);
        JPanel columns = panel();
        columns.setBorder(BorderFactory.createEmptyBorder(9, 14, 9, 7));
        JLabel name = label("名称", 13, false);
        name.setForeground(UiTheme.TEXT_MUTED);
        columns.add(name, BorderLayout.WEST);
        FlatButton order = button("上次打开时间", ascending ? IconKind.MOVE_UP : IconKind.MOVE_DOWN, Style.PLAIN, () -> {
            ascending = !ascending;
            refresh();
        });
        order.setPreferredSize(new Dimension(233, 25));
        order.setHorizontalAlignment(SwingConstants.LEFT);
        order.setHorizontalTextPosition(SwingConstants.LEFT);
        order.setBorder(BorderFactory.createEmptyBorder());
        order.setForeground(UiTheme.TEXT_MUTED);
        columns.add(order, BorderLayout.EAST);
        columns.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 1, 0, UiTheme.BORDER_SUBTLE), columns.getBorder()));
        controls.add(columns, BorderLayout.SOUTH);
        library.add(controls, BorderLayout.NORTH);
        List<Entry> entries = documents.find(search.getText(), favorites);
        if (entries.isEmpty()) {
            library.add(emptyState(), BorderLayout.CENTER);
        } else {
            JPanel rows = panel();
            rows.setLayout(new BoxLayout(rows, BoxLayout.Y_AXIS));
            for (Entry entry : ascending ? entries.reversed() : entries) {
                rows.add(row(entry));
            }
            library.add(scroll(rows), BorderLayout.CENTER);
        }
        return library;
    }

    private JButton tab(String text, boolean starred) {
        FlatButton tab = new FlatButton(text, Style.TAB, () -> {
            favorites = starred;
            refresh();
        });
        tab.setSelected(favorites == starred);
        tab.setFont(UiTheme.UI_FONT_BOLD.deriveFont(16f));
        tab.setForeground(tab.isSelected() ? UiTheme.ACCENT : UiTheme.TEXT_SECONDARY);
        tab.setBorder(BorderFactory.createEmptyBorder(8, 2, 12, 2));
        return tab;
    }

    private JPanel row(Entry entry) {
        JPanel row = panel();
        row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 68));
        row.setPreferredSize(new Dimension(0, 68));
        row.setBorder(BorderFactory.createMatteBorder(0, 0, 1, 0, UiTheme.BORDER_SUBTLE));
        FlatButton open = new FlatButton("", Style.PLAIN, () -> openRecent(entry));
        open.setLayout(new BorderLayout(14, 0));
        open.setToolTipText(entry.path().toString());
        open.getAccessibleContext().setAccessibleName(entry.path().toString());
        open.add(new JLabel(UiTheme.createIcon(IconKind.LOGO, 32, UiTheme.ACCENT)), BorderLayout.WEST);
        JPanel info = new JPanel(new GridLayout(2, 1));
        info.setOpaque(false);
        info.add(label(entry.path().getFileName().toString(), 15, true));
        JLabel directory = label(entry.path().getParent().toString(), 12, false);
        directory.setForeground(UiTheme.TEXT_MUTED);
        info.add(directory);
        open.add(info, BorderLayout.CENTER);
        JLabel time = label(relativeTime(entry.opened()), 13, false);
        time.setPreferredSize(new Dimension(134, 24));
        time.setForeground(UiTheme.TEXT_SECONDARY);
        open.add(time, BorderLayout.EAST);
        row.add(open, BorderLayout.CENTER);

        JPanel tools = new JPanel(new FlowLayout(FlowLayout.RIGHT, 3, 14));
        tools.setOpaque(false);
        FlatButton star = new FlatButton("", Style.PLAIN, () -> editEntry(entry, false));
        star.setToolTipText(entry.favorite() ? "取消收藏" : "添加到收藏夹");
        star.getAccessibleContext().setAccessibleName(star.getToolTipText());
        star.setIcon(UiTheme.createIcon(entry.favorite() ? IconKind.SAVED : IconKind.STAR,
                18, entry.favorite() ? UiTheme.ACCENT : UiTheme.TEXT_MUTED));
        tools.add(star);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem remove = new JMenuItem("从列表移除");
        remove.addActionListener(event -> editEntry(entry, true));
        menu.add(remove);
        FlatButton more = button("", IconKind.MORE, Style.PLAIN, () -> menu.show(tools, 0, tools.getHeight()));
        more.setToolTipText("更多操作");
        more.getAccessibleContext().setAccessibleName(more.getToolTipText());
        tools.add(more);
        row.add(tools, BorderLayout.EAST);
        return row;
    }

    private void editEntry(Entry entry, boolean remove) {
        try {
            if (remove) {
                documents.remove(entry);
            } else {
                documents.toggleFavorite(entry);
            }
        } catch (IOException ex) {
            setStatus("无法保存历史记录：" + ex.getMessage());
        }
        refresh();
    }

    private JPanel emptyState() {
        JPanel empty = new JPanel(new java.awt.GridBagLayout());
        empty.setOpaque(false);
        JPanel stack = panel();
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        boolean filtering = !search.getText().isBlank();
        IconKind icon = filtering ? IconKind.SEARCH : favorites ? IconKind.STAR : IconKind.CLOCK;
        JLabel illustration = new JLabel() {
            @Override
            protected void paintComponent(Graphics graphics) {
                Graphics2D g = (Graphics2D) graphics.create();
                try {
                    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                    g.rotate(-0.15, 58, 32);
                    g.setColor(new Color(0xFFDAC7));
                    g.fillRoundRect(9, 9, 78, 48, 9, 9);
                    g.rotate(0.15, 58, 32);
                    g.setColor(new Color(0xFFF6F1));
                    g.fillRoundRect(22, 13, 78, 48, 9, 9);
                    g.setColor(new Color(0xF7AE91));
                    g.setStroke(new BasicStroke(1.5f));
                    g.drawRoundRect(22, 13, 78, 48, 9, 9);
                    UiTheme.createIcon(IconKind.PLAY, 24, new Color(0xF7855C)).paintIcon(this, g, 48, 25);
                    g.setColor(Color.WHITE);
                    g.fillOval(78, 39, 32, 32);
                    UiTheme.createIcon(icon, 28, UiTheme.ACCENT).paintIcon(this, g, 80, 41);
                } finally {
                    g.dispose();
                }
            }
        };
        illustration.setPreferredSize(new Dimension(118, 72));
        illustration.setMaximumSize(illustration.getPreferredSize());
        illustration.setAlignmentX(CENTER_ALIGNMENT);
        stack.add(illustration);
        stack.add(Box.createVerticalStrut(12));
        JLabel message = label(filtering ? "没有找到匹配的文稿" : favorites ? "还没有收藏的文稿" : "还没有最近使用的文稿", 15, true);
        message.setAlignmentX(CENTER_ALIGNMENT);
        stack.add(message);
        stack.add(Box.createVerticalStrut(12));
        FlatButton action = filtering
                ? new FlatButton("清空搜索", Style.OUTLINE, () -> search.setText(""))
                : favorites ? new FlatButton("查看最近使用", Style.OUTLINE, () -> { favorites = false; refresh(); })
                : button("打开本地文稿", IconKind.OPEN_FILE, Style.PRIMARY, this::open);
        action.setAlignmentX(CENTER_ALIGNMENT);
        stack.add(action);
        empty.add(stack);
        return empty;
    }

    private void create(DeckTemplate template) {
        controller.newFromTemplate(template, controller.getOwnerWindow());
    }

    private void open() {
        controller.openPresentation(controller.getOwnerWindow());
    }

    private void openRecent(Entry entry) {
        Path path = entry.path();
        Path current = controller.getSession().getFilePath();
        if (current != null && current.toAbsolutePath().normalize().equals(path)) {
            resume.run();
            return;
        }
        controller.confirmAndRun(controller.getOwnerWindow(),
                () -> controller.openPresentationFile(path, controller.getOwnerWindow()));
    }

    private static String relativeTime(Instant time) {
        long minutes = Duration.between(time, Instant.now()).toMinutes();
        if (minutes < 1) {
            return "刚刚";
        }
        if (minutes < 60) {
            return minutes + " 分钟前";
        }
        if (minutes < 1440) {
            return minutes / 60 + " 小时前";
        }
        return DateTimeFormatter.ofPattern("yyyy/MM/dd").withZone(ZoneId.systemDefault()).format(time);
    }

    private static JPanel panel() {
        JPanel panel = new JPanel(new BorderLayout());
        panel.setOpaque(false);
        return panel;
    }

    private static JScrollPane scroll(JComponent content) {
        JScrollPane pane = new JScrollPane(content, JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED,
                JScrollPane.HORIZONTAL_SCROLLBAR_NEVER);
        pane.setBorder(BorderFactory.createEmptyBorder());
        pane.getViewport().setBackground(Color.WHITE);
        pane.getVerticalScrollBar().setUnitIncrement(22);
        return pane;
    }

    private static JLabel label(String text, int size, boolean bold) {
        JLabel label = new JLabel(text);
        label.setFont(UiTheme.UI_FONT.deriveFont(bold ? Font.BOLD : Font.PLAIN, size));
        label.setForeground(UiTheme.TEXT_PRIMARY);
        return label;
    }

    private static FlatButton button(String text, IconKind icon, Style style, Runnable action) {
        FlatButton button = new FlatButton(text, style, action);
        button.setIcon(UiTheme.createIcon(icon, 19, style == Style.PRIMARY ? Color.WHITE : UiTheme.ICON_COLOR));
        return button;
    }

    private void bind(int key, int mask, Runnable action) {
        KeyStroke stroke = KeyStroke.getKeyStroke(key, mask);
        getInputMap(WHEN_IN_FOCUSED_WINDOW).put(stroke, stroke);
        getActionMap().put(stroke, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent event) {
                action.run();
            }
        });
    }
}
