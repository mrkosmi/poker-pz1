package pl.edu.agh.kis.pz1.poker.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.CancelledKeyException;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import pl.edu.agh.kis.pz1.poker.common.nio.ChannelWriteQueue;
import pl.edu.agh.kis.pz1.poker.common.nio.LineFrameDecoder;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;
import pl.edu.agh.kis.pz1.poker.model.card.Deck;

/**
 * Minimalny, nieblokujący serwer TCP oparty o {@link Selector}, {@link ServerSocketChannel}
 * i {@link SocketChannel} (rozszerzenie P6).
 *
 * <p>Jeden wątek pętli selektora obsługuje akceptację połączeń ({@code OP_ACCEPT}), odczyt z ramkowaniem
 * ({@code OP_READ} + {@link LineFrameDecoder}) oraz kolejkowany zapis z obsługą niepełnych zapisów
 * ({@code OP_WRITE} + {@link ChannelWriteQueue}). Wszystkie zdarzenia delegowane są sekwencyjnie
 * do {@link TableEngine}, co eliminuje wyścigi wątków przy równoczesnej obsłudze wielu gier (P7).
 */
public final class NioPokerServer implements OutboundSink, AutoCloseable {

    private static final int READ_BUFFER_BYTES = 4096;
    private static final long SELECT_TIMEOUT_MS = 200L;

    private final ServerConfig config;
    private final TableEngine tableEngine;
    private final Map<Integer, SelectionKey> connections = new HashMap<>();
    private final ByteBuffer readBuffer = ByteBuffer.allocate(READ_BUFFER_BYTES);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final CountDownLatch stoppedLatch = new CountDownLatch(1);

    private Selector selector;
    private ServerSocketChannel serverChannel;
    private Thread ioThread;
    private volatile int boundPort = -1;
    private int nextConnId = 1;

    /**
     * Tworzy serwer NIO z domyślnym losowym tasowaniem talii.
     *
     * @param config konfiguracja serwera
     */
    public NioPokerServer(ServerConfig config) {
        this(config, () -> Deck.standard().shuffled(new SecureRandom()));
    }

    /**
     * Tworzy serwer NIO z kontrolowanym dostawcą talii (na potrzeby testów integracyjnych).
     *
     * @param config konfiguracja serwera
     * @param deckSupplier dostawca talii dla kolejnych tworzonych gier
     */
    public NioPokerServer(ServerConfig config, Supplier<Deck> deckSupplier) {
        this.config = Objects.requireNonNull(config, "Konfiguracja serwera nie może być null");
        this.tableEngine = new TableEngine(config, this, deckSupplier);
    }

    /**
     * Otwiera selektor i nieblokujący kanał nasłuchujący, binduje port oraz uruchamia pętlę I/O.
     * W momencie powrotu z tej metody serwer nasłuchuje już na porcie zwracanym przez {@link #getBoundPort()}.
     *
     * @throws IOException w przypadku błędu otwarcia lub bindowania gniazda
     */
    public synchronized void start() throws IOException {
        if (!running.compareAndSet(false, true)) {
            throw new IllegalStateException("Serwer jest już uruchomiony");
        }
        try {
            selector = Selector.open();
            serverChannel = ServerSocketChannel.open();
            serverChannel.configureBlocking(false);
            serverChannel.bind(new InetSocketAddress(config.host(), config.port()));
            serverChannel.register(selector, SelectionKey.OP_ACCEPT);
            boundPort = ((InetSocketAddress) serverChannel.getLocalAddress()).getPort();

            ioThread = new Thread(this::runSelectorLoop, "poker-nio-selector");
            ioThread.start();
        } catch (IOException ex) {
            running.set(false);
            closeQuietly(serverChannel);
            closeQuietly(selector);
            throw ex;
        }
    }

    /**
     * Zwraca faktycznie przypisany port TCP (przydatne przy uruchamianiu z portem {@code 0} w testach).
     *
     * @return numer portu lub {@code -1} przed startem
     */
    public int getBoundPort() {
        return boundPort;
    }

    /**
     * Zwraca instancję {@link TableEngine} powiązaną z serwerem (do inspekcji w testach).
     *
     * @return silnik stołów
     */
    TableEngine getTableEngine() {
        return tableEngine;
    }

    /**
     * Blokuje wątek wywołujący do momentu zatrzymania pętli selektora.
     *
     * @throws InterruptedException w przypadku przerwania wątku
     */
    public void awaitShutdown() throws InterruptedException {
        stoppedLatch.await();
    }

    @Override
    public void send(int connectionId, ProtocolMessage message) {
        SelectionKey key = connections.get(connectionId);
        if (key == null || !key.isValid()) {
            return;
        }
        PeerContext ctx = (PeerContext) key.attachment();
        ctx.writeQueue.enqueueLine(ProtocolCodec.encode(message));
        try {
            onWrite(key);
        } catch (IOException | CancelledKeyException ex) {
            disconnect(key);
        }
    }

