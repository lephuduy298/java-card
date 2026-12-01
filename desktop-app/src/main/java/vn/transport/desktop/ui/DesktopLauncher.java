package vn.transport.desktop.ui;
/** Plain Java entry point for IDE Run, avoiding the Java launcher's special JavaFX module check. */
public final class DesktopLauncher {
    private DesktopLauncher() { }
    public static void main(String[] args) {
        System.setProperty("javafx.cachedir",vn.transport.desktop.application.DesktopPaths.root().resolve(".local/javafx-cache").toString());
        TransportApp.main(args);
    }
}
