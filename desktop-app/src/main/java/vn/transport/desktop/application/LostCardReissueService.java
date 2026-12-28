package vn.transport.desktop.application;

import java.nio.ByteBuffer;
import java.util.*;
import com.fasterxml.jackson.databind.JsonNode;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** A restore sets the exact frozen snapshot on a virgin chip; unknown writes only read their proof. */
public final class LostCardReissueService {
    private final CardClient card;private final BackendClient api;private final IssuanceJournal journal;
    public LostCardReissueService(CardClient card,BackendClient api,IssuanceJournal journal){this.card=card;this.api=api;this.journal=journal;}
    private JsonNode settle(Issuance issuance,String proof)throws Exception{
        byte[] raw=HexFormat.of().parseHex(proof);if(raw.length!=127)throw new IllegalStateException("Thiếu biên nhận khôi phục.");var b=ByteBuffer.wrap(raw);
        if(raw[5]!=8||!issuance.cardHandle().equals(HexFormat.of().formatHex(Arrays.copyOfRange(raw,6,22)))||!issuance.replacementId().equals(new UUID(b.getLong(22),b.getLong(30)))||b.getShort(38)!=1||b.getShort(106)!=2||raw[110]!=1)throw new IllegalStateException("Biên nhận không thuộc yêu cầu cấp lại. Giữ đúng thẻ để đối chiếu.");
        journal.saveMaintenanceProof(issuance.replacementId(),proof);var result=api.confirmReissue(issuance.id(),proof);
        if(!"CONFIRMED".equals(result.path("status").asText())||!issuance.replacementId().toString().equals(result.path("id").asText()))throw new IllegalStateException("Chưa xác nhận hoàn tất cấp lại.");
        journal.complete(issuance.replacementId());return result;
    }
    public JsonNode execute(Issuance issuance)throws Exception{
        UUID id=Objects.requireNonNull(issuance.replacementId());var result=api.reissue(issuance.id());
        if(!id.toString().equals(result.path("id").asText())||!issuance.cardHandle().equals(result.path("newCard").path("cardHandle").asText()))throw new IllegalStateException("Yêu cầu cấp lại không khớp thẻ mới.");
        if("CONFIRMED".equals(result.path("status").asText())){journal.complete(id);return result;}
        var pending=journal.pending();
        if(pending!=null&&(!pending.requestId().equals(id)||!pending.digest().equals("COUNTER_MAINT:REISSUE:"+issuance.id())||!pending.actor().equals(api.actor())||!pending.server().equals(api.base())))throw new IllegalStateException("Có thao tác khác đang chờ đối chiếu.");
        journal.requireTerminal(api.terminalId());
        if(pending!=null){String saved=journal.maintenanceProof(id);if(saved!=null)return settle(issuance,saved);}
        if(!issuance.cardHandle().equals(card.identity().cardHandle()))throw new IllegalStateException("Không đúng thẻ mới của lần cấp lại.");
        card.requireLostCardRestore();
        // A lost local journal never permits a second restore: revision 2 can only recover its receipt.
        if(pending==null){pending=journal.start(id,"COUNTER_MAINT:REISSUE:"+issuance.id(),api.base(),api.actor(),api.terminalId());journal.state(id,"RESERVED");}
        if(pending.state().equals("WRITE_STARTED")||card.metadata().revision()!=1){
            if(!pending.state().equals("WRITE_STARTED"))journal.state(id,"WRITE_STARTED");
            return settle(issuance,card.latestMaintenanceProof());
        }
        var context=card.maintenanceContext();var command=api.authorizeReissue(issuance.id(),context.contextHex());
        card.authorizeMaintenance(command.authorizationHex());journal.state(id,"WRITE_STARTED");
        return settle(issuance,card.restoreLostCard(command.commandHex()));
    }
}
