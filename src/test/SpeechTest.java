import java.nio.file.Path;
import rymcraft.client.*;

/** Sprawdza, czy natywny Whisper ładuje się i rozpoznaje mowę na tym systemie. Argumenty: folder modelu, WAV 16 kHz mono, język, oczekiwany fragment. */
public class SpeechTest {
    public static void main(String[] a) throws Exception {
        System.setProperty("rymcraft.fakeMic", a[1]);
        Speech.prepare(Path.of(a[0]), "base-q5_1");
        String s = Speech.transcribe(Audio.speech(Audio.record("", 11, () -> 0, (at, f) -> {})), a[2], "");
        System.out.println(System.getProperty("os.name") + ": " + s);
        System.out.println("Mikrofony: " + Audio.microphones());
        if (!s.toLowerCase().contains(a[3])) { System.err.println("Oczekiwano: " + a[3]); System.exit(1); }
    }
}
