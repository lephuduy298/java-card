package vn.transport.desktop.model;
public record Profile(String cardId, String name, java.time.LocalDate birthDate, int priorityCode) {
    public Profile(String cardId,String name) { this(cardId,name,null,-1); }
}
