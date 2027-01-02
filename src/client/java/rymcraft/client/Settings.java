package rymcraft.client;

import com.google.gson.GsonBuilder;
import java.io.IOException;
import java.nio.file.*;
import net.fabricmc.loader.api.FabricLoader;

/** Ustawienia gracza (lokalne). */
public final class Settings {
    static final String[] MODELS = {"base-q5_1", "small-q5_1", "large-v3-turbo-q5_0"};
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("rymcraft-client.json");

    public String mic = "";
    /** Język napisów moda. */
    public String ui;
    public String model = "small-q5_1";
    /** Czy model był już dobrany do tego komputera. */
    public boolean modelPicked;
    public float beatVolume = 0.6f;
    /** Ciemny wariant wyglądu. */
    public boolean dark;
    /** Zapisuj nagrania i teksty bitew w rymcraft-nawijki. */
    public boolean saveTakes = true;
    /** Głos w grze: 0 wyłączony, 1 tylko nawijki w bitwach, 2 także rozmowy z bliska. */
    public int voice = 1;
    public float voiceVolume = 1;
    /** Mówienie z przytrzymanym klawiszem zamiast samego głosu. */
    public boolean pushToTalk;
    /** Od jakiej głośności mikrofon łapie rozmowę, w promilach. */
    public int gate = 25;
    /** Okna, zakładki i wyniki wjeżdżają płynnie. */
    public boolean anim = true;
    /** Ile sekund podsumowanie zostaje na ekranie po ogłoszeniu wyniku. */
    public int resultSeconds = 5;
    /** Pokazuj bitwy, w których nie bierzesz udziału: panel, czat i dźwięk. */
    public boolean others = true;
    /** Ranking na ekranie. */
    public boolean board = true;
    /** Tryb nagrywania: 0 wyłączony, 1 poziomo 16:9, 2 pionowo 9:16. */
    public int film;
    /** Serwery, na których gracz widział już informację o nagrywaniu. */
    public java.util.Set<String> notices = new java.util.TreeSet<>();
    /** Udostępniaj swoje nawijki innym, gdy serwer pozwala o tym decydować. */
    public boolean shareTakes = true;

    static Settings load() {
        Settings s = null;
        try {
            if (Files.exists(FILE)) s = new GsonBuilder().create().fromJson(Files.readString(FILE), Settings.class);
        } catch (Exception e) { System.err.println("[rymcraft] ustawienia: " + e); }
        if (s == null) s = new Settings();
        if (s.mic == null) s.mic = "";
        if (!"en".equals(s.ui)) s.ui = "pl";
        if (s.notices == null) s.notices = new java.util.TreeSet<>();
        s.resultSeconds = Math.clamp(s.resultSeconds, 2, 20);
        s.film = 0; // tryb nagrywania włącza się na jedną sesję
        if (!java.util.List.of(MODELS).contains(s.model)) s.model = "small-q5_1";
        if (!s.modelPicked && s.model.equals("small-q5_1") && Runtime.getRuntime().availableProcessors() >= 12) s.model = MODELS[2]; // mocny procesor udźwignie dokładny
        s.modelPicked = true;
        return s;
    }

    void save() {
        try { Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(this)); }
        catch (IOException e) { System.err.println("[rymcraft] ustawienia: " + e); }
    }
}
