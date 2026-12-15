package pl.edu.agh.kis.pz1.poker.client.gui.net;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;
import java.util.stream.Collectors;
import pl.edu.agh.kis.pz1.poker.common.nio.ChannelWriteQueue;
import pl.edu.agh.kis.pz1.poker.common.nio.LineFrameDecoder;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.game.BettingLimit;
import pl.edu.agh.kis.pz1.poker.model.game.PokerVariant;

/**
 * Klient sieciowy warstwy GUI wykorzystujący {@link SocketChannel} ({@code java.nio}),
 * {@link LineFrameDecoder} oraz {@link ChannelWriteQueue} z modułu {@code poker-common}.
 */
public final class GuiPokerNetworkClient implements AutoCloseable {

    private final String host;
    private final int port;
    private final Consumer<String> onLineReceived;
    private final Runnable onDisconnected;
    private final ChannelWriteQueue writeQueue = new ChannelWriteQueue();
    private final Object writeLock = new Object();

    private volatile boolean open;
    private SocketChannel channel;
    private Thread readerThread;

    /**
     * Tworzy instancję klienta NIO dla wskazanego adresu serwera.
     *
     * @param host adres serwera
     * @param port port TCP serwera
     * @param onLineReceived callback wywoływany dla każdej kompletnej linii z serwera
     * @param onDisconnected callback wywoływany jednokrotnie po zamknięciu połączenia
     */
    public GuiPokerNetworkClient(
            String host,
            int port,
            Consumer<String> onLineReceived,
            Runnable onDisconnected) {
        this.host = Objects.requireNonNull(host, "Host nie może być null");
        this.port = port;
        this.onLineReceived = Objects.requireNonNull(onLineReceived, "Callback linii nie może być null");
        this.onDisconnected = Objects.requireNonNull(onDisconnected, "Callback rozłączenia nie może być null");
    }

    /**
     * Nawiązuje połączenie TCP przez {@link SocketChannel} i uruchamia wątek odbioru zdarzeń.
     *
     * @throws IOException gdy połączenie z serwerem nie powiedzie się
     */
    public void connect() throws IOException {
        synchronized (writeLock) {
            if (open || channel != null) {
                throw new IllegalStateException("Klient jest już połączony");
            }
            SocketChannel ch = SocketChannel.open();
            ch.socket().connect(new InetSocketAddress(host, port), 5000);
            ch.configureBlocking(true);
            this.channel = ch;
            this.open = true;
        }
        readerThread = new Thread(this::readLoop, "poker-gui-reader");
        readerThread.setDaemon(true);
        readerThread.start();
    }

    /**
     * Wysyła zakodowaną wiadomość protokołu do serwera.
     *
     * @param message wiadomość protokołu
     * @throws IOException gdy połączenie jest zamknięte lub wystąpi błąd zapisu
     */
    public void sendMessage(ProtocolMessage message) throws IOException {
        sendRawLine(ProtocolCodec.encode(message));
    }

    /**
     * Wysyła surową linię protokołu do serwera.
     *
     * @param line pojedyncza linia bez znaku nowej linii
     * @throws IOException gdy połączenie jest zamknięte lub wystąpi błąd zapisu
     */
    public void sendRawLine(String line) throws IOException {
        synchronized (writeLock) {
            if (!open || channel == null || !channel.isOpen()) {
                throw new IOException("Połączenie z serwerem jest zamknięte");
            }
            writeQueue.enqueueLine(line);
            while (writeQueue.hasPending()) {
                writeQueue.flush(channel);
            }
        }
    }

