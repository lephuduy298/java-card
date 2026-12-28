package vn.transport.desktop.application;

import vn.transport.desktop.card.client.CardClient;
import vn.transport.desktop.card.client.CardError;

/** Reauthenticates one rejected read, on the same card, using the caller's current PIN. */
final class AuthenticatedCardRead {
 private AuthenticatedCardRead() { }
 @FunctionalInterface interface Read<T> { T get() throws CardError; }
 static <T>T read(CardClient card,String handle,char[] pin,Read<T> action)throws Exception {
  try{return action.get();}
  catch(CardError error){
   if(error.kind()!=CardError.Kind.AUTH_REQUIRED)throw error;
   if(!handle.equals(card.identity().cardHandle()))throw new CardError(CardError.Kind.CONNECTION,"Thẻ đã thay đổi. Vui lòng nhập PIN của thẻ đang sử dụng.");
   MaintenanceService.pin(pin);card.verifyPin(pin.clone());
   return action.get();
  }
 }
}
