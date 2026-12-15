package pl.edu.agh.kis.pz1.poker.server;

import java.security.SecureRandom;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.OptionalInt;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType.Direction;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Card;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;
import pl.edu.agh.kis.pz1.poker.model.exception.PokerException;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.GameConfig;
import pl.edu.agh.kis.pz1.poker.model.game.GamePhase;
import pl.edu.agh.kis.pz1.poker.model.game.HandResult;
import pl.edu.agh.kis.pz1.poker.model.game.Player;
import pl.edu.agh.kis.pz1.poker.model.game.PokerGame;
import pl.edu.agh.kis.pz1.poker.model.game.PokerGameFactory;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Zarządca wszystkich aktywnych stołów pokerowych (P7) oraz powiązań połączeń z tożsamością graczy (P3).
 *
 * <p>Klasa nie zależy od {@code java.nio} — otrzymuje gotowe linie tekstu i wysyła odpowiedzi przez
 * {@link OutboundSink}. Każda gra posiada własny niezależny obiekt {@link PokerGame}, a błędy lub
 * rozłączenia na jednym stole nie wpływają na pozostałe aktywne stoły.
 */
public final class TableEngine {

    private final ServerConfig config;
    private final OutboundSink sink;
    private final Supplier<Deck> deckSupplier;
    private final Map<String, GameRoom> rooms = new LinkedHashMap<>();
    private final Map<Integer, SessionBinding> bindings = new LinkedHashMap<>();
    private final Set<Integer> lobbyWatchers = new LinkedHashSet<>();
    private String lastBroadcastLobbies = ProtocolCodec.ABSENT_TOKEN;
    private int nextGameSeq = 1;

    /**
     * Tworzy silnik stołów korzystający z losowo tasowanej talii ({@link SecureRandom}).
     *
     * @param config domyślne parametry gier
     * @param sink wyjście do wysyłania komunikatów protokołu
     */
    public TableEngine(ServerConfig config, OutboundSink sink) {
        this(config, sink, () -> Deck.standard().shuffled(new SecureRandom()));
    }

    /**
     * Tworzy silnik stołów z kontrolowanym dostawcą talii (na potrzeby deterministycznych testów).
     *
     * @param config domyślne parametry gier
     * @param sink wyjście do wysyłania komunikatów protokołu
     * @param deckSupplier dostawca nowej talii dla każdej tworzonej gry
     */
    public TableEngine(ServerConfig config, OutboundSink sink, Supplier<Deck> deckSupplier) {
        this.config = Objects.requireNonNull(config, "Konfiguracja serwera nie może być null");
        this.sink = Objects.requireNonNull(sink, "OutboundSink nie może być null");
        this.deckSupplier = Objects.requireNonNull(deckSupplier, "Dostawca talii nie może być null");
    }

    /**
     * Przetwarza pojedynczą kompletną linię protokołu od wskazanego połączenia klienta.
     *
     * @param connId identyfikator połączenia TCP
     * @param rawLine surowa linia UTF-8 bez znaku nowej linii
     */
    public void handleLine(int connId, String rawLine) {
        ProtocolMessage msg;
        try {
            msg = ProtocolCodec.parse(rawLine);
        } catch (ProtocolException ex) {
            sendError(connId, null, null, ex.getErrorCode().name());
            return;
        }

        if (msg.type().getDirection() != Direction.CLIENT_TO_SERVER) {
            sendError(connId, msg.gameId(), msg.playerId(), ProtocolException.ErrorCode.UNKNOWN_ACTION.name());
            return;
        }

        try {
            dispatch(connId, msg);
        } catch (PokerException ex) {
            sendError(connId, msg.gameId(), msg.playerId(), ex.getErrorCode().name());
        }
    }

    /**
     * Obsługuje zamknięcie lub zerwanie połączenia TCP: usuwa gracza z {@code LOBBY}
     * (przekazując rolę inicjatora lub kasując puste lobby) albo wykonuje automatyczny {@code FOLD}
     * w aktywnym rozdaniu, powiadamiając pozostałych graczy.
     *
     * @param connId identyfikator rozłączonego połączenia
     */
    public void handleDisconnect(int connId) {
        lobbyWatchers.remove(connId);
        SessionBinding binding = bindings.remove(connId);
        if (binding == null) {
            return;
        }
        GameRoom room = rooms.get(binding.gameId());
        if (room == null) {
            return;
        }
        room.playerConnections.remove(binding.playerId());
        applyDeparture(room, binding.playerId());
    }

