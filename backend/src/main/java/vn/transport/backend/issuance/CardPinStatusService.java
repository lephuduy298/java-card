package vn.transport.backend.issuance;

import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** A zero-attempt observation latches a card lock; only confirmed ADMIN card operations clear it. */
@Service
public class CardPinStatusService {
    private final JdbcTemplate db;
    public CardPinStatusService(JdbcTemplate db) { this.db=db; }
    public record Observation(Integer lifecycle,Integer remainingAttempts) { }
    public record Snapshot(boolean blocked,int remainingAttempts,Instant observedAt) { }
    private void confirmed(String handle,boolean lock) {
        if(handle==null||!handle.matches("[a-f0-9]{32}"))throw new IssuanceFailure(400,"INVALID_CARD","Định danh thẻ không hợp lệ.");
        var cards=db.queryForList("SELECT status FROM card_issuances WHERE card_handle=?"+(lock?" FOR UPDATE":""),String.class,handle);
        if(cards.isEmpty()||!cards.getFirst().equals("CONFIRMED"))throw new IssuanceFailure(404,"CARD_NOT_FOUND","Không tìm thấy thẻ đã phát hành.");
    }
    @Transactional(readOnly=true)
    public Map<String,Object> read(String handle) {
        confirmed(handle,false);
        var snapshots=db.query("SELECT remaining_attempts,observed_at,locked FROM card_pin_status WHERE card_handle=?",
            (r,n)->new Snapshot(r.getBoolean(3),r.getInt(1),r.getTimestamp(2).toInstant()),handle);
        var result=new LinkedHashMap<String,Object>();result.put("snapshot",snapshots.isEmpty()?null:snapshots.getFirst());return result;
    }
    @Transactional
    public void observe(String handle,Observation observation,String terminal) {
        if(observation==null||observation.lifecycle()==null||observation.remainingAttempts()==null
            ||!Set.of(1,2).contains(observation.lifecycle())||observation.remainingAttempts()<0||observation.remainingAttempts()>5
            ||(observation.lifecycle()==2)!=(observation.remainingAttempts()==0))
            throw new IssuanceFailure(400,"INVALID_PIN_STATUS","Trạng thái PIN đọc từ thẻ không hợp lệ.");
        confirmed(handle,true);
        db.update("INSERT INTO card_pin_status(card_handle,remaining_attempts,terminal_id,locked) VALUES(?,?,?,?) ON DUPLICATE KEY UPDATE remaining_attempts=VALUES(remaining_attempts),terminal_id=VALUES(terminal_id),locked=(locked OR VALUES(locked)),observed_at=CURRENT_TIMESTAMP(6)",handle,observation.remainingAttempts(),terminal,observation.remainingAttempts()==0);
    }
    public static boolean locked(JdbcTemplate db,String handle) {
        return db.queryForObject("SELECT COUNT(*) FROM card_pin_status WHERE card_handle=? AND locked=TRUE",Integer.class,handle)>0;
    }
    public static String effectiveStatus(String baseStatus,boolean pinLocked) {
        return pinLocked&&"ACTIVE".equals(baseStatus)?"LOCKED":baseStatus;
    }
    public static final String STATUS_FILTER_SQL="CASE WHEN COALESCE((SELECT m.status FROM card_management m WHERE m.card_handle=card_issuances.card_handle),'ACTIVE')<>'ACTIVE' THEN (SELECT m.status FROM card_management m WHERE m.card_handle=card_issuances.card_handle) WHEN EXISTS(SELECT 1 FROM card_pin_status p WHERE p.card_handle=card_issuances.card_handle AND p.locked=TRUE) THEN 'LOCKED' ELSE 'ACTIVE' END";
    public static Map<String,String> statuses(JdbcTemplate db,List<String> handles) {
        if(handles.isEmpty())return Map.of();
        String parameters=String.join(",",Collections.nCopies(handles.size(),"?"));
        var rows=db.query("SELECT c.card_handle,COALESCE(m.status,'ACTIVE'),COALESCE(p.locked,FALSE) FROM card_issuances c LEFT JOIN card_management m ON m.card_handle=c.card_handle LEFT JOIN card_pin_status p ON p.card_handle=c.card_handle WHERE c.card_handle IN ("+parameters+")",
            (r,n)->Map.entry(r.getString(1),effectiveStatus(r.getString(2),r.getBoolean(3))),handles.toArray());
        var result=new HashMap<String,String>();rows.forEach(row->result.put(row.getKey(),row.getValue()));return result;
    }
    public static Map<String,Object> management(JdbcTemplate db,String handle,Map<String,Object> original) {
        var result=new LinkedHashMap<String,Object>(original);boolean locked=locked(db,handle);
        result.put("baseStatus",original.get("status"));result.put("pinLocked",locked);
        result.put("status",effectiveStatus((String)original.get("status"),locked));return result;
    }
}
