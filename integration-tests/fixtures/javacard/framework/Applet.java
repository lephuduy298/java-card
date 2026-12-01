package javacard.framework;
public abstract class Applet {
    public static Applet installed;
    public boolean selecting;
    protected void register() { installed = this; }
    protected boolean selectingApplet() { return selecting; }
    public abstract void process(APDU a);
    public boolean select() { return true; }
    public void deselect() { }
}
