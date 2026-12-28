package vn.transport.desktop.model;
public record FareView(FarePolicy policy,int priorityCode,boolean cardSupportsPricing){
 public FareView(FarePolicy policy,int priorityCode){this(policy,priorityCode,true);}
 public FareView{if(policy==null||priorityCode<0||priorityCode>3)throw new IllegalArgumentException("Không xác định được giá theo đối tượng.");}
 public FareQuote quote(String kind,int route){return policy.quote(kind,route,priorityCode);}
 public String category(){return new String[]{"Bình thường","Học sinh","Sinh viên","Người cao tuổi"}[priorityCode];}
}
