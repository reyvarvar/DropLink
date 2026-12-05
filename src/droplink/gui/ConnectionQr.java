package droplink.gui;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import javax.swing.ImageIcon;

/** QR version 2-L, byte mode, mask 0. Its 32-byte capacity fits every IPv4 session URL. */
final class ConnectionQr {
    private static final int SIZE=25;
    private final boolean[][] modules=new boolean[SIZE][SIZE], reserved=new boolean[SIZE][SIZE];

    static ImageIcon icon(String url) {
        ConnectionQr qr=new ConnectionQr();
        qr.layout();
        qr.placeData(codewords(url));
        int scale=4, side=(SIZE+8)*scale;
        BufferedImage image=new BufferedImage(side,side,BufferedImage.TYPE_INT_RGB);
        Graphics2D g=image.createGraphics();
        g.setColor(Color.WHITE);g.fillRect(0,0,side,side);
        g.setColor(new Color(0x172337));
        for(int y=0;y<SIZE;y++) for(int x=0;x<SIZE;x++)
            if(qr.modules[y][x]) g.fillRect((x+4)*scale,(y+4)*scale,scale,scale);
        g.dispose();
        return new ImageIcon(image);
    }

    private void fixed(int x,int y,boolean dark) {
        if(x>=0 && y>=0 && x<SIZE && y<SIZE) {modules[y][x]=dark;reserved[y][x]=true;}
    }
    private void finder(int cx,int cy) {
        for(int y=-4;y<=4;y++) for(int x=-4;x<=4;x++) {
            int radius=Math.max(Math.abs(x),Math.abs(y));
            fixed(cx+x,cy+y,radius!=2 && radius!=4);
        }
    }
    private static boolean bit(int value,int n) {return ((value>>>n)&1)!=0;}
    private void layout() {
        for(int i=0;i<SIZE;i++) {fixed(6,i,i%2==0);fixed(i,6,i%2==0);}
        finder(3,3);finder(SIZE-4,3);finder(3,SIZE-4);
        for(int y=-2;y<=2;y++) for(int x=-2;x<=2;x++) fixed(18+x,18+y,Math.max(Math.abs(x),Math.abs(y))!=1);
        int format=0x77c4; // BCH-encoded format bits for level L, mask 0.
        for(int i=0;i<=5;i++) fixed(8,i,bit(format,i));
        fixed(8,7,bit(format,6));fixed(8,8,bit(format,7));fixed(7,8,bit(format,8));
        for(int i=9;i<15;i++) fixed(14-i,8,bit(format,i));
        for(int i=0;i<8;i++) fixed(SIZE-1-i,8,bit(format,i));
        for(int i=8;i<15;i++) fixed(8,SIZE-15+i,bit(format,i));
        fixed(8,SIZE-8,true);
    }
    private static int multiply(int a,int b) {
        int result=0;
        while(b!=0) {
            if((b&1)!=0) result^=a;
            a<<=1;
            if((a&256)!=0) a^=0x11d;
            b>>>=1;
        }
        return result;
    }
    private static int[] codewords(String url) {
        byte[] data=url.getBytes(StandardCharsets.US_ASCII);
        if(data.length>32) throw new IllegalArgumentException("Alamat terlalu panjang untuk QR.");
        int[] words=new int[44];
        words[0]=0x40|(data.length>>>4);
        words[1]=(data.length&15)<<4;
        for(int i=0;i<data.length;i++) {
            words[i+1]|=(data[i]&255)>>>4;
            words[i+2]=(data[i]&15)<<4;
        }
        for(int i=data.length+2;i<34;i++) words[i]=(i-data.length)%2==0 ? 0xec : 0x11;
        // Divide the message polynomial by the degree-10 Reed-Solomon generator.
        int[] generator={1,216,194,159,111,199,94,95,113,157,193};
        int[] remainder=words.clone();
        for(int i=0;i<34;i++) {
            int leading=remainder[i];
            for(int j=0;j<generator.length;j++) remainder[i+j]^=multiply(leading,generator[j]);
        }
        System.arraycopy(remainder,34,words,34,10);
        return words;
    }
    private void placeData(int[] data) {
        int offset=0;
        boolean upwards=true;
        for(int right=SIZE-1;right>0;right-=2) {
            if(right==6) right--;
            for(int i=0;i<SIZE;i++) for(int dx=0;dx<=1;dx++) {
                int y=upwards ? SIZE-1-i : i, x=right-dx;
                if(reserved[y][x]) continue;
                boolean value=offset<data.length*8 && bit(data[offset/8],7-offset%8);
                modules[y][x]=value ^ ((x+y)%2==0);
                offset++;
            }
            upwards=!upwards;
        }
    }
}
