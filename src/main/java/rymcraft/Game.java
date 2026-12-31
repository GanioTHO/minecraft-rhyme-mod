package rymcraft;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import rymcraft.core.*;

/** Cała logika po stronie serwera: kto ma jaki blok, bitwy, cooldowny. Wszystko na wątku serwera poza oceną. */
public final class Game {
    static final int BARS = 4, PREP = 10 * 20, TAKE_TIMEOUT = 150 * 20;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    static class PlayerData {
        Set<String> unlocked = new TreeSet<>();
        Map<String, Long> lostAt = new TreeMap<>();   // czas świata przegranej; cooldown liczony z bieżących zasad
        Map<String, Integer> fails = new TreeMap<>(); // nieudane próby solo, każda obniża próg o 10%
        Set<String> contested = new TreeSet<>();      // typy już raz kontestowane: potem tylko solo
    }

    private static class Battle {
        BlockTypes.Type type;
        final List<ServerPlayer> rappers = new ArrayList<>();
        final List<CompletableFuture<Judge.Score>> scores = new ArrayList<>();
        boolean open, performing;
        int timer, turn;
        boolean has(ServerPlayer p) { return rappers.stream().anyMatch(r -> r.getUUID().equals(p.getUUID())); } // po śmierci gracz to nowy obiekt
    }

    private final MinecraftServer server;
    private final Path rulesFile = FabricLoader.getInstance().getConfigDir().resolve("rymcraft-rules.json"), dataFile;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private final Map<UUID, String> ready = new HashMap<>(); // gracze z gotowym rozpoznawaniem głosu -> język
    private Rules rules = new Rules();
    private Battle battle;

    Game(MinecraftServer s) {
        server = s;
        dataFile = s.getWorldPath(LevelResource.ROOT).resolve("rymcraft.json");
        try {
            if (Files.exists(rulesFile)) rules = GSON.fromJson(Files.readString(rulesFile), Rules.class);
            if (Files.exists(dataFile)) {
                Map<UUID, PlayerData> m = GSON.fromJson(Files.readString(dataFile), new TypeToken<Map<UUID, PlayerData>>() {}.getType());
                if (m != null) players.putAll(m);
            }
        } catch (IOException | JsonParseException e) { RhymeMod.LOG.error("Nie udało się wczytać danych", e); }
        if (rules == null) rules = new Rules();
        rules.clamp();
        write(rulesFile, rules);
    }

    void save() { write(dataFile, players); }

    private static void write(Path f, Object o) {
        try {
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(o));
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { RhymeMod.LOG.error("Nie udało się zapisać {}", f, e); }
    }

    // ---- pomocnicze ----

