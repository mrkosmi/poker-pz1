package pl.edu.agh.kis.pz1.poker.common.nio;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.WritableByteChannel;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException.ErrorCode;

/**
 * Testy jednostkowe dla P-T10 (część ramkowania i kolejki zapisu {@code java.nio}):
 * częściowe odczyty, podział w środku wielobajtowego znaku UTF-8, wiele linii w jednym odczycie,
 * limit długości ramki oraz niepełne zapisy i zwroty {@code 0} bajtów w {@link ChannelWriteQueue}.
 */
class NioFramingTest {

    @Test
    void decodesPartialReadsIncludingSplitMultiByteUtf8Character() {
        LineFrameDecoder decoder = new LineFrameDecoder();
        String expected = "- - CREATE NAME=ŁukaszŻółć PLAYERS=3";
        byte[] raw = (expected + "\n").getBytes(StandardCharsets.UTF_8);

        // Karmimy dekoder po 1 bajcie — gwarantuje podział wewnątrz każdego 2-bajtowego znaku UTF-8 (Ł, Ż, ó, ł, ć)
        List<String> collected = new ArrayList<>();
        for (int i = 0; i < raw.length; i++) {
            List<String> chunkLines = decoder.feed(ByteBuffer.wrap(new byte[] {raw[i]}));
            if (i < raw.length - 1) {
                assertTrue(chunkLines.isEmpty());
                assertTrue(decoder.hasPendingBytes());
            } else {
                collected.addAll(chunkLines);
            }
        }

        assertEquals(List.of(expected), collected);
        assertFalse(decoder.hasPendingBytes());
    }

    @Test
    void decodesMultipleCoalescedLinesAndCrlfAndPreservesTrailingPartialFrame() {
        LineFrameDecoder decoder = new LineFrameDecoder();
        String payload = "- - CREATE NAME=Ala PLAYERS=2\r\ng1 p1 BET\ng1 p2 CA";

        List<String> firstBatch = decoder.feed(ByteBuffer.wrap(payload.getBytes(StandardCharsets.UTF_8)));
        assertEquals(List.of("- - CREATE NAME=Ala PLAYERS=2", "g1 p1 BET"), firstBatch);
        assertTrue(decoder.hasPendingBytes());

        List<String> secondBatch = decoder.feed(ByteBuffer.wrap("LL\n".getBytes(StandardCharsets.UTF_8)));
        assertEquals(List.of("g1 p2 CALL"), secondBatch);
        assertFalse(decoder.hasPendingBytes());
    }

    @Test
    void rejectsOversizedFrameAndMalformedUtf8() {
        assertThrows(IllegalArgumentException.class, () -> new LineFrameDecoder(0));

        LineFrameDecoder smallDecoder = new LineFrameDecoder(8);
        ProtocolException overflow = assertThrows(ProtocolException.class,
                () -> smallDecoder.feed(ByteBuffer.wrap("123456789\n".getBytes(StandardCharsets.UTF_8))));
        assertEquals(ErrorCode.FRAME_TOO_LARGE, overflow.getErrorCode());
        assertFalse(smallDecoder.hasPendingBytes());

        LineFrameDecoder decoder = new LineFrameDecoder();
        ProtocolException badUtf8 = assertThrows(ProtocolException.class,
                () -> decoder.feed(ByteBuffer.wrap(new byte[] {(byte) 0xFF, (byte) 0xFE, '\n'})));
        assertEquals(ErrorCode.SYNTAX_ERROR, badUtf8.getErrorCode());
        assertFalse(decoder.hasPendingBytes());
    }

    @Test
    void writeQueueHandlesPartialWritesZeroByteWritesAndPreservesFifoOrder() throws IOException {
        ChannelWriteQueue queue = new ChannelWriteQueue();
        assertFalse(queue.hasPending());

        String line1 = "g1 p1 HAND CARDS=AS,TD,7H,7C,2S";
        String line2 = "g1 - TURN PLAYER=p1 PHASE=BET1 POT=20 CURRENT_BET=0 CALL=0 STEP=10 RAISES_LEFT=3";
        queue.enqueueLine(line1);
        queue.enqueueLine(line2);
        assertTrue(queue.hasPending());

        String expectedOutput = line1 + "\n" + line2 + "\n";
        int expectedTotalBytes = expectedOutput.getBytes(StandardCharsets.UTF_8).length;

        // Transport testowy przyjmujący kontrolowaną liczbę bajtów na wywołanie (w tym 0 bajtów = bufor pełny)
        ChunkedMemoryChannel channel = new ChunkedMemoryChannel(0, 5, 0, 7, 100);

        assertEquals(0, queue.flush(channel));
        assertTrue(queue.hasPending());

        assertEquals(5, queue.flush(channel));
        assertTrue(queue.hasPending());

        assertEquals(0, queue.flush(channel));
        assertTrue(queue.hasPending());

        assertEquals(7, queue.flush(channel));
        assertTrue(queue.hasPending());

        int rest = queue.flush(channel);
        assertEquals(expectedTotalBytes - 12, rest);
        assertFalse(queue.hasPending());
        assertEquals(expectedOutput, channel.asUtf8String());
    }

    @Test
    void writeQueueRejectsEmbeddedNewlinesAndSupportsClear() {
        ChannelWriteQueue queue = new ChannelWriteQueue();
        assertThrows(IllegalArgumentException.class, () -> queue.enqueueLine("a\nb"));
        assertThrows(IllegalArgumentException.class, () -> queue.enqueueLine("a\rb"));

        queue.enqueueLine("g1 p1 OK ACTION=START");
        assertTrue(queue.hasPending());
        queue.clear();
        assertFalse(queue.hasPending());
    }

    /**
     * Deterministyczny kanał testowy symulujący niepełne zapisy i tymczasowy brak miejsca w buforze TCP (0 B).
     */
    private static final class ChunkedMemoryChannel implements WritableByteChannel {

        private final int[] limits;
        private int callIndex;
        private final ByteArrayOutputStream written = new ByteArrayOutputStream();
        private boolean open = true;

        ChunkedMemoryChannel(int... limits) {
            this.limits = limits;
        }

        @Override
        public int write(ByteBuffer src) {
            int maxBytes = callIndex < limits.length ? limits[callIndex++] : Integer.MAX_VALUE;
            int toCopy = Math.min(maxBytes, src.remaining());
            for (int i = 0; i < toCopy; i++) {
                written.write(src.get());
            }
            return toCopy;
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void close() {
            open = false;
        }

        String asUtf8String() {
            return written.toString(StandardCharsets.UTF_8);
        }
    }
}
