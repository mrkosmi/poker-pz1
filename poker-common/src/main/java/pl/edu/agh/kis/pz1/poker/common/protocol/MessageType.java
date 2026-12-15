package pl.edu.agh.kis.pz1.poker.common.protocol;

import java.util.Set;
import lombok.Getter;

/**
 * Słownik wszystkich typów komunikatów protokołu tekstowego wraz z deklaratywnym kontraktem
 * kierunku, wymagań dla identyfikatorów ({@code GAME_ID}, {@code PLAYER_ID}) oraz dozwolonych kluczy parametrów.
 */
@Getter
public enum MessageType {

    // Klient -> Serwer
    CREATE(Direction.CLIENT_TO_SERVER, IdPolicy.FORBIDDEN, IdPolicy.FORBIDDEN,
            Set.of("NAME"), Set.of("VARIANT", "LIMIT", "PLAYERS", "ANTE", "SMALL_BET", "CHIPS", "MAX_DRAW")),
    LIST(Direction.CLIENT_TO_SERVER, IdPolicy.FORBIDDEN, IdPolicy.FORBIDDEN,
            Set.of(), Set.of()),
    JOIN(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("NAME"), Set.of("CHIPS")),
    START(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    CHECK(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    BET(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of("AMOUNT")),
    CALL(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    RAISE(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of("AMOUNT")),
    FOLD(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    DRAW(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of("CARDS"), Set.of()),
    STATUS(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    LEAVE(Direction.CLIENT_TO_SERVER, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of(), Set.of()),
    QUIT(Direction.CLIENT_TO_SERVER, IdPolicy.OPTIONAL, IdPolicy.OPTIONAL,
            Set.of(), Set.of()),

    // Serwer -> Klient
    WELCOME(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of("GAME", "PLAYER", "CHIPS"), Set.of()),
    OK(Direction.SERVER_TO_CLIENT, IdPolicy.OPTIONAL, IdPolicy.OPTIONAL,
            Set.of("ACTION"), Set.of()),
    ERR(Direction.SERVER_TO_CLIENT, IdPolicy.OPTIONAL, IdPolicy.OPTIONAL,
            Set.of("CODE"), Set.of()),
    LOBBY(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("VARIANT", "LIMIT", "PLAYERS", "INITIATOR", "ANTE", "SMALL_BET", "BIG_BET", "MIN_CHIPS", "MAX_DRAW", "MEMBERS"),
            Set.of()),
    GAMES(Direction.SERVER_TO_CLIENT, IdPolicy.FORBIDDEN, IdPolicy.FORBIDDEN,
            Set.of("LOBBIES"), Set.of()),
    HAND(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of("CARDS"), Set.of()),
    BOARD(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("PHASE", "CARDS"), Set.of()),
    TURN(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("PLAYER", "PHASE", "POT", "CURRENT_BET", "CALL", "STEP", "RAISES_LEFT"), Set.of()),
    MOVE(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("PLAYER", "ACTION", "POT", "CHIPS", "CURRENT_BET"), Set.of()),
    DRAW_DONE(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("PLAYER", "COUNT"), Set.of()),
    STATE(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.REQUIRED,
            Set.of("PHASE", "TURN", "POT", "CURRENT_BET", "CALL", "STEP", "RAISES_LEFT", "HAND", "BOARD", "PLAYERS"),
            Set.of()),
    SHOWDOWN(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("PLAYER", "CARDS", "CATEGORY"), Set.of()),
    END(Direction.SERVER_TO_CLIENT, IdPolicy.REQUIRED, IdPolicy.FORBIDDEN,
            Set.of("REASON", "PAYOUTS", "CHIPS"), Set.of());

    /**
     * Kierunek komunikatu w protokole.
     */
    public enum Direction {
        CLIENT_TO_SERVER,
        SERVER_TO_CLIENT
    }

    /**
     * Zasada dopuszczalności identyfikatora ({@code GAME_ID} lub {@code PLAYER_ID}) w nagłówku ramki.
     */
    public enum IdPolicy {
        REQUIRED,
        FORBIDDEN,
        OPTIONAL
    }

    private final Direction direction;
    private final IdPolicy gameIdPolicy;
    private final IdPolicy playerIdPolicy;
    private final Set<String> requiredParams;
    private final Set<String> optionalParams;

    MessageType(
            Direction direction,
            IdPolicy gameIdPolicy,
            IdPolicy playerIdPolicy,
            Set<String> requiredParams,
            Set<String> optionalParams) {
        this.direction = direction;
        this.gameIdPolicy = gameIdPolicy;
        this.playerIdPolicy = playerIdPolicy;
        this.requiredParams = requiredParams;
        this.optionalParams = optionalParams;
    }

    /**
     * Sprawdza, czy podany klucz parametru jest dozwolony (wymagany lub opcjonalny) dla tego typu wiadomości.
     *
     * @param key nazwa klucza parametru
     * @return {@code true}, gdy klucz należy do specyfikacji tej akcji
     */
    public boolean isAllowedParam(String key) {
        return requiredParams.contains(key) || optionalParams.contains(key);
    }
}