    @Override
    public void closeAfterFlush(int connectionId) {
        SelectionKey key = connections.get(connectionId);
        if (key == null || !key.isValid()) {
            return;
        }
        PeerContext ctx = (PeerContext) key.attachment();
        ctx.closeAfterFlush = true;
        if (!ctx.writeQueue.hasPending()) {
            closeConnectionOnly(key);
        }
    }

    @Override
    public void close() {
        if (!running.compareAndSet(true, false)) {
            return;
        }
        if (selector != null) {
            selector.wakeup();
        }
        if (ioThread != null && Thread.currentThread() != ioThread) {
            try {
                ioThread.join(TimeUnit.SECONDS.toMillis(5));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void runSelectorLoop() {
        try {
            while (running.get()) {
                selector.select(SELECT_TIMEOUT_MS);
                Iterator<SelectionKey> it = selector.selectedKeys().iterator();
                while (it.hasNext()) {
                    SelectionKey key = it.next();
                    it.remove();
                    if (!key.isValid()) {
                        continue;
                    }
                    try {
                        handleKey(key);
                    } catch (IOException | CancelledKeyException ex) {
                        disconnect(key);
                    }
                }
            }
        } catch (IOException ex) {
            if (running.get()) {
                System.err.println("[NIO] Błąd pętli selektora: " + ex.getMessage());
            }
        } finally {
            shutdownResources();
            stoppedLatch.countDown();
        }
    }

    private void handleKey(SelectionKey key) throws IOException {
        if (key.isAcceptable()) {
            onAccept((ServerSocketChannel) key.channel());
            return;
        }
        if (key.isReadable()) {
            onRead(key);
        }
        if (key.isValid() && key.isWritable()) {
            onWrite(key);
        }
    }

    private void onAccept(ServerSocketChannel srv) throws IOException {
        SocketChannel client;
        while ((client = srv.accept()) != null) {
            client.configureBlocking(false);
            int connId = nextConnId++;
            PeerContext ctx = new PeerContext(connId);
            SelectionKey clientKey = client.register(selector, SelectionKey.OP_READ, ctx);
            connections.put(connId, clientKey);
        }
    }

    private void onRead(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        PeerContext ctx = (PeerContext) key.attachment();

        readBuffer.clear();
        int readBytes = channel.read(readBuffer);
        if (readBytes == -1) {
            disconnect(key);
            return;
        }
        if (readBytes == 0) {
            return;
        }

        readBuffer.flip();
        List<String> lines;
        try {
            lines = ctx.decoder.feed(readBuffer);
        } catch (ProtocolException ex) {
            send(ctx.connId, new ProtocolMessage(null, null, MessageType.ERR,
                    Map.of("CODE", ex.getErrorCode().name())));
            if (ex.getErrorCode() == ProtocolException.ErrorCode.FRAME_TOO_LARGE) {
                tableEngine.handleDisconnect(ctx.connId);
                closeAfterFlush(ctx.connId);
            }
            return;
        }

        for (String line : lines) {
            if (!key.isValid() || ctx.closeAfterFlush) {
                break;
            }
            try {
                tableEngine.handleLine(ctx.connId, line);
            } catch (RuntimeException ex) {
                System.err.println("[SERVER] Nieoczekiwany błąd obsługi połączenia "
                        + ctx.connId + ": " + ex.getMessage());
            }
        }
    }

    private void onWrite(SelectionKey key) throws IOException {
        SocketChannel channel = (SocketChannel) key.channel();
        PeerContext ctx = (PeerContext) key.attachment();

        ctx.writeQueue.flush(channel);
        if (ctx.writeQueue.hasPending()) {
            key.interestOps(key.interestOps() | SelectionKey.OP_WRITE);
        } else {
            key.interestOps(key.interestOps() & ~SelectionKey.OP_WRITE);
            if (ctx.closeAfterFlush) {
                closeConnectionOnly(key);
            }
        }
    }

    private void disconnect(SelectionKey key) {
        Object attachment = key.attachment();
        closeConnectionOnly(key);
        if (attachment instanceof PeerContext ctx) {
            tableEngine.handleDisconnect(ctx.connId);
        }
    }

    private void closeConnectionOnly(SelectionKey key) {
        if (key.attachment() instanceof PeerContext ctx) {
            connections.remove(ctx.connId);
            ctx.writeQueue.clear();
        }
        key.cancel();
        closeQuietly(key.channel());
    }

    private void shutdownResources() {
        for (SelectionKey key : List.copyOf(connections.values())) {
            closeConnectionOnly(key);
        }
        connections.clear();
        closeQuietly(serverChannel);
        closeQuietly(selector);
    }

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable == null) {
            return;
        }
        try {
            closeable.close();
        } catch (Exception ignored) {
            // celowo pomijam błędy wtórne podczas sprzątania zasobów
        }
    }

    private static final class PeerContext {
        final int connId;
        final LineFrameDecoder decoder = new LineFrameDecoder();
        final ChannelWriteQueue writeQueue = new ChannelWriteQueue();
        boolean closeAfterFlush;

        PeerContext(int connId) {
            this.connId = connId;
        }
    }
}
