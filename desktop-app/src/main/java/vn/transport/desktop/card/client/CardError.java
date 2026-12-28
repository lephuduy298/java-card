package vn.transport.desktop.card.client;
public final class CardError extends Exception {
    public enum Kind { NO_READER, NO_CARD, SELECT_FAILED, WRONG_PIN, BLOCKED, AUTH_REQUIRED, PROTOCOL, CONNECTION, STORAGE_UNSUPPORTED, STORAGE_INVALID, STORAGE_MEMORY }
    private final Kind kind;
    private final int sw;
    public CardError(Kind kind, String message) { this(kind, message, -1); }
    public CardError(Kind kind, String message, int sw) { super(message); this.kind = kind; this.sw = sw; }
    public Kind kind() { return kind; }
    public int sw() { return sw; }
}
