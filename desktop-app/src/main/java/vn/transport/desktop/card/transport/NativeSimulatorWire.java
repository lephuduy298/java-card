package vn.transport.desktop.card.transport;
import java.io.*;
import java.net.*;
import java.util.*;
import javax.smartcardio.CommandAPDU;
import javax.smartcardio.ResponseAPDU;

/** Native JCIDE simulator wire adapter. Restricted to the separately provisioned test port. */
public final class NativeSimulatorWire implements AutoCloseable {
    private final Socket socket=new Socket();
    private final DataInputStream input;
    private final OutputStream output;
    private byte[] pending=new byte[0];private int position;
    public NativeSimulatorWire()throws IOException{this(19225);}
    public NativeSimulatorWire(int port)throws IOException{
        if(port!=19225)throw new IOException("Only isolated native test/demo ports are allowed");
        socket.connect(new InetSocketAddress("127.0.0.1",port),2000);socket.setSoTimeout(30000);
        input=new DataInputStream(socket.getInputStream());output=socket.getOutputStream();
        write(0xF0,new byte[0]);
        // ATR is sent as TS followed by the remaining interface/historical bytes.
        var atr=new ByteArrayOutputStream();atr.write(next());int t0=next();atr.write(t0);int presence=t0>>>4,protocol=0;
        for(int groups=0;presence!=0;groups++){
            if(groups>16)throw new IOException("Invalid native ATR");
            for(int mask=1;mask<=4;mask<<=1)if((presence&mask)!=0)atr.write(next());
            if((presence&8)!=0){int td=next();atr.write(td);protocol|=td&15;presence=td>>>4;}else presence=0;
        }
        for(int i=0;i<(t0&15);i++)atr.write(next());if(protocol!=0)atr.write(next());
        new javax.smartcardio.ATR(atr.toByteArray());
    }
    private void write(int type,byte[] data)throws IOException{
        int checksum=type^(data.length>>>8)^(data.length&255);output.write(type);output.write(data.length>>>8);output.write(data.length);
        for(byte b:data){output.write(b);checksum^=b&255;}output.write(checksum);output.flush();
    }
    private int next()throws IOException{
        while(position==pending.length){
            int type=input.readUnsignedByte(),length=input.readUnsignedShort();
            pending=input.readNBytes(length);position=0;if(pending.length!=length)throw new EOFException("Incomplete native frame");
            int checksum=type^(length>>>8)^(length&255);for(byte b:pending)checksum^=b&255;
            if(type!=0x80||input.readUnsignedByte()!=checksum)throw new IOException("Invalid native frame");
        }return pending[position++]&255;
    }
    private ResponseAPDU raw(CommandAPDU command)throws IOException{
        if(command.getNc()>255||command.getNe()>256)throw new IOException("Native adapter supports short T=0 APDUs only");
        byte[] data=command.getData();int sent=0,expected=data.length==0?command.getNe():0;
        int p3=data.length==0?command.getNe():data.length;
        write(0x80,new byte[]{(byte)command.getCLA(),(byte)command.getINS(),(byte)command.getP1(),(byte)command.getP2(),(byte)p3});
        var result=new ByteArrayOutputStream();
        for(int step=0;step<2048;step++){
            int procedure=next();if(procedure==0x60)continue;
            if(procedure==command.getINS()||procedure==(command.getINS()^255)){
                boolean all=procedure==command.getINS();
                if(sent<data.length){int count=all?data.length-sent:1;write(0x80,Arrays.copyOfRange(data,sent,sent+count));sent+=count;}
                else if(expected>0){int count=all?expected:1;for(int i=0;i<count;i++)result.write(next());expected-=count;}
                else throw new IOException("Unexpected native T=0 procedure byte");
            }else if((procedure&0xF0)==0x60||(procedure&0xF0)==0x90){result.write(procedure);result.write(next());return new ResponseAPDU(result.toByteArray());}
            else throw new IOException("Invalid native T=0 procedure byte");
        }throw new IOException("Native T=0 response limit exceeded");
    }
    public synchronized ResponseAPDU transmit(CommandAPDU command)throws IOException{
        ResponseAPDU response=raw(command);var data=new ByteArrayOutputStream();
        for(int count=0;count<32;count++){
            if(response.getSW1()==0x6C){response=raw(new CommandAPDU(command.getCLA(),command.getINS(),command.getP1(),command.getP2(),command.getData(),response.getSW2()==0?256:response.getSW2()));continue;}
            data.writeBytes(response.getData());
            if(response.getSW1()!=0x61){data.write(response.getSW1());data.write(response.getSW2());return new ResponseAPDU(data.toByteArray());}
            command=new CommandAPDU(0,0xC0,0,0,response.getSW2()==0?256:response.getSW2());response=raw(command);
        }throw new IOException("Native GET RESPONSE limit exceeded");
    }
    @Override public void close()throws IOException{socket.close();}
}
