package vn.transport.desktop.model;
import java.util.*;

public record FareQuote(int version,int basePrice,List<Integer> discounts,int priorityCode,int payable) {
 public FareQuote {
  if(version<1||basePrice<1||basePrice>10000000||discounts==null||discounts.size()!=4||discounts.stream().anyMatch(v->v==null||v<0||v>100)||discounts.getFirst()!=0||priorityCode<0||priorityCode>3)throw new IllegalArgumentException("Báo giá không hợp lệ.");
  discounts=List.copyOf(discounts);if(payable!=(int)((basePrice*(100L-discounts.get(priorityCode))+99)/100))throw new IllegalArgumentException("Giá phải trả không khớp mức giảm.");
 }
 public int discount(){return discounts.get(priorityCode);}
 public static FareQuote of(int version,int base,List<Integer> discounts,int priority){if(priority<0||priority>3||discounts==null||discounts.size()!=4)throw new IllegalArgumentException("Đối tượng hoặc mức giảm không hợp lệ.");return new FareQuote(version,base,discounts,priority,(int)((base*(100L-discounts.get(priority))+99)/100));}
}
