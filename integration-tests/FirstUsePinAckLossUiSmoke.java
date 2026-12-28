/** First-use flow when the backend commits but its confirmation response is lost. */
public class FirstUsePinAckLossUiSmoke extends FirstUsePinUiSmoke {
 @Override public void init()throws Exception{super.init();fixture.losePinAck=true;}
 public static void main(String[] args){launch(args);}
}
