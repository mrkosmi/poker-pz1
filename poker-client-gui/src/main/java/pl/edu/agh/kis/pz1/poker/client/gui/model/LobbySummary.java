package pl.edu.agh.kis.pz1.poker.client.gui.model;

import java.util.ArrayList;
import java.util.List;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;

/**
 * Podsumowanie pojedynczego otwartego stołu w fazie {@code LOBBY} otrzymane w komunikacie {@code GAMES}.
 *
 * @param gameId identyfikator gry (np. {@code g1})
 * @param initiatorName imię inicjatora stołu
 * @param currentPlayers aktualna liczba graczy przy stole
 * @param maxPlayers docelowa liczba graczy ({@code 2..4})
 * @param ante stawka ante
 * @param smallBet mały zakład ({@code BET1})
 * @param minChips minimalna wymagana liczba żetonów
 * @param maxDraw limit wymienianych kart ({@code 1..5})
 */
public record LobbySummary(
        String gameId,
        String initiatorName,
        int currentPlayers,
        int maxPlayers,
        int ante,
        int smallBet,
        int minChips,
        int maxDraw) {

    /**
     * Zwraca stawkę dużego zakładu ({@code 2 * smallBet}).
     *
     * @return wartość dużego zakładu
     */
    public int bigBet() {
        return smallBet * 2;
    }

    /**
     * Parsuje wartość parametru {@code LOBBIES} z komunikatu {@code GAMES}
     * ({@code "-"} lub wpisy {@code id:inicjator:n/max:ante:smallBet:minChips:maxDraw} rozdzielone przecinkiem).
     *
     * @param lobbiesParam surowa wartość parametru {@code LOBBIES}
     * @return niemodyfikowalna lista sparsowanych stołów
     */
    public static List<LobbySummary> parseList(String lobbiesParam) {
        if (lobbiesParam == null || lobbiesParam.isBlank() || ProtocolCodec.ABSENT_TOKEN.equals(lobbiesParam)) {
            return List.of();
        }
        List<LobbySummary> result = new ArrayList<>();
        for (String entry : lobbiesParam.split(",")) {
            String[] parts = entry.split(":");
            if (parts.length == 7) {
                String[] ratio = parts[2].split("/");
                if (ratio.length == 2) {
                    try {
                        result.add(new LobbySummary(
                                parts[0],
                                parts[1],
                                Integer.parseInt(ratio[0]),
                                Integer.parseInt(ratio[1]),
                                Integer.parseInt(parts[3]),
                                Integer.parseInt(parts[4]),
                                Integer.parseInt(parts[5]),
                                Integer.parseInt(parts[6])));
                    } catch (NumberFormatException ignored) {
                        // Pomijamy uszkodzony wpis
                    }
                }
            }
        }
        return List.copyOf(result);
    }
}
