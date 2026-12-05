package droplink;

import droplink.gui.MainFrame;
import javax.swing.*;
import java.awt.*;

public final class Main {
    public static void main(String[] args) {
        if(System.getProperty("awt.useSystemAAFontSettings")==null)
            System.setProperty("awt.useSystemAAFontSettings","on");
        SwingUtilities.invokeLater(() -> {
            UIManager.put("swing.boldMetal",false);
            Font font = new Font("Segoe UI",Font.PLAIN,14);
            if (!font.getFamily().equalsIgnoreCase("Segoe UI")) font = new Font(Font.SANS_SERIF,Font.PLAIN,14);
            for (Object key : UIManager.getDefaults().keySet().toArray())
                if (UIManager.get(key) instanceof javax.swing.plaf.FontUIResource)
                    UIManager.put(key,new javax.swing.plaf.FontUIResource(font));
            new MainFrame().setVisible(true);
        });
    }
}
