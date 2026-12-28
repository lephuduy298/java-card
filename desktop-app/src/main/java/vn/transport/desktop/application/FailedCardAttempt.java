package vn.transport.desktop.application;
import java.util.UUID;
import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.persistence.IssuanceJournal;

/** A prewrite failure ends the attempt; only ambiguous writes retain an internal outbox. */
public final class FailedCardAttempt {
 private FailedCardAttempt(){}
 public static void discardPrevious(CardClient card,BackendClient api,IssuanceJournal journal){try{var p=journal.pending();if(p==null||p.state().equals("WRITE_STARTED"))return;String kind=p.digest().startsWith("COUNTER_TOPUP:")||p.digest().startsWith("TOPUP:")?"top-ups":p.digest().startsWith("COUNTER_PASS:")||p.digest().startsWith("TRAVEL:")?"travel-intents":p.digest().startsWith("COUNTER_MAINT:")||p.digest().startsWith("MAINT:")?"card-operations":null;if(kind!=null)discard(card,api,journal,kind,p.requestId());}catch(Exception ignored){}}
 public static boolean discard(CardClient card,BackendClient api,IssuanceJournal journal,String kind,UUID id){
  if(id==null)return false;
  try{var p=journal.pending();if(p!=null&&(!p.requestId().equals(id)||p.state().equals("WRITE_STARTED")||!p.actor().equals(api.actor())||!p.server().equals(api.base())||!api.terminalId().equals(p.terminalId())))return false;
   if(p!=null)try{card.endSession();}catch(Exception ignored){}
   if(api.discardCardAttempt(kind,id)){if(p!=null)journal.complete(id);return true;}
  }catch(Exception ignored){}return false;
 }
}
