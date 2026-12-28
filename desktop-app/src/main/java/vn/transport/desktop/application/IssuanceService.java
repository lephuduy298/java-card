package vn.transport.desktop.application;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.text.Normalizer;
import java.time.LocalDate;
import java.util.*;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

public final class IssuanceService {
    private final CardClient card;
    private final BackendClient backend;
    private final IssuanceJournal journal;
    public IssuanceService(CardClient card,BackendClient backend,IssuanceJournal journal) { this.card=card; this.backend=backend; this.journal=journal; }
    public static String digest(String name,LocalDate birth,int priority) throws Exception {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest((name+"\n"+birth+"\n"+priority).getBytes(StandardCharsets.UTF_8)));
    }
    private void owner(IssuanceJournal.Pending p)throws Exception {
        if(!p.actor().equals(backend.actor())||!p.server().equals(backend.base())) throw new IllegalStateException("Đăng nhập đúng nhân viên/backend của phiếu đang chờ.");
        if(p.terminalId()==null){String terminal;if(p.digest().startsWith("MAINT:"))terminal=backend.operation(p.requestId()).terminalId();else if(p.digest().startsWith("ISSUE:WEB:"))terminal=backend.previewIssuance(UUID.fromString(p.digest().substring(10))).terminalId();else terminal=backend.lookup(p.requestId()).terminalId();journal.bindLegacyTerminal(p.requestId(),terminal);}journal.requireTerminal(backend.terminalId());
    }
    private void pin(char[] pin) { if(pin.length!=6) throw new IllegalArgumentException("PIN phải có 6 chữ số."); for(char c:pin) if(c<'0'||c>'9') throw new IllegalArgumentException("PIN phải có 6 chữ số."); }
    public Issuance issueRequest(UUID request,char[] pin) throws Exception {
        Issuance reserved=null;boolean started=false;
        try {
            reserved=backend.previewIssuance(request);
            if(reserved.pinChangeRequired()){Arrays.fill(pin,'\0');pin=InitialPinPolicy.initialPin();}
            pin(pin);var pending=journal.pending();
            if(pending!=null) {
                owner(pending);
                if(reserved.photoOperationId()!=null&&pending.requestId().equals(reserved.photoOperationId())&&pending.digest().startsWith("MAINT:")) {
                    if(pending.state().equals("WRITE_STARTED"))new MaintenanceService(card,backend,journal).recover(pin.clone());
                    else new MaintenanceService(card,backend,journal).submit("PHOTO",null,null,0,pin.clone(),new char[0],null,reserved.photoOperationId());return reserved;
                }
                if(!pending.requestId().equals(reserved.clientRequestId())||!pending.digest().equals("ISSUE:WEB:"+request))throw new IllegalStateException("Có phiếu chờ khác; cần đối chiếu đúng chức năng.");
            }
            reserved=backend.claimIssuance(request);
            if(reserved.status().equals("CONFIRMED")) {
                checkIdentity(reserved);if(pending!=null)journal.complete(pending.requestId());return finishPhoto(reserved,pin);
            }
            var status=card.getStatus();
            if(status.version()!=2||status.lifecycle()!=0)throw new IllegalStateException("Cần thẻ trống. Nếu đã gửi INITIALIZE, dùng Đối chiếu phiếu chờ.");
            if(reserved.phoneNumber()!=null&&!card.supportsPhone())throw new IllegalStateException("Thẻ chưa hỗ trợ SĐT. Dùng CAP mới trên thẻ thử trống; chưa gửi lệnh ghi hoặc cấp khóa.");
            if(!reserved.status().equals("ISSUING"))throw new IllegalStateException("Phiếu chưa rõ kết quả, không tự ghi thẻ trống.");
            if(pending==null)pending=journal.start(reserved.clientRequestId(),"ISSUE:WEB:"+request,backend.base(),backend.actor(),backend.terminalId());
            if(pending.state().equals("WRITE_STARTED"))throw new IllegalStateException("Đã bắt đầu ghi, không gửi lại INITIALIZE.");
            journal.state(pending.requestId(),"RESERVED");
            if(card.getStatus().lifecycle()!=0)throw new IllegalStateException("Thẻ đã thay đổi; cần đối chiếu.");
            provisionCredit(reserved);
            journal.state(pending.requestId(),"WRITE_STARTED");started=true;
            card.initialize(reserved.cardHandle(),reserved.id(),reserved.cardCode(),reserved.fullName(),reserved.birthDate(),reserved.priorityCode(),pin.clone(),reserved.phoneNumber());
            return finishPhoto(confirm(reserved,pin),pin);
        }catch(Exception e){if(started&&reserved!=null)backend.uncertain(reserved);throw e;}
        finally{Arrays.fill(pin,'\0');try{card.endSession();}catch(vn.transport.desktop.card.client.CardError ignored){}}
    }
    private void checkIdentity(Issuance i) throws Exception {
        var identity=card.identity();if(!identity.cardHandle().equals(i.cardHandle())||!identity.issuanceId().equals(i.id()))throw new IllegalStateException("Không phải thẻ của phiếu; không gửi PIN.");
    }
    private Issuance finishPhoto(Issuance i,char[] pin) throws Exception {
        if(i.photoOperationId()!=null) {
            var operation=backend.operation(i.photoOperationId());
            if(!operation.status().equals("CONFIRMED"))new MaintenanceService(card,backend,journal).submit("PHOTO",null,null,0,pin.clone(),new char[0],null,i.photoOperationId());
        }return i;
    }
    public Issuance issue(String name,LocalDate birth,int priority,char[] pin) throws Exception {
        Issuance reserved=null; boolean started=false;
        try {
            pin(pin); name=Normalizer.normalize(name.trim(),Normalizer.Form.NFC);
            if(name.isBlank()||name.getBytes(StandardCharsets.UTF_8).length>120||name.codePoints().anyMatch(Character::isISOControl)
                ||birth==null||birth.isBefore(LocalDate.of(1900,1,1))||birth.isAfter(LocalDate.now(java.time.ZoneId.of("Asia/Ho_Chi_Minh")))||priority<0||priority>3)
                throw new IllegalArgumentException("Kiểm tra họ tên, ngày sinh và mã ưu tiên trước khi cấp phiếu.");
            var status=card.getStatus();
            if(status.version()!=2||status.lifecycle()!=0) throw new IllegalStateException("Cần applet phiên bản 2 chưa phát hành. Không ghi đè thẻ đang hoạt động.");
            String digest=digest(name,birth,priority);
            var p=journal.pending(); if(p==null) p=journal.start(UUID.randomUUID(),digest,backend.base(),backend.actor(),backend.terminalId());
            owner(p);
            if(!p.digest().equals(digest)||p.state().equals("WRITE_STARTED")) throw new IllegalStateException("Có phiếu chờ khác hoặc kết quả chưa rõ. Dùng Đối chiếu phiếu chờ.");
            reserved=backend.reserve(p.requestId(),name,birth,priority);
            if(reserved.phoneNumber()!=null&&!card.supportsPhone())throw new IllegalStateException("Thẻ chưa hỗ trợ SĐT. Dùng CAP mới trên thẻ thử trống; chưa gửi lệnh ghi hoặc cấp khóa.");
            if(!reserved.status().equals("ISSUING")) throw new IllegalStateException("Phiếu không còn ở trạng thái được ghi mới; cần đối chiếu.");
            journal.state(p.requestId(),"RESERVED");
            status=card.getStatus(); if(status.version()!=2||status.lifecycle()!=0) throw new IllegalStateException("Thẻ đã thay đổi; giữ phiếu để đối chiếu.");
            provisionCredit(reserved);
            journal.state(p.requestId(),"WRITE_STARTED"); started=true;
            card.initialize(reserved.cardHandle(),reserved.id(),reserved.cardCode(),reserved.fullName(),reserved.birthDate(),reserved.priorityCode(),pin.clone(),reserved.phoneNumber());
            return confirm(reserved,pin);
        } catch(Exception ex) { if(started&&reserved!=null) backend.uncertain(reserved); throw ex; }
        finally { Arrays.fill(pin,'\0'); }
    }
    public Issuance recover(char[] pin) throws Exception {
        try {
            var p=journal.pending(); if(p==null) throw new IllegalStateException("Không có phiếu đang chờ trên máy này."); owner(p);
            if(p.digest().startsWith("MAINT:"))throw new IllegalStateException("Phiếu hồ sơ/ảnh/PIN: dùng Đối chiếu cập nhật ở tab Hồ sơ, ảnh và PIN.");
            Issuance reserved=backend.lookup(p.requestId());
            var status=card.getStatus();
            if(status.version()!=2) throw new IllegalStateException("Cần applet protocol 2 để đối chiếu.");
            if(status.lifecycle()==0) {
                if(p.state().equals("WRITE_STARTED")) throw new IllegalStateException("Phiếu đã bắt đầu ghi nhưng thẻ hiện tại trống. Cần đúng thẻ gốc; không tự phát hành lại.");
                journal.state(p.requestId(),"RESERVED"); return reserved;
            }
            if(reserved.pinChangeRequired()){Arrays.fill(pin,'\0');pin=InitialPinPolicy.initialPin();}
            pin(pin); Issuance ack=confirm(reserved,pin);return p.digest().startsWith("ISSUE:WEB:")?finishPhoto(ack,pin):ack;
        } finally { Arrays.fill(pin,'\0'); }
    }
    private Issuance confirm(Issuance reserved,char[] pin) throws Exception {
        var identity=card.identity();
        if(!identity.cardHandle().equals(reserved.cardHandle())||!identity.issuanceId().equals(reserved.id())) throw new IllegalStateException("Đây không phải thẻ gốc của phiếu. Không gửi PIN.");
        if(card.counterCreditFeature()==1)backend.enrollCredit(reserved.id(),card.counterCreditEnvelope());
        card.verifyPin(pin.clone()); var profile=card.readProfile();
        if(!profile.cardId().equals(reserved.cardCode())||!profile.name().equals(reserved.fullName())||!Objects.equals(profile.birthDate(),reserved.birthDate())||profile.priorityCode()!=reserved.priorityCode()||!Objects.equals(profile.phoneNumber(),reserved.phoneNumber()))
            throw new IllegalStateException("Hồ sơ thẻ không khớp; giữ phiếu để đối chiếu.");
        Issuance ack=backend.confirm(reserved,profile);
        if(!ack.status().equals("CONFIRMED")) throw new IllegalStateException("Chưa nhận ACK xác nhận.");
        journal.complete(reserved.clientRequestId());
        try { card.endSession(); } catch(vn.transport.desktop.card.client.CardError ignored) { }
        return ack;
    }
    private void provisionCredit(Issuance reserved)throws Exception{
        if(card.counterCreditFeature()<0)return;
        String envelope=card.enrollCounterCredit(backend.creditAuthority(reserved.id()),reserved.cardHandle(),reserved.id());backend.enrollCredit(reserved.id(),envelope);
    }
}