    /**
     * Zwraca aktualną liczbę stołów przechowywanych w silniku (do diagnostyki i testów).
     *
     * @return liczba pokoi
     */
    public int activeRoomCount() {
        return rooms.size();
    }

    private void dispatch(int connId, ProtocolMessage msg) {
        switch (msg.type()) {
            case CREATE -> handleCreate(connId, msg);
            case LIST -> handleList(connId);
            case JOIN -> handleJoin(connId, msg);
            case QUIT -> handleQuit(connId, msg);
            case START -> handleStart(connId, msg);
            case CHECK, BET, CALL, RAISE, FOLD -> handleBettingAction(connId, msg);
            case DRAW -> handleDraw(connId, msg);
            case STATUS -> handleStatus(connId, msg);
            case LEAVE -> handleLeave(connId, msg);
            default -> sendError(connId, msg.gameId(), msg.playerId(),
                    ProtocolException.ErrorCode.UNKNOWN_ACTION.name());
        }
    }

    private void handleCreate(int connId, ProtocolMessage msg) {
        if (!detachIfFinishedOrRejectActive(connId)) {
            return;
        }

        String variantParam = msg.getParam("VARIANT");
        PokerVariant variant = variantParam != null
                ? PokerVariant.fromToken(variantParam)
                : config.defaultVariant();
        String limitParam = msg.getParam("LIMIT");
        BettingLimit limit = limitParam != null
                ? BettingLimit.fromToken(limitParam)
                : config.defaultLimit();
        int declaredChips = msg.getOptionalIntParam("CHIPS").orElse(config.defaultChips());
        GameConfig gameConfig = buildGameConfig(msg, variant, limit, declaredChips);

        PokerGame game = PokerGameFactory.create(gameConfig, deckSupplier.get());
        String playerId = "p1";
        Player creator = game.addPlayer(playerId, msg.getParam("NAME"), declaredChips);

        String gameId = "g" + (nextGameSeq++);
        GameRoom room = new GameRoom(gameId, game);
        room.nextPlayerSeq = 2;
        room.playerConnections.put(playerId, connId);
        rooms.put(gameId, room);
        bindings.put(connId, new SessionBinding(gameId, playerId));
        lobbyWatchers.remove(connId);

        sendWelcome(connId, gameId, playerId, creator.getChips());
        broadcastLobby(room);
        broadcastOpenLobbiesIfChanged();
    }

    private void handleList(int connId) {
        if (!isInActiveGame(connId)) {
            lobbyWatchers.add(connId);
        }
        String value = buildOpenLobbiesValue();
        lastBroadcastLobbies = value;
        sink.send(connId, new ProtocolMessage(null, null, MessageType.GAMES, orderedMap("LOBBIES", value)));
    }

    private String buildOpenLobbiesValue() {
        String lobbies = rooms.values().stream()
                .filter(room -> room.game.getPhase() == GamePhase.LOBBY
                        && room.game.getPlayers().size() < room.game.getConfig().expectedPlayers())
                .map(this::formatOpenLobbyEntry)
                .collect(Collectors.joining(","));
        return lobbies.isEmpty() ? ProtocolCodec.ABSENT_TOKEN : lobbies;
    }

    private void broadcastOpenLobbiesIfChanged() {
        String current = buildOpenLobbiesValue();
        if (current.equals(lastBroadcastLobbies)) {
            return;
        }
        lastBroadcastLobbies = current;
        if (lobbyWatchers.isEmpty()) {
            return;
        }
        ProtocolMessage msg = new ProtocolMessage(null, null, MessageType.GAMES, orderedMap("LOBBIES", current));
        for (int watcherConnId : List.copyOf(lobbyWatchers)) {
            if (isInActiveGame(watcherConnId)) {
                lobbyWatchers.remove(watcherConnId);
            } else {
                sink.send(watcherConnId, msg);
            }
        }
    }

    private boolean isInActiveGame(int connId) {
        SessionBinding binding = bindings.get(connId);
        if (binding == null) {
            return false;
        }
        GameRoom room = rooms.get(binding.gameId());
        return room != null && room.game.getPhase() != GamePhase.END;
    }

