package pl.edu.agh.kis.pz1.poker.client;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SocketChannel;
import java.util.Objects;
import java.util.function.Consumer;
import pl.edu.agh.kis.pz1.poker.common.nio.ChannelWriteQueue;
import pl.edu.agh.kis.pz1.poker.common.nio.LineFrameDecoder;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;

/**
 * Minimalny klient sieciowy oparty o {@link SocketChannel} ({@code java.nio}), wykorzystujący
 * {@link LineFrameDecoder} do ramkowania odczytu i {@link ChannelWriteQueue} do kompletnego zapisu.
 *
 * <p>Odbiór wiadomości z serwera działa w osobnym wątku czytającym, dzięki czemu zdarzenia stołu
 * docierają natychmiast bez oczekiwania na wciśnięcie Enter w konsoli.
 */
public final class NioPokerClient implements AutoCloseable {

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
     * Tworzy klienta NIO dla wskazanego adresu serwera.
     *
     * @param host adres serwera
     * @param port port TCP serwera
     * @param onLineReceived callback wywoływany dla każdej kompletnej linii z serwera
     * @param onDisconnected callback wywoływany jednokrotnie po zamknięciu lub utracie połączenia
     */
    public NioPokerClient(
            String host,
            int port,
            Consumer<String> onLineReceived,
            Runnable onDisconnected) {
        this.host = Objects.requireNonNull(host, "Host nie może być null");
        this.port = port;
        this.onLineReceived = Objects.requireNonNull(onLineReceived, "Callback odbioru linii nie może być null");
        this.onDisconnected = Objects.requireNonNull(onDisconnected, "Callback rozłączenia nie może być null");
    }

    /**
     * Nawiązuje połączenie TCP przez {@link SocketChannel} i uruchamia wątek odbioru zdarzeń.
     *
     * @throws IOException gdy połączenie się nie powiedzie
     */
    public void connect() throws IOException {
        synchronized (writeLock) {
            if (open || channel != null) {
                throw new IllegalStateException("Klient jest już połączony");
            }
            SocketChannel ch = SocketChannel.open(new InetSocketAddress(host, port));
            ch.configureBlocking(true);
            this.channel = ch;
            this.open = true;
        }
        readerThread = new Thread(this::readLoop, "poker-client-reader");
        readerThread.start();
    }

    /**
     * Kolejkuje i w całości zapisuje pojedynczą linię protokołu do {@link SocketChannel}.
     *
     * @param line linia protokołu bez znaku {@code LF}
     * @throws IOException gdy połączenie jest zamknięte lub wystąpi błąd zapisu
     */
    public void sendLine(String line) throws IOException {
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
     * Informuje, czy połączenie z serwerem pozostaje otwarte.
     *
     * @return {@code true}, gdy kanał jest aktywny
     */
    public boolean isOpen() {
        return open;
    }

    /**
     * Czeka na zakończenie pętli odbioru z serwera (np. po {@code QUIT} lub zamknięciu połączenia).
     *
     * @throws InterruptedException przy przerwaniu wątku
     */
    public void awaitClose() throws InterruptedException {
        if (readerThread != null) {
            readerThread.join();
        }
    }

    @Override
    public void close() {
        shutdown();
        if (readerThread != null && Thread.currentThread() != readerThread) {
            try {
                readerThread.join(3000);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private void readLoop() {
        ByteBuffer buffer = ByteBuffer.allocate(LineFrameDecoder.DEFAULT_MAX_FRAME_BYTES);
        LineFrameDecoder decoder = new LineFrameDecoder();
        try {
            while (open) {
                buffer.clear();
                int n = channel.read(buffer);
                if (n == -1) {
                    break;
                }
                buffer.flip();
                for (String line : decoder.feed(buffer)) {
                    onLineReceived.accept(line);
                }
            }
        } catch (IOException | ProtocolException ignored) {
            // Zamknięcie kanału lub uszkodzony strumień kończy odbiór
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
            closeChannelQuietly();
            onDisconnected.run();
        }
    }

    private void closeChannelQuietly() {
        if (channel != null) {
            try {
                channel.close();
            } catch (IOException ignored) {
                // Ignorowane przy sprzątaniu gniazda
            }
        }
    }
}
