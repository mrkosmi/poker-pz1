package pl.edu.agh.kis.pz1.poker.common.protocol;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType.IdPolicy;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException.ErrorCode;

/**
 * Bezstanowy parser i enkoder tekstowego protokołu {@code GAME_ID PLAYER_ID ACTION [KEY=VALUE ...]}.
 *
 * <p>Odpowiada wyłącznie za poprawność składniową, słownik akcji/kluczy, politykę identyfikatorów
 * oraz typy parametrów — nigdy nie wykonuje ruchów i nie zna aktualnej fazy ani tury gry.
 */
public final class ProtocolCodec {

    /**
     * Symbol oznaczający brak identyfikatora ({@code GAME_ID}/{@code PLAYER_ID}) lub brak wymienianych kart.
     */
    public static final String ABSENT_TOKEN = "-";

    private static final Pattern VALID_ID_PATTERN = Pattern.compile("[A-Za-z0-9][A-Za-z0-9_-]{0,31}");
    private static final Set<String> VALID_VARIANTS = Set.of("FIVE_CARD_DRAW", "TEXAS_HOLDEM");
    private static final Set<String> VALID_LIMITS = Set.of("FIXED_LIMIT", "NO_LIMIT");

    private static final Map<MessageType, Set<String>> INTEGER_PARAMS = Map.ofEntries(
            Map.entry(MessageType.CREATE, Set.of("PLAYERS", "ANTE", "SMALL_BET", "CHIPS", "MAX_DRAW")),
            Map.entry(MessageType.JOIN, Set.of("CHIPS")),
            Map.entry(MessageType.BET, Set.of("AMOUNT")),
            Map.entry(MessageType.RAISE, Set.of("AMOUNT")),
            Map.entry(MessageType.WELCOME, Set.of("CHIPS")),
            Map.entry(MessageType.LOBBY, Set.of("ANTE", "SMALL_BET", "BIG_BET", "MIN_CHIPS", "MAX_DRAW")),
            Map.entry(MessageType.TURN, Set.of("POT", "CURRENT_BET", "CALL", "STEP", "RAISES_LEFT")),
            Map.entry(MessageType.MOVE, Set.of("POT", "CHIPS", "CURRENT_BET")),
            Map.entry(MessageType.DRAW_DONE, Set.of("COUNT")),
            Map.entry(MessageType.STATE, Set.of("POT", "CURRENT_BET", "CALL", "STEP", "RAISES_LEFT"))
    );

    private ProtocolCodec() {
    }

    /**
     * Parsuje pojedynczą linię protokołu (bez kończącego znaku {@code LF}) i waliduje jej pełną składnię.
     *
     * @param line pojedyncza linia UTF-8
     * @return zwalidowany obiekt {@link ProtocolMessage}
     * @throws ProtocolException przy błędzie składni, nieznanej akcji, błędnym ID lub złych parametrach
     */
    public static ProtocolMessage parse(String line) {
        if (line == null || line.isEmpty()) {
            throw new ProtocolException(ErrorCode.SYNTAX_ERROR, "Pusta linia komunikatu");
        }
        if (containsControlOrNonSpaceWhitespace(line)) {
            throw new ProtocolException(ErrorCode.SYNTAX_ERROR,
                    "Komunikat nie może zawierać znaków nowej linii ani tabulatorów");
        }

        String[] tokens = line.split(" ", -1);
        if (tokens.length < 3) {
            throw new ProtocolException(ErrorCode.SYNTAX_ERROR,
                    "Wymagany format nagłówka: GAME_ID PLAYER_ID ACTION [KEY=VALUE ...]");
        }
        for (String token : tokens) {
            if (token.isEmpty()) {
                throw new ProtocolException(ErrorCode.SYNTAX_ERROR,
                        "Niedozwolone puste pole lub wielokrotna spacja w komunikacie");
            }
        }

        MessageType type = parseMessageType(tokens[2]);
        String gameId = parseHeaderId(tokens[0], type.getGameIdPolicy(), "GAME_ID");
        String playerId = parseHeaderId(tokens[1], type.getPlayerIdPolicy(), "PLAYER_ID");

        Map<String, String> params = new LinkedHashMap<>();
        for (int i = 3; i < tokens.length; i++) {
            String token = tokens[i];
            int eq = token.indexOf('=');
            if (eq <= 0 || eq == token.length() - 1) {
                throw new ProtocolException(ErrorCode.SYNTAX_ERROR,
                        "Nieprawidłowy format parametru (oczekiwano KEY=VALUE): " + token);
            }
            String key = token.substring(0, eq);
            String value = token.substring(eq + 1);
            if (!type.isAllowedParam(key)) {
                throw new ProtocolException(ErrorCode.UNKNOWN_PARAM,
                        "Nieznany parametr " + key + " dla akcji " + type);
            }
            if (params.put(key, value) != null) {
                throw new ProtocolException(ErrorCode.DUPLICATE_PARAM,
                        "Zdublowany parametr " + key + " w komunikacie " + type);
            }
        }

        ProtocolMessage message = new ProtocolMessage(gameId, playerId, type, params);
        validateMessageSemantics(message);
        return message;
    }

