package vn.transport.backend.security.storage;

import java.nio.file.Path;

/** Explicit operator provisioning; never called during backend startup. */
public final class DatabaseKeyTool {
    private DatabaseKeyTool(){}
    public static void main(String[] arguments)throws Exception{
        if(arguments.length!=2||!"create".equals(arguments[0]))
            throw new IllegalArgumentException("Usage: DatabaseKeyTool create <new-key-file>");
        DatabaseKeyRing.createNew(Path.of(arguments[1]));
        System.out.println("Created database key file; existing files are never overwritten.");
    }
}
