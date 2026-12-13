package pl.edu.agh.kis.pz1.poker.model.game;

/**
 * Pięć rzeczywistych faz cyklu życia pojedynczego rozdania 5-Card Draw.
 * Pobranie ante i rozdanie kart następuje przy przejściu {@code LOBBY -> BET1},
 * a wyłożenie kart i wypłata puli przy przejściu do {@code END}.
 */
public enum GamePhase {
    LOBBY,
    BET1,
    DRAW,
    BET2,
    END
}
