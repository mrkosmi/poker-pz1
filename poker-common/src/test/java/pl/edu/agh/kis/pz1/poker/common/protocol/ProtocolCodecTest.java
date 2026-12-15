package pl.edu.agh.kis.pz1.poker.common.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException.ErrorCode;

/**
 * Testy jednostkowe dla P-T5: parsowanie i kodowanie każdego typu komunikatu z {@code protocol.md},
 * round-trip enkoder/parser, obsługa UTF-8 i zero wymienianych kart ({@code CARDS=-}) oraz odrzucanie
 * błędów składniowych.
 */
class ProtocolCodecTest {

    private static ErrorCode assertProtocolError(Runnable action) {
        ProtocolException ex = assertThrows(ProtocolException.class, action::run);
        return ex.getErrorCode();
    }

    private static Map<String, String> orderedMap(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }

    @Test
    void roundTripsEveryClientAndServerMessageTypeWithExactWireFormat() {
        List<String> validLines = List.of(
                // Klient -> Serwer (wszystkie 13 typów)
                "- - CREATE NAME=Łukasz PLAYERS=3 ANTE=10 SMALL_BET=20 CHIPS=500 MAX_DRAW=5",
                "- - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=2 SMALL_BET=10 CHIPS=400",
                "- - LIST",
                "g1 - JOIN NAME=Żaneta CHIPS=300",
                "g1 p1 START",
                "g1 p1 CHECK",
                "g1 p1 BET",
                "g1 p1 BET AMOUNT=50",
                "g1 p2 CALL",
                "g1 p2 RAISE",
                "g1 p2 RAISE AMOUNT=120",
                "g1 p3 FOLD",
                "g1 p1 DRAW CARDS=0,2,4",
                "g1 p2 DRAW CARDS=-",
                "g1 p1 STATUS",
                "g1 p2 LEAVE",
                "- - QUIT",
                "g1 p2 QUIT",

                // Serwer -> Klient (wszystkie 13 typów)
                "g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500",
                "- - OK ACTION=QUIT",
                "g1 p1 OK ACTION=START",
                "- - ERR CODE=SYNTAX_ERROR",
                "g1 p2 ERR CODE=OUT_OF_TURN",
                "g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=2/3 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=5 MEMBERS=p1:Ala:500,p2:Jan:500",
                "- - GAMES LOBBIES=-",
                "- - GAMES LOBBIES=g1:Ala:1/3:10:10:130:5,g2:Jan:2/4:20:20:260:3",
                "g1 p2 HAND CARDS=AS,TD,7H,7C,2S",
                "g1 - BOARD PHASE=FLOP CARDS=AS,KH,7D",
                "g1 - TURN PLAYER=p1 PHASE=BET1 POT=30 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3",
                "g1 - MOVE PLAYER=p1 ACTION=BET POT=40 CHIPS=480 CURRENT_BET=10",
                "g1 - DRAW_DONE PLAYER=p1 COUNT=2",
                "g1 p2 STATE PHASE=BET1 TURN=p1 POT=40 CURRENT_BET=10 CALL=10 STEP=10 RAISES_LEFT=3 HAND=AS,TD,7H,7C,2S BOARD=- PLAYERS=p1:Ala:480:ACTIVE,p2:Jan:490:ACTIVE",
                "g1 - SHOWDOWN PLAYER=p2 CARDS=AH,KH,QH,7H,9H CATEGORY=FLUSH",
                "g1 - END REASON=SHOWDOWN PAYOUTS=p2:180 CHIPS=p1:910,p2:1090"
        );

        for (String line : validLines) {
            ProtocolMessage parsed = ProtocolCodec.parse(line);
            String encoded = ProtocolCodec.encode(parsed);
            assertEquals(line, encoded, "Niezgodny wynik kodowania dla linii: " + line);
            assertEquals(parsed, ProtocolCodec.parse(encoded), "Niezgodny round-trip dla linii: " + line);
        }

        long distinctTypes = validLines.stream()
                .map(line -> ProtocolCodec.parse(line).type())
                .distinct()
                .count();
        assertEquals(MessageType.values().length, distinctTypes);
    }