    /**
     * Serializuje obiekt {@link ProtocolMessage} do kanonicznej linii tekstu UTF-8 (bez końcowego {@code LF}).
     * Waliduje poprawność nagłówka, parametrów i brak białych znaków w wartościach.
     *
     * @param message wiadomość do zakodowania
     * @return gotowa linia protokołu (round-trip zgodny z {@link #parse(String)})
     * @throws ProtocolException gdy wiadomość narusza kontrakt protokołu
     */
    public static String encode(ProtocolMessage message) {
        Objects.requireNonNull(message, "Komunikat nie może być null");
        validateHeaderIdValue(message.gameId(), message.type().getGameIdPolicy(), "GAME_ID");
        validateHeaderIdValue(message.playerId(), message.type().getPlayerIdPolicy(), "PLAYER_ID");

        for (Map.Entry<String, String> entry : message.params().entrySet()) {
            String key = entry.getKey();
            String value = entry.getValue();
            if (key == null || !message.type().isAllowedParam(key)) {
                throw new ProtocolException(ErrorCode.UNKNOWN_PARAM,
                        "Nieznany parametr " + key + " dla akcji " + message.type());
            }
            if (value == null || value.isEmpty() || containsAnyWhitespace(value)) {
                throw new ProtocolException(ErrorCode.INVALID_PARAM_VALUE,
                        "Wartość parametru " + key + " nie może być pusta ani zawierać białych znaków");
            }
        }
        validateMessageSemantics(message);

        StringBuilder sb = new StringBuilder();
        sb.append(message.gameId() == null ? ABSENT_TOKEN : message.gameId())
                .append(' ')
                .append(message.playerId() == null ? ABSENT_TOKEN : message.playerId())
                .append(' ')
                .append(message.type().name());
        for (Map.Entry<String, String> entry : message.params().entrySet()) {
            sb.append(' ').append(entry.getKey()).append('=').append(entry.getValue());
        }
        return sb.toString();
    }

    private static MessageType parseMessageType(String actionToken) {
        try {
            return MessageType.valueOf(actionToken);
        } catch (IllegalArgumentException ex) {
            throw new ProtocolException(ErrorCode.UNKNOWN_ACTION, "Nieznana akcja: " + actionToken);
        }
    }

    private static String parseHeaderId(String token, IdPolicy policy, String fieldName) {
        if (ABSENT_TOKEN.equals(token)) {
            if (policy == IdPolicy.REQUIRED) {
                throw new ProtocolException(ErrorCode.INVALID_ID,
                        "Pole " + fieldName + " jest wymagane dla tej akcji");
            }
            return null;
        }
        if (policy == IdPolicy.FORBIDDEN) {
            throw new ProtocolException(ErrorCode.INVALID_ID,
                    "Pole " + fieldName + " musi mieć wartość '-' dla tej akcji");
        }
        if (!VALID_ID_PATTERN.matcher(token).matches()) {
            throw new ProtocolException(ErrorCode.INVALID_ID,
                    "Nieprawidłowy identyfikator " + fieldName + ": " + token);
        }
        return token;
    }

    private static void validateHeaderIdValue(String id, IdPolicy policy, String fieldName) {
        if (id == null) {
            if (policy == IdPolicy.REQUIRED) {
                throw new ProtocolException(ErrorCode.INVALID_ID,
                        "Pole " + fieldName + " jest wymagane dla tej akcji");
            }
            return;
        }
        if (policy == IdPolicy.FORBIDDEN) {
            throw new ProtocolException(ErrorCode.INVALID_ID,
                    "Pole " + fieldName + " musi być null ('-') dla tej akcji");
        }
        if (!VALID_ID_PATTERN.matcher(id).matches()) {
            throw new ProtocolException(ErrorCode.INVALID_ID,
                    "Nieprawidłowy identyfikator " + fieldName + ": " + id);
        }
    }

    private static void validateMessageSemantics(ProtocolMessage message) {
        MessageType type = message.type();
        for (String required : type.getRequiredParams()) {
            if (!message.params().containsKey(required)) {
                throw new ProtocolException(ErrorCode.MISSING_PARAM,
                        "Brak wymaganego parametru " + required + " dla akcji " + type);
            }
        }
        Set<String> intKeys = INTEGER_PARAMS.getOrDefault(type, Set.of());
        for (String intKey : intKeys) {
            if (message.params().containsKey(intKey)) {
                message.getIntParam(intKey);
            }
        }
        if (type == MessageType.DRAW) {
            message.getDrawCardIndices();
        }
        String name = message.getParam("NAME");
        if (name != null && containsForbiddenNameSeparator(name)) {
            throw new ProtocolException(ErrorCode.INVALID_PARAM_VALUE,
                    "Parametr NAME nie może zawierać separatorów ':', ',' ani '=': " + name);
        }
        String variant = message.getParam("VARIANT");
        if (variant != null && !VALID_VARIANTS.contains(variant)) {
            throw new ProtocolException(ErrorCode.INVALID_PARAM_VALUE,
                    "Nieznany wariant pokera: " + variant);
        }
        String limit = message.getParam("LIMIT");
        if (limit != null && !VALID_LIMITS.contains(limit)) {
            throw new ProtocolException(ErrorCode.INVALID_PARAM_VALUE,
                    "Nieznana struktura limitów: " + limit);
        }
    }

    private static boolean containsForbiddenNameSeparator(String name) {
        return name.indexOf(':') >= 0 || name.indexOf(',') >= 0 || name.indexOf('=') >= 0;
    }

    private static boolean containsControlOrNonSpaceWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\r' || c == '\n' || c == '\t' || (c != ' ' && Character.isWhitespace(c))) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnyWhitespace(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (Character.isWhitespace(text.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
