package pl.edu.agh.kis.pz1.poker.client;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Stan bieżącej sesji klienta przechowujący identyfikatory {@code gameId} i {@code playerId}
 * przydzielone przez serwer oraz mapowanie identyfikatorów graczy przy stole na ich imiona.
 */
public final class ClientSession {

    private volatile String gameId;
    private volatile String playerId;
    private final Map<String, String> playerNames = new ConcurrentHashMap<>();

    /**
     * Tworzy pustą sesję klienta (przed dołączeniem do gry).
     */
    public ClientSession() {
    }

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
     * Zwraca czytelną etykietę gracza w formacie {@code Imię (id)} (np. {@code "Ala (p1)"}),
     * a jeśli imię nie jest jeszcze znane — samo {@code id}. Dla {@code null} lub {@code "-"} zwraca {@code "-"}.
     *
     * @param id identyfikator gracza z komunikatu serwera
     * @return sformatowana etykieta gracza
     */
    public String formatPlayer(String id) {
        if (id == null || ProtocolCodec.ABSENT_TOKEN.equals(id)) {
            return ProtocolCodec.ABSENT_TOKEN;
        }
        String name = playerNames.get(id);
        return name != null ? name + " (" + id + ")" : id;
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
     * Aktualizuje identyfikatory sesji oraz mapę imion graczy na podstawie komunikatu z serwera.
     *
     * @param message zdekodowana wiadomość od serwera
     */
    public void updateFromServer(ProtocolMessage message) {
        switch (message.type()) {
            case WELCOME -> {
                this.gameId = message.getParam("GAME");
                this.playerId = message.getParam("PLAYER");
                this.playerNames.clear();
            }
            case LOBBY -> updateNames(message.getParam("MEMBERS"), true);
            case STATE -> updateNames(message.getParam("PLAYERS"), false);
            case OK -> {
                String action = message.getParam("ACTION");
                if ("LEAVE".equals(action) || "QUIT".equals(action)) {
                    clear();
                }
            }
            default -> {
                // Pozostałe komunikaty nie zmieniają metadanych sesji
            }
        }
    }

    /**
     * Czyści zapamiętane identyfikatory sesji oraz mapę imion graczy.
     */
    public void clear() {
        this.gameId = null;
        this.playerId = null;
        this.playerNames.clear();
    }

    private void updateNames(String csv, boolean replaceAll) {
        if (csv == null || csv.isEmpty()) {
            return;
        }
        if (replaceAll) {
            playerNames.clear();
        }
        for (String entry : csv.split(",")) {
            String[] parts = entry.split(":");
            if (parts.length >= 2) {
                playerNames.put(parts[0], parts[1]);
            }
        }
    }
}
