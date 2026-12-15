package pl.edu.agh.kis.pz1.poker.model.game;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import lombok.Getter;
import pl.edu.agh.kis.pz1.poker.model.card.Card;

/**
 * Stan pojedynczego gracza w obrębie rozdania.
 * Modyfikacje stanu są ograniczone pakietowo i wykonywane wyłącznie przez {@link PokerGame}.
 */
public final class Player {

    @Getter
    private final String id;
    @Getter
    private final String name;
    @Getter
    private int chips;
    private final List<Card> hand = new ArrayList<>();
    @Getter
    private boolean folded;
    @Getter
    private int currentRoundBet;
    @Getter
    private int totalCommitted;
    @Getter
    private boolean actedInPhase;

    Player(String id, String name, int startingChips) {
        this.id = Objects.requireNonNull(id, "Identyfikator gracza nie może być null");
        this.name = Objects.requireNonNull(name, "Nazwa gracza nie może być null");
        this.chips = startingChips;
    }

    /**
     * Zwraca niemodyfikowalną kopię kart na ręce gracza.
     *
     * @return lista kart (pusta w fazie {@code LOBBY}, 5 kart po rozdaniu)
     */
    public List<Card> getHand() {
        return List.copyOf(hand);
    }

    /**
     * Informuje, czy niepasujący gracz postawił już wszystkie swoje żetony ({@code all-in}).
     *
     * @return {@code true}, gdy gracz nie spasował i ma {@code 0} żetonów
     */
    public boolean isAllIn() {
        return !folded && chips == 0;
    }

    void setInitialHand(List<Card> cards) {
        hand.clear();
        hand.addAll(cards);
    }

    List<Card> replaceCards(List<Integer> indices, List<Card> replacements) {
        List<Card> discarded = new ArrayList<>(indices.size());
        for (int i = 0; i < indices.size(); i++) {
            int idx = indices.get(i);
            discarded.add(hand.set(idx, replacements.get(i)));
        }
        return discarded;
    }

    void payAnte(int amount) {
        chips -= amount;
        totalCommitted += amount;
    }

    void betChips(int amount) {
        chips -= amount;
        currentRoundBet += amount;
        totalCommitted += amount;
    }

    void addWinnings(int amount) {
        chips += amount;
    }

    void resetForNewPhase() {
        currentRoundBet = 0;
        actedInPhase = false;
    }

    void resetActed() {
        actedInPhase = false;
    }

    void markActed() {
        actedInPhase = true;
    }

    void markFolded() {
        folded = true;
    }
}
