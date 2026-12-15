package pl.edu.agh.kis.pz1.poker.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.client.command.ClientContext;
import pl.edu.agh.kis.pz1.poker.client.command.CommandRegistry;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Testy jednostkowe wzorca Command ({@link CommandRegistry}), sesji {@link ClientSession}
 * oraz formatera {@link ServerEventFormatter}.
 */
class ClientCommandsTest {

    @Test
    void executesPreGameCommandsHelpAliasAndRawPreservingExactWhitespace() throws IOException {
        CommandRegistry registry = CommandRegistry.createDefault();
        RecordingContext ctx = new RecordingContext();

        assertNull(ctx.session().getGameId());
        assertNull(ctx.session().getPlayerId());

        registry.executeLine(null, ctx);
        registry.executeLine("   ", ctx);
        assertTrue(ctx.sentLines.isEmpty());

        registry.executeLine("help", ctx);
        registry.executeLine(" ? ", ctx);
        assertEquals(2, ctx.printed.size());
        assertTrue(ctx.printed.get(0).contains("create"));
        assertEquals(ctx.printed.get(0), ctx.printed.get(1));

        registry.executeLine("create Ala", ctx);
        registry.executeLine("create Ala 4", ctx);
        registry.executeLine("create Ala 3 10 20 500 4", ctx);
        registry.executeLine("create-draw Ala 3 10 20 500 4", ctx);
        registry.executeLine("create-holdem Ala 2 10 400", ctx);
        registry.executeLine("create-nl-draw Ala 2 10 10 100 5", ctx);
        registry.executeLine("create-nl-holdem Ala 2 10 200", ctx);
        registry.executeLine("list", ctx);
        registry.executeLine("join g1 Jan", ctx);
        registry.executeLine("join g1 Jan 600", ctx);
        registry.executeLine("quit", ctx);
        registry.executeLine("raw g1 p99 FOLD", ctx);
        registry.executeLine("RAW -  - CREATE", ctx);

        assertEquals(List.of(
                "- - CREATE NAME=Ala",
                "- - CREATE NAME=Ala PLAYERS=4",
                "- - CREATE NAME=Ala PLAYERS=3 ANTE=10 SMALL_BET=20 CHIPS=500 MAX_DRAW=4",
                "- - CREATE NAME=Ala VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=3 ANTE=10 SMALL_BET=20 CHIPS=500 MAX_DRAW=4",
                "- - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM LIMIT=FIXED_LIMIT PLAYERS=2 SMALL_BET=10 CHIPS=400",
                "- - CREATE NAME=Ala VARIANT=FIVE_CARD_DRAW LIMIT=NO_LIMIT PLAYERS=2 ANTE=10 SMALL_BET=10 CHIPS=100 MAX_DRAW=5",
                "- - CREATE NAME=Ala VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=2 SMALL_BET=10 CHIPS=200",
                "- - LIST",
                "g1 - JOIN NAME=Jan",
                "g1 - JOIN NAME=Jan CHIPS=600",
                "- - QUIT",
                "g1 p99 FOLD",
                "-  - CREATE"
        ), ctx.sentLines);
    }

