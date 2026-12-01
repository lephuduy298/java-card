package vn.transport.desktop.ui;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
public interface BackgroundRunner { <T> void run(Callable<T> action, Consumer<T> done); }
