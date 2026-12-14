package com.slideshow;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.model.Presentation;
import com.slideshow.view.MainFrame;
import com.slideshow.view.UiTheme;
import java.awt.Image;
import java.awt.Taskbar;
import java.net.URL;
import java.nio.file.Path;
import javax.swing.ImageIcon;
import javax.swing.SwingUtilities;

/**
 * Desktop entry point for the Diapo presentation editor & player.
 * Initializes crisp Java2D font/rendering settings and launches {@link MainFrame} on the EDT.
 */
public final class Main {

    private Main() {
    }

    private static void installIcon(MainFrame frame) {
        URL resource = Main.class.getResource("slideshow.png");
        if (resource == null) {
            return;
        }
        Image icon = new ImageIcon(resource).getImage();
        frame.setIconImage(icon);
        if (Taskbar.isTaskbarSupported()) {
            Taskbar taskbar = Taskbar.getTaskbar();
            if (taskbar.isSupported(Taskbar.Feature.ICON_IMAGE)) {
                taskbar.setIconImage(icon);
            }
        }
    }

    public static void main(String[] args) {
        System.setProperty("apple.awt.application.name", "Diapo");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");

        Path initialFile = (args != null && args.length > 0 && args[0] != null && !args[0].isBlank())
                ? Path.of(args[0])
                : null;

        SwingUtilities.invokeLater(() -> {
            UiTheme.installGlobalDefaults();
            DocumentSession session = new DocumentSession(new Presentation("未命名演示文稿"), null);
            AppController controller = new AppController(session);
            MainFrame frame = new MainFrame(controller);
            installIcon(frame);
            if (initialFile == null) {
                frame.showStartScreen(false);
            }
            frame.setVisible(true);

            if (initialFile != null) {
                controller.openPresentationFile(initialFile, frame);
            } else {
                frame.offerRecovery();
            }
        });
    }
}
