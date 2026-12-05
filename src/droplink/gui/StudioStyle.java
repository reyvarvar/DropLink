package droplink.gui;

import java.awt.*;
import javax.swing.*;
import javax.swing.border.EmptyBorder;

final class StudioStyle {
    static final Color NAVY=new Color(0x19253d), PURPLE=new Color(0x5142c9), PALE=new Color(0xedeafa);
    static final Color BORDER=new Color(0xd9dfe9), MUTED=new Color(0x536277);
    private StudioStyle() {}

    static JButton button(String text) {
        JButton b=new JButton(text) {
            @Override protected void paintComponent(Graphics graphics) {
                Graphics2D g=(Graphics2D)graphics.create();
                g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                Color fill=getBackground();
                if(getModel().isPressed()) fill=fill.darker();
                else if(isRolloverEnabled() && getModel().isRollover() && isEnabled()) fill=fill.equals(Color.WHITE) ? PALE : fill.brighter();
                g.setColor(fill);g.fillRoundRect(0,0,getWidth(),getHeight(),14,14);
                if(fill.equals(Color.WHITE) || hasFocus()) {
                    g.setColor(hasFocus() ? PURPLE : BORDER);g.drawRoundRect(0,0,getWidth()-1,getHeight()-1,14,14);
                }
                g.dispose();super.paintComponent(graphics);
            }
        };
        b.setBorder(new EmptyBorder(9,15,9,15));b.setContentAreaFilled(false);b.setFocusPainted(false);
        b.setOpaque(false);b.setRolloverEnabled(true);b.setBackground(Color.WHITE);b.setForeground(NAVY);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));return b;
    }

    static Icon logo() {
        return new Icon(){
            public int getIconWidth(){return 34;}
            public int getIconHeight(){return 34;}
            public void paintIcon(Component c,Graphics graphics,int x,int y){
                Graphics2D g=(Graphics2D)graphics.create();
                g.translate(x,y);g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,RenderingHints.VALUE_ANTIALIAS_ON);
                g.setColor(new Color(0xbeb7ff));g.fillRoundRect(0,0,34,34,10,10);
                g.setColor(NAVY);g.setStroke(new BasicStroke(3f,BasicStroke.CAP_ROUND,BasicStroke.JOIN_ROUND));
                g.drawLine(10,23,23,10);g.drawLine(14,10,23,10);g.drawLine(23,10,23,19);g.dispose();
            }
        };
    }
}
