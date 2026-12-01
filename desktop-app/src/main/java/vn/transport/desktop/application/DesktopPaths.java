package vn.transport.desktop.application;
import java.nio.file.*;
public final class DesktopPaths {
    private DesktopPaths() { }
    public static Path root() {
        Path p=Path.of("").toAbsolutePath();
        while(p!=null) { if(Files.isDirectory(p.resolve("backend"))&&Files.isDirectory(p.resolve("desktop-app"))) return p; p=p.getParent(); }
        throw new IllegalStateException("Mở JavaFX với working directory trong thư mục dự án.");
    }
}
