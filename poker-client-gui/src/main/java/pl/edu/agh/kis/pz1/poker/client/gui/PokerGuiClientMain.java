package pl.edu.agh.kis.pz1.poker.client.gui;

import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import pl.edu.agh.kis.pz1.poker.client.gui.ui.PokerGuiFrame;

/**
 * Punkt wejścia graficznego klienta pokera (alternatywny moduł {@code poker-client-gui}).
 * Obsługuje opcjonalne flagi startowe {@code --host} oraz {@code --port} zgodne z klientem konsolowym.
 */
public final class PokerGuiClientMain {

    private static final String DEFAULT_HOST = "srv38.mikr.us";
    private static final int DEFAULT_PORT = 30128;

    private PokerGuiClientMain() {
    }

    /**
     * Uruchamia okno graficznego klienta pokera w wątku Swing EDT.
     *
     * @param args opcjonalne parametry {@code --host <adres>} oraz {@code --port <numer>}
     */
    public static void main(String[] args) {
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;

        try {
            for (int i = 0; i < args.length; i++) {
                String flag = args[i];
                if (i + 1 >= args.length) {
                    throw new IllegalArgumentException("Brak wartości dla parametru: " + flag);
                }
                String value = args[++i];
                switch (flag) {
                    case "--host" -> host = value;
                    case "--port" -> port = Integer.parseInt(value);
                    default -> throw new IllegalArgumentException("Nieznany parametr: " + flag);
                }
            }
        } catch (RuntimeException ex) {
            System.err.println("Błędne parametry: " + ex.getMessage());
            System.err.println("Użycie: java -jar poker-client-gui-1.0-SNAPSHOT-jar-with-dependencies.jar "
                    + "[--host srv38.mikr.us] [--port 30128]");
            return;
        }

        configureSystemLook();
        final String resolvedHost = host;
        final int resolvedPort = port;
        SwingUtilities.invokeLater(() -> {
            PokerGuiFrame frame = new PokerGuiFrame(resolvedHost, resolvedPort);
            frame.setVisible(true);
        });
    }

    private static void configureSystemLook() {
        System.setProperty("apple.awt.application.name", "Royal Flush Poker");
        System.setProperty("apple.awt.application.appearance", "NSAppearanceNameDarkAqua");
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
        try {
            UIManager.setLookAndFeel(UIManager.getCrossPlatformLookAndFeelClassName());
        } catch (Exception ignored) {
            // Domyślny LookAndFeel wystarczy, ponieważ komponenty rysowane są własnym rendererem Java2D
        }
    }
}