    @Test
    void tracksSessionAndExecutesAllInGameCommands() throws IOException {
        CommandRegistry registry = CommandRegistry.createDefault();
        RecordingContext ctx = new RecordingContext();

        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("bet", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("draw -", ctx));

        ctx.session().updateFromServer(ProtocolCodec.parse("g1 p2 WELCOME GAME=g1 PLAYER=p2 CHIPS=1000"));
        assertEquals("g1", ctx.session().getGameId());
        assertEquals("p2", ctx.session().getPlayerId());

        registry.executeLine("start", ctx);
        registry.executeLine("check", ctx);
        registry.executeLine("bet", ctx);
        registry.executeLine("bet 50", ctx);
        registry.executeLine("call", ctx);
        registry.executeLine("raise", ctx);
        registry.executeLine("raise 120", ctx);
        registry.executeLine("fold", ctx);
        registry.executeLine("draw -", ctx);
        registry.executeLine("draw 0,2,4", ctx);
        registry.executeLine("draw 1 3", ctx);
        registry.executeLine("status", ctx);
        registry.executeLine("leave", ctx);
        registry.executeLine("quit", ctx);

        assertEquals(List.of(
                "g1 p2 START",
                "g1 p2 CHECK",
                "g1 p2 BET",
                "g1 p2 BET AMOUNT=50",
                "g1 p2 CALL",
                "g1 p2 RAISE",
                "g1 p2 RAISE AMOUNT=120",
                "g1 p2 FOLD",
                "g1 p2 DRAW CARDS=-",
                "g1 p2 DRAW CARDS=0,2,4",
                "g1 p2 DRAW CARDS=1,3",
                "g1 p2 STATUS",
                "g1 p2 LEAVE",
                "g1 p2 QUIT"
        ), ctx.sentLines);

        // Po END sesja nadal działa dla STATUS, a OK ACTION=LEAVE / QUIT czyści sesję
        ctx.session().updateFromServer(ProtocolCodec.parse("g1 - END REASON=FOLD PAYOUTS=p2:40 CHIPS=p1:990,p2:1010"));
        assertEquals("g1", ctx.session().getGameId());

        ctx.session().updateFromServer(ProtocolCodec.parse("g1 p1 OK ACTION=START"));
        assertEquals("g1", ctx.session().getGameId());

        ctx.session().updateFromServer(ProtocolCodec.parse("g1 p2 OK ACTION=LEAVE"));
        assertNull(ctx.session().getGameId());
        assertNull(ctx.session().getPlayerId());

        ctx.session().updateFromServer(ProtocolCodec.parse("g2 p1 WELCOME GAME=g2 PLAYER=p1 CHIPS=500"));
        assertEquals("g2", ctx.session().getGameId());
        ctx.session().updateFromServer(ProtocolCodec.parse("g2 p1 OK ACTION=QUIT"));
        assertNull(ctx.session().getGameId());
    }

