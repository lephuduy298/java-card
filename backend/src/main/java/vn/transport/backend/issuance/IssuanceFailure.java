package vn.transport.backend.issuance;
public class IssuanceFailure extends RuntimeException {
    public final int status;
    public final String code;
    public IssuanceFailure(int status, String code, String message) { super(message); this.status=status; this.code=code; }
}
