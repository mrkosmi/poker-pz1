package pl.edu.agh.kis.pz1.poker.client;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import pl.edu.agh.kis.pz1.poker.common.nio.LineFrameDecoder;

/**
 * Testy sieciowe dla {@link NioPokerClient}: asynchroniczny odbiór zdarzeń z serwera bez udziału
 * konsoli (w tym podzielone znaki UTF-8 i sklejone linie), wysyłka ramek oraz czyste zamykanie gniazd.
 */
@Timeout(10)
class NioPokerClientTest {

    @Test
    void receivesAsyncFragmentedServerEventsAndSendsLinesAndClosesCleanly() throws Exception {
        try (ServerSocketChannel server = ServerSocketChannel.open()) {
            server.bind(new InetSocketAddress("127.0.0.1", 0));
            int port = ((InetSocketAddress) server.getLocalAddress()).getPort();

            BlockingQueue<String> receivedByClient = new LinkedBlockingQueue<>();
            CountDownLatch disconnectLatch = new CountDownLatch(1);

            try (NioPokerClient client = new NioPokerClient(
                    "127.0.0.1",
                    port,
                    receivedByClient::add,
                    disconnectLatch::countDown)) {

                client.connect();
                assertTrue(client.isOpen());
                assertThrows(IllegalStateException.class, client::connect);

                try (SocketChannel serverSide = server.accept()) {
                    // Serwer wysyła połówkę ze znakiem UTF-8, a potem resztę + drugą sklejoną linię
                    byte[] payload = ("g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500\n"
                            + "g1 - LOBBY VARIANT=FIVE_CARD_DRAW LIMIT=FIXED_LIMIT PLAYERS=1/2 INITIATOR=p1 ANTE=10 SMALL_BET=10 BIG_BET=20 MIN_CHIPS=130 MAX_DRAW=5 MEMBERS=p1:Łukasz:500\n")
                            .getBytes(StandardCharsets.UTF_8);

                    serverSide.write(ByteBuffer.wrap(payload, 0, 15));
                    serverSide.write(ByteBuffer.wrap(payload, 15, payload.length - 15));

                    assertEquals("g1 p1 WELCOME GAME=g1 PLAYER=p1 CHIPS=500",
                            receivedByClient.poll(3, TimeUnit.SECONDS));
                    String lobbyLine = receivedByClient.poll(3, TimeUnit.SECONDS);
                    assertTrue(lobbyLine.contains("p1:Łukasz:500"));

                    // Klient wysyła komendę do serwera
                    client.sendLine("g1 p1 STATUS");
                    ByteBuffer serverRead = ByteBuffer.allocate(256);
                    LineFrameDecoder serverDecoder = new LineFrameDecoder();
                    List<String> fromClient = List.of();
                    while (fromClient.isEmpty()) {
                        int n = serverSide.read(serverRead);
                        assertTrue(n > 0);
                        serverRead.flip();
                        fromClient = serverDecoder.feed(serverRead);
                        serverRead.clear();
                    }
                    assertEquals(List.of("g1 p1 STATUS"), fromClient);

                    // Serwer zamyka połączenie -> klient wykrywa EOF, wywołuje onDisconnected i zwalnia awaitClose()
                    serverSide.close();
                    assertTrue(disconnectLatch.await(3, TimeUnit.SECONDS));
                    client.awaitClose();
                    assertFalse(client.isOpen());
                    assertThrows(IOException.class, () -> client.sendLine("g1 p1 STATUS"));
                }
            }
        }
    }
}