    @Test
    void formatsAllServerMessagesWithPlayerNamesAndRejectsInvalidCommandArguments() {
        ClientSession session = new ClientSession();
        assertEquals("-", session.formatPlayer(null));
        assertEquals("-", session.formatPlayer("-"));
        assertEquals("p1", session.formatPlayer("p1"));

        ProtocolMessage welcome = ProtocolCodec.parse("g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500");
        session.updateFromServer(welcome);
        assertTrue(ServerEventFormatter.format(welcome, session).contains("gracz p1"));

        ProtocolMessage lobby = ProtocolCodec.parse(
                "g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=2/3 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=5 MEMBERS=p1:Ala:500,p2:Jan:500");
        session.updateFromServer(lobby);
        String formattedLobby = ServerEventFormatter.format(lobby, session);
        assertTrue(formattedLobby.contains("FIVE_CARD_DRAW / FIXED_LIMIT"));
        assertTrue(formattedLobby.contains("inicjator: Ala (p1)"));
        assertTrue(formattedLobby.contains("Ala (p1): 500, Jan (p2): 500"));

        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse("g1 p1 OK ACTION=START"), session)
                .contains("START"));
        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse("- - GAMES LOBBIES=-"), session)
                .contains("brak otwartych stołów"));
        assertTrue(ServerEventFormatter.format(
                ProtocolCodec.parse("- - GAMES LOBBIES=g1:Ala:1/3:10:10:130:5"), session)
                .contains("g1 (Ala, 1/3"));
        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse("g1 p2 ERR CODE=OUT_OF_TURN"), session)
                .contains("OUT_OF_TURN"));

        String hand = ServerEventFormatter.format(ProtocolCodec.parse("g1 p1 HAND CARDS=AS,TD,7H,7C,2S"), session);
        assertTrue(hand.contains("[RĘKA Ala (p1)] [0]:A♤ [1]:T♢ [2]:7♡ [3]:7♧ [4]:2♤"));

        String board = ServerEventFormatter.format(ProtocolCodec.parse("g1 - BOARD PHASE=FLOP CARDS=AS,KH,10D"), session);
        assertEquals("[STÓŁ g1 | FLOP] A♤ K♡ 10♢", board);

        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse(
                "g1 - TURN PLAYER=p1 PHASE=BET1 POT=20 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3"), session)
                .contains("ruch: Ala (p1)"));
        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse(
                "g1 - TURN PLAYER=p1 PHASE=PRE_FLOP POT=15 CURRENT_BET=10 CALL=5 STEP=10 RAISES_LEFT=-1"), session)
                .contains("podbicia=bez limitu"));
        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse(
                "g1 - MOVE PLAYER=p1 ACTION=BET POT=30 CHIPS=480 CURRENT_BET=10"), session)
                .contains("Ala (p1) -> BET"));
        assertTrue(ServerEventFormatter.format(ProtocolCodec.parse("g1 - DRAW_DONE PLAYER=p1 COUNT=2"), session)
                .contains("Ala (p1) wymienił kart: 2"));

        ProtocolMessage state = ProtocolCodec.parse(
                "g1 p1 STATE PHASE=LOBBY TURN=- POT=0 CURRENT_BET=0 CALL=0 STEP=0 RAISES_LEFT=0 HAND=- BOARD=- PLAYERS=p1:Ala:500:ACTIVE,p2:Jan:500:ACTIVE");
        session.updateFromServer(state);
        String formattedState = ServerEventFormatter.format(state, session);
        assertTrue(formattedState.contains("tura: -"));
        assertTrue(formattedState.contains("ręka: -"));
        assertTrue(formattedState.contains("Ala (p1): 500 [ACTIVE], Jan (p2): 500 [ACTIVE]"));

        ProtocolMessage holdemState = ProtocolCodec.parse(
                "g1 p1 STATE PHASE=FLOP TURN=p1 POT=20 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3 HAND=AS,KS BOARD=6C,7C,8C PLAYERS=p1:Ala:490:ACTIVE,p2:Jan:490:ACTIVE");
        String formattedHoldemState = ServerEventFormatter.format(holdemState, session);
        assertTrue(formattedHoldemState.contains("stół: 6♧ 7♧ 8♧"));

        String showdown = ServerEventFormatter.format(ProtocolCodec.parse(
                "g1 - SHOWDOWN PLAYER=p2 CARDS=KH,QC,JD,9S,8C CATEGORY=HIGH_CARD"), session);
        assertTrue(showdown.contains("Jan (p2): K♡ Q♧ J♢ 9♤ 8♧ -> HIGH_CARD"));

        String end = ServerEventFormatter.format(ProtocolCodec.parse(
                "g1 - END REASON=SHOWDOWN PAYOUTS=p2:180 CHIPS=p1:910,p2:1090"), session);
        assertTrue(end.contains("wypłaty: Jan (p2): 180"));
        assertTrue(end.contains("salda: Ala (p1): 910, Jan (p2): 1090"));

        assertEquals("g1 p1 BET", ServerEventFormatter.format(ProtocolCodec.parse("g1 p1 BET"), session));

        // Po wyjściu z gry mapa imion zostaje wyczyszczona
        session.updateFromServer(ProtocolCodec.parse("g1 p1 OK ACTION=LEAVE"));
        assertEquals("p1", session.formatPlayer("p1"));

        CommandRegistry registry = CommandRegistry.createDefault();
        RecordingContext ctx = new RecordingContext();
        ctx.session().updateFromServer(ProtocolCodec.parse("g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=1000"));

        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("unknown", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("raw", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("create", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("create a 2 3 4 5 6 7", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("create-holdem a 2 10 400 extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("join", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("join g1", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("join g1 a 500 extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("quit extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("help extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("bet 20 extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("raise 40 extra", ctx));
        assertThrows(IllegalArgumentException.class, () -> registry.executeLine("draw", ctx));
        assertThrows(ProtocolException.class, () -> registry.executeLine("create Ala:1", ctx));
    }

    private static final class RecordingContext implements ClientContext {
        private final ClientSession session = new ClientSession();
        private final List<String> sentLines = new ArrayList<>();
        private final List<String> printed = new ArrayList<>();

        @Override
        public ClientSession session() {
            return session;
        }

        @Override
        public void send(ProtocolMessage message) {
            sentLines.add(ProtocolCodec.encode(message));
        }

        @Override
        public void sendRaw(String rawLine) {
            sentLines.add(rawLine);
        }

        @Override
        public void print(String text) {
            printed.add(text);
        }
    }
}
