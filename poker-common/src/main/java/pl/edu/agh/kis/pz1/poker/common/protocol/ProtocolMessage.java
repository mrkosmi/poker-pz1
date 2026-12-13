package pl.edu.agh.kis.pz1.poker.common.protocol;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;

/**
 * Niezmienna reprezentacja pojedynczej ramki protokołu tekstowego
 * ({@code GAME_ID PLAYER_ID ACTION [KEY=VALUE ...]}).
 *
 * <p>Wartość {@code null} w {@code gameId} lub {@code playerId} odpowiada symbolowi {@code "-"} w ramce.
 *
 * @param gameId identyfikator gry lub {@code null} (odpowiednik {@code "-"})
 * @param playerId identyfikator gracza lub {@code null} (odpowiednik {@code "-"})
 * @param type typ komunikatu ze słownika {@link MessageType}
 * @param params uporządkowana, niemodyfikowalna mapa parametrów {@code KEY -> VALUE}
 */
public record ProtocolMessage(
        String gameId,
        String playerId,
        MessageType type,
        Map<String, String> params) {

    /**
     * Tworzy niezmienną kopię mapy parametrów zachowującą kolejność wpisów.
     */
    public ProtocolMessage {
        Objects.requireNonNull(type, "Typ komunikatu nie może być null");
        Objects.requireNonNull(params, "Mapa parametrów nie może być null");
        params = Collections.unmodifiableMap(new LinkedHashMap<>(params));
    }

    /**
     * Tworzy komunikat bez parametrów.
     *
     * @param gameId identyfikator gry lub {@code null}
     * @param playerId identyfikator gracza lub {@code null}
     * @param type typ komunikatu
     * @return nowa wiadomość protokołu
     */
    public static ProtocolMessage of(String gameId, String playerId, MessageType type) {
        return new ProtocolMessage(gameId, playerId, type, Map.of());
    }

    /**
     * Zwraca wartość parametru tekstowego lub {@code null}, jeśli parametr nie występuje.
     *
     * @param key nazwa parametru
     * @return wartość parametru albo {@code null}
     */
    public String getParam(String key) {
        return params.get(key);
    }

    /**
     * Zwraca wartość wymaganego parametru całkowitego.
     *
     * @param key nazwa parametru
     * @return sparsowana wartość {@code int}
     * @throws ProtocolException gdy parametru brakuje lub nie jest liczbą całkowitą
     */
    public int getIntParam(String key) {
        String raw = params.get(key);
        if (raw == null) {
            throw new ProtocolException(ProtocolException.ErrorCode.MISSING_PARAM, "Brak parametru: " + key);
        }
        try {
            return Integer.parseInt(raw);
        } catch (NumberFormatException ex) {
            throw new ProtocolException(ProtocolException.ErrorCode.INVALID_PARAM_VALUE,
                    "Parametr " + key + " musi być liczbą całkowitą, otrzymano: " + raw);
        }
    }

    /**
     * Zwraca opcjonalną wartość parametru całkowitego.
     *
     * @param key nazwa parametru
     * @return {@link OptionalInt} pusty, jeśli klucz nie występuje
     */
    public OptionalInt getOptionalIntParam(String key) {
        if (!params.containsKey(key)) {
            return OptionalInt.empty();
        }
        return OptionalInt.of(getIntParam(key));
    }

    /**
     * Parsuje parametr {@code CARDS} z akcji {@link MessageType#DRAW} do listy indeksów kart.
     * Wartość {@code "-"} oznacza brak wymiany i zwraca pustą listę.
     *
     * @return niemodyfikowalna lista indeksów kart (pusta dla {@code CARDS=-})
     */
    public List<Integer> getDrawCardIndices() {
        String raw = params.get("CARDS");
        if (raw == null) {
            throw new ProtocolException(ProtocolException.ErrorCode.MISSING_PARAM, "Brak parametru: CARDS");
        }
        if (ProtocolCodec.ABSENT_TOKEN.equals(raw)) {
            return List.of();
        }
        String[] parts = raw.split(",", -1);
        List<Integer> indices = new ArrayList<>(parts.length);
        for (String part : parts) {
            if (part.isEmpty()) {
                throw new ProtocolException(ProtocolException.ErrorCode.INVALID_PARAM_VALUE,
                        "Pusty element na liście indeksów CARDS: " + raw);
            }
            try {
                indices.add(Integer.parseInt(part));
            } catch (NumberFormatException ex) {
                throw new ProtocolException(ProtocolException.ErrorCode.INVALID_PARAM_VALUE,
                        "Nieprawidłowy indeks karty w CARDS: " + part);
            }
        }
        return List.copyOf(indices);
    }
}
