package vn.transport.desktop.model;
public record Profile(String cardId,String name,java.time.LocalDate birthDate,int priorityCode,String phoneNumber) {
    public Profile(String cardId,String name){this(cardId,name,null,-1,null);}
    public Profile(String cardId,String name,java.time.LocalDate birthDate,int priorityCode){this(cardId,name,birthDate,priorityCode,null);}
}
