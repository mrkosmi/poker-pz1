package pl.edu.agh.kis.pz1.poker.client.gui.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.model.eval.HandCategory;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Testy jednostkowe modelu stanu {@link GuiGameState} i mapowania etykiet {@link PokerLabels}.
 */
class GuiGameStateTest {

    @Test
    void shouldTrackFullHandLifecycleFromWelcomeToEnd() {
        GuiGameState state = new GuiGameState();

        state.apply(ProtocolCodec.parse("g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500"));
        assertTrue(state.isInTable());
        assertEquals("g1", state.getGameId());
        assertEquals("p1", state.getMyPlayerId());

        state.apply(ProtocolCodec.parse(
                "g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=2/2 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=3 "
                        + "MEMBERS=p1:Ala:500,p2:Jan:500"));
        assertEquals(GamePhase.LOBBY, state.getPhase());
        assertTrue(state.canStartGame());
        assertEquals(1, state.getOpponentsClockwise().size());
        assertEquals("Jan", state.getOpponentsClockwise().getFirst().name());

        GuiGameState.StateUpdate handUpd = state.apply(
                ProtocolCodec.parse("g1 p1 HAND CARDS=AS,AD,7C,7S,2D"));
        assertTrue(handUpd.handUpdated());
        assertEquals(5, state.getMyHand().size());
        assertNotNull(state.getMyHandValue());
        assertEquals(HandCategory.TWO_PAIR, state.getMyHandValue().category());

        GuiGameState.StateUpdate turnUpd = state.apply(
                ProtocolCodec.parse("g1 - TURN PLAYER=p1 PHASE=BET1 POT=20 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3"));
        assertTrue(turnUpd.becameMyTurn());
        assertTrue(state.canCheck());
        assertTrue(state.canBet());
        assertFalse(state.canCall());
        assertFalse(state.canRaise());
        assertEquals(490, state.getMyPlayer().chips());

        GuiGameState.StateUpdate moveUpd = state.apply(
                ProtocolCodec.parse("g1 - MOVE PLAYER=p1 ACTION=BET POT=30 CHIPS=480 CURRENT_BET=10"));
        assertTrue(moveUpd.moveOccurred());
        assertEquals(480, state.getMyPlayer().chips());

        state.apply(ProtocolCodec.parse(
                "g1 - TURN PLAYER=p1 PHASE=DRAW POT=40 CURRENT_BET=0 CALL=0 STEP=0 RAISES_LEFT=0"));
        assertTrue(state.toggleDrawSelection(4));
        assertTrue(state.toggleDrawSelection(2));
        assertEquals(List.of(2, 4), state.getSelectedDrawIndicesSorted());
        assertTrue(state.toggleDrawSelection(1));
        assertFalse(state.toggleDrawSelection(0)); // maxDraw == 3

        state.apply(ProtocolCodec.parse("g1 - DRAW_DONE PLAYER=p1 COUNT=3"));
        state.apply(ProtocolCodec.parse("g1 - SHOWDOWN PLAYER=p2 CARDS=KH,QH,JH,9H,2H CATEGORY=FLUSH"));
        assertEquals(HandCategory.FLUSH, state.getOpponentsClockwise().getFirst().revealedCategory());

        GuiGameState.StateUpdate endUpd = state.apply(
                ProtocolCodec.parse("g1 - END REASON=SHOWDOWN PAYOUTS=p1:0,p2:40 CHIPS=p1:480,p2:520"));
        assertTrue(endUpd.gameEnded());
        assertEquals(GamePhase.END, state.getPhase());
        assertEquals(520, state.getOpponentsClockwise().getFirst().chips());
        assertEquals(40, state.getOpponentsClockwise().getFirst().payout());
    }

    @Test
    void shouldHandleLeaveAndErrorsCleanly() {
        GuiGameState state = new GuiGameState();
        state.apply(ProtocolCodec.parse("g2 p2 WELCOME GAME=g2 PLAYER=p2 CHIPS=400"));

        GuiGameState.StateUpdate errUpd = state.apply(ProtocolCodec.parse("g2 p2 ERR CODE=OUT_OF_TURN"));
        assertEquals("OUT_OF_TURN", errUpd.errorCode());
        assertTrue(PokerLabels.errorDescription("OUT_OF_TURN").contains("tura"));

        GuiGameState.StateUpdate leaveUpd = state.apply(ProtocolCodec.parse("g2 p2 OK ACTION=LEAVE"));
        assertTrue(leaveUpd.leftTable());
        assertFalse(state.isInTable());
        assertNull(state.getGameId());
    }

