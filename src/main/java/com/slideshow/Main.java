package com.slideshow;

import com.slideshow.controller.AppController;
import com.slideshow.editor.DocumentSession;
import com.slideshow.model.Presentation;
import com.slideshow.view.MainFrame;
import com.slideshow.view.UiTheme;
import java.nio.file.Path;
import javax.swing.SwingUtilities;

/**
 * Desktop entry point for the SlideShow presentation editor & player.
 * Initializes crisp Java2D font/rendering settings and launches {@link MainFrame} on the EDT.
 */
public final class Main {

    private Main() {
    }

    public static void main(String[] args) {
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
            frame.setVisible(true);

            if (initialFile != null) {
                controller.openPresentationFile(initialFile, frame);
            } else {
                frame.offerRecovery();
            }
        });
    }
}
