package vn.transport.backend.maintenance;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import java.util.*;
import java.security.MessageDigest;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
import org.springframework.stereotype.Component;
import org.springframework.jdbc.core.JdbcTemplate;
import vn.transport.backend.issuance.IssuanceFailure;
/** Request payloads and confirmed card photos. No PIN or card secrets. */
@Component
public class RequestPhotoStore {
 private final JdbcTemplate db;
 @org.springframework.beans.factory.annotation.Autowired
 private vn.transport.backend.security.storage.StoredFields storage=new vn.transport.backend.security.storage.StoredFields();
 public RequestPhotoStore(JdbcTemplate db){this.db=db;}
 public record Prepared(byte[] content,String digest) { }
 public Prepared prepare(String base64) {
  try {
   if(base64==null||base64.isBlank()||base64.length()>2_800_000)throw invalid();
   byte[] raw=Base64.getDecoder().decode(base64);if(raw.length>2_000_000)throw invalid();BufferedImage source;
   try(ImageInputStream in=ImageIO.createImageInputStream(new ByteArrayInputStream(raw))) {
    var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw invalid();var reader=readers.next();
    try{reader.setInput(in);String format=reader.getFormatName();if(!format.equalsIgnoreCase("JPEG")&&!format.equalsIgnoreCase("PNG"))throw invalid();
     if((long)reader.getWidth(0)*reader.getHeight(0)>4_000_000)throw invalid();source=reader.read(0);
    }finally{reader.dispose();}
   }
   for(int size:new int[]{96,80,64,48}) {
    double scale=Math.min(1.0,(double)size/Math.max(source.getWidth(),source.getHeight()));
    var image=new BufferedImage(Math.max(1,(int)(source.getWidth()*scale)),Math.max(1,(int)(source.getHeight()*scale)),BufferedImage.TYPE_INT_RGB);
    var g=image.createGraphics();g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,image.getWidth(),image.getHeight());g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(source,0,0,image.getWidth(),image.getHeight(),null);g.dispose();
    var out=new ByteArrayOutputStream();ImageIO.write(image,"jpg",out);byte[] bytes=out.toByteArray();
    if(bytes.length<=2048)return new Prepared(bytes,HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes)));
   }throw invalid();
  }catch(IssuanceFailure e){throw e;}catch(Exception e){throw invalid();}
 }
 private IssuanceFailure invalid(){return new IssuanceFailure(400,"INVALID_PHOTO","Ảnh JPEG/PNG tối đa 2 MB, 4 triệu điểm ảnh; cần nén được xuống 2 KiB.");}
 public void saveIssuance(String id,byte[] bytes){db.update("INSERT INTO issuance_request_photos VALUES(?,?)",id,storage.writeBytes("issuance_request_photos",id,"content",bytes));}
 public byte[] issuance(String id){var rows=db.query("SELECT content FROM issuance_request_photos WHERE issuance_id=?",(r,n)->storage.readBytes("issuance_request_photos",id,"content",r.getBytes(1)),id);if(rows.isEmpty())throw new IssuanceFailure(404,"PHOTO_NOT_AVAILABLE","Ảnh tạm không còn.");return rows.getFirst();}
 public void saveOperation(UUID id,byte[] bytes){db.update("INSERT INTO operation_request_photos VALUES(?,?)",id.toString(),storage.writeBytes("operation_request_photos",id.toString(),"content",bytes));}
 public byte[] operation(UUID id){var rows=db.query("SELECT content FROM operation_request_photos WHERE operation_id=?",(r,n)->storage.readBytes("operation_request_photos",id.toString(),"content",r.getBytes(1)),id.toString());if(rows.isEmpty())throw new IssuanceFailure(404,"PHOTO_NOT_AVAILABLE","Ảnh tạm không còn hoặc phiếu đã xác nhận.");return rows.getFirst();}
 public void deleteOperation(UUID id){db.update("DELETE FROM operation_request_photos WHERE operation_id=?",id.toString());}
 public void confirmOperation(UUID id,String handle){
  byte[] bytes=operation(id);
  try{db.update("DELETE FROM card_photos WHERE card_handle=?",handle);
   db.update("INSERT INTO card_photos(card_handle,content) VALUES(?,?)",handle,storage.writeBytes("card_photos",handle,"content",bytes));
  }finally{Arrays.fill(bytes,(byte)0);}
 }
 public byte[] card(String handle,String issuanceId,String operationId){
  var confirmed=db.query("SELECT content FROM card_photos WHERE card_handle=?",(r,n)->storage.readBytes("card_photos",handle,"content",r.getBytes(1)),handle);
  if(!confirmed.isEmpty())return confirmed.getFirst();
  if(operationId!=null){var pending=db.query("SELECT content FROM operation_request_photos WHERE operation_id=?",(r,n)->storage.readBytes("operation_request_photos",operationId,"content",r.getBytes(1)),operationId);if(!pending.isEmpty())return pending.getFirst();}
  if(issuanceId!=null){var pending=db.query("SELECT content FROM issuance_request_photos WHERE issuance_id=?",(r,n)->storage.readBytes("issuance_request_photos",issuanceId,"content",r.getBytes(1)),issuanceId);if(!pending.isEmpty())return pending.getFirst();}
  return null;
 }
}
