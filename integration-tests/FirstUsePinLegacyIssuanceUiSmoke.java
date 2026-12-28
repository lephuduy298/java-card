import java.util.UUID;
import vn.transport.desktop.persistence.IssuanceJournal;

/** A retired, prewrite web issuance must not block an unrelated customer's first-use PIN change. */
public final class FirstUsePinLegacyIssuanceUiSmoke extends FirstUsePinUiSmoke {
 @Override public void init()throws Exception{
  super.init();
  try(var journal=new IssuanceJournal(fixture.dir.resolve("journal.sqlite"))){UUID request=UUID.randomUUID();journal.start(request,"ISSUE:WEB:"+UUID.randomUUID(),"http://127.0.0.1:8080","old-web-admin","OLD-COUNTER");journal.state(request,"RESERVED");}
 }
 public static void main(String[] args){launch(args);}
}
