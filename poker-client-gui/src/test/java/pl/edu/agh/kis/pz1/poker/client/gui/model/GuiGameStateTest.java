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
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;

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
                "g1 - LOBBY PLAYERS=2/2 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=3 "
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
}
