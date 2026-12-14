package pl.edu.agh.kis.pz1.poker.client.gui.model;

import java.util.List;
import java.util.Objects;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;

/**
 * Niezmienny migawkowy obraz pojedynczego gracza przy stole na potrzeby warstwy GUI.
 *
 * @param id identyfikator gracza (np. {@code p1})
 * @param name wyświetlane imię gracza
 * @param chips aktualna liczba żetonów
 * @param folded czy gracz spasował lub opuścił rozdanie
 * @param lastAction etykieta ostatniej akcji gracza w bieżącej rundzie (lub {@code null})
 * @param revealedCards karty ujawnione podczas {@code SHOWDOWN} (pusta lista przed wyłożeniem)
 * @param revealedCategory kategoria układu ujawniona podczas {@code SHOWDOWN} (lub {@code null})
 * @param payout wypłata z puli po zakończeniu rozdania ({@code 0} przed końcem lub bez wygranej)
 */
public record PlayerView(
        String id,
        String name,
        int chips,
        boolean folded,
        String lastAction,
        List<Card> revealedCards,
        HandCategory revealedCategory,
        int payout) {

    /**
     * Normalizuje listę ujawnionych kart do niemodyfikowalnej kopii.
     */
    public PlayerView {
        Objects.requireNonNull(id, "ID gracza nie może być null");
        name = (name == null || name.isBlank()) ? id : name;
        revealedCards = revealedCards == null ? List.of() : List.copyOf(revealedCards);
    }

    /**
     * Tworzy podstawowy widok aktywnego gracza.
     *
     * @param id identyfikator gracza
     * @param name imię gracza
     * @param chips liczba żetonów
     * @return nowy obiekt {@link PlayerView}
     */
    public static PlayerView active(String id, String name, int chips) {
        return new PlayerView(id, name, chips, false, null, List.of(), null, 0);
    }

    /**
     * Zwraca kopię z zaktualizowanym saldem żetonów.
     *
     * @param newChips nowa liczba żetonów
     * @return zaktualizowany widok gracza
     */
    public PlayerView withChips(int newChips) {
        return new PlayerView(id, name, newChips, folded, lastAction, revealedCards, revealedCategory, payout);
    }

    /**
     * Zwraca kopię z zaktualizowanym saldem, flagą pasowania oraz etykietą ostatniej akcji.
     *
     * @param newChips nowa liczba żetonów
     * @param isFolded nowy stan spasowania
     * @param actionLabel etykieta ostatniej akcji
     * @return zaktualizowany widok gracza
     */
    public PlayerView withMove(int newChips, boolean isFolded, String actionLabel) {
        return new PlayerView(id, name, newChips, isFolded, actionLabel, revealedCards, revealedCategory, payout);
    }

    /**
     * Zwraca kopię z nową etykietą ostatniej akcji.
     *
     * @param actionLabel etykieta akcji (lub {@code null}, aby wyczyścić)
     * @return zaktualizowany widok gracza
     */
    public PlayerView withLastAction(String actionLabel) {
        return new PlayerView(id, name, chips, folded, actionLabel, revealedCards, revealedCategory, payout);
    }

    /**
     * Zwraca kopię z ujawnionymi kartami i kategorią układu ze {@code SHOWDOWN}.
     *
     * @param cards ujawnione 5 kart
     * @param category rozpoznana kategoria układu
     * @return zaktualizowany widok gracza
     */
    public PlayerView withShowdown(List<Card> cards, HandCategory category) {
        return new PlayerView(id, name, chips, folded, lastAction, cards, category, payout);
    }

    /**
     * Zwraca kopię z przypisaną wypłatą z puli i końcowym saldem.
     *
     * @param finalChips końcowe saldo żetonów
     * @param wonAmount wygrana kwota z puli
     * @return zaktualizowany widok gracza
     */
    public PlayerView withEndResult(int finalChips, int wonAmount) {
        return new PlayerView(id, name, finalChips, folded, lastAction, revealedCards, revealedCategory, wonAmount);
    }
}
