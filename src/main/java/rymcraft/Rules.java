package rymcraft;

/** Zasady serwera. Zmieniane w grze i stosowane od razu, także do trwających cooldownów. */
public class Rules {
    public int[] threshold = {40, 55, 70, 85};
    public int[] cooldown = {60, 120, 180, 300}; // sekundy
    public int bpm = 90;
    public int contestSeconds = 15;
    /** Ollama na komputerze hosta: ocenia sens i punchline, gdy działa. Pusty model = pierwszy zainstalowany. */
    public String ollamaUrl = "http://localhost:11434";
    public String ollamaModel = "";

    void clamp() {
        Rules d = new Rules();
        if (threshold == null || threshold.length != 4) threshold = d.threshold;
        if (cooldown == null || cooldown.length != 4) cooldown = d.cooldown;
        for (int i = 0; i < 4; i++) {
            threshold[i] = Math.clamp(threshold[i], 0, 100);
            cooldown[i] = Math.clamp(cooldown[i], 0, 900);
        }
        bpm = Math.clamp(bpm, 60, 140);
        contestSeconds = Math.clamp(contestSeconds, 5, 60);
        if (ollamaUrl == null) ollamaUrl = d.ollamaUrl;
        if (ollamaModel == null) ollamaModel = "";
    }
}
