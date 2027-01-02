package rymcraft;

import com.google.gson.Gson;
import java.nio.file.*;
import java.util.*;
import net.minecraft.server.level.ServerPlayer;

/** Zegar wyścigu do smoka: wspólny dla serwera, liczony w tickach, więc pauza w singlu go zatrzymuje. */
final class Speedrun {
    static class Split { String name = "", who = ""; long at = -1; Split() {} Split(String n) { name = n; } }
    private static class State { boolean on, running; long ticks; List<Split> splits = new ArrayList<>(List.of(new Split("Dąb"), new Split("Żelazo"), new Split("Diament"), new Split("Nether"), new Split("End"), new Split("Smok"))); }

    private final Game g;
    private final Path file;
    private State s = new State();

    Speedrun(Game g, Path f) {
        this.g = g;
        file = f;
        try { if (Files.exists(f)) { State x = new Gson().fromJson(Files.readString(f), State.class); if (x != null && x.splits != null) s = x; } }
        catch (Exception e) { RhymeMod.LOG.error("Speedrun", e); }
    }
    void save() { Game.write(file, s); }

    /** Split o nazwie bloku, wymiaru albo bossa zalicza się sam, reszta klawiszem. */
    private static String trigger(String n) {
        String k = n.strip().toLowerCase();
        for (BlockTypes.Type t : BlockTypes.ALL.values()) if (!t.gate() && (t.pl().equalsIgnoreCase(k) || t.en().equalsIgnoreCase(k))) return "unlock:" + t.id();
        return switch (k) { case "nether" -> "dim:nether"; case "end", "kres", "the end" -> "dim:end"; case "smok", "dragon", "smok endu" -> "boss:ender_dragon"; case "wither" -> "boss:wither"; case "warden" -> "boss:warden"; default -> ""; };
    }

    void tick() {
        if (!s.running) return;
        s.ticks++;
        if (s.ticks % 100 == 0) g.online().forEach(this::send);
    }

    void event(String key, String who) {
        if (!s.running) return;
        for (Split x : s.splits) if (x.at < 0 && trigger(x.name).equals(key)) { mark(x, who); return; }
    }

    private void mark(Split x, String who) {
        x.at = s.ticks;
        x.who = who;
        g.tellAll("Split " + x.name + ": " + time(x.at) + " (" + who + ")", "Split " + x.name + ": " + time(x.at) + " (" + who + ")");
        if (s.splits.stream().allMatch(y -> y.at >= 0)) { s.running = false; g.tellAll("KONIEC WYŚCIGU: " + time(s.ticks) + "!", "RUN FINISHED: " + time(s.ticks) + "!"); }
        g.online().forEach(this::send);
    }

    static String time(long t) { long m = t / 1200; return (m >= 60 ? m / 60 + ":" + String.format("%02d", m % 60) : m) + ":" + String.format("%02d.%02d", t / 20 % 60, t % 20 * 5); }

    void command(ServerPlayer p, String op, String name) {
        if (!op.equals("split") && !g.canEdit(p)) { g.tell(p, "Zegarem steruje host albo admin moda.", "Only the host or a mod admin controls the timer."); return; }
        String n = name.strip().substring(0, Math.min(24, name.strip().length()));
        switch (op) {
            case "start" -> { s.on = true; s.running = true; }
            case "stop" -> s.running = false;
            case "reset" -> { s.running = false; s.ticks = 0; for (Split x : s.splits) { x.at = -1; x.who = ""; } }
            case "hide" -> { s.on = false; s.running = false; }
            case "split" -> { if (s.running) s.splits.stream().filter(x -> x.at < 0 && trigger(x.name).isEmpty()).findFirst().ifPresent(x -> mark(x, Game.name(p))); }
            case "add" -> { if (!n.isEmpty() && s.splits.size() < 12) s.splits.add(new Split(n)); }
            case "remove" -> s.splits.removeIf(x -> x.name.equals(name));
            default -> {}
        }
        g.online().forEach(this::send);
        g.save();
    }

    void send(ServerPlayer p) { g.send(p, Msg.of("run", "on", s.on, "running", s.running, "ticks", s.ticks, "splits", s.splits)); }
}
