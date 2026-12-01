package vn.transport.desktop.bridge;
/** Compatibility alias: all normal desktop runs now open the unified application. */
@Deprecated
public final class LocalBridgeLauncher {
 private LocalBridgeLauncher() { }
 public static void main(String[] args){vn.transport.desktop.ui.DesktopLauncher.main(args);}
}
