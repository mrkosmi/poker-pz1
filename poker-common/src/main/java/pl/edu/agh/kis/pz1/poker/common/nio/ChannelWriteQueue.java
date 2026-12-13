package pl.edu.agh.kis.pz1.poker.common.nio;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Objects;

/**
 * Kolejka wyjściowa FIFO buforów {@link ByteBuffer} dla pojedynczego połączenia {@code java.nio}.
 *
 * <p>Gwarantuje jeden, ścisły porządek wysyłania komunikatów na połączenie oraz bezpieczną obsługę
 * niepełnych zapisów w trybie nieblokującym: gdy {@link WritableByteChannel#write(ByteBuffer)} przyjmie
 * tylko część bufora albo {@code 0} bajtów, pozostałe bajty zostają na czele kolejki i są wysyłane
 * przy kolejnym zdarzeniu {@code OP_WRITE} selektora (bez aktywnej pętli).
 */
public final class ChannelWriteQueue {

    private final Deque<ByteBuffer> queue = new ArrayDeque<>();

    /**
     * Koduje pojedynczą linię protokołu do UTF-8 z końcowym znakiem {@code LF} ({@code '\n'})
     * i dodaje ją na koniec kolejki wyjściowej.
     *
     * @param line kompletna linia protokołu bez znaków nowej linii
     * @throws IllegalArgumentException gdy linia zawiera znak {@code '\n'} lub {@code '\r'}
     */
    public void enqueueLine(String line) {
        Objects.requireNonNull(line, "Linia do wysłania nie może być null");
        if (line.indexOf('\n') >= 0 || line.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("Linia protokołu nie może zawierać znaków CR/LF");
        }
        byte[] bytes = (line + "\n").getBytes(StandardCharsets.UTF_8);
        queue.addLast(ByteBuffer.wrap(bytes));
    }

    /**
     * Próbuje zapisać zakolejkowane bufory do kanału {@code channel}.
     * Przerywa zapis natychmiast po napotkaniu niepełnego zapisu lub zwrotu {@code 0} bajtów,
     * zachowując pozostałą część bieżącego bufora na czele kolejki.
     *
     * @param channel docelowy kanał zapisu (np. nieblokujący {@code SocketChannel} lub kanał testowy)
     * @return łączna liczba bajtów zapisanych w tym wywołaniu
     * @throws IOException w przypadku błędu zapisu lub zamknięcia kanału
     */
    public int flush(WritableByteChannel channel) throws IOException {
        Objects.requireNonNull(channel, "Kanał zapisu nie może być null");
        int totalWritten = 0;
        while (!queue.isEmpty()) {
            ByteBuffer head = queue.peekFirst();
            int written = channel.write(head);
            totalWritten += written;
            if (head.hasRemaining()) {
                break;
            }
            queue.pollFirst();
        }
        return totalWritten;
    }

    /**
     * Informuje, czy w kolejce pozostały jeszcze niezapisane dane (sygnał do utrzymania {@code OP_WRITE}).
     *
     * @return {@code true}, gdy kolejka nie jest pusta
     */
    public boolean hasPending() {
        return !queue.isEmpty();
    }

    /**
     * Opróżnia kolejkę wyjściową (np. przy zamykaniu połączenia).
     */
    public void clear() {
        queue.clear();
    }
}
