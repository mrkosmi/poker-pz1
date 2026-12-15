package pl.edu.agh.kis.pz1.poker.model.game;

/**
 * Rzeczywiste fazy cyklu życia pojedynczego rozdania dla obsługiwanych wariantów pokera:
 * <ul>
 *   <li>5-Card Draw: {@code LOBBY -> BET1 -> DRAW -> BET2 -> END}</li>
 *   <li>Texas Hold'em: {@code LOBBY -> PRE_FLOP -> FLOP -> TURN -> RIVER -> END}</li>
 * </ul>
 */
public enum GamePhase {
    LOBBY,
    BET1,
    DRAW,
    BET2,
    PRE_FLOP,
    FLOP,
    TURN,
    RIVER,
    END
}
