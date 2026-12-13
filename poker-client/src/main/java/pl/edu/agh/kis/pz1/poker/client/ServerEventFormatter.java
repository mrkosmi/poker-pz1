package pl.edu.agh.kis.pz1.poker.client;

import java.util.Map;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Bezstanowy formater zamieniający komunikaty protokołu z serwera na zwięzłe komunikaty konsolowe.
 */
public final class ServerEventFormatter {

    private ServerEventFormatter() {
    }

    /**
     * Formatuje komunikat serwera do czytelnej pojedynczej linii tekstu dla gracza.
     *
     * @param msg komunikat odebrany z serwera
     * @return sformatowany tekst do wyświetlenia w terminalu
     */
    public static String format(ProtocolMessage msg) {
        Map<String, String> p = msg.params();
        return switch (msg.type()) {
            case WELCOME -> "[WELCOME] Gra " + p.get("GAME") + " | gracz " + p.get("PLAYER")
                    + " | żetony: " + p.get("CHIPS");
            case OK -> "[OK] " + p.get("ACTION");
            case ERR -> "[BŁĄD] " + p.get("CODE");
            case LOBBY -> "[LOBBY " + msg.gameId() + "] Gracze: " + p.get("PLAYERS")
                    + " | inicjator: " + p.get("INITIATOR")
                    + " | ante=" + p.get("ANTE")
                    + " smallBet=" + p.get("SMALL_BET")
                    + " bigBet=" + p.get("BIG_BET")
                    + " minChips=" + p.get("MIN_CHIPS")
                    + " | skład: " + p.get("MEMBERS");
            case HAND -> "[RĘKA " + msg.playerId() + "] " + formatCards(p.get("CARDS"), true);
            case TURN -> "[TURA " + msg.gameId() + "] " + p.get("PHASE")
                    + " | ruch: " + p.get("PLAYER")
                    + " | pula: " + p.get("POT")
                    + " | zakład: " + p.get("CURRENT_BET")
                    + " (CALL=" + p.get("CALL")
                    + ", krok=" + p.get("STEP")
                    + ", podbicia=" + p.get("RAISES_LEFT") + ")";
            case MOVE -> "[RUCH " + msg.gameId() + "] " + p.get("PLAYER") + " -> " + p.get("ACTION")
                    + " (pula: " + p.get("POT")
                    + ", żetony: " + p.get("CHIPS")
                    + ", zakład: " + p.get("CURRENT_BET") + ")";
            case DRAW_DONE -> "[WYMIANA " + msg.gameId() + "] " + p.get("PLAYER")
                    + " wymienił kart: " + p.get("COUNT");
            case STATE -> "[STATUS " + msg.gameId() + "] " + p.get("PHASE")
                    + " | tura: " + p.get("TURN")
                    + " | pula: " + p.get("POT")
                    + " | CALL=" + p.get("CALL")
                    + " | ręka: " + formatCards(p.get("HAND"), true)
                    + " | gracze: " + p.get("PLAYERS");
            case SHOWDOWN -> "[SHOWDOWN " + msg.gameId() + "] " + p.get("PLAYER")
                    + ": " + formatCards(p.get("CARDS"), false) + " -> " + p.get("CATEGORY");
            case END -> "[KONIEC " + msg.gameId() + "] Powód: " + p.get("REASON")
                    + " | wypłaty: " + p.get("PAYOUTS")
                    + " | salda: " + p.get("CHIPS");
            default -> ProtocolCodec.encode(msg);
        };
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
            if (withIndices) sb.append('[').append(i).append("]:");

            sb.append(cards[i], 0, cards[i].length() - 1).append(toSymbol(cards[i].charAt(cards[i].length() - 1)));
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
