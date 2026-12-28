package vn.transport.backend.common;

import java.nio.file.Path;
import vn.transport.backend.issuance.TerminalBootstrap;

/** Resolve explicit project paths consistently from the IDE or backend working directory. */
public final class ProjectFiles {
    private ProjectFiles() { }
    public static Path resolve(String value) {
        if(value.startsWith("project:"))return TerminalBootstrap.projectRoot().resolve(value.substring(8)).normalize();
        return Path.of(value).toAbsolutePath().normalize();
    }
}