    private String formatOpenLobbyEntry(GameRoom room) {
        PokerGame game = room.game;
        GameConfig cfg = game.getConfig();
        String initiatorId = game.getInitiatorId();
        String initiatorName = initiatorId != null ? game.getPlayer(initiatorId).getName() : "-";
        return room.gameId
                + ":" + initiatorName
                + ":" + game.getPlayers().size() + "/" + cfg.expectedPlayers()
                + ":" + cfg.ante()
                + ":" + cfg.smallBet()
                + ":" + cfg.minRequiredChips()
                + ":" + cfg.maxDraw();
    }

    private void handleJoin(int connId, ProtocolMessage msg) {
        if (!detachIfFinishedOrRejectActive(connId)) {
            return;
        }

        GameRoom room = rooms.get(msg.gameId());
        if (room == null) {
            sendError(connId, msg.gameId(), null, "GAME_NOT_FOUND");
            return;
        }

        String playerId = "p" + room.nextPlayerSeq;
        int declaredChips = msg.getOptionalIntParam("CHIPS").orElse(room.game.getConfig().startingChips());
        Player joined = room.game.addPlayer(playerId, msg.getParam("NAME"), declaredChips);

        room.nextPlayerSeq++;
        room.playerConnections.put(playerId, connId);
        bindings.put(connId, new SessionBinding(room.gameId, playerId));
        lobbyWatchers.remove(connId);

        sendWelcome(connId, room.gameId, playerId, joined.getChips());
        broadcastLobby(room);
        broadcastOpenLobbiesIfChanged();
    }

    private void handleStart(int connId, ProtocolMessage msg) {
        GameRoom room = requireAuthorizedRoom(connId, msg);
        if (room == null) {
            return;
        }

        room.game.start(msg.playerId());
        sendOk(connId, room.gameId, msg.playerId(), MessageType.START);

        // Prywatne rozdanie kart — wyłącznie unicast do właściciela każdej ręki
        for (Player player : room.game.getPlayers()) {
            Integer targetConn = room.playerConnections.get(player.getId());
            if (targetConn != null) {
                sendHand(targetConn, room.gameId, player.getId(), player.getHand());
            }
        }
        if (!room.game.getCommunityCards().isEmpty()) {
            broadcastBoard(room);
        }
        if (room.game.getPhase() == GamePhase.END) {
            broadcastGameEnd(room);
        } else {
            broadcastTurn(room);
        }
        broadcastOpenLobbiesIfChanged();
    }

    private void handleBettingAction(int connId, ProtocolMessage msg) {
        GameRoom room = requireAuthorizedRoom(connId, msg);
        if (room == null) {
            return;
        }

        String playerId = msg.playerId();
        int boardBefore = room.game.getCommunityCards().size();
        OptionalInt amount = msg.getOptionalIntParam("AMOUNT");
        switch (msg.type()) {
            case CHECK -> room.game.check(playerId);
            case BET -> {
                if (amount.isPresent()) {
                    room.game.bet(playerId, amount.getAsInt());
                } else {
                    room.game.bet(playerId);
                }
            }
            case CALL -> room.game.call(playerId);
            case RAISE -> {
                if (amount.isPresent()) {
                    room.game.raise(playerId, amount.getAsInt());
                } else {
                    room.game.raise(playerId);
                }
            }
            case FOLD -> room.game.fold(playerId);
            default -> throw new IllegalStateException("Nieobsługiwana akcja licytacji: " + msg.type());
        }

        sendOk(connId, room.gameId, playerId, msg.type());
        broadcastMove(room, playerId, msg.type().name());
        if (room.game.getCommunityCards().size() > boardBefore) {
            broadcastBoard(room);
        }
        if (room.game.getPhase() == GamePhase.END) {
            broadcastGameEnd(room);
        } else {
            broadcastTurn(room);
        }
    }

