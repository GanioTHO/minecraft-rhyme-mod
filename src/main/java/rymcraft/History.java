package rymcraft;

import com.google.gson.*;
import java.io.IOException;
import java.nio.*;
import java.nio.file.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;

/**
 * Wszystkie bitwy świata w folderze rymcraft-bitwy: po jednym podfolderze z wynik.json i nagraniami, do tego lista.jsonl ze skrótami.
 * Gracz widzi bitwy od swojego pierwszego wejścia na serwer, także te, na których go nie było. Dźwięk leci dopiero przy odsłuchu.
 * Opinie i porównania trafiają do opinie.jsonl i porownania.jsonl w tym samym miejscu.
 */
public final class History {
    private static final int PAGE = 7, HEAD = 58;

    /** Skrót bitwy na liście. */
    static class Entry {
        int no, result;
        long at;
        String dir = "", pl = "", en = "", item = "", mode = "";
        List<String> who = new ArrayList<>(), names = new ArrayList<>();
        List<Integer> totals = new ArrayList<>();
        List<Integer> takes = new ArrayList<>(); // numery czwórek, które da się porównywać
    }

    private final Game g;
    public final Path dir;
    private final List<Entry> list = new ArrayList<>(); // od najstarszej
    /** Zapis i odczyt plików poza wątkiem gry, po kolei. */
    private final ExecutorService io = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "rymcraft-bitwy"); t.setDaemon(true); return t; });

    History(Game g, Path dir) {
        this.g = g;
        this.dir = dir;
        Path f = dir.resolve("lista.jsonl");
        if (Files.exists(f)) try {
            Map<Integer, Entry> m = new LinkedHashMap<>();
            for (String l : Files.readAllLines(f)) if (!l.isBlank()) try { Entry e = Msg.GSON.fromJson(l, Entry.class); m.put(e.no, e); } catch (JsonParseException e) { RhymeMod.LOG.warn("Zły wpis w historii: {}", l); }
            list.addAll(m.values()); // poprawiona bitwa jest dopisana drugi raz, liczy się ostatni wpis
        } catch (IOException e) { RhymeMod.LOG.error("Nie udało się wczytać historii", e); }
    }

    void close() { io.shutdown(); try { io.awaitTermination(10, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); } }

    private void run(String what, IoRun r) { if (!io.isShutdown()) io.execute(() -> { try { r.run(); } catch (IOException | RuntimeException e) { RhymeMod.LOG.error("{}", what, e); } }); }
    private interface IoRun { void run() throws IOException; }
    private static void line(Path f, Object o) throws IOException {
        Files.createDirectories(f.getParent());
        Files.writeString(f, Msg.GSON.toJson(o) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
    private static String safe(String s) { return java.text.Normalizer.normalize(s.replace('ł', 'l').replace('Ł', 'L'), java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replaceAll("[^A-Za-z0-9 _-]", "_"); }
    private Entry find(int no) { for (Entry e : list.reversed()) if (e.no == no) return e; return null; }

    /** Zapisuje bitwę albo jej poprawiony wynik. Teksty tych, którzy nie udostępniają nawijek, nie trafiają na dysk. */
    void put(Outcome o) {
        Entry old = find(o.no), e = old == null ? new Entry() : old;
        e.no = o.no;
        e.result = o.result;
        e.mode = o.mode.name();
        e.pl = o.type.pl();
        e.en = o.type.en();
        e.item = o.type.icon();
        e.who = o.who.stream().map(UUID::toString).toList();
        e.names = List.copyOf(o.names);
        e.totals = o.rows.stream().map(r -> r.get("total").getAsInt()).toList();
        e.takes = new ArrayList<>();
        JsonArray rows = new JsonArray();
        for (JsonObject x : o.rows) {
            JsonObject r = x.deepCopy();
            boolean hidden = r.get("hidden").getAsBoolean();
            for (JsonElement t : r.getAsJsonArray("takes")) if (hidden) { for (String k : List.of("text", "lines", "marks", "words", "onsets", "comment")) t.getAsJsonObject().remove(k); }
                else if (t.getAsJsonObject().get("total").getAsInt() > 0 && !t.getAsJsonObject().get("text").getAsString().isEmpty()) e.takes.add(t.getAsJsonObject().get("turn").getAsInt());
            rows.add(r);
        }
        if (old == null) {
            e.at = System.currentTimeMillis();
            e.dir = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH-mm-ss ")) + safe(e.pl) + " " + safe(String.join(" vs ", e.names.subList(0, Math.min(4, e.names.size()))));
            list.add(e);
        }
        JsonObject j = Msg.of("result", "no", o.no, "at", e.at, "mode", e.mode, "beat", o.beat, "bpm", o.bpm, "seed", o.seed, "bars", Game.BARS, "pl", e.pl, "en", e.en, "item", e.item, "need", o.need, "foe", o.foe,
            "result", o.result, "rows", rows, "strict", g.rules.strict, "lang", o.takes.isEmpty() ? g.lang() : o.takes.getFirst().lang(), "changed", o.changed, "ver", 1).data();
        JsonObject copy = JsonParser.parseString(Msg.GSON.toJson(e)).getAsJsonObject();
        Path d = dir.resolve(e.dir);
        run("Zapis bitwy", () -> {
            Files.createDirectories(d);
            Files.writeString(d.resolve("wynik.json"), new GsonBuilder().setPrettyPrinting().create().toJson(j));
            line(dir.resolve("lista.jsonl"), copy);
        });
    }

    /** Nagranie czwórki jako zwykły WAV (µ-law 16 kHz), który otworzy każdy odtwarzacz. */
    void clip(int no, int turn, byte[] u) {
        Entry e = find(no);
        if (e == null) return;
        ByteBuffer b = ByteBuffer.allocate(HEAD + u.length).order(ByteOrder.LITTLE_ENDIAN);
        b.put("RIFF".getBytes()).putInt(HEAD - 8 + u.length).put("WAVEfmt ".getBytes()).putInt(18).putShort((short) 7).putShort((short) 1).putInt(16000).putInt(16000).putShort((short) 1).putShort((short) 8).putShort((short) 0)
            .put("fact".getBytes()).putInt(4).putInt(u.length).put("data".getBytes()).putInt(u.length).put(u);
        Path f = dir.resolve(e.dir).resolve(turn + ".wav");
        run("Zapis nagrania", () -> { Files.createDirectories(f.getParent()); Files.write(f, b.array()); });
    }

    // ---- podgląd ----

    private boolean may(ServerPlayer p, Entry e) { return e != null && e.at >= g.data(p).joined; }

    /** Strona listy, od najnowszych. who = UUID gracza albo pusty. */
    void page(ServerPlayer p, String who, int page) {
        List<Entry> l = list.reversed().stream().filter(e -> may(p, e) && (who.isEmpty() || e.who.contains(who))).toList();
        Map<String, String> people = new TreeMap<>();
        for (Entry e : list) if (may(p, e)) for (int i = 0; i < e.who.size(); i++) people.put(e.who.get(i), e.names.get(i));
        int pages = Math.max(1, (l.size() + PAGE - 1) / PAGE), n = Math.clamp(page, 0, pages - 1);
        g.send(p, Msg.of("history", "who", who, "page", n, "pages", pages, "rows", l.stream().skip((long) n * PAGE).limit(PAGE).map(e -> Map.of("no", e.no, "at", e.at, "item", e.item, "block", g.tr(p, e.pl, e.en), "names", e.names, "totals", e.totals, "result", e.result)).toList(),
            "players", people.entrySet().stream().map(e -> Map.of("uuid", e.getKey(), "name", e.getValue())).toList()));
    }

    private JsonObject read(Entry e) throws IOException { return JsonParser.parseString(Files.readString(dir.resolve(e.dir).resolve("wynik.json"))).getAsJsonObject(); }
    private boolean hidden(ServerPlayer p, JsonObject row) { UUID u = UUID.fromString(row.get("uuid").getAsString()); return row.get("hidden").getAsBoolean() || !g.shared(u) && !u.equals(p.getUUID()); }

    /** Cała bitwa z historii. */
    void open(ServerPlayer p, int no) {
        Entry e = find(no);
        if (!may(p, e)) return;
        run("Odczyt bitwy", () -> {
            JsonObject j = read(e);
            g.server.execute(() -> {
                for (JsonElement r : j.getAsJsonArray("rows")) {
                    JsonObject x = r.getAsJsonObject();
                    x.addProperty("hidden", hidden(p, x));
                    if (x.get("hidden").getAsBoolean()) for (JsonElement t : x.getAsJsonArray("takes")) t.getAsJsonObject().remove("lines");
                }
                j.addProperty("t", "old");
                j.addProperty("block", g.tr(p, e.pl, e.en));
                g.send(p, new Msg(j.toString()));
            });
        });
    }

    /** Nagranie do odsłuchu. */
    void listen(ServerPlayer p, int no, int turn) {
        Entry e = find(no);
        if (!may(p, e) || turn < 0 || turn > 99) return;
        run("Odczyt nagrania", () -> {
            Path f = dir.resolve(e.dir).resolve(turn + ".wav");
            byte[] b = Files.exists(f) ? Files.readAllBytes(f) : new byte[0];
            JsonObject j = b.length <= HEAD ? null : read(e);
            g.server.execute(() -> {
                boolean no2 = j == null;
                if (j != null) for (JsonElement r : j.getAsJsonArray("rows")) for (JsonElement t : r.getAsJsonObject().getAsJsonArray("takes"))
                    if (t.getAsJsonObject().get("turn").getAsInt() == turn && hidden(p, r.getAsJsonObject())) no2 = true;
                if (no2) { g.tell(p, "Nie ma nagrania tej czwórki.", "There is no recording of this verse."); return; }
                if (ServerPlayNetworking.canSend(p, Clip.TYPE)) ServerPlayNetworking.send(p, new Clip(no, turn, Arrays.copyOfRange(b, HEAD, b.length)));
            });
        });
    }

    // ---- opinie i porównania, do strojenia oceny ----

    void feedback(ServerPlayer p, int no, String text) {
        Entry e = find(no);
        String t = text.strip();
        if (!may(p, e) || t.isEmpty()) return;
        String s = t.substring(0, Math.min(500, t.length())), who = Game.name(p);
        run("Zapis opinii", () -> line(dir.resolve("opinie.jsonl"), Map.of("at", Instant.now().toString(), "player", who, "text", s, "battle", e.dir, "result", read(e))));
        g.tell(p, "Dzięki, opinia zapisana obok bitwy.", "Thanks, your feedback is saved next to the battle.");
    }

    /** Dwie losowe czwórki do porównania. Punkty zna tylko serwer, żeby nie podpowiadały. */
    void pair(ServerPlayer p) {
        record Take(Entry e, int turn) {}
        List<Take> all = new ArrayList<>();
        for (Entry e : list) if (may(p, e)) for (int t : e.takes) all.add(new Take(e, t));
        if (all.size() < 2) { g.tell(p, "Za mało nagranych czwórek do porównania, potrzebne są dwie.", "Not enough recorded verses yet, two are needed."); return; }
        Collections.shuffle(all);
        run("Porównanie", () -> {
            List<JsonObject> two = new ArrayList<>();
            for (Take t : all) {
                JsonObject j = read(t.e);
                for (JsonElement r : j.getAsJsonArray("rows")) for (JsonElement k : r.getAsJsonObject().getAsJsonArray("takes")) {
                    JsonObject x = k.getAsJsonObject();
                    if (x.get("turn").getAsInt() != t.turn || hidden(p, r.getAsJsonObject()) || !x.has("lines")) continue;
                    two.add(Msg.of("", "no", t.e.no, "turn", t.turn, "name", r.getAsJsonObject().get("name"), "item", t.e.item, "pl", t.e.pl, "en", t.e.en, "lines", x.get("lines"), "marks", x.get("marks"), "beat", j.get("beat"), "bpm", j.get("bpm"), "seed", j.get("seed"), "bars", j.get("bars")).data());
                }
                if (two.size() == 2) break;
            }
            if (two.size() == 2) g.server.execute(() -> g.send(p, Msg.of("pair", "a", two.get(0), "b", two.get(1))));
        });
    }

    /** pick: 0 = lepsza A, 1 = lepsza B, 2 = równo. Odsyła, co myślał mod. */
    void compare(ServerPlayer p, int noA, int turnA, int noB, int turnB, int pick) {
        Entry a = find(noA), b = find(noB);
        if (!may(p, a) || !may(p, b)) return;
        String who = Game.name(p);
        run("Zapis porównania", () -> {
            JsonObject x = take(read(a), turnA), y = take(read(b), turnB);
            if (x == null || y == null) return;
            line(dir.resolve("porownania.jsonl"), Map.of("at", Instant.now().toString(), "player", who, "pick", pick == 0 ? "A" : pick == 1 ? "B" : "=", "battleA", a.dir, "a", x, "battleB", b.dir, "b", y));
            g.server.execute(() -> g.send(p, Msg.of("compared", "a", x.get("total"), "b", y.get("total"))));
        });
    }
    private static JsonObject take(JsonObject j, int turn) {
        for (JsonElement r : j.getAsJsonArray("rows")) for (JsonElement t : r.getAsJsonObject().getAsJsonArray("takes")) if (t.getAsJsonObject().get("turn").getAsInt() == turn) {
            JsonObject x = t.getAsJsonObject();
            for (String k : List.of("rhymes", "flow")) if (!x.has(k)) x.add(k, r.getAsJsonObject().get(k));
            x.add("bpm", j.get("bpm"));
            return x;
        }
        return null;
    }
}
