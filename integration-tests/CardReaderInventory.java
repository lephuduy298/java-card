import javax.smartcardio.TerminalFactory;

/** Read-only inventory: never connects, selects an applet, resets, or sends an APDU. */
public final class CardReaderInventory {
    public static void main(String[] args)throws Exception{
        var readers=TerminalFactory.getDefault().terminals().list();
        System.out.println("PC/SC readers: "+readers.size());
        for(int index=0;index<readers.size();index++)
            System.out.println(index+": "+readers.get(index).getName()+"; present="+readers.get(index).isCardPresent());
        System.out.println("Inventory only; no card connection or APDU.");
    }
}
