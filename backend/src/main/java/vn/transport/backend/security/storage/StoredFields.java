package vn.transport.backend.security.storage;
import java.time.LocalDate;

/** Explicit service-layer storage adapter. Call reads only after the scope gate. */
public class StoredFields {
    private final DatabaseCipher cipher;
    public StoredFields(){this.cipher=null;}
    public StoredFields(DatabaseCipher cipher){this.cipher=java.util.Objects.requireNonNull(cipher);}
    public boolean enabled(){return cipher!=null;}
    public Object write(String table,String row,String column,Object value){return value==null?null:enabled()?cipher.encryptText(table,row,column,value.toString()):value;}
    public String readText(String table,String row,String column,Object value){return value==null?null:enabled()?cipher.decryptText(table,row,column,value.toString()):value.toString();}
    public LocalDate readDate(String table,String row,String column,Object value){String s=readText(table,row,column,value);return s==null?null:LocalDate.parse(s);}
    public Long readLong(String table,String row,String column,Object value){String s=readText(table,row,column,value);return s==null?null:Long.valueOf(s);}
    public Integer readInt(String table,String row,String column,Object value){Long n=readLong(table,row,column,value);return n==null?null:Math.toIntExact(n);}
    public byte[] writeBytes(String table,String row,String column,byte[] bytes){return enabled()?cipher.encrypt(table,row,column,bytes):bytes;}
    public byte[] readBytes(String table,String row,String column,byte[] bytes){return enabled()?cipher.decrypt(table,row,column,bytes):bytes;}
    public String lookup(String domain,String value){return value==null?null:enabled()?cipher.blindIndex(domain,value):value;}
    public String text(java.sql.ResultSet r,String table,String row,String column)throws java.sql.SQLException{return readText(table,row,column,r.getObject(column));}
    public LocalDate date(java.sql.ResultSet r,String table,String row,String column)throws java.sql.SQLException{return readDate(table,row,column,r.getObject(column));}
    public Long number(java.sql.ResultSet r,String table,String row,String column)throws java.sql.SQLException{return readLong(table,row,column,r.getObject(column));}
    public Integer integer(java.sql.ResultSet r,String table,String row,String column)throws java.sql.SQLException{return readInt(table,row,column,r.getObject(column));}
    public void audit(org.springframework.jdbc.core.JdbcTemplate db,String actor,String action,String type,String target,String reason){
        if(!enabled()){db.update("INSERT INTO audit_logs(actor,action,outcome,target_type,target_id,reason) VALUES(?,?,'SUCCESS',?,?,?)",actor,action,type,target,reason);return;}
        var generated=new org.springframework.jdbc.support.GeneratedKeyHolder();
        db.update(connection->{
            var statement=connection.prepareStatement("INSERT INTO audit_logs(actor,action,outcome,target_type,target_id) VALUES(?,?,'SUCCESS',?,?)",java.sql.Statement.RETURN_GENERATED_KEYS);
            statement.setString(1,actor);statement.setString(2,action);statement.setString(3,type);statement.setString(4,target);return statement;
        },generated);
        if(reason!=null){String row=java.util.Objects.requireNonNull(generated.getKey()).toString();db.update("UPDATE audit_logs SET reason=? WHERE id=?",write("audit_logs",row,"reason",reason),Long.valueOf(row));}
    }
}
