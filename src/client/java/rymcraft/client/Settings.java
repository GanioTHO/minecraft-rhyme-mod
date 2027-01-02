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
    /** Język rapu (rozpoznawanie i ocena). */
    public String lang = "pl";
    /** Język napisów moda. */
    public String ui;
    public String model = "small-q5_1";
    public float beatVolume = 0.6f;
    /** Ciemny wariant wyglądu. */
    public boolean dark;
    /** Zapisuj nagrania i teksty bitew w rymcraft-nawijki. */
    public boolean saveTakes = true;
    /** Wysyłaj swoje nagranie innym graczom z serwera, żeby mogli je odsłuchać. */
    public boolean shareTakes = true;

    static Settings load() {
        Settings s = null;
        try {
            if (Files.exists(FILE)) s = new GsonBuilder().create().fromJson(Files.readString(FILE), Settings.class);
        } catch (Exception e) { System.err.println("[rymcraft] ustawienia: " + e); }
        if (s == null) s = new Settings();
        if (s.mic == null) s.mic = "";
        if (!"en".equals(s.lang)) s.lang = "pl";
        if (!"en".equals(s.ui) && !"pl".equals(s.ui)) s.ui = s.lang;
        if (!java.util.List.of(MODELS).contains(s.model)) s.model = "small-q5_1";
        return s;
    }

    void save() {
        try { Files.writeString(FILE, new GsonBuilder().setPrettyPrinting().create().toJson(this)); }
        catch (IOException e) { System.err.println("[rymcraft] ustawienia: " + e); }
    }
}