    private void handleDraw(int connId, ProtocolMessage msg) {
        GameRoom room = requireAuthorizedRoom(connId, msg);
        if (room == null) {
            return;
        }

        String playerId = msg.playerId();
        int count = room.game.draw(playerId, msg.getDrawCardIndices());
        sendOk(connId, room.gameId, playerId, MessageType.DRAW);

        // Nowa ręka prywatnie wyłącznie do gracza, który wymieniał karty
        sendHand(connId, room.gameId, playerId, room.game.getPlayer(playerId).getHand());
        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.DRAW_DONE, orderedMap(
                "PLAYER", playerId,
                "COUNT", String.valueOf(count)
        )));
        if (room.game.getPhase() == GamePhase.END) {
            broadcastGameEnd(room);
        } else {
            broadcastTurn(room);
        }
    }

    private void handleStatus(int connId, ProtocolMessage msg) {
        GameRoom room = requireAuthorizedRoom(connId, msg);
        if (room == null) {
            return;
        }

        PokerGame game = room.game;
        Player requester = game.getPlayer(msg.playerId());
        String turn = game.getCurrentTurnPlayerId();
        String ownHand = requester.getHand().isEmpty()
                ? ProtocolCodec.ABSENT_TOKEN
                : formatCards(requester.getHand());
        String board = game.getCommunityCards().isEmpty()
                ? ProtocolCodec.ABSENT_TOKEN
                : formatCards(game.getCommunityCards());
        String playersSummary = game.getPlayers().stream()
                .map(p -> p.getId() + ":" + p.getName() + ":" + p.getChips() + ":"
                        + (p.isFolded() ? "FOLDED" : (p.isAllIn() ? "ALL_IN" : "ACTIVE")))
                .collect(Collectors.joining(","));

        sink.send(connId, new ProtocolMessage(room.gameId, msg.playerId(), MessageType.STATE, orderedMap(
                "PHASE", game.getPhase().name(),
                "TURN", turn == null ? ProtocolCodec.ABSENT_TOKEN : turn,
                "POT", String.valueOf(game.getPot()),
                "CURRENT_BET", String.valueOf(game.getCurrentBet()),
                "CALL", String.valueOf(game.getCallAmount(msg.playerId())),
                "STEP", String.valueOf(game.getRoundBetStep()),
                "RAISES_LEFT", String.valueOf(game.getRemainingRaises()),
                "HAND", ownHand,
                "BOARD", board,
                "PLAYERS", playersSummary
        )));
    }

    private void handleLeave(int connId, ProtocolMessage msg) {
        GameRoom room = requireAuthorizedRoom(connId, msg);
        if (room == null) {
            return;
        }

        bindings.remove(connId);
        room.playerConnections.remove(msg.playerId());
        sendOk(connId, room.gameId, msg.playerId(), MessageType.LEAVE);
        applyDeparture(room, msg.playerId());
    }

    private void handleQuit(int connId, ProtocolMessage msg) {
        SessionBinding binding = bindings.get(connId);
        if (msg.gameId() != null || msg.playerId() != null) {
            if (binding == null
                    || !Objects.equals(binding.gameId(), msg.gameId())
                    || !Objects.equals(binding.playerId(), msg.playerId())) {
                sendError(connId, msg.gameId(), msg.playerId(), "IMPERSONATION");
                return;
            }
        }

        String okGame = binding != null ? binding.gameId() : null;
        String okPlayer = binding != null ? binding.playerId() : null;
        lobbyWatchers.remove(connId);
        sendOk(connId, okGame, okPlayer, MessageType.QUIT);

        if (binding != null) {
            bindings.remove(connId);
            GameRoom room = rooms.get(binding.gameId());
            if (room != null) {
                room.playerConnections.remove(binding.playerId());
                applyDeparture(room, binding.playerId());
            }
        }
        sink.closeAfterFlush(connId);
    }

    private boolean detachIfFinishedOrRejectActive(int connId) {
        SessionBinding existing = bindings.get(connId);
        if (existing == null) {
            return true;
        }
        GameRoom existingRoom = rooms.get(existing.gameId());
        if (existingRoom != null && existingRoom.game.getPhase() != GamePhase.END) {
            sendError(connId, existing.gameId(), existing.playerId(), "ALREADY_IN_GAME");
            return false;
        }
        bindings.remove(connId);
        if (existingRoom != null) {
            existingRoom.playerConnections.remove(existing.playerId());
            cleanupIfEmpty(existingRoom);
        }
        return true;
    }

    private GameRoom requireAuthorizedRoom(int connId, ProtocolMessage msg) {
        SessionBinding binding = bindings.get(connId);
        GameRoom requestedRoom = rooms.get(msg.gameId());
        if (binding == null) {
            String code = requestedRoom == null ? "GAME_NOT_FOUND" : "IMPERSONATION";
            sendError(connId, msg.gameId(), msg.playerId(), code);
            return null;
        }
        if (!binding.gameId().equals(msg.gameId()) || !binding.playerId().equals(msg.playerId())) {
            sendError(connId, msg.gameId(), msg.playerId(), "IMPERSONATION");
            return null;
        }
        if (requestedRoom == null) {
            sendError(connId, msg.gameId(), msg.playerId(), "GAME_NOT_FOUND");
            return null;
        }
        return requestedRoom;
    }

    private void applyDeparture(GameRoom room, String playerId) {
        GamePhase phaseBefore = room.game.getPhase();
        if (phaseBefore == GamePhase.END) {
            cleanupIfEmpty(room);
            return;
        }

        int boardBefore = room.game.getCommunityCards().size();
        room.game.leaveOrDisconnect(playerId);
        if (phaseBefore == GamePhase.LOBBY) {
            if (room.game.getPlayers().isEmpty() || room.playerConnections.isEmpty()) {
                rooms.remove(room.gameId);
            } else {
                broadcastLobby(room);
            }
            broadcastOpenLobbiesIfChanged();
            return;
        }

        broadcastMove(room, playerId, MessageType.LEAVE.name());
        if (room.game.getCommunityCards().size() > boardBefore) {
            broadcastBoard(room);
        }
        if (room.game.getPhase() == GamePhase.END) {
            broadcastGameEnd(room);
        } else {
            broadcastTurn(room);
        }
        cleanupIfEmpty(room);
    }

    private void cleanupIfEmpty(GameRoom room) {
        if (room.playerConnections.isEmpty()) {
            rooms.remove(room.gameId);
        }
    }

    private void sendWelcome(int connId, String gameId, String playerId, int chips) {
        sink.send(connId, new ProtocolMessage(gameId, playerId, MessageType.WELCOME, orderedMap(
                "GAME", gameId,
                "PLAYER", playerId,
                "CHIPS", String.valueOf(chips)
        )));
    }

    private void sendOk(int connId, String gameId, String playerId, MessageType action) {
        sink.send(connId, new ProtocolMessage(gameId, playerId, MessageType.OK, orderedMap(
                "ACTION", action.name()
        )));
    }

    private void sendError(int connId, String gameId, String playerId, String errorCode) {
        sink.send(connId, new ProtocolMessage(gameId, playerId, MessageType.ERR, orderedMap(
                "CODE", errorCode
        )));
    }

    private void sendHand(int connId, String gameId, String playerId, List<Card> cards) {
        sink.send(connId, new ProtocolMessage(gameId, playerId, MessageType.HAND, orderedMap(
                "CARDS", formatCards(cards)
        )));
    }

    private void broadcastLobby(GameRoom room) {
        PokerGame game = room.game;
        GameConfig cfg = game.getConfig();
        String members = game.getPlayers().stream()
                .map(p -> p.getId() + ":" + p.getName() + ":" + p.getChips())
                .collect(Collectors.joining(","));

        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.LOBBY, orderedMap(
                "VARIANT", game.getVariant().name(),
                "LIMIT", game.getBettingLimit().name(),
                "PLAYERS", game.getPlayers().size() + "/" + cfg.expectedPlayers(),
                "INITIATOR", game.getInitiatorId(),
                "ANTE", String.valueOf(cfg.ante()),
                "SMALL_BET", String.valueOf(cfg.smallBet()),
                "BIG_BET", String.valueOf(cfg.bigBet()),
                "MIN_CHIPS", String.valueOf(cfg.minRequiredChips()),
                "MAX_DRAW", String.valueOf(cfg.maxDraw()),
                "MEMBERS", members
        )));
    }

    private GameConfig buildGameConfig(
            ProtocolMessage msg, PokerVariant variant, BettingLimit limit, int declaredChips) {
        int players = msg.getOptionalIntParam("PLAYERS").orElse(config.defaultPlayers());
        int smallBet = msg.getOptionalIntParam("SMALL_BET").orElse(config.defaultSmallBet());
        int defaultAnte = variant == config.defaultVariant()
                ? config.defaultAnte()
                : (variant == PokerVariant.TEXAS_HOLDEM ? 0 : ServerConfig.DEFAULT_ANTE);
        int defaultMaxDraw = variant == config.defaultVariant()
                ? config.defaultMaxDraw()
                : (variant == PokerVariant.TEXAS_HOLDEM ? 0 : ServerConfig.DEFAULT_MAX_DRAW);
        int ante = msg.getOptionalIntParam("ANTE").orElse(defaultAnte);
        int maxDraw = msg.getOptionalIntParam("MAX_DRAW").orElse(defaultMaxDraw);

        int configStartingChips = msg.params().containsKey("CHIPS")
                ? Math.max(config.defaultChips(), declaredChips)
                : config.defaultChips();
        GameConfig gameConfig = new GameConfig(variant, limit, players, ante, smallBet, configStartingChips, maxDraw);
        if (msg.params().containsKey("CHIPS") && declaredChips >= gameConfig.minRequiredChips()) {
            gameConfig = new GameConfig(variant, limit, players, ante, smallBet, declaredChips, maxDraw);
        }
        return gameConfig;
    }

    private void broadcastBoard(GameRoom room) {
        PokerGame game = room.game;
        String phaseName = game.getPhase() == GamePhase.END ? GamePhase.RIVER.name() : game.getPhase().name();
        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.BOARD, orderedMap(
                "PHASE", phaseName,
                "CARDS", formatCards(game.getCommunityCards())
        )));
    }

    private void broadcastTurn(GameRoom room) {
        PokerGame game = room.game;
        String turnPlayer = game.getCurrentTurnPlayerId();
        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.TURN, orderedMap(
                "PLAYER", turnPlayer,
                "PHASE", game.getPhase().name(),
                "POT", String.valueOf(game.getPot()),
                "CURRENT_BET", String.valueOf(game.getCurrentBet()),
                "CALL", String.valueOf(game.getCallAmount(turnPlayer)),
                "STEP", String.valueOf(game.getRoundBetStep()),
                "RAISES_LEFT", String.valueOf(game.getRemainingRaises())
        )));
    }

    private void broadcastMove(GameRoom room, String playerId, String actionName) {
        PokerGame game = room.game;
        Player player = game.getPlayer(playerId);
        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.MOVE, orderedMap(
                "PLAYER", playerId,
                "ACTION", actionName,
                "POT", String.valueOf(game.getPot()),
                "CHIPS", String.valueOf(player.getChips()),
                "CURRENT_BET", String.valueOf(game.getCurrentBet())
        )));
    }

    private void broadcastGameEnd(GameRoom room) {
        PokerGame game = room.game;
        HandResult result = game.getResult();
        if (result.reason() == HandResult.EndReason.SHOWDOWN) {
            for (Map.Entry<String, List<Card>> entry : result.revealedHands().entrySet()) {
                String playerId = entry.getKey();
                broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.SHOWDOWN, orderedMap(
                        "PLAYER", playerId,
                        "CARDS", formatCards(entry.getValue()),
                        "CATEGORY", result.evaluatedHands().get(playerId).category().name()
                )));
            }
        }

        String payouts = result.payouts().entrySet().stream()
                .map(e -> e.getKey() + ":" + e.getValue())
                .collect(Collectors.joining(","));
        String chips = game.getPlayers().stream()
                .map(p -> p.getId() + ":" + p.getChips())
                .collect(Collectors.joining(","));

        broadcast(room, new ProtocolMessage(room.gameId, null, MessageType.END, orderedMap(
                "REASON", result.reason().name(),
                "PAYOUTS", payouts,
                "CHIPS", chips
        )));
    }

    private void broadcast(GameRoom room, ProtocolMessage message) {
        for (int connId : room.playerConnections.values()) {
            sink.send(connId, message);
        }
    }

    private static String formatCards(List<Card> cards) {
        return cards.stream().map(Card::toCode).collect(Collectors.joining(","));
    }

    private static Map<String, String> orderedMap(String... kv) {
        Map<String, String> map = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            map.put(kv[i], kv[i + 1]);
        }
        return map;
    }

    private record SessionBinding(String gameId, String playerId) {
    }

    private static final class GameRoom {
        final String gameId;
        final PokerGame game;
        final Map<String, Integer> playerConnections = new LinkedHashMap<>();
        int nextPlayerSeq = 1;

        GameRoom(String gameId, PokerGame game) {
            this.gameId = gameId;
            this.game = game;
        }
    }
}
