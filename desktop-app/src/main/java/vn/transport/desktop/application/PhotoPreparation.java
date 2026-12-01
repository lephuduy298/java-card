package vn.transport.desktop.application;
import java.awt.image.BufferedImage;
import java.awt.RenderingHints;
import java.io.*;
import java.nio.file.*;
import javax.imageio.*;
import javax.imageio.stream.ImageInputStream;
/** Decode bounded images, then produce a small JPEG suitable for the card. */
public final class PhotoPreparation {
 public static byte[] prepare(Path file) throws Exception {
  if(Files.size(file)>10_000_000)throw new IllegalArgumentException("Ảnh nguồn tối đa 10 MB.");
  BufferedImage original;
  try(ImageInputStream in=ImageIO.createImageInputStream(file.toFile())) {
   var readers=ImageIO.getImageReaders(in);if(!readers.hasNext())throw new IllegalArgumentException("Chọn ảnh JPEG hoặc PNG hợp lệ.");
   var r=readers.next();try {r.setInput(in);String format=r.getFormatName();if(!format.equalsIgnoreCase("JPEG")&&!format.equalsIgnoreCase("PNG"))throw new IllegalArgumentException("Chỉ hỗ trợ JPEG/PNG.");
    if((long)r.getWidth(0)*r.getHeight(0)>16_000_000)throw new IllegalArgumentException("Ảnh nguồn tối đa 16 triệu điểm ảnh.");original=r.read(0);
   }finally{r.dispose();}
  }
  for(int size:new int[]{96,80,64,48}) {
   double scale=Math.min(1.0,(double)size/Math.max(original.getWidth(),original.getHeight()));
   BufferedImage image=new BufferedImage(Math.max(1,(int)(original.getWidth()*scale)),Math.max(1,(int)(original.getHeight()*scale)),BufferedImage.TYPE_INT_RGB);
   var g=image.createGraphics();g.setColor(java.awt.Color.WHITE);g.fillRect(0,0,image.getWidth(),image.getHeight());g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);g.drawImage(original,0,0,image.getWidth(),image.getHeight(),null);g.dispose();
   ByteArrayOutputStream out=new ByteArrayOutputStream();ImageIO.write(image,"jpg",out);if(out.size()<=2048)return out.toByteArray();
  }throw new IllegalArgumentException("Không nén được ảnh xuống 2048 byte; chọn ảnh đơn giản hơn.");
 }
}
