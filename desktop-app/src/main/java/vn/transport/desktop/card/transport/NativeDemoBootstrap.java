package vn.transport.desktop.card.transport;

import java.io.IOException;
import java.nio.file.*;
import java.io.File;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.TimeUnit;
import vn.transport.desktop.application.DesktopPaths;

/** Starts only the project-owned VM; the helper validates ownership before reusing its port. */
final class NativeDemoBootstrap {
    private NativeDemoBootstrap() { }
    static Path powerShell(Map<String,String> environment)throws IOException{
        var candidates=new ArrayList<Path>();
        String programFiles=environment.get("ProgramFiles");
        if(programFiles!=null&&!programFiles.isBlank())candidates.add(Path.of(programFiles,"PowerShell","7","pwsh.exe"));
        String search=environment.getOrDefault("PATH",environment.getOrDefault("Path",""));
        for(String entry:search.split(java.util.regex.Pattern.quote(File.pathSeparator))){
            String directory=entry.strip().replace("\"","");
            if(!directory.isEmpty())try{candidates.add(Path.of(directory,"pwsh.exe"));}catch(InvalidPathException ignored){}
        }
        String windows=environment.getOrDefault("SystemRoot",environment.get("WINDIR"));
        if(windows!=null&&!windows.isBlank())candidates.add(Path.of(windows,"System32","WindowsPowerShell","v1.0","powershell.exe"));
        for(Path candidate:candidates)if(Files.isRegularFile(candidate))return candidate.toAbsolutePath();
        throw new IOException("PowerShell not found. Install PowerShell 7 or restore Windows PowerShell in SystemRoot.");
    }
    static synchronized void ensureReady()throws IOException{
        Path root=DesktopPaths.root(),directory=root.resolve(".local/native-demo");
        Files.createDirectories(directory);
        Path log=directory.resolve("bootstrap.log");
        try{
            Path host=powerShell(System.getenv());
            Files.writeString(log,Instant.now()+" Starting isolated VM helper with "+host+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);
            Process helper=new ProcessBuilder(host.toString(),"-NoProfile","-NonInteractive","-ExecutionPolicy","RemoteSigned","-File",root.resolve("tools/native-demo.ps1").toString())
                .directory(root.toFile()).redirectErrorStream(true)
                .redirectOutput(ProcessBuilder.Redirect.appendTo(log.toFile())).start();
            try{
                if(!helper.waitFor(60,TimeUnit.SECONDS)){helper.destroy();throw new IOException("VM startup timeout");}
                if(helper.exitValue()!=0)throw new IOException("VM startup failed; see .local/native-demo/bootstrap.log");
            }catch(InterruptedException failure){helper.destroy();Thread.currentThread().interrupt();throw new IOException("VM startup interrupted",failure);}
        }catch(IOException failure){
            try{Files.writeString(log,Instant.now()+" "+failure+System.lineSeparator(),StandardOpenOption.CREATE,StandardOpenOption.APPEND);}
            catch(IOException logging){failure.addSuppressed(logging);}
            throw failure;
        }
    }
}