    @Test
    void extractsTypedParametersAndZeroDrawCards() {
        ProtocolMessage create = ProtocolCodec.parse("- - CREATE NAME=Ala PLAYERS=4 ANTE=10");
        assertNull(create.gameId());
        assertNull(create.playerId());
        assertEquals(MessageType.Direction.CLIENT_TO_SERVER, create.type().getDirection());
        assertEquals("Ala", create.getParam("NAME"));
        assertEquals(4, create.getIntParam("PLAYERS"));
        assertEquals(OptionalInt.of(10), create.getOptionalIntParam("ANTE"));
        assertEquals(OptionalInt.empty(), create.getOptionalIntParam("CHIPS"));

        ProtocolMessage drawSome = ProtocolCodec.parse("g1 p1 DRAW CARDS=0,2,4");
        assertEquals(List.of(0, 2, 4), drawSome.getDrawCardIndices());

        ProtocolMessage drawNone = ProtocolCodec.parse("g1 p2 DRAW CARDS=-");
        assertTrue(drawNone.getDrawCardIndices().isEmpty());

        ProtocolMessage bet = ProtocolMessage.of("g1", "p1", MessageType.BET);
        assertEquals("g1 p1 BET", ProtocolCodec.encode(bet));
        assertEquals(ErrorCode.MISSING_PARAM, assertProtocolError(() -> bet.getIntParam("ANTE")));
        assertEquals(ErrorCode.MISSING_PARAM, assertProtocolError(bet::getDrawCardIndices));
    }

    @Test
    void rejectsSyntaxErrorsUnknownActionsAndInvalidIdentifiers() {
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse(null)));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE\nNAME=Ala")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE\tNAME=Ala")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- -")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("-  - CREATE NAME=Ala")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE =Ala")));
        assertEquals(ErrorCode.SYNTAX_ERROR, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=")));

        assertEquals(ErrorCode.UNKNOWN_ACTION, assertProtocolError(() -> ProtocolCodec.parse("- - ALL_IN")));
        assertEquals(ErrorCode.UNKNOWN_ACTION, assertProtocolError(() -> ProtocolCodec.parse("g1 p1 bet")));

        // Błędne identyfikatory i naruszenie IdPolicy
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("g1 - CREATE NAME=Ala")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("- p1 CREATE NAME=Ala")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("- - JOIN NAME=Jan")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("g1 p2 JOIN NAME=Jan")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("g1 - BET")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("- p1 BET")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("g1! p1 BET")));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(() -> ProtocolCodec.parse("g1 -- BET")));
    }

    @Test
    void rejectsMissingUnknownDuplicateAndMalformedParametersIncludingNameSeparators() {
        assertEquals(ErrorCode.MISSING_PARAM, assertProtocolError(() -> ProtocolCodec.parse("- - CREATE PLAYERS=3")));
        assertEquals(ErrorCode.MISSING_PARAM, assertProtocolError(() -> ProtocolCodec.parse("g1 p1 DRAW")));

        assertEquals(ErrorCode.UNKNOWN_PARAM, assertProtocolError(() -> ProtocolCodec.parse("g1 p1 BET TO=20")));
        assertEquals(ErrorCode.UNKNOWN_PARAM,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p2 ERR CODE=OUT_OF_TURN DETAIL=X")));

        assertEquals(ErrorCode.DUPLICATE_PARAM,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=Ala NAME=Jan")));

        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=Ala PLAYERS=trzy")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 - JOIN NAME=Jan CHIPS=duzo")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=Ala:1")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 - JOIN NAME=Jan,2")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=A=B")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p1 DRAW CARDS=0,x")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p1 DRAW CARDS=0,,2")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p1 DRAW CARDS=,1")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=Ala VARIANT=OMAHA")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("- - CREATE NAME=Ala LIMIT=POT_LIMIT")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p1 BET AMOUNT=duzo")));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE,
                assertProtocolError(() -> ProtocolCodec.parse("g1 p1 RAISE AMOUNT=abc")));
    }

    @Test
    void encoderRejectsInvalidOutgoingMessages() {
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(
                () -> ProtocolCodec.encode(ProtocolMessage.of(null, "p1", MessageType.BET))));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage("g1", null, MessageType.CREATE, Map.of("NAME", "Ala")))));
        assertEquals(ErrorCode.INVALID_ID, assertProtocolError(
                () -> ProtocolCodec.encode(ProtocolMessage.of("bad id", "p1", MessageType.BET))));
        assertEquals(ErrorCode.UNKNOWN_PARAM, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage("g1", "p1", MessageType.BET, Map.of("TO", "10")))));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage(null, null, MessageType.CREATE, Map.of("NAME", "Ala Ma")))));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage(null, null, MessageType.CREATE, Map.of("NAME", "")))));
        assertEquals(ErrorCode.INVALID_PARAM_VALUE, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage(null, null, MessageType.CREATE, Map.of("NAME", "Ala:1")))));
        assertEquals(ErrorCode.MISSING_PARAM, assertProtocolError(
                () -> ProtocolCodec.encode(new ProtocolMessage(null, null, MessageType.CREATE, orderedMap("PLAYERS", "3")))));
    }
}
