package pl.edu.agh.kis.pz1.poker.client.gui.model;

import java.time.LocalTime;
import java.time.format.DateTimeFormatter;

/**
 * Pojedynczy wpis w historii zdarzeń stołu wyświetlany w panelu bocznym GUI.
 *
 * @param timestamp czas odebrania lub wysłania zdarzenia
 * @param category kategoria stylistyczna wpisu
 * @param title krótki nagłówek/znacznik wpisu
 * @param message czytelna treść zdarzenia
 */
public record ActivityEntry(
        LocalTime timestamp,
        Category category,
        String title,
        String message) {

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss");

    /**
     * Kategoria wpisu determinująca kolor akcentu w panelu historii.
     */
    public enum Category {
        INFO,
        LOBBY,
        TURN,
        MOVE,
        DRAW,
        SHOWDOWN,
        END,
        ERROR,
        OUTGOING
    }

    /**
     * Formatuje znacznik czasu jako {@code HH:mm:ss}.
     *
     * @return sformatowany czas zdarzenia
     */
    public String formattedTime() {
        return timestamp.format(TIME_FMT);
    }
}
