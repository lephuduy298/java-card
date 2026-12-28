package vn.transport.backend.security.storage;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.SecureRandom;
import java.util.*;

/** Explicit key-file loading/creation. No auto-generation during application startup. */
public final class DatabaseKeyRing {
    private DatabaseKeyRing(){}
    public static DatabaseCipher load(Path path)throws IOException{
        if(!Files.isRegularFile(path)||Files.size(path)>65536)throw new IOException("Thiếu file khóa database hợp lệ; không tự tạo khóa thay thế.");
        Properties props=new Properties();
        try(Reader reader=Files.newBufferedReader(path,StandardCharsets.UTF_8)){props.load(reader);}
        var keys=new LinkedHashMap<String,byte[]>();byte[] lookup=null;
        try{
            if(!"1".equals(props.getProperty("format")))throw new IllegalArgumentException();
            for(String name:props.stringPropertyNames()){
                if(name.startsWith("data."))keys.put(name.substring(5),Base64.getDecoder().decode(props.getProperty(name)));
                else if(!Set.of("format","active","lookup").contains(name))throw new IllegalArgumentException();
            }
            lookup=Base64.getDecoder().decode(props.getProperty("lookup",""));
            return new DatabaseCipher(props.getProperty("active"),keys,lookup);
        }catch(IllegalArgumentException ex){throw new IOException("File khóa database không hợp lệ.");}
        finally{for(byte[] value:keys.values())Arrays.fill(value,(byte)0);if(lookup!=null)Arrays.fill(lookup,(byte)0);props.clear();}
    }
    /** Call only as an explicit provisioning operation, never as a missing-key fallback. */
    public static void createNew(Path path)throws IOException{
        Path absolute=path.toAbsolutePath().normalize(),parent=absolute.getParent();
        if(parent==null)throw new IOException("Đường dẫn file khóa không hợp lệ.");
        Files.createDirectories(parent);SecureRandom rng=new SecureRandom();byte[] data=new byte[32],lookup=new byte[32];
        rng.nextBytes(data);rng.nextBytes(lookup);
        try{
            String text="format=1\nactive=v1\ndata.v1="+Base64.getEncoder().encodeToString(data)+"\nlookup="+Base64.getEncoder().encodeToString(lookup)+"\n";
            FileAttribute<?>[] attributes;
            if(Files.getFileStore(parent).supportsFileAttributeView("posix"))
                attributes=new FileAttribute<?>[]{PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------"))};
            else if(Files.getFileStore(parent).supportsFileAttributeView("acl"))
                // Windows inherits the operator-protected directory ACL. Do not replace
                // ACLs: service/restricted tokens may need more than the account SID.
                attributes=new FileAttribute<?>[0];
            else throw new IOException("Filesystem không hỗ trợ quyền riêng cho file khóa.");
            byte[] encoded=text.getBytes(StandardCharsets.UTF_8);
            try(FileChannel channel=FileChannel.open(absolute,Set.of(StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE),attributes)){
                ByteBuffer buffer=ByteBuffer.wrap(encoded);while(buffer.hasRemaining())channel.write(buffer);channel.force(true);
            }finally{Arrays.fill(encoded,(byte)0);}
        }finally{Arrays.fill(data,(byte)0);Arrays.fill(lookup,(byte)0);}
    }
}
