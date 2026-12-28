package vn.transport.desktop.card.transport;

import java.io.IOException;
import java.nio.file.*;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.*;
import org.junit.jupiter.api.io.TempDir;
import vn.transport.desktop.application.DesktopPaths;
import static org.junit.jupiter.api.Assertions.*;

class NativeDemoBootstrapTest {
    @TempDir Path directory;
    private Path executable(Path path)throws IOException{Files.createDirectories(path.getParent());return Files.createFile(path);}

    @Test void fallsBackToWindowsPowerShellWhenIdeHasNoPwshOnItsPath()throws Exception{
        Path host=executable(directory.resolve("System32/WindowsPowerShell/v1.0/powershell.exe"));
        assertEquals(host,NativeDemoBootstrap.powerShell(Map.of("SystemRoot",directory.toString(),"Path",directory.resolve("jdk/bin").toString())));
    }
    @Test void supportsPowerShell7InstalledInACustomPath()throws Exception{
        Path host=executable(directory.resolve("custom tools/pwsh.exe"));
        assertEquals(host,NativeDemoBootstrap.powerShell(Map.of("Path",'"'+host.getParent().toString()+'"')));
    }
    @Test void reportsMissingHostsBeforeTryingToStartAVm(){
        assertThrows(IOException.class,()->NativeDemoBootstrap.powerShell(Map.of("SystemRoot",directory.toString())));
    }
    @Test @EnabledOnOs(OS.WINDOWS)
    void projectHelperParsesOnWindowsPowerShellWithoutStartingAVm()throws Exception{
        Path host=NativeDemoBootstrap.powerShell(Map.of("SystemRoot",System.getenv("SystemRoot")));
        Path script=directory.resolve("compatibility.ps1");
        String helper=DesktopPaths.root().resolve("tools/native-demo.ps1").toString().replace("'","''");
        Files.writeString(script,"$ErrorActionPreference='Stop'\n$tokens=$null;$errors=$null\n"+
            "[System.Management.Automation.Language.Parser]::ParseFile('"+helper+"',[ref]$tokens,[ref]$errors) | Out-Null\n"+
            "if($errors.Count){throw ($errors | Out-String)}\n"+
            "$raw='{\"vmStarted\":\"2026-12-25T16:47:21.9660414Z\",\"phase\":\"ready\"}'\n"+
            "$saved=if((Get-Command ConvertFrom-Json).Parameters.ContainsKey('DateKind')){$raw | ConvertFrom-Json -DateKind String}else{$raw | ConvertFrom-Json}\n"+
            "if($saved.vmStarted -isnot [string] -or $saved.phase -ne 'ready'){throw 'State changed during parsing'}\n"+
            "if([DateTimeOffset]::Parse($saved.vmStarted).ToString('o') -ne '2026-12-25T16:47:21.9660414+00:00'){throw 'State timestamp changed'}\n"+
            "Write-Output 'compatible'\n");
        Path output=directory.resolve("output.log");
        Process process=new ProcessBuilder(host.toString(),"-NoProfile","-NonInteractive","-ExecutionPolicy","RemoteSigned","-File",script.toString())
            .redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try{
            assertTrue(process.waitFor(20,TimeUnit.SECONDS));
            assertEquals(0,process.exitValue(),Files.readString(output));
            assertTrue(Files.readString(output).contains("compatible"));
        }finally{process.destroy();}
    }
}
