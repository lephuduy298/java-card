package vn.transport.desktop.application;

import java.util.Arrays;
import java.util.UUID;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** Counter UI dispatch. Enrolled cards always use authenticated credit, with no PIN fallback. */
public final class CounterWalletService {
 private final BackendClient backend;private final CardClient card;private final IssuanceJournal journal;
 private final TopUpService legacy;private final CounterTopUpService counter;
 public CounterWalletService(CardClient card,BackendClient backend,IssuanceJournal journal){
  this.backend=backend;this.card=card;this.journal=journal;legacy=new TopUpService(card,backend,journal);counter=new CounterTopUpService(card,backend,journal);
 }
 public TopUpService.Readback read(char[] pin)throws Exception{return legacy.read(pin);}
 public TopUpIntent submit(String handle,int amount,char[] pin)throws Exception{return submit(UUID.randomUUID(),handle,amount,pin);}
 public TopUpIntent submit(UUID id,String handle,int amount,char[] pin)throws Exception{
  try{
   FailedCardAttempt.discardPrevious(card,backend,journal);if(journal.pending()!=null)throw new IllegalStateException("Có giao dịch đang chờ. Đối chiếu giao dịch trước khi nạp mới.");
   if(card.counterCreditFeature()==1)return counter.submit(id,handle,amount);
   return legacy.submit(id,handle,amount,pin);
  }finally{if(pin!=null)Arrays.fill(pin,'\0');}
 }
 public TopUpIntent recover(char[] pin)throws Exception{
  try{
   var pending=journal.pending();if(pending==null)throw new IllegalStateException("Không có giao dịch đang chờ.");
   if(pending.digest().equals("COUNTER_TOPUP:"+pending.requestId())){
    var local=journal.topUp(pending.requestId());if(local==null)throw new IllegalStateException("Thiếu nhật ký nạp tiền. Cần đối chiếu tại quầy.");
    return counter.submit(local.id(),local.cardHandle(),local.amount());
   }
   return legacy.recover(pin);
  }finally{if(pin!=null)Arrays.fill(pin,'\0');}
 }
}
