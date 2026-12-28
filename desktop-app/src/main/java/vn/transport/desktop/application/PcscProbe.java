package vn.transport.desktop.application;
import java.io.Console;
import java.util.List;
import vn.transport.desktop.card.client.*;
import vn.transport.desktop.card.transport.PcscTransport;

/** No PIN argument, no sensitive APDU dumps, no automatic retry. */
public final class PcscProbe {
    public static void main(String[] args) {
        CardClient client = new CardClient(new PcscTransport());
        int result = 0;
        try {
            List<String> readers = client.readers();
            for (int i = 0; i < readers.size(); i++) System.out.println(i + ": " + readers.get(i));
            if (readers.isEmpty()) throw new CardError(CardError.Kind.NO_READER, "Không có đầu đọc PC/SC; kiểm tra JCIDE và driver đầu đọc ảo.");
            int index = args.length == 0 ? 0 : Integer.parseInt(args[0]);
            if (index < 0 || index >= readers.size()) throw new IllegalArgumentException("Chỉ số đầu đọc không hợp lệ.");
            System.out.println("SELECT / GET_STATUS: " + client.connect(readers.get(index)));
            if(args.length>1&&args[1].equals("--credit-support")){
                var support=client.counterCreditSupport();System.out.println("Credit support: "+support+"; component="+support.component());if(!support.supported())result=1;
            }
            if (args.length > 1 && args[1].equals("--profile")) {
                Console console = System.console();
                if (console == null) throw new IllegalArgumentException("Cần chạy trên terminal để nhập PIN ẩn.");
                char[] pin = console.readPassword("PIN demo: ");
                if (pin == null) throw new IllegalArgumentException("Đã hủy nhập PIN.");
                client.verifyPin(pin);
                System.out.println(client.readProfile());
                client.endSession();
            }
        } catch (CardError e) {
            System.err.println(e.kind() + ": " + e.getMessage() + (e.sw() < 0 ? "" : String.format(" SW=%04X", e.sw()))); result = 1;
        } catch (IllegalArgumentException e) { System.err.println(e.getMessage()); result = 2; }
        finally { try { client.disconnect(); } catch (CardError e) { System.err.println(e.getMessage()); result = 1; } }
        if (result != 0) System.exit(result);
    }
}
