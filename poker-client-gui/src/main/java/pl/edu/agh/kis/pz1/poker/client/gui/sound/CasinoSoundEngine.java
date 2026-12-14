package pl.edu.agh.kis.pz1.poker.client.gui.sound;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;

/**
 * Lekki proceduralny syntezator subtelnych efektów dźwiękowych kasyna (klik żetonu, szelest karty,
 * delikatny dzwonek tury, akord wygranej). Działa bez zewnętrznych plików audio i bezpiecznie
 * ignoruje brak urządzenia dźwiękowego (np. w środowiskach headless).
 */
public final class CasinoSoundEngine {

    private static final float SAMPLE_RATE = 22_050f;
    private static final AudioFormat FORMAT = new AudioFormat(SAMPLE_RATE, 16, 1, true, false);

    private volatile boolean enabled = true;
    private final ExecutorService executor = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "poker-sound");
        t.setDaemon(true);
        return t;
    });

    /**
     * Tworzy silnik dźwiękowy z domyślnie włączonymi efektami.
     */
    public CasinoSoundEngine() {
    }

    /**
     * Zwraca, czy efekty dźwiękowe są włączone.
     *
     * @return {@code true}, gdy dźwięk jest aktywny
     */
    public boolean isEnabled() {
        return enabled;
    }

    /**
     * Włącza lub wycisza efekty dźwiękowe.
     *
     * @param enabled {@code true}, aby włączyć dźwięk
     */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /**
     * Odtwarza subtelny dźwięk rozdania lub zaznaczenia karty.
     */
    public void playCardFlick() {
        playAsync(() -> playTone(620, 420, 45, 0.14));
    }

    /**
     * Odtwarza krótki metaliczno-ceramiczny klik żetonu.
     */
    public void playChipClink() {
        playAsync(() -> {
            playTone(1850, 2200, 38, 0.11);
            playTone(2600, 2400, 30, 0.08);
        });
    }

    /**
     * Odtwarza przyjemny dwudźwiękowy sygnał nadejścia własnej tury.
     */
    public void playTurnChime() {
        playAsync(() -> {
            playTone(587.33, 587.33, 85, 0.14);
            playTone(880.0, 880.0, 120, 0.14);
        });
    }

    /**
     * Odtwarza krótki akord zwycięstwa po zakończeniu rozdania.
     */
    public void playWinFanfare() {
        playAsync(() -> {
            playTone(523.25, 523.25, 90, 0.14);
            playTone(659.25, 659.25, 90, 0.14);
            playTone(783.99, 783.99, 110, 0.14);
            playTone(1046.50, 1046.50, 190, 0.15);
        });
    }

    /**
     * Odtwarza niski ton powiadomienia o błędzie.
     */
    public void playErrorTone() {
        playAsync(() -> playTone(260, 180, 140, 0.16));
    }

    private void playAsync(Runnable task) {
        if (!enabled) {
            return;
        }
        executor.execute(task);
    }

    private void playTone(double startHz, double endHz, int durationMs, double volume) {
        int sampleCount = (int) (SAMPLE_RATE * durationMs / 1000.0);
        byte[] buffer = new byte[sampleCount * 2];
        double phase = 0.0;
        for (int i = 0; i < sampleCount; i++) {
            double progress = (double) i / sampleCount;
            double freq = startHz + (endHz - startHz) * progress;
            double envelope = Math.sin(Math.PI * progress);
            double sample = Math.sin(phase) * envelope * volume;
            phase += 2.0 * Math.PI * freq / SAMPLE_RATE;

            short pcm = (short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, sample * 32767.0));
            buffer[2 * i] = (byte) (pcm & 0xFF);
            buffer[2 * i + 1] = (byte) ((pcm >> 8) & 0xFF);
        }
        try (SourceDataLine line = AudioSystem.getSourceDataLine(FORMAT)) {
            line.open(FORMAT);
            line.start();
            line.write(buffer, 0, buffer.length);
            line.drain();
        } catch (LineUnavailableException | IllegalArgumentException | SecurityException ignored) {
            // Brak urządzenia audio nie przerywa działania aplikacji
        }
    }
}
