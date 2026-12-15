package pl.edu.agh.kis.pz1.poker.model.game;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException.ErrorCode;

/**
 * Testy jednostkowe dla P-T4: walidacja błędów domenowych (konfiguracja, brak środków przy
 * deklaracji żetonów, ruch poza turą/fazą, limit podbić, błędne indeksy wymiany) oraz gwarancja
 * pełnej niezmienności stanu gry po każdym odrzuconym ruchu.
 */
class PokerGameValidationTest {

    private static ErrorCode assertPokerError(Runnable action) {
        PokerException ex = assertThrows(PokerException.class, action::run);
        return ex.getErrorCode();
    }

    @Test
    void rejectsInvalidGameConfigAndInsufficientDeckSize() {
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(1, 10, 10, 200, 5)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(5, 10, 10, 200, 5)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(2, 0, 10, 200, 5)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(2, 10, 0, 200, 5)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(2, 10, 10, 200, 0)));
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(2, 10, 10, 200, 6)));
        // ante=10, smallBet=10 -> minRequiredChips = 130; 129 musi zostać odrzucone
        assertEquals(ErrorCode.INVALID_CONFIG, assertPokerError(() -> new GameConfig(2, 10, 10, 129, 5)));

        GameConfig validConfig = GameConfig.standard(2, 10, 200);
        Deck tooSmallDeck = Deck.of(List.of(Card.parse("AS"), Card.parse("KH")));
        assertEquals(ErrorCode.INVALID_CONFIG,
                assertPokerError(() -> PokerGameFactory.create(validConfig, tooSmallDeck)));
        assertThrows(NullPointerException.class, () -> PokerGameFactory.create(null, Deck.standard()));
        assertThrows(NullPointerException.class, () -> PokerGameFactory.create(validConfig, null));
    }

    @Test
    void rejectsInvalidLobbyOperationsAndInsufficientDeclaredChipsWithoutMutatingState() {
        // ante=10, smallBet=10 -> minRequiredChips = 130
        PokerGame game = PokerGameFactory.create(GameConfig.standard(2, 10, 200), Deck.standard());
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.addPlayer(null, "Ala")));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.addPlayer(" ", "Ala")));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.addPlayer("p1", null)));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.addPlayer("p1", " ")));
        assertEquals(ErrorCode.INSUFFICIENT_CHIPS, assertPokerError(() -> game.addPlayer("p1", "Ala", 129)));
        assertEquals(0, game.getPlayers().size());

        game.addPlayer("p1", "Ala", 130);
        assertEquals(ErrorCode.DUPLICATE_PLAYER, assertPokerError(() -> game.addPlayer("p1", "Inna")));
        assertEquals(ErrorCode.NOT_ENOUGH_PLAYERS, assertPokerError(() -> game.start("p1")));
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.check("p1")));
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.draw("p1", List.of())));

        game.addPlayer("p2", "Jan");
        assertEquals(ErrorCode.GAME_FULL, assertPokerError(() -> game.addPlayer("p3", "Ola")));
        assertEquals(ErrorCode.UNAUTHORIZED, assertPokerError(() -> game.start("p2")));
        assertEquals(GamePhase.LOBBY, game.getPhase());

        game.start("p1");
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.start("p1")));
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.addPlayer("p3", "Ola")));
    }

    @Test
    void rejectsOutOfTurnWrongPhaseAndInvalidBettingWithoutStateChange() {
        PokerGame game = PokerGameFactory.create(GameConfig.standard(2, 10, 200), Deck.standard());
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.start("p1");

        int potBefore = game.getPot();
        int p1ChipsBefore = game.getPlayer("p1").getChips();
        int p2ChipsBefore = game.getPlayer("p2").getChips();

        assertEquals(ErrorCode.PLAYER_NOT_FOUND, assertPokerError(() -> game.check("unknown")));
        assertEquals(ErrorCode.OUT_OF_TURN, assertPokerError(() -> game.check("p2")));
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.draw("p1", List.of())));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.call("p1")));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.raise("p1")));

        assertEquals(GamePhase.BET1, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(potBefore, game.getPot());
        assertEquals(p1ChipsBefore, game.getPlayer("p1").getChips());
        assertEquals(p2ChipsBefore, game.getPlayer("p2").getChips());

        // p1 otwiera zakładem (smallBet=10) -> sprawdzamy błędy dla p2
        game.bet("p1");
        int potAfterBet = game.getPot();
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.check("p2")));
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.bet("p2")));

        assertEquals("p2", game.getCurrentTurnPlayerId());
        assertEquals(potAfterBet, game.getPot());
        assertEquals(p2ChipsBefore, game.getPlayer("p2").getChips());

        // 3 podbicia wyczerpują limit (cap) -> 4. podbicie odrzucone bez zmiany stanu
        game.raise("p2");
        game.raise("p1");
        game.raise("p2");
        int potAtCap = game.getPot();
        int p1ChipsAtCap = game.getPlayer("p1").getChips();
        assertEquals(ErrorCode.INVALID_MOVE, assertPokerError(() -> game.raise("p1")));
        assertEquals("p1", game.getCurrentTurnPlayerId());
        assertEquals(3, game.getRaisesInRound());
        assertEquals(potAtCap, game.getPot());
        assertEquals(p1ChipsAtCap, game.getPlayer("p1").getChips());
    }

    @Test
    void rejectsIllegalDrawIndicesWithoutPartialHandOrDeckMutation() {
        PokerGame game = PokerGameFactory.create(new GameConfig(2, 10, 10, 200, 3), Deck.standard());
        game.addPlayer("p1", "Ala");
        game.addPlayer("p2", "Jan");
        game.start("p1");
        game.check("p1");
        game.check("p2");

        assertEquals(GamePhase.DRAW, game.getPhase());
        List<Card> p1HandBefore = game.getPlayer("p1").getHand();
        int deckRemainingBefore = game.getRemainingDeckSize();
        int discardSizeBefore = game.getDiscardPile().size();

        List<Integer> withNull = new ArrayList<>();
        withNull.add(0);
        withNull.add(null);

        assertEquals(ErrorCode.OUT_OF_TURN, assertPokerError(() -> game.draw("p2", List.of(0))));
        assertEquals(ErrorCode.INVALID_PHASE, assertPokerError(() -> game.check("p1")));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", null)));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", List.of(0, 1, 2, 3))));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", List.of(-1))));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", List.of(5))));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", withNull)));
        assertEquals(ErrorCode.ILLEGAL_DRAW, assertPokerError(() -> game.draw("p1", List.of(1, 1))));

        // Zero częściowej wymiany: ręka, talia, stos odrzuconych, faza i tura są nietknięte
        assertEquals(p1HandBefore, game.getPlayer("p1").getHand());
        assertEquals(deckRemainingBefore, game.getRemainingDeckSize());
        assertEquals(discardSizeBefore, game.getDiscardPile().size());
        assertEquals(GamePhase.DRAW, game.getPhase());
        assertEquals("p1", game.getCurrentTurnPlayerId());
    }
}
