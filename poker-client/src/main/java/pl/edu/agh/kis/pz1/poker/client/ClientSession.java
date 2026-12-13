package pl.edu.agh.kis.pz1.poker.client;

import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Stan bieżącej sesji klienta przechowujący identyfikatory {@code gameId} i {@code playerId}
 * przydzielone przez serwer w komunikacie {@link MessageType#WELCOME}.
 */
public final class ClientSession {

    private volatile String gameId;
    private volatile String playerId;

    /**
     * Zwraca identyfikator bieżącej gry lub {@code null} przed dołączeniem.
     *
     * @return identyfikator gry albo {@code null}
     */
    public String getGameId() {
        return gameId;
    }

    /**
     * Zwraca identyfikator gracza lub {@code null} przed dołączeniem.
     *
     * @return identyfikator gracza albo {@code null}
     */
    public String getPlayerId() {
        return playerId;
    }

    /**
     * Sprawdza, czy klient ma aktywnie przypisane identyfikatory gry i gracza.
     *
     * @throws IllegalArgumentException gdy klient nie dołączył jeszcze do żadnej gry
     */
    public void requireJoined() {
        if (gameId == null || playerId == null) {
            throw new IllegalArgumentException(
                    "Brak przypisanej gry — użyj najpierw 'create' lub 'join' (albo 'raw ...')");
        }
    }

    /**
     * Aktualizuje lub czyści identyfikatory sesji na podstawie komunikatu z serwera.
     *
     * @param message zdekodowana wiadomość od serwera
     */
    public void updateFromServer(ProtocolMessage message) {
        if (message.type() == MessageType.WELCOME) {
            this.gameId = message.getParam("GAME");
            this.playerId = message.getParam("PLAYER");
        } else if (message.type() == MessageType.OK) {
            String action = message.getParam("ACTION");
            if ("LEAVE".equals(action) || "QUIT".equals(action)) {
                this.gameId = null;
                this.playerId = null;
            }
        }
    }
}
