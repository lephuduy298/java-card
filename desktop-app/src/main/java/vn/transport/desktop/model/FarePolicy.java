package vn.transport.desktop.model;
import java.util.*;

public record FarePolicy(int version,List<Integer> passPrices,List<Integer> tripPrices,List<Integer> passDiscounts,List<Integer> tripDiscounts) {
 public FarePolicy{check(passPrices,3,1,10000000);check(tripPrices,2,1,10000000);check(passDiscounts,4,0,100);check(tripDiscounts,4,0,100);if(version<1||passDiscounts.getFirst()!=0||tripDiscounts.getFirst()!=0)throw new IllegalArgumentException("Bảng giá không hợp lệ.");passPrices=List.copyOf(passPrices);tripPrices=List.copyOf(tripPrices);passDiscounts=List.copyOf(passDiscounts);tripDiscounts=List.copyOf(tripDiscounts);}
 private static void check(List<Integer> v,int size,int min,int max){if(v==null||v.size()!=size||v.stream().anyMatch(n->n==null||n<min||n>max))throw new IllegalArgumentException("Bảng giá không hợp lệ.");}
 public FareQuote quote(String kind,int route,int priority){boolean pass="RENEW".equals(kind);if((!pass&&!"TRIP".equals(kind))||route<1||route>(pass?3:2)||priority<0||priority>3)throw new IllegalArgumentException("Loại vé hoặc đối tượng không hợp lệ.");int base=(pass?passPrices:tripPrices).get(route-1);var discounts=pass?passDiscounts:tripDiscounts;return new FareQuote(version,base,discounts,priority,(int)((base*(100L-discounts.get(priority))+99)/100));}
}
