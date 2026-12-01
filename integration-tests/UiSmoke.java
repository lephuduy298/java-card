import javafx.application.*;
import javafx.stage.Stage;
import javafx.animation.PauseTransition;
import javafx.util.Duration;
import javafx.scene.control.*;
import javafx.scene.image.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import java.nio.file.*;
import vn.transport.desktop.ui.TransportApp;

/** Smoke check of the real JavaFX window with no PC/SC reader; run separately from unit tests. */
public final class UiSmoke extends Application {
    private TransportApp app;
    public void start(Stage stage) throws Exception {
        app = new TransportApp(); app.start(stage);
        PauseTransition delay = new PauseTransition(Duration.seconds(4));
        delay.setOnFinished(e -> {
            try {
                boolean noReader = stage.getScene().getRoot().lookupAll(".label").stream()
                    .filter(n -> n instanceof Label).map(n -> ((Label)n).getText())
                    .anyMatch(s -> s.contains("Không có đầu đọc"));
                if (!noReader) throw new AssertionError("Expected no-reader message");
                PasswordField field = (PasswordField)stage.getScene().getRoot().lookup(".password-field");
                if (field == null || !field.isDisabled() || !field.getText().isEmpty()) throw new AssertionError("PIN control state");
                WritableImage shot = stage.getScene().snapshot(null);
                BufferedImage out = new BufferedImage((int)shot.getWidth(), (int)shot.getHeight(), BufferedImage.TYPE_INT_ARGB);
                for (int y=0;y<out.getHeight();y++) for(int x=0;x<out.getWidth();x++) out.setRGB(x,y,shot.getPixelReader().getArgb(x,y));
                Path path=Path.of("integration-tests/target/ui-no-reader.png"); Files.createDirectories(path.getParent()); ImageIO.write(out,"png",path.toFile());
                System.out.println("PASS: JavaFX no-reader message, disabled/empty PIN, responsive event loop, scene snapshot");
                app.stop(); stage.close(); Platform.exit();
            } catch (Throwable error) { error.printStackTrace(); app.stop(); Platform.exit(); System.exit(1); }
        }); delay.play();
    }
    public static void main(String[] args) { launch(args); }
}