    /**
     * Wysyła żądanie utworzenia nowego stołu ({@code CREATE}).
     *
     * @param variant wybrany wariant pokera
     * @param limit wybrana struktura limitów licytacji
     * @param name imię gracza
     * @param players liczba graczy ({@code 2..4})
     * @param ante wartość ante
     * @param smallBet mały zakład / Big Blind
     * @param chips początkowe żetony
     * @param maxDraw limit wymienianych kart ({@code 1..5} dla 5-Card Draw, {@code 0} dla Texas Hold'em)
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendCreate(
            PokerVariant variant,
            BettingLimit limit,
            String name,
            int players,
            int ante,
            int smallBet,
            int chips,
            int maxDraw)
            throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("NAME", name);
        params.put("VARIANT", variant.name());
        params.put("LIMIT", limit.name());
        params.put("PLAYERS", String.valueOf(players));
        params.put("ANTE", String.valueOf(ante));
        params.put("SMALL_BET", String.valueOf(smallBet));
        params.put("CHIPS", String.valueOf(chips));
        params.put("MAX_DRAW", String.valueOf(maxDraw));
        sendMessage(new ProtocolMessage(null, null, MessageType.CREATE, params));
    }

    /**
     * Wysyła bezargumentowe żądanie listy gier z otwartym lobby ({@code LIST}).
     *
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendListGames() throws IOException {
        sendMessage(ProtocolMessage.of(null, null, MessageType.LIST));
    }

    /**
     * Wysyła żądanie dołączenia do istniejącego stołu ({@code JOIN}).
     *
     * @param gameId identyfikator stołu
     * @param name imię gracza
     * @param chips opcjonalna liczba żetonów (lub {@code null}, aby użyć domyślnej)
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendJoin(String gameId, String name, Integer chips) throws IOException {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("NAME", name);
        if (chips != null) {
            params.put("CHIPS", String.valueOf(chips));
        }
        sendMessage(new ProtocolMessage(gameId, null, MessageType.JOIN, params));
    }

    /**
     * Wysyła bezparametrową akcję gry ({@code START}, {@code CHECK}, {@code BET}, {@code CALL},
     * {@code RAISE}, {@code FOLD}, {@code STATUS}, {@code LEAVE}).
     *
     * @param gameId identyfikator gry
     * @param playerId identyfikator gracza
     * @param type typ akcji
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendAction(String gameId, String playerId, MessageType type) throws IOException {
        sendMessage(ProtocolMessage.of(gameId, playerId, type));
    }

    /**
     * Wysyła akcję {@code BET} lub {@code RAISE} z jawną kwotą {@code AMOUNT} (tryb No-Limit).
     *
     * @param gameId identyfikator gry
     * @param playerId identyfikator gracza
     * @param type {@link MessageType#BET} lub {@link MessageType#RAISE}
     * @param amount kwota zakładu lub docelowy zakład podbicia
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendBetWithAmount(String gameId, String playerId, MessageType type, int amount) throws IOException {
        sendMessage(new ProtocolMessage(gameId, playerId, type, Map.of("AMOUNT", String.valueOf(amount))));
    }

    /**
     * Wysyła akcję wymiany kart ({@code DRAW}). Pusta lista kodowana jest jako {@code CARDS=-}.
     *
     * @param gameId identyfikator gry
     * @param playerId identyfikator gracza
     * @param indices indeksy kart do wymiany ({@code 0..4})
     * @throws IOException gdy wysyłka nie powiedzie się
     */
    public void sendDraw(String gameId, String playerId, List<Integer> indices) throws IOException {
        String cardsValue = (indices == null || indices.isEmpty())
                ? ProtocolCodec.ABSENT_TOKEN
                : indices.stream().map(String::valueOf).collect(Collectors.joining(","));
        sendMessage(new ProtocolMessage(gameId, playerId, MessageType.DRAW, Map.of("CARDS", cardsValue)));
    }

    /**
     * Zwraca, czy połączenie z serwerem pozostaje otwarte.
     *
     * @return {@code true}, gdy kanał TCP jest otwarty
     */
    public boolean isOpen() {
        return open;
    }

    /**
     * Zwraca adres serwera.
     *
     * @return host serwera
     */
    public String getHost() {
        return host;
    }

    /**
     * Zwraca port TCP serwera.
     *
     * @return port serwera
     */
    public int getPort() {
        return port;
    }

    @Override
    public void close() {
        shutdown();
    }

    private void readLoop() {
        ByteBuffer buffer = ByteBuffer.allocate(LineFrameDecoder.DEFAULT_MAX_FRAME_BYTES);
        LineFrameDecoder decoder = new LineFrameDecoder();
        try {
            while (open) {
                buffer.clear();
                int read = channel.read(buffer);
                if (read == -1) {
                    break;
                }
                buffer.flip();
                for (String line : decoder.feed(buffer)) {
                    onLineReceived.accept(line);
                }
            }
        } catch (IOException | ProtocolException ignored) {
            // Zamknięcie gniazda lub błąd ramki kończy wątek odbiorczy
        } finally {
            shutdown();
        }
    }

    private void shutdown() {
        boolean wasOpen;
        synchronized (writeLock) {
            wasOpen = open;
            open = false;
            writeQueue.clear();
        }
        if (wasOpen) {
            closeQuietly();
            onDisconnected.run();
        }
    }

    private void closeQuietly() {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // Ignorowane przy sprzątaniu kanału
            }
        }
    }
}
