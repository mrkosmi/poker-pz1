package pl.edu.agh.kis.pz1.poker.common.nio;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException;
import pl.edu.agh.kis.pz1.poker.common.protocol.ProtocolException.ErrorCode;

/**
 * Stanowy dekoder ramek liniowych UTF-8 (ograniczonych znakiem {@code LF}, {@code 0x0A})
 * przeznaczony dla połączeń strumieniowych {@code java.nio}.
 *
 * <p>Gromadzi surowe bajty aż do napotkania {@code '\n'} i dopiero kompletną linię dekoduje jako UTF-8.
 * Dzięki temu poprawnie obsługuje:
 * <ul>
 *   <li>wiadomości podzielone na wiele odczytów (w tym podział w środku wielobajtowego znaku UTF-8),</li>
 *   <li>wiele linii dostarczonych w jednym wywołaniu {@code SocketChannel.read},</li>
 *   <li>opcjonalne zakończenia {@code CRLF} ({@code \r\n}),</li>
 *   <li>ochronę pamięci przez limit maksymalnej długości ramki.</li>
 * </ul>
 */
public final class LineFrameDecoder {

    /**
     * Domyślna maksymalna długość pojedynczej ramki w bajtach.
     */
    public static final int DEFAULT_MAX_FRAME_BYTES = 4096;

    private final byte[] lineBuffer;
    private final CharsetDecoder utf8Decoder;
    private int length;

    /**
     * Tworzy dekoder z domyślnym limitem {@value #DEFAULT_MAX_FRAME_BYTES} bajtów na linię.
     */
    public LineFrameDecoder() {
        this(DEFAULT_MAX_FRAME_BYTES);
    }

    /**
     * Tworzy dekoder z zadanym maksymalnym rozmiarem linii w bajtach.
     *
     * @param maxFrameBytes maksymalna liczba bajtów jednej ramki bez znaku {@code LF} ({@code > 0})
     */
    public LineFrameDecoder(int maxFrameBytes) {
        if (maxFrameBytes <= 0) {
            throw new IllegalArgumentException("Maksymalny rozmiar ramki musi być dodatni: " + maxFrameBytes);
        }
        this.lineBuffer = new byte[maxFrameBytes];
        this.utf8Decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
    }

    /**
     * Przetwarza wszystkie dostępne bajty z bufora {@code input} (przygotowanego do odczytu po {@code flip()})
     * i zwraca listę wszystkich skompletowanych linii (bez końcowych {@code \r\n}/{@code \n}).
     * Niekompletna końcówka pozostaje w wewnętrznym buforze do kolejnego wywołania.
     *
     * @param input bufor bajtów odczytanych z kanału
     * @return lista zdekodowanych kompletnych linii (może być pusta)
     * @throws ProtocolException z kodem {@link ErrorCode#FRAME_TOO_LARGE} przy przekroczeniu limitu
     *                           lub {@link ErrorCode#SYNTAX_ERROR} dla uszkodzonego strumienia UTF-8
     */
    public List<String> feed(ByteBuffer input) {
        Objects.requireNonNull(input, "Bufor wejściowy nie może być null");
        List<String> lines = new ArrayList<>();
        while (input.hasRemaining()) {
            byte b = input.get();
            if (b == '\n') {
                int effectiveLength = (length > 0 && lineBuffer[length - 1] == '\r') ? length - 1 : length;
                length = 0;
                lines.add(decodeUtf8(effectiveLength));
            } else {
                if (length == lineBuffer.length) {
                    length = 0;
                    throw new ProtocolException(ErrorCode.FRAME_TOO_LARGE,
                            "Przekroczono maksymalny rozmiar ramki: " + lineBuffer.length + " bajtów");
                }
                lineBuffer[length++] = b;
            }
        }
        return lines;
    }

    /**
     * Informuje, czy w buforze dekodera pozostały niekompletne bajty niezakończone znakiem {@code LF}.
     *
     * @return {@code true}, gdy bufor zawiera nieukończoną ramkę
     */
    public boolean hasPendingBytes() {
        return length > 0;
    }

    private String decodeUtf8(int effectiveLength) {
        utf8Decoder.reset();
        try {
            return utf8Decoder.decode(ByteBuffer.wrap(lineBuffer, 0, effectiveLength)).toString();
        } catch (CharacterCodingException ex) {
            throw new ProtocolException(ErrorCode.SYNTAX_ERROR, "Niepoprawne kodowanie UTF-8 w ramce");
        }
    }
}