    @Test
    void shouldParseOpenLobbiesFromGamesResponse() {
        GuiGameState state = new GuiGameState();

        GuiGameState.StateUpdate emptyUpd = state.apply(ProtocolCodec.parse("- - GAMES LOBBIES=-"));
        assertTrue(emptyUpd.lobbiesUpdated());
        assertTrue(state.getOpenLobbies().isEmpty());

        GuiGameState.StateUpdate populatedUpd = state.apply(
                ProtocolCodec.parse("- - GAMES LOBBIES=g1:Ala:1/3:10:10:130:5,g2:Jan:2/4:20:25:320:3"));
        assertTrue(populatedUpd.lobbiesUpdated());
        assertEquals(2, state.getOpenLobbies().size());

        LobbySummary first = state.getOpenLobbies().getFirst();
        assertEquals("g1", first.gameId());
        assertEquals("Ala", first.initiatorName());
        assertEquals(1, first.currentPlayers());
        assertEquals(3, first.maxPlayers());
        assertEquals(20, first.bigBet());
        assertEquals(130, first.minChips());
    }

    @Test
    void shouldTrackTexasHoldemBoardBlindsAndBestFiveEvaluation() {
        GuiGameState state = new GuiGameState();
        state.apply(ProtocolCodec.parse("g3 p1 WELCOME GAME=g3 PLAYER=p1 CHIPS=1000"));
        state.apply(ProtocolCodec.parse(
                "g3 - LOBBY VARIANT=TEXAS_HOLDEM LIMIT=NO_LIMIT PLAYERS=2/2 INITIATOR=p1 ANTE=0 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=10 MAX_DRAW=0 "
                        + "MEMBERS=p1:Ala:1000,p2:Jan:1000"));
        assertEquals(PokerVariant.TEXAS_HOLDEM, state.getVariant());
        assertEquals(BettingLimit.NO_LIMIT, state.getBettingLimit());
        assertEquals("Texas Hold'em", PokerLabels.variant(state.getVariant()));
        assertEquals("No-Limit", PokerLabels.bettingLimit(state.getBettingLimit()));

        state.apply(ProtocolCodec.parse("g3 p1 HAND CARDS=AS,KS"));
        assertEquals(2, state.getMyHand().size());
        assertNull(state.getMyHandValue());

        state.apply(ProtocolCodec.parse(
                "g3 - TURN PLAYER=p1 PHASE=PRE_FLOP POT=15 CURRENT_BET=10 CALL=5 STEP=10 RAISES_LEFT=-1"));
        assertTrue(state.isBettingTurn());
        assertTrue(state.canRaise());
        assertEquals(20, state.getNoLimitMinAmount());
        assertEquals(1000, state.getNoLimitMaxAmount());
        assertEquals(995, state.getMyPlayer().chips());
        assertEquals(990, state.getOpponentsClockwise().getFirst().chips());
        assertEquals("PRE-FLOP", PokerLabels.phase(state.getPhase()));

        GuiGameState.StateUpdate boardUpd = state.apply(
                ProtocolCodec.parse("g3 - BOARD PHASE=FLOP CARDS=QS,JS,10S"));
        assertTrue(boardUpd.handUpdated());
        assertEquals(3, state.getCommunityCards().size());
        assertNotNull(state.getMyHandValue());
        assertEquals(HandCategory.ROYAL_FLUSH, state.getMyHandValue().category());
        assertEquals("FLOP", PokerLabels.phase(GamePhase.FLOP));
        assertEquals("TURN", PokerLabels.phase(GamePhase.TURN));
        assertEquals("RIVER", PokerLabels.phase(GamePhase.RIVER));

        state.apply(ProtocolCodec.parse(
                "g3 p1 STATE PHASE=TURN TURN=p1 POT=40 CURRENT_BET=0 CALL=0 STEP=20 RAISES_LEFT=3 HAND=AS,KS BOARD=QS,JS,10S,2C PLAYERS=p1:Ala:980:ACTIVE,p2:Jan:980:ACTIVE"));
        assertEquals(4, state.getCommunityCards().size());
    }
}