    private PlayerData data(ServerPlayer p) { return players.computeIfAbsent(p.getUUID(), k -> new PlayerData()); }
    private String lang(ServerPlayer p) { return ready.getOrDefault(p.getUUID(), "pl"); }
    private String tr(ServerPlayer p, String pl, String en) { return lang(p).equals("en") ? en : pl; }
    private static String name(ServerPlayer p) { return p.getGameProfile().name(); }
    private void tell(ServerPlayer p, String pl, String en) { p.sendSystemMessage(Component.literal("♪ " + tr(p, pl, en)).withStyle(ChatFormatting.GOLD)); }
    private void tellAll(String pl, String en) { for (ServerPlayer p : server.getPlayerList().getPlayers()) tell(p, pl, en); }
    private void send(ServerPlayer p, Msg m) { if (ServerPlayNetworking.canSend(p, Msg.TYPE)) ServerPlayNetworking.send(p, m); }
    private void sendAll(Msg m) { for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, m); }
    private long now() { return server.overworld().getGameTime(); }

    private int cooldownLeft(ServerPlayer p, BlockTypes.Type t) {
        Long at = data(p).lostAt.get(t.id());
        return at == null ? 0 : (int) Math.max(0, (at + rules.cooldown[t.tier()] * 20L - now() + 19) / 20);
    }

    private int threshold(ServerPlayer p, BlockTypes.Type t) {
        return (int) Math.round(rules.threshold[t.tier()] * Math.pow(0.9, data(p).fails.getOrDefault(t.id(), 0)));
    }

    private boolean canEdit(ServerPlayer p) {
        return server.isSingleplayerOwner(p.nameAndId()) || p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    void sync(ServerPlayer p) { send(p, Msg.of("state", "unlocked", data(p).unlocked, "rules", rules, "edit", canEdit(p))); }

    // ---- blokada bloków ----

    boolean mayBreak(ServerPlayer p, BlockState s, boolean hint) {
        BlockTypes.Type t = BlockTypes.of(s);
        if (t == null || p.isCreative() || data(p).unlocked.contains(t.id())) return true;
        if (hint) {
            int cd = cooldownLeft(p, t);
            p.sendOverlayMessage(Component.literal(cd > 0
                ? tr(p, t.pl() + ": cooldown " + cd + " s", t.en() + ": cooldown " + cd + " s")
                : tr(p, t.pl() + " jest zablokowany. Nawijaj: [R] albo /rymuj (próg " + threshold(p, t) + ")",
                    t.en() + " is locked. Rap: [R] or /rap (need " + threshold(p, t) + ")")).withStyle(ChatFormatting.RED));
        }
        return false;
    }

    // ---- bitwa ----

    /** Zwraca powód, dla którego gracz nie może teraz nawijać, albo null. */
    private String[] refuse(ServerPlayer p, BlockTypes.Type t) {
        if (data(p).unlocked.contains(t.id())) return new String[]{t.pl() + ": już to masz odblokowane.", t.en() + " is already unlocked."};
        int cd = cooldownLeft(p, t);
        if (cd > 0) return new String[]{t.pl() + ": cooldown jeszcze " + cd + " s.", t.en() + ": cooldown, " + cd + " s left."};
        if (!ready.containsKey(p.getUUID())) return new String[]{"Rozpoznawanie głosu jeszcze się ładuje, zaczekaj chwilę.", "Speech recognition is still loading, wait a moment."};
        return null;
    }

    void start(ServerPlayer p, String id) {
        if (battle != null) {
            if (battle.open && !battle.has(p)) contest(p);
            else tell(p, "Trwa już bitwa, poczekaj na swoją kolej.", "A battle is already running, wait for your turn.");
            return;
        }
        BlockTypes.Type t = id == null ? null : BlockTypes.ALL.get(id);
        if (id == null && p.pick(6, 1, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) t = BlockTypes.of(p.level().getBlockState(h.getBlockPos()));
        if (t == null) { tell(p, "Spójrz na zablokowany blok albo wpisz np. /rymuj oak", "Look at a locked block or type e.g. /rap oak"); return; }
        String[] no = refuse(p, t);
        if (no != null) { tell(p, no[0], no[1]); return; }
        Battle b = battle = new Battle();
        b.type = t;
        b.rappers.add(p);
        BlockTypes.Type ft = t;
        List<ServerPlayer> rivals = data(p).contested.contains(t.id()) ? List.of()
            : server.getPlayerList().getPlayers().stream().filter(o -> o != p && refuse(o, ft) == null).toList();
        b.open = !rivals.isEmpty();
        b.timer = b.open ? Math.max(PREP, rules.contestSeconds * 20) : PREP;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            MutableComponent m = Component.literal("♪ " + tr(o, name(p) + " walczy o: " + t.pl() + " (próg solo " + threshold(p, t) + ") ",
                name(p) + " raps for: " + t.en() + " (solo needs " + threshold(p, t) + ") ")).withStyle(ChatFormatting.GOLD);
            if (rivals.contains(o)) m.append(Component.literal(tr(o, "[KONTESTUJ]", "[CONTEST]")).withStyle(s -> s.withColor(ChatFormatting.RED).withBold(true)
                .withClickEvent(new ClickEvent.RunCommand("/kontestuj"))));
            o.sendSystemMessage(m);
        }
        prepMsg();
    }

    private void prepMsg() {
        Battle b = battle;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o, Msg.of("prep", "block", b.type.name(lang(o)), "item", b.type.icon(), "uuids", b.rappers.stream().map(r -> r.getUUID().toString()).toList(), "names", b.rappers.stream().map(Game::name).toList(),
            "seconds", b.timer / 20, "contest", b.open && !b.has(o) && refuse(o, b.type) == null));
    }

    void contest(ServerPlayer p) {
        Battle b = battle;
        if (b == null || !b.open || b.has(p)) { tell(p, "Nie ma teraz bitwy do skontestowania.", "There is no battle to contest right now."); return; }
        String[] no = refuse(p, b.type);
        if (no != null) { tell(p, no[0], no[1]); return; }
        b.open = false;
        b.rappers.add(p);
        b.timer = PREP;
        for (ServerPlayer r : b.rappers) data(r).contested.add(b.type.id());
        tellAll(name(p) + " kontestuje! Lepsza zwrotka bierze: " + b.type.pl(), name(p) + " contests! The better verse takes: " + b.type.en());
        prepMsg();
    }

    void tick() {
        Battle b = battle;
        if (b == null) return;
        if (b.turn == b.rappers.size() && !b.performing) { // wszyscy nawinęli, czekamy na oceny
            if (b.scores.stream().allMatch(CompletableFuture::isDone)) finish(b);
            return;
        }
        if (--b.timer > 0) return;
        if (b.performing) { // brak odpowiedzi od klienta
            tellAll(name(b.rappers.get(b.turn)) + ": brak nagrania.", name(b.rappers.get(b.turn)) + ": no recording received.");
            accept(b, new Judge.Take("", "pl", new double[0], rules.bpm, BARS));
        } else perform(b);
    }

    private int takeBpm;

    private void perform(Battle b) {
        b.open = false;
        b.performing = true;
        b.timer = TAKE_TIMEOUT;
        takeBpm = rules.bpm;
        ServerPlayer r = b.rappers.get(b.turn);
        for (ServerPlayer o : server.getPlayerList().getPlayers())
            send(o, Msg.of("perform", "who", r.getUUID().toString(), "name", name(r), "slot", b.turn, "block", b.type.name(lang(o)), "item", b.type.icon(), "bpm", takeBpm, "bars", BARS));
    }

    private void accept(Battle b, Judge.Take take) {
        BlockTypes.Type t = b.type;
        String url = rules.ollamaUrl, model = rules.ollamaModel;
        b.scores.add(CompletableFuture.supplyAsync(() -> LocalAi.refine(Judge.judge(take, t.topic()), t.en() + " (" + t.pl() + ")", take.lang(), url, model),
            r -> Thread.ofVirtual().start(r)).exceptionally(e -> {
                RhymeMod.LOG.error("Błąd oceny", e);
                return new Judge.Score(0, 0, 0, 0, -1, "Błąd oceny / scoring error", List.of(), new int[0]);
            }));
        b.performing = false;
        b.turn++;
        b.timer = 40;
        sendAll(Msg.of("judging"));
    }

    private void finish(Battle b) {
        battle = null;
        List<Judge.Score> s = new ArrayList<>(b.scores.stream().map(CompletableFuture::join).toList());
        // Punchline liczy się tylko, gdy model ocenił obie zwrotki, inaczej skale byłyby nierówne
        if (s.size() == 2 && s.stream().anyMatch(x -> x.total() > 0 && x.punch() < 0)) s.replaceAll(Judge::withoutPunch);
        ServerPlayer winner = null;
        BlockTypes.Type t = b.type;
        int need = 0;
        if (b.rappers.size() == 1) {
            ServerPlayer p = b.rappers.getFirst();
            need = threshold(p, t);
            if (s.getFirst().total() >= need && s.getFirst().total() > 0) winner = p;
            else {
                data(p).fails.merge(t.id(), 1, Integer::sum);
                tellAll(name(p) + " nie przebił progu " + need + ". Następny próg: " + threshold(p, t), name(p) + " missed the target of " + need + ". Next target: " + threshold(p, t));
            }
        } else {
            int c = Integer.compare(s.get(0).total(), s.get(1).total());
            if (c == 0) c = Integer.compare(s.get(0).rhymes() * 100 + s.get(0).flow(), s.get(1).rhymes() * 100 + s.get(1).flow());
            if (c == 0) tellAll("Remis! Nikt nie bierze bloku, próbujcie dalej solo.", "Tie! Nobody takes the block, keep trying solo.");
            else {
                winner = b.rappers.get(c > 0 ? 0 : 1);
                data(b.rappers.get(c > 0 ? 1 : 0)).lostAt.put(t.id(), now());
            }
        }
        if (winner != null) {
            data(winner).unlocked.add(t.id());
            data(winner).lostAt.remove(t.id());
            tellAll(name(winner) + " odblokowuje: " + t.pl() + "!", name(winner) + " unlocks: " + t.en() + "!");
        }
        List<JsonObject> rows = new ArrayList<>();
        for (int i = 0; i < s.size(); i++) {
            JsonObject o = Msg.GSON.toJsonTree(s.get(i)).getAsJsonObject();
            o.addProperty("name", name(b.rappers.get(i)));
            o.addProperty("uuid", b.rappers.get(i).getUUID().toString());
            o.addProperty("won", b.rappers.get(i) == winner);
            rows.add(o);
        }
        for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o, Msg.of("result", "block", t.name(lang(o)), "item", t.icon(), "need", need, "rows", rows));
        for (ServerPlayer p : b.rappers) sync(p);
        save();
    }

    void left(ServerPlayer p) {
        ready.remove(p.getUUID());
        Battle b = battle;
        if (b == null || !b.has(p)) return;
        battle = null; // wyjście w trakcie przerywa bitwę bez kary i bez zużycia kontestowania
        if (b.rappers.size() == 2) for (ServerPlayer r : b.rappers) data(r).contested.remove(b.type.id());
        sendAll(Msg.of("clear"));
        tellAll(name(p) + " wyszedł, bitwa przerwana.", name(p) + " left, battle cancelled.");
    }

    // ---- pakiety od klienta ----

    void receive(ServerPlayer p, Msg m) {
        try {
            JsonObject o = m.data();
            switch (o.get("t").getAsString()) {
                case "ready" -> ready.put(p.getUUID(), o.get("lang").getAsString().equals("en") ? "en" : "pl");
                case "notready" -> ready.remove(p.getUUID());
                case "rap" -> start(p, null);
                case "take" -> {
                    Battle b = battle;
                    if (b == null || !b.performing || !b.rappers.get(b.turn).getUUID().equals(p.getUUID())) return;
                    String text = o.get("text").getAsString();
                    double[] on = Msg.GSON.fromJson(o.get("onsets"), double[].class);
                    if (on.length > 400) on = Arrays.copyOf(on, 400);
                    accept(b, new Judge.Take(text.substring(0, Math.min(1500, text.length())), lang(p), on, takeBpm, BARS));
                }
                case "rules" -> {
                    if (!canEdit(p)) return;
                    Rules n = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                    n.ollamaUrl = rules.ollamaUrl; // adres tylko z pliku na serwerze
                    n.ollamaModel = rules.ollamaModel;
                    n.clamp();
                    rules = n;
                    write(rulesFile, rules);
                    for (ServerPlayer x : server.getPlayerList().getPlayers()) sync(x);
                }
                default -> {}
            }
        } catch (RuntimeException e) { RhymeMod.LOG.warn("Zły pakiet od {}: {}", name(p), e.toString()); }
    }
}
