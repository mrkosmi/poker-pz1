package pl.edu.agh.kis.pz1.poker.server;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import pl.edu.agh.kis.pz1.poker.common.nio.LineFrameDecoder;
import pl.edu.agh.kis.pz1.poker.common.protocol.MessageType;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolCodec;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolMessage;

/**
 * Automatyczny klient testowy oparty o nieblokujący {@link SocketChannel} i {@link Selector}
 * z twardymi limitami czasu na każdy odczyt oraz obsługą wysyłki surowych bajtów (pod testy NIO P-T10).
 */
final class TestNioClient implements AutoCloseable {

    private static final Duration DEFAULT_TIMEOUT = Duration.ofSeconds(3);

    private final SocketChannel channel;
    private final Selector selector;
    private final LineFrameDecoder decoder = new LineFrameDecoder();
    private final Deque<ProtocolMessage> inbox = new ArrayDeque<>();
    private final ByteBuffer readBuf = ByteBuffer.allocate(4096);

    TestNioClient(int port) throws IOException {
        this.channel = SocketChannel.open(new InetSocketAddress("127.0.0.1", port));
        this.channel.configureBlocking(false);
        this.selector = Selector.open();
        this.channel.register(selector, SelectionKey.OP_READ);
    }

    void sendLine(String line) throws IOException {
        sendRawBytes((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    void sendRawBytes(byte[] bytes) throws IOException {
        ByteBuffer buf = ByteBuffer.wrap(bytes);
        while (buf.hasRemaining()) {
            channel.write(buf);
        }
    }

    ProtocolMessage nextMessage() throws IOException {
        return nextMessage(DEFAULT_TIMEOUT);
    }

    ProtocolMessage nextMessage(Duration timeout) throws IOException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (inbox.isEmpty()) {
            long remainingMs = (deadline - System.nanoTime()) / 1_000_000L;
            if (remainingMs <= 0) {
                throw new AssertionError("Timeout oczekiwania na komunikat z serwera (" + timeout + ")");
            }
            int ready = selector.select(remainingMs);
            if (ready == 0) {
                continue;
            }
            selector.selectedKeys().clear();
            readBuf.clear();
            int n = channel.read(readBuf);
            if (n == -1) {
                throw new IOException("Serwer zamknął połączenie (EOF)");
            }
            if (n > 0) {
                readBuf.flip();
                List<String> lines = decoder.feed(readBuf);
                for (String line : lines) {
                    inbox.addLast(ProtocolCodec.parse(line));
                }
            }
        }
        return inbox.removeFirst();
    }

    ProtocolMessage expectType(MessageType expected) throws IOException {
        long deadline = System.nanoTime() + DEFAULT_TIMEOUT.toNanos();
        while (true) {
            long remainingMs = Math.max(1L, (deadline - System.nanoTime()) / 1_000_000L);
            ProtocolMessage msg = nextMessage(Duration.ofMillis(remainingMs));
            if (msg.type() == expected) {
                return msg;
            }
        }
    }

    ProtocolMessage expectTurn(String expectedPlayer, String expectedPhase) throws IOException {
        long deadline = System.nanoTime() + DEFAULT_TIMEOUT.toNanos();
        while (true) {
            long remainingMs = Math.max(1L, (deadline - System.nanoTime()) / 1_000_000L);
            ProtocolMessage msg = nextMessage(Duration.ofMillis(remainingMs));
            if (msg.type() == MessageType.TURN
                    && expectedPlayer.equals(msg.getParam("PLAYER"))
                    && expectedPhase.equals(msg.getParam("PHASE"))) {
                return msg;
            }
        }
    }

    boolean awaitEof(Duration timeout) throws IOException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (System.nanoTime() < deadline) {
            long remainingMs = Math.max(1L, (deadline - System.nanoTime()) / 1_000_000L);
            if (selector.select(remainingMs) > 0) {
                selector.selectedKeys().clear();
                readBuf.clear();
                int n = channel.read(readBuf);
                if (n == -1) {
                    return true;
                }
                if (n > 0) {
                    readBuf.flip();
                    for (String line : decoder.feed(readBuf)) {
                        inbox.addLast(ProtocolCodec.parse(line));
                    }
                }
            }
        }
        return false;
    }

    @Override
    public void close() {
        try {
            selector.close();
        } catch (IOException ignored) {
            // sprzątanie testu
        }
        try {
            channel.close();
        } catch (IOException ignored) {
            // sprzątanie testu
        }
    }
}
