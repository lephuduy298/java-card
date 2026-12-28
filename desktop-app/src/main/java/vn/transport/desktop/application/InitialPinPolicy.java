package vn.transport.desktop.application;

/** Public bootstrap credential for newly issued website cards; never stored in the backend. */
public final class InitialPinPolicy {
    private InitialPinPolicy() { }
    public static char[] initialPin() { return new char[]{'1','1','1','1','1','1'}; }
    public static boolean isInitial(char[] pin) {
        if(pin==null||pin.length!=6)return false;
        for(char digit:pin)if(digit!='1')return false;
        return true;
    }
}
