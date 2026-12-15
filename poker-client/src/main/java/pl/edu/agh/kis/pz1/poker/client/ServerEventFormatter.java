package pl.edu.agh.kis.pz1.poker.client;

import java.util.Arrays;
import java.util.Map;
import java.util.stream.Collectors;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Bezstanowy formater zamieniający komunikaty protokołu z serwera na zwięzłe komunikaty konsolowe,
 * prezentujący graczy w formacie {@code Imię (id)} (np. {@code Ala (p1)}).
 */
public final class ServerEventFormatter {

    private ServerEventFormatter() {
    }

    /**
     * Formatuje komunikat serwera do czytelnej pojedynczej linii tekstu dla gracza.
     *
     * @param msg komunikat odebrany z serwera
     * @param session bieżąca sesja klienta (źródło mapowania {@code playerId -> imię})
     * @return sformatowany tekst do wyświetlenia w terminalu
     */
    public static String format(ProtocolMessage msg, ClientSession session) {
        Map<String, String> p = msg.params();
        return switch (msg.type()) {
            case WELCOME -> "[WELCOME] Gra " + p.get("GAME")
                    + " | gracz " + session.formatPlayer(p.get("PLAYER"))
                    + " | żetony: " + p.get("CHIPS");
            case OK -> "[OK] " + p.get("ACTION");
            case ERR -> "[BŁĄD] " + p.get("CODE");
            case LOBBY -> "[LOBBY " + msg.gameId() + " | " + p.get("VARIANT") + " / " + p.get("LIMIT") + "] Gracze: "
                    + p.get("PLAYERS")
                    + " | inicjator: " + session.formatPlayer(p.get("INITIATOR"))
                    + " | ante=" + p.get("ANTE")
                    + " smallBet=" + p.get("SMALL_BET")
                    + " bigBet=" + p.get("BIG_BET")
                    + " minChips=" + p.get("MIN_CHIPS")
                    + " | skład: " + formatMembers(p.get("MEMBERS"));
            case GAMES -> "[STOŁY] " + formatOpenLobbies(p.get("LOBBIES"));
            case HAND -> "[RĘKA " + session.formatPlayer(msg.playerId()) + "] "
                    + formatCards(p.get("CARDS"), true);
            case BOARD -> "[STÓŁ " + msg.gameId() + " | " + p.get("PHASE") + "] "
                    + formatCards(p.get("CARDS"), false);
            case TURN -> "[TURA " + msg.gameId() + "] " + p.get("PHASE")
                    + " | ruch: " + session.formatPlayer(p.get("PLAYER"))
                    + " | pula: " + p.get("POT")
                    + " | zakład: " + p.get("CURRENT_BET")
                    + " (CALL=" + p.get("CALL")
                    + ", krok=" + p.get("STEP")
                    + ", podbicia=" + formatRaisesLeft(p.get("RAISES_LEFT")) + ")";
            case MOVE -> "[RUCH " + msg.gameId() + "] " + session.formatPlayer(p.get("PLAYER"))
                    + " -> " + p.get("ACTION")
                    + " (pula: " + p.get("POT")
                    + ", żetony: " + p.get("CHIPS")
                    + ", zakład: " + p.get("CURRENT_BET") + ")";
            case DRAW_DONE -> "[WYMIANA " + msg.gameId() + "] " + session.formatPlayer(p.get("PLAYER"))
                    + " wymienił kart: " + p.get("COUNT");
            case STATE -> "[STATUS " + msg.gameId() + "] " + p.get("PHASE")
                    + " | tura: " + session.formatPlayer(p.get("TURN"))
                    + " | pula: " + p.get("POT")
                    + " | CALL=" + p.get("CALL")
                    + " | ręka: " + formatCards(p.get("HAND"), true)
                    + formatBoardPart(p.get("BOARD"))
                    + " | gracze: " + formatStatePlayers(p.get("PLAYERS"));
            case SHOWDOWN -> "[SHOWDOWN " + msg.gameId() + "] " + session.formatPlayer(p.get("PLAYER"))
                    + ": " + formatCards(p.get("CARDS"), false) + " -> " + p.get("CATEGORY");
            case END -> "[KONIEC " + msg.gameId() + "] Powód: " + p.get("REASON")
                    + " | wypłaty: " + formatPlayerAmounts(p.get("PAYOUTS"), session)
                    + " | salda: " + formatPlayerAmounts(p.get("CHIPS"), session);
            default -> ProtocolCodec.encode(msg);
        };
    }

    private static String formatMembers(String membersCsv) {
        return Arrays.stream(membersCsv.split(","))
                .map(entry -> {
                    String[] parts = entry.split(":");
                    return parts.length == 3 ? parts[1] + " (" + parts[0] + "): " + parts[2] : entry;
                })
                .collect(Collectors.joining(", "));
    }

    private static String formatOpenLobbies(String lobbiesCsv) {
        if (lobbiesCsv == null || ProtocolCodec.ABSENT_TOKEN.equals(lobbiesCsv)) {
            return "brak otwartych stołów";
        }
        return Arrays.stream(lobbiesCsv.split(","))
                .map(entry -> {
                    String[] parts = entry.split(":");
                    return parts.length == 7
                            ? parts[0] + " (" + parts[1] + ", " + parts[2]
                                    + ", ante=" + parts[3] + ", bet=" + parts[4] + ", min=" + parts[5] + ")"
                            : entry;
                })
                .collect(Collectors.joining(" | "));
    }

    private static String formatStatePlayers(String playersCsv) {
        return Arrays.stream(playersCsv.split(","))
                .map(entry -> {
                    String[] parts = entry.split(":");
                    return parts.length == 4
                            ? parts[1] + " (" + parts[0] + "): " + parts[2] + " [" + parts[3] + "]"
                            : entry;
                })
                .collect(Collectors.joining(", "));
    }

    private static String formatPlayerAmounts(String pairsCsv, ClientSession session) {
        return Arrays.stream(pairsCsv.split(","))
                .map(entry -> {
                    String[] parts = entry.split(":");
                    return parts.length == 2 ? session.formatPlayer(parts[0]) + ": " + parts[1] : entry;
                })
                .collect(Collectors.joining(", "));
    }

    private static String formatRaisesLeft(String raisesLeft) {
        return "-1".equals(raisesLeft) ? "bez limitu" : raisesLeft;
    }

    private static String formatBoardPart(String boardCsv) {
        if (boardCsv == null || ProtocolCodec.ABSENT_TOKEN.equals(boardCsv)) {
            return "";
        }
        return " | stół: " + formatCards(boardCsv, false);
    }

    private static String formatCards(String cardsCsv, boolean withIndices) {
        if (cardsCsv == null || ProtocolCodec.ABSENT_TOKEN.equals(cardsCsv)) {
            return "-";
        }
        String[] cards = cardsCsv.split(",");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < cards.length; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            if (withIndices) {
                sb.append('[').append(i).append("]:");
            }
            sb.append(cards[i], 0, cards[i].length() - 1)
                    .append(toSymbol(cards[i].charAt(cards[i].length() - 1)));
        }
        return sb.toString();
    }

    private static char toSymbol(char suit) {
        return switch (suit) {
            case 'S' -> '♤';
            case 'H' -> '♡';
            case 'D' -> '♢';
            case 'C' -> '♧';
            default -> suit;
        };
    }
}
