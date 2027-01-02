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
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.*;
import rymcraft.core.*;

/** Cała logika po stronie serwera: kto ma jaki blok, bitwy, cooldowny. Wszystko na wątku serwera poza oceną. */
public final class Game {
    static final int BARS = 4, VS = 75, GAP = 25, TAKE_TIMEOUT = 120 * 20, ASK = 30 * 20, MISSED_RHYME = 20;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Wers, na który ktoś zagłosował. */
    static class Line { String text = "", who = "", name = "", block = ""; Set<String> votes = new TreeSet<>(); }
    private record Later(long at, Runnable run) {}
    private record Ask(UUID from, UUID to, BlockTypes.Type type) {}

    private final MinecraftServer server;
    private final Path rulesFile = FabricLoader.getInstance().getConfigDir().resolve("rymcraft-rules.json"), dataFile, linesFile;
    private final Map<UUID, PlayerData> players = new HashMap<>();
    private final List<Line> lines = new ArrayList<>();
    private final Map<UUID, String> ready = new HashMap<>(); // gracze z gotowym rozpoznawaniem głosu -> język rapu
    private final Map<UUID, String> ui = new HashMap<>();    // język napisów
    private final List<Later> later = new ArrayList<>();
    private final List<Battle> battles = new ArrayList<>();  // na razie najwyżej jedna naraz, kod nie zakłada, że tak zostanie
    private Rules rules = new Rules();
    private Outcome last;
    private Ask ask;
    private int askTimer, counter = (int) (System.currentTimeMillis() / 1000 % 1_000_000);

    Game(MinecraftServer s) {
        server = s;
        dataFile = s.getWorldPath(LevelResource.ROOT).resolve("rymcraft.json");
        linesFile = dataFile.resolveSibling("rymcraft-wersy.json");
        try {
            if (Files.exists(rulesFile)) rules = GSON.fromJson(Files.readString(rulesFile), Rules.class);
            if (Files.exists(dataFile)) {
                Map<UUID, PlayerData> m = GSON.fromJson(Files.readString(dataFile), new TypeToken<Map<UUID, PlayerData>>() {}.getType());
                if (m != null) players.putAll(m);
                players.values().forEach(PlayerData::migrate);
            }
            if (Files.exists(linesFile)) {
                List<Line> l = GSON.fromJson(Files.readString(linesFile), new TypeToken<List<Line>>() {}.getType());
                if (l != null) lines.addAll(l);
            }
        } catch (IOException | JsonParseException e) { RhymeMod.LOG.error("Nie udało się wczytać danych", e); }
        if (rules == null) rules = new Rules();
        rules.clamp();
        write(rulesFile, rules);
    }

    void save() { write(dataFile, players); write(linesFile, lines); }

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
    private String ui(ServerPlayer p) { return ui.getOrDefault(p.getUUID(), "pl"); }
    private String tr(ServerPlayer p, String pl, String en) { return ui(p).equals("en") ? en : pl; }
    private static String name(ServerPlayer p) { return p.getGameProfile().name(); }
    private void tell(ServerPlayer p, String pl, String en) { p.sendSystemMessage(Component.literal("♪ " + tr(p, pl, en)).withStyle(ChatFormatting.GOLD)); }
    private void tellAll(String pl, String en) { for (ServerPlayer p : server.getPlayerList().getPlayers()) tell(p, pl, en); }
    private void send(ServerPlayer p, Msg m) { if (ServerPlayNetworking.canSend(p, Msg.TYPE)) ServerPlayNetworking.send(p, m); }
    private void sendAll(Msg m) { for (ServerPlayer p : server.getPlayerList().getPlayers()) send(p, m); }
    private long now() { return server.overworld().getGameTime(); }

    private int cooldownLeft(ServerPlayer p, BlockTypes.Type t) {
        PlayerData.State st = data(p).peek(t.id());
        return st.lostAt == null ? 0 : (int) Math.max(0, (st.lostAt + rules.cooldown[t.tier()] * (st.cd2 ? 40L : 20L) - now() + 19) / 20);
    }

    private int threshold(ServerPlayer p, BlockTypes.Type t) {
        return (int) Math.round(rules.threshold[t.tier()] * Math.pow(0.9, data(p).peek(t.id()).fails));
    }

    private boolean canEdit(ServerPlayer p) {
        return server.isSingleplayerOwner(p.nameAndId()) || p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static MutableComponent button(String text, String command, ChatFormatting color) {
        return Component.literal(text).withStyle(s -> s.withColor(color).withBold(true).withClickEvent(new ClickEvent.RunCommand(command)));
    }

    private void ui(ServerPlayer p, JsonObject o) { if (o.has("ui")) ui.put(p.getUUID(), o.get("ui").getAsString().equals("en") ? "en" : "pl"); }

    private void syncAll() { for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p); }

    void sync(ServerPlayer p) {
        PlayerData d = data(p);
        d.name = name(p);
        Map<String, Object> types = new LinkedHashMap<>();
        for (BlockTypes.Type t : BlockTypes.ALL.values()) {
            PlayerData.State st = d.peek(t.id());
            types.put(t.id(), Map.of("open", st.unlocked, "need", threshold(p, t), "cd", cooldownLeft(p, t), "x2", st.x2, "rematch", canRematch(st),
                "owners", players.values().stream().filter(o -> o != d && o.peek(t.id()).unlocked).map(o -> o.name.isEmpty() ? "?" : o.name).sorted().toList()));
        }
        String me = p.getUUID().toString();
        send(p, Msg.of("state", "types", types, "rules", rules, "edit", canEdit(p), "host", server.getSingleplayerProfile() == null ? "" : server.getSingleplayerProfile().name(), "stats", d.stats,
            "mine", best(lines.stream().filter(l -> l.who.equals(me)), 3), "top", best(lines.stream(), 5)));
    }

    private static List<Map<String, Object>> best(java.util.stream.Stream<Line> l, int n) {
        return l.sorted(Comparator.comparingInt((Line x) -> -x.votes.size())).limit(n).map(x -> Map.<String, Object>of("text", x.text, "name", x.name, "votes", x.votes.size())).toList();
    }

    // ---- bloki ----

    boolean mayBreak(ServerPlayer p, BlockState s, boolean hint) {
        BlockTypes.Type t = BlockTypes.of(s);
        if (t == null || p.isCreative() || data(p).peek(t.id()).unlocked) return true;
        if (hint) {
            int cd = cooldownLeft(p, t);
            p.sendOverlayMessage(Component.literal(cd > 0
                ? tr(p, t.pl() + ": cooldown " + cd + " s", t.en() + ": cooldown " + cd + " s")
                : tr(p, t.pl() + " jest zablokowany. Nawijaj: [R] albo /rymuj (próg " + threshold(p, t) + ")",
                    t.en() + " is locked. Rap: [R] or /rap (need " + threshold(p, t) + ")")).withStyle(ChatFormatting.RED));
        }
        return false;
    }

    /** Po obronie w rewanżu blok daje drugi drop, ale tylko postawiony przez świat, inaczej dałoby się go rozmnażać. */
    void broken(ServerPlayer p, ServerLevel l, BlockPos pos, BlockState s, BlockEntity be) {
        BlockTypes.Type t = BlockTypes.of(s);
        if (t == null || Placed.remove(l, pos) || p.isCreative() || !data(p).peek(t.id()).x2 || !p.hasCorrectToolForDrops(s)) return;
        for (ItemStack i : Block.getDrops(s, l, pos, be, p, p.getMainHandItem())) Block.popResource(l, pos, i);
    }

    // ---- początek bitwy ----

    private Battle of(ServerPlayer p) { return battles.stream().filter(b -> b.has(p)).findFirst().orElse(null); }

    /** Zwraca powód, dla którego gracz nie może teraz nawijać, albo null. */
    private String[] refuse(ServerPlayer p, BlockTypes.Type t) {
        if (data(p).peek(t.id()).unlocked) return new String[]{t.pl() + ": już to masz odblokowane.", t.en() + " is already unlocked."};
        int cd = cooldownLeft(p, t);
        if (cd > 0) return new String[]{t.pl() + ": cooldown jeszcze " + cd + " s.", t.en() + ": cooldown, " + cd + " s left."};
        return notReady(p);
    }

    private String[] notReady(ServerPlayer p) {
        return ready.containsKey(p.getUUID()) ? null : new String[]{"Rozpoznawanie głosu jeszcze się ładuje, zaczekaj chwilę.", "Speech recognition is still loading, wait a moment."};
    }

    /** Klawisz R: przyjmij rewanż, zażądaj go zaraz po porażce, a poza tym nawijaj o blok przed sobą. */
    void press(ServerPlayer p) {
        if (ask != null && ask.to.equals(p.getUUID()) || battles.isEmpty() && last != null && now() - last.at < 20 * 20 && last.who.contains(p.getUUID()) && canRematch(data(p).peek(last.type.id()))) rematch(p, null);
        else start(p, null);
    }

    void start(ServerPlayer p, String id) {
        if (!battles.isEmpty()) {
            if (battles.getFirst().phase == Battle.Phase.OPEN && of(p) == null) contest(p);
            else tell(p, "Trwa już bitwa, poczekaj na swoją kolej.", "A battle is already running, wait for your turn.");
            return;
        }
        BlockTypes.Type t = id == null ? null : BlockTypes.ALL.get(id);
        if (id == null && p.pick(6, 1, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) t = BlockTypes.of(p.level().getBlockState(h.getBlockPos()));
        if (t == null) { tell(p, "Spójrz na zablokowany blok albo wpisz np. /rymuj oak", "Look at a locked block or type e.g. /rap oak"); return; }
        String[] no = refuse(p, t);
        if (no != null) { tell(p, no[0], no[1]); return; }
        Battle b = new Battle(counter++, t, false, rules);
        battles.add(b);
        b.rappers.add(p);
        if (!data(p).peek(t.id()).contested)
            for (ServerPlayer o : server.getPlayerList().getPlayers()) if (o != p && !data(o).peek(t.id()).contested && refuse(o, t) == null) b.rivals.add(o.getUUID());
        b.timer = (b.rivals.isEmpty() ? rules.thinkSeconds : rules.contestSeconds) * 20;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) {
            MutableComponent m = Component.literal("♪ " + tr(o, name(p) + " walczy o: " + t.pl() + " (próg solo " + threshold(p, t) + ") ",
                name(p) + " raps for: " + t.en() + " (solo needs " + threshold(p, t) + ") ")).withStyle(ChatFormatting.GOLD);
            if (b.rivals.contains(o.getUUID())) m.append(button(tr(o, "[KONTESTUJ]", "[CONTEST]"), "/kontestuj", ChatFormatting.RED));
            o.sendSystemMessage(m);
        }
        prepMsg(b);
    }

    void contest(ServerPlayer p) {
        Battle b = battles.stream().filter(x -> x.phase == Battle.Phase.OPEN).findFirst().orElse(null);
        if (b == null || of(p) != null) { tell(p, "Nie ma teraz bitwy do skontestowania.", "There is no battle to contest right now."); return; }
        String[] no = refuse(p, b.type);
        if (no == null && !b.rivals.contains(p.getUUID())) no = new String[]{b.type.pl() + ": pojedynek o ten blok już był, teraz tylko solo.", b.type.en() + ": you already battled for it, solo only now."};
        if (no != null) { tell(p, no[0], no[1]); return; }
        b.rivals.remove(p.getUUID());
        b.rappers.add(p);
        if (b.rivals.isEmpty()) b.timer = Math.min(b.timer, 10); // są wszyscy, więc zaczynamy bez czekania
        tellAll(name(p) + " kontestuje! Najlepsza zwrotka bierze: " + b.type.pl(), name(p) + " contests! The best verse takes: " + b.type.en());
        prepMsg(b);
    }

    private static boolean canRematch(PlayerData.State s) { return s.lostTo != null && !s.unlocked; }

    /** Przegrany prosi o rewanż, a zwycięzca go przyjmuje tą samą komendą. */
    void rematch(ServerPlayer p, String id) {
        if (!battles.isEmpty()) { tell(p, "Trwa już bitwa, poczekaj na swoją kolej.", "A battle is already running, wait for your turn."); return; }
        if (ask != null && ask.to.equals(p.getUUID())) {
            ServerPlayer from = server.getPlayerList().getPlayer(ask.from);
            BlockTypes.Type t = ask.type;
            ask = null;
            if (from == null) return;
            String[] no = notReady(from) != null ? notReady(from) : notReady(p);
            if (no != null) { tell(p, no[0], no[1]); tell(from, no[0], no[1]); return; }
            Battle b = new Battle(counter++, t, true, rules);
            battles.add(b);
            b.rappers.add(from);
            b.rappers.add(p);
            begin(b);
            return;
        }
        PlayerData d = data(p);
        String best = id != null && canRematch(d.peek(id)) ? id : id != null ? null : d.types.entrySet().stream().filter(e -> canRematch(e.getValue()))
            .max(Comparator.comparingLong(e -> e.getValue().lostAt == null ? 0 : e.getValue().lostAt)).map(Map.Entry::getKey).orElse(null);
        BlockTypes.Type t = best == null ? null : BlockTypes.ALL.get(best);
        if (t == null) { tell(p, "Nie masz o co rzucić rewanżu. Rewanż jest jeden po każdym przegranym pojedynku.", "No rematch available. You get one after each lost battle."); return; }
        ServerPlayer o = server.getPlayerList().getPlayer(UUID.fromString(d.peek(best).lostTo));
        if (o == null) { tell(p, "Zwycięzcy nie ma teraz na serwerze.", "The winner is not online right now."); return; }
        if (ask != null) { tell(p, "Ktoś już czeka na odpowiedź w sprawie rewanżu.", "Another rematch request is pending."); return; }
        ask = new Ask(p.getUUID(), o.getUUID(), t);
        askTimer = ASK;
        tell(p, "Rzucasz rewanż: " + name(o) + ", " + t.pl() + ". Czekamy na odpowiedź.", "Rematch sent to " + name(o) + " for " + t.en() + ". Waiting for an answer.");
        o.sendSystemMessage(Component.literal("♪ " + tr(o, name(p) + " chce rewanżu o: " + t.pl() + ". Obronisz = podwójny drop. ", name(p) + " wants a rematch for " + t.en() + ". Defend it = double drop. "))
            .withStyle(ChatFormatting.GOLD).append(button(tr(o, "[PRZYJMIJ]", "[ACCEPT]"), "/rewanz", ChatFormatting.GREEN)));
        send(o, Msg.of("ask", "name", name(p), "uuid", p.getUUID().toString(), "block", t.name(ui(o)), "item", t.icon(), "seconds", ASK / 20));
    }

    // ---- przebieg ----

    private List<String> hints(Battle b, String lang) {
        List<String> r = new ArrayList<>();
        if (b.giveRhyme) for (int i = 0; i < b.rounds; i++) r.add(Words.hint(lang, b.seed + i * 7));
        return r;
    }

    private void prepMsg(Battle b) {
        boolean open = b.phase == Battle.Phase.OPEN;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o, Msg.of("prep", "block", b.type.name(ui(o)), "item", b.type.icon(),
            "uuids", b.rappers.stream().map(r -> r.getUUID().toString()).toList(), "names", b.rappers.stream().map(Game::name).toList(), "seconds", b.timer / 20.0,
            "contest", open && b.rivals.contains(o.getUUID()), "rounds", b.rappers.size() > 1 && open ? rules.rounds : b.rounds, "word", b.needWord ? b.type.name(lang(o)) : "", "hints", hints(b, lang(o))));
    }

    /** Skład jest zamknięty: układa kolejkę czwórek i losuje bit. */
    private void begin(Battle b) {
        boolean duel = b.rappers.size() > 1;
        b.rounds = duel ? rules.rounds : 1;
        b.beat = rules.pickBeat();
        b.bpm = rules.tempo > 0 ? rules.tempo : Beats.ALL.get(b.beat).bpm();
        for (int r = 0; r < b.rounds; r++) for (int i = 0; i < b.rappers.size(); i++) b.turns.add(new Battle.Turn(i, r));
        for (Battle.Turn t : b.turns) score(b, t);
        if (!duel) { next(b); return; }
        if (!b.rematch) for (ServerPlayer r : b.rappers) data(r).at(b.type.id()).contested = true;
        b.phase = Battle.Phase.VS;
        b.timer = VS;
        for (ServerPlayer o : server.getPlayerList().getPlayers()) send(o, Msg.of("vs", "block", b.type.name(ui(o)), "item", b.type.icon(), "rematch", b.rematch, "seconds", VS / 20.0,
            "uuids", b.rappers.stream().map(r -> r.getUUID().toString()).toList(), "names", b.rappers.stream().map(Game::name).toList()));
    }

    void tick() {
        for (Later l : List.copyOf(later)) if (now() >= l.at) { later.remove(l); l.run.run(); }
        if (ask != null && --askTimer <= 0) {
            ServerPlayer p = server.getPlayerList().getPlayer(ask.from);
            if (p != null) tell(p, "Brak odpowiedzi na rewanż. Możesz spróbować później.", "No answer to your rematch. You can try again later.");
            ask = null;
        }
        for (Battle b : List.copyOf(battles)) tick(b);
    }

    private void tick(Battle b) {
        b.timer--;
        if (b.phase == Battle.Phase.JUDGE && b.turns.stream().allMatch(t -> t.score.isDone())) { finish(b); return; }
        if (b.timer > 0) return;
        switch (b.phase) {
            case OPEN -> begin(b);
            case VS -> {
                b.phase = Battle.Phase.THINK;
                b.timer = rules.thinkSeconds * 20;
                prepMsg(b);
            }
            case THINK, GAP -> next(b);
            case RAP -> pause(b);
            case JUDGE -> {
                b.timer = TAKE_TIMEOUT;
                for (Battle.Turn t : b.turns) if (!t.take.isDone()) { // klient nie odpowiedział
                    tellAll(name(b.rappers.get(t.who)) + ": brak nagrania.", name(b.rappers.get(t.who)) + ": no recording received.");
                    t.take.complete(new Judge.Take("", "pl", new double[0], b.bpm, BARS));
                }
            }
        }
    }

    private void pause(Battle b) { b.phase = Battle.Phase.GAP; b.timer = b.turn + 1 < b.turns.size() ? GAP : 1; }

    private void next(Battle b) {
        if (++b.turn >= b.turns.size()) {
            b.phase = Battle.Phase.JUDGE;
            b.timer = TAKE_TIMEOUT;
            sendAll(Msg.of("judging"));
            return;
        }
        b.phase = Battle.Phase.RAP;
        b.timer = (int) ((BARS + 1) * 240.0 / b.bpm * 20) + 12 * 20; // zapas na wolny start mikrofonu
        Battle.Turn t = b.now();
        ServerPlayer r = b.rappers.get(t.who);
        List<String> h = hints(b, lang(r));
        for (ServerPlayer o : server.getPlayerList().getPlayers())
            send(o, Msg.of("perform", "no", b.no, "turn", b.turn, "who", r.getUUID().toString(), "name", name(r), "slot", t.who, "block", b.type.name(ui(o)), "item", b.type.icon(), "bpm", b.bpm, "bars", BARS,
                "beat", b.beat, "seed", b.seed, "round", t.round + 1, "rounds", b.rounds, "word", b.needWord ? b.type.name(lang(o)) : "", "hint", h.isEmpty() ? "" : h.get(t.round)));
    }

    private void score(Battle b, Battle.Turn turn) {
        BlockTypes.Type t = b.type;
        String url = rules.ollamaUrl, model = rules.ollamaModel;
        turn.score = turn.take.thenApplyAsync(take -> LocalAi.refine(Judge.judge(take, t.topic()), t.en() + " (" + t.pl() + ")", take.lang(), url, model),
            r -> Thread.ofVirtual().start(r)).exceptionally(e -> {
                RhymeMod.LOG.error("Błąd oceny", e);
                return new Judge.Score(0, 0, 0, 0, -1, "Błąd oceny / scoring error", List.of(), new int[0]);
            });
    }

    // ---- wynik ----

    private void finish(Battle b) {
        battles.remove(b);
        BlockTypes.Type t = b.type;
        boolean duel = b.rappers.size() > 1;
        List<Judge.Score> s = new ArrayList<>(b.turns.stream().map(x -> x.score.join()).toList());
        // Punchline liczy się tylko, gdy model ocenił wszystkie zwrotki, inaczej skale byłyby nierówne
        if (s.stream().anyMatch(x -> x.total() > 0 && x.punch() < 0)) s.replaceAll(Judge::withoutPunch);
        Outcome o = new Outcome();
        o.no = b.no;
        o.beat = b.beat;
        o.bpm = b.bpm;
        o.seed = b.seed;
        o.at = now();
        o.type = t;
        o.rematch = b.rematch;
        o.need = duel ? 0 : threshold(b.rappers.getFirst(), t);
        o.result = -1;
        long top = 0;
        for (int i = 0; i < b.rappers.size(); i++) {
            ServerPlayer p = b.rappers.get(i);
            JsonArray takes = new JsonArray();
            JsonArray missed = new JsonArray();
            boolean word = !b.needWord;
            int n = 0, best = -1, bestAt = 0;
            double[] sum = new double[5];
            for (int k = 0; k < b.turns.size(); k++) {
                Battle.Turn u = b.turns.get(k);
                if (u.who != i) continue;
                Judge.Take take = u.take.join();
                Judge.Score x = s.get(k);
                int total = x.total();
                word |= Words.says(take.text(), take.lang(), t.words());
                if (b.giveRhyme && total > 0) {
                    String h = Words.hint(take.lang(), b.seed + u.round * 7);
                    if (!Words.saysWhole(take.text(), take.lang(), h)) { missed.add(h); total = Math.max(0, total - MISSED_RHYME); }
                }
                double[] v = {total, x.rhymes(), x.flow(), x.sense(), x.punch()};
                for (int j = 0; j < 5; j++) sum[j] += v[j];
                if (total > best) { best = total; bestAt = n; }
                n++;
                JsonObject j = new JsonObject();
                j.addProperty("turn", k);
                j.addProperty("total", total);
                j.addProperty("comment", x.comment());
                j.add("lines", Msg.GSON.toJsonTree(x.lines()));
                j.add("groups", Msg.GSON.toJsonTree(x.groups()));
                j.add("votes", Msg.GSON.toJsonTree(new int[x.lines().size()]));
                takes.add(j);
                PlayerData.Stats st = data(p).stats;
                if (b.forced >= 0) continue; // wyniki z narzędzi testowych nie wchodzą do statystyk
                if (total > 0) { st.verses++; st.sum += total; }
                if (total > st.best) { st.best = total; st.bestBlock = t.id(); st.bestLines = x.lines(); }
            }
            JsonObject row = new JsonObject();
            String[] keys = {"total", "rhymes", "flow", "sense", "punch"};
            for (int j = 0; j < 5; j++) row.addProperty(keys[j], (int) Math.round(sum[j] / n));
            row.addProperty("name", name(p));
            row.addProperty("uuid", p.getUUID().toString());
            row.addProperty("word", word);
            row.add("missed", missed);
            row.addProperty("best", bestAt);
            row.add("takes", takes);
            o.rows.add(row);
            o.who.add(p.getUUID());
            o.names.add(name(p));
            int total = row.get("total").getAsInt();
            if (!word || total == 0) continue;
            long key = duel ? total * 10_000L + row.get("rhymes").getAsInt() * 101L + row.get("flow").getAsInt() : total >= o.need ? 1 : 0;
            if (key > top) { top = key; o.result = i; }
            else if (key == top && key > 0) o.result = -1; // remis na szczycie
        }
        if (b.forced >= 0) { o.result = b.forced; o.rows.forEach(r -> r.addProperty("word", true)); }
        for (UUID u : o.who) { o.before.add(players.get(u).peek(t.id()).copy()); o.stats.add(players.get(u).stats.copy()); }
        last = o;
        apply(o);
        later.add(new Later(now() + (duel ? 75 : 40), () -> { if (last == o && !o.changed) announce(o); })); // czat nie zdradza wyniku przed animacją
        sendResult(o, false);
        syncAll();
        save();
    }

    /** Ustawia stan graczy według o.result, zawsze od stanu sprzed bitwy. */
    private void apply(Outcome o) {
        boolean duel = o.who.size() > 1;
        for (int i = 0; i < o.who.size(); i++) {
            PlayerData d = players.get(o.who.get(i));
            PlayerData.State s = o.before.get(i).copy();
            d.types.put(o.type.id(), s);
            d.stats = o.stats.get(i).copy();
            boolean won = o.result == i;
            if (!duel) {
                d.stats.solos++;
                if (won) { d.stats.soloWins++; s.unlock(); } else s.fails++;
                continue;
            }
            d.stats.duels++;
            if (won) d.stats.duelWins++;
            if (o.rematch) { // 0 = wyzywający, 1 = obrońca, który bloku nie traci w żadnym wypadku
                if (i == 0) {
                    s.lostTo = null;
                    if (won) s.unlock();
                    else if (o.result == 1) { s.lostAt = o.at; s.cd2 = true; }
                } else if (won) s.x2 = true;
            } else if (won) s.unlock();
            else if (o.result >= 0) { s.lostAt = o.at; s.lostTo = o.who.get(o.result).toString(); }
        }
    }

    private void announce(Outcome o) {
        BlockTypes.Type t = o.type;
        String w = o.result < 0 ? "" : o.names.get(o.result);
        if (o.who.size() == 1 && o.result < 0) {
            int n = (int) Math.round(rules.threshold[t.tier()] * Math.pow(0.9, players.get(o.who.getFirst()).peek(t.id()).fails));
            if (!o.rows.getFirst().get("word").getAsBoolean()) tellAll(o.names.getFirst() + " nie nawinął słowa: " + t.pl() + ". Następny próg: " + n, o.names.getFirst() + " never said: " + t.en() + ". Next target: " + n);
            else tellAll(o.names.getFirst() + " nie przebił progu " + o.need + ". Następny próg: " + n, o.names.getFirst() + " missed the target of " + o.need + ". Next target: " + n);
        } else if (o.result < 0) tellAll("Nikt nie wygrywa: " + t.pl() + " zostaje jak było.", "Nobody wins: " + t.en() + " stays as it was.");
        else if (o.rematch && o.result == 1) tellAll(w + " broni: " + t.pl() + "! Od teraz ma podwójny drop.", w + " defends " + t.en() + "! Double drop from now on.");
        else tellAll(w + " odblokowuje: " + t.pl() + "!", w + " unlocks: " + t.en() + "!");
    }

    /** quiet = tylko odświeżenie danych w menu, bez pokazywania wyników od nowa. */
    private void sendResult(Outcome o, boolean quiet) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            boolean in = o.who.contains(p.getUUID());
            send(p, Msg.of("result", "no", o.no, "beat", o.beat, "bpm", o.bpm, "seed", o.seed, "bars", BARS, "type", o.type.id(), "block", o.type.name(ui(p)), "item", o.type.icon(), "need", o.need, "result", o.result, "rows", o.rows, "quiet", quiet,
                "edit", canEdit(p) || in && o.who.size() > 1, "rematch", in && canRematch(data(p).peek(o.type.id()))));
        }
    }

    /** Ręczna zmiana wyniku: host od razu, a gracze, gdy wszyscy uczestnicy chcą tego samego. r = -1: nikt. */
    void verdict(ServerPlayer p, int r) {
        Outcome o = last;
        if (o == null || r < -1 || r >= o.who.size()) { tell(p, "Nie ma wyniku do zmiany.", "There is no result to change."); return; }
        if (!battles.isEmpty()) { tell(p, "Poczekaj, aż skończy się bitwa.", "Wait until the battle ends."); return; }
        if (r == o.result) { tell(p, "Ten wynik już obowiązuje.", "That is already the result."); return; }
        boolean duel = o.who.size() > 1;
        String pl = r < 0 ? duel ? "nikt nie wygrywa" : "niezaliczone" : duel ? "wygrywa " + o.names.get(r) : "zaliczone", en = r < 0 ? duel ? "nobody wins" : "failed" : duel ? o.names.get(r) + " wins" : "passed";
        if (!canEdit(p)) {
            if (!o.who.contains(p.getUUID()) || !duel) { tell(p, "Ten wynik może zmienić tylko host.", "Only the host can change this result."); return; }
            o.votes.put(p.getUUID(), r);
            if (!o.who.stream().allMatch(u -> Objects.equals(o.votes.get(u), r))) {
                tell(p, "Propozycja wysłana. Zmiana wejdzie, gdy zgodzą się wszyscy z bitwy.", "Proposal sent. It applies once everyone in the battle agrees.");
                for (UUID u : o.who) {
                    ServerPlayer x = server.getPlayerList().getPlayer(u);
                    if (x != null && !Objects.equals(o.votes.get(u), r)) x.sendSystemMessage(Component.literal("♪ " + tr(x, name(p) + " proponuje zmianę wyniku: " + pl + ". ", name(p) + " suggests a new result: " + en + ". "))
                        .withStyle(ChatFormatting.GOLD).append(button(tr(x, "[ZGODA]", "[AGREE]"), "/wynik " + (r + 1), ChatFormatting.GREEN)));
                }
                return;
            }
        }
        o.votes.clear();
        o.changed = true;
        o.result = r;
        apply(o);
        tellAll("Zmiana wyniku (" + o.type.pl() + "): " + pl + ".", "Result changed (" + o.type.en() + "): " + en + ".");
        sendResult(o, true);
        syncAll();
        save();
    }

    /** Głos na wers z ostatniej bitwy; drugi raz = cofnięcie. Na swoje się nie głosuje. */
    private void vote(ServerPlayer p, int row, int take, int line) {
        Outcome o = last;
        if (o == null || row < 0 || row >= o.rows.size()) return;
        if (o.who.get(row).equals(p.getUUID())) { tell(p, "Na swoje wersy się nie głosuje.", "You can't vote for your own lines."); return; }
        JsonObject k = o.rows.get(row).getAsJsonArray("takes").get(take).getAsJsonObject();
        String text = k.getAsJsonArray("lines").get(line).getAsString(), who = o.who.get(row).toString(), me = p.getUUID().toString();
        Line l = lines.stream().filter(x -> x.who.equals(who) && x.text.equals(text)).findFirst().orElse(null);
        if (l == null) {
            l = new Line();
            l.text = text;
            l.who = who;
            l.name = o.names.get(row);
            l.block = o.type.id();
            lines.add(l);
        }
        if (!l.votes.remove(me)) l.votes.add(me);
        if (l.votes.isEmpty()) lines.remove(l);
        k.getAsJsonArray("votes").set(line, new JsonPrimitive(l.votes.size()));
        sendResult(o, true);
        syncAll();
    }

    // ---- narzędzia testowe (host i op) ----

    /** id = typ bloku albo "all", who = gracz, którego to dotyczy. Wspólne dla komend i zakładki w menu. */
    void test(ServerPlayer p, String op, String id, ServerPlayer who) {
        if (!canEdit(p)) { tell(p, "To mogą tylko host i operatorzy.", "Only the host and operators can do that."); return; }
        if (who == null) who = p;
        List<BlockTypes.Type> t = id.equals("all") ? List.copyOf(BlockTypes.ALL.values()) : BlockTypes.ALL.containsKey(id) ? List.of(BlockTypes.ALL.get(id)) : List.of();
        PlayerData d = data(who);
        Battle run = battles.isEmpty() ? null : battles.getFirst();
        String n = name(who);
        switch (op) {
            case "unlock" -> { for (BlockTypes.Type x : t) d.at(x.id()).unlock(); tell(p, "Odblokowane: " + n, "Unlocked for " + n); }
            case "lock" -> { for (BlockTypes.Type x : t) d.types.remove(x.id()); tell(p, "Zablokowane od zera: " + n, "Locked and reset for " + n); }
            case "cooldown" -> {
                for (PlayerData.State s : d.types.values()) { s.lostAt = null; s.cd2 = false; s.contested = false; s.fails = 0; }
                tell(p, "Cooldowny i próby wyczyszczone: " + n, "Cooldowns and attempts cleared for " + n);
            }
            case "battle" -> {
                if (run != null || t.isEmpty()) { tell(p, "Trwa już bitwa.", "A battle is already running."); return; }
                Battle b = new Battle(counter++, t.getFirst(), false, rules);
                for (ServerPlayer o : server.getPlayerList().getPlayers()) if (ready.containsKey(o.getUUID())) b.rappers.add(o);
                if (b.rappers.isEmpty()) { String[] no = notReady(p); if (no != null) tell(p, no[0], no[1]); return; }
                battles.add(b);
                begin(b);
            }
            case "win" -> {
                if (run == null) { if (last != null) verdict(p, last.who.indexOf(who.getUUID())); return; }
                if (!run.has(who)) { tell(p, n + " nie bierze udziału w tej bitwie.", n + " is not in this battle."); return; }
                if (run.turns.isEmpty()) { run.rivals.clear(); begin(run); }
                run.forced = run.index(who);
                for (Battle.Turn x : run.turns) if (!x.take.isDone()) { // brakujące czwórki dostają udawany wynik
                    boolean w = x.who == run.forced;
                    String line = tr(p, "wers na próbę numer ", "test line number ");
                    x.score = CompletableFuture.completedFuture(new Judge.Score(w ? 78 : 46, w ? 80 : 40, w ? 75 : 50, w ? 79 : 48, -1, "Test", List.of(line + 1, line + 2, line + 3, line + 4), new int[]{0, 0, 1, 1}));
                    x.take.complete(new Judge.Take("", "pl", new double[0], run.bpm, BARS));
                }
                run.turn = run.turns.size();
                run.phase = Battle.Phase.JUDGE;
                run.timer = TAKE_TIMEOUT;
            }
            case "cancel" -> {
                if (run == null) return;
                cancel(run);
                tellAll("Bitwa przerwana przez hosta.", "Battle cancelled by the host.");
            }
            default -> {}
        }
        syncAll();
        save();
    }

    /** Przerywa bitwę bez kary i bez zużycia kontestowania. */
    private void cancel(Battle b) {
        battles.remove(b);
        if (!b.rematch) for (ServerPlayer r : b.rappers) data(r).at(b.type.id()).contested = false;
        sendAll(Msg.of("clear"));
    }

    void left(ServerPlayer p) {
        ready.remove(p.getUUID());
        if (ask != null && (ask.from.equals(p.getUUID()) || ask.to.equals(p.getUUID()))) ask = null;
        Battle b = of(p);
        if (b == null) return;
        cancel(b);
        tellAll(name(p) + " wyszedł, bitwa przerwana.", name(p) + " left, battle cancelled.");
    }

    // ---- pakiety od klienta ----

    void receive(ServerPlayer p, Msg m) {
        try {
            JsonObject o = m.data();
            switch (o.get("t").getAsString()) {
                case "ready" -> { ready.put(p.getUUID(), o.get("lang").getAsString().equals("en") ? "en" : "pl"); ui(p, o); }
                case "notready" -> { ready.remove(p.getUUID()); ui(p, o); }
                case "test" -> test(p, o.get("op").getAsString(), o.get("id").getAsString(), server.getPlayerList().getPlayer(UUID.fromString(o.get("who").getAsString())));
                case "rap" -> { if (o.has("id")) start(p, o.get("id").getAsString()); else press(p); }
                case "rematch" -> rematch(p, o.get("id").getAsString());
                case "sync" -> sync(p);
                case "verdict" -> verdict(p, o.get("r").getAsInt());
                case "vote" -> vote(p, o.get("row").getAsInt(), o.get("take").getAsInt(), o.get("line").getAsInt());
                case "recorded" -> {
                    Battle b = of(p);
                    if (b != null && b.phase == Battle.Phase.RAP && b.no == o.get("no").getAsInt() && b.turn == o.get("turn").getAsInt() && b.now().who == b.index(p)) pause(b);
                }
                case "take" -> {
                    Battle b = of(p);
                    int k = o.get("turn").getAsInt();
                    if (b == null || b.no != o.get("no").getAsInt() || k < 0 || k > b.turn || k >= b.turns.size() || b.turns.get(k).who != b.index(p)) return;
                    String text = o.get("text").getAsString();
                    double[] on = Msg.GSON.fromJson(o.get("onsets"), double[].class);
                    if (on.length > 400) on = Arrays.copyOf(on, 400);
                    b.turns.get(k).take.complete(new Judge.Take(text.substring(0, Math.min(1500, text.length())), lang(p), on, b.bpm, BARS));
                }
                case "rules" -> {
                    if (!canEdit(p)) return;
                    Rules n = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                    n.ollamaUrl = rules.ollamaUrl; // adres tylko z pliku na serwerze
                    n.ollamaModel = rules.ollamaModel;
                    n.clamp();
                    rules = n;
                    write(rulesFile, rules);
                    syncAll();
                }
                default -> {}
            }
        } catch (RuntimeException e) { RhymeMod.LOG.warn("Zły pakiet od {}: {}", name(p), e.toString()); }
    }

    /** Nagranie do odsłuchu: tylko własna czwórka z trwającej albo ostatniej bitwy, przekazywana reszcie graczy. */
    void clip(ServerPlayer p, Clip c) {
        Battle b = of(p);
        boolean live = b != null && b.no == c.battle() && c.turn() >= 0 && c.turn() < b.turns.size() && b.turns.get(c.turn()).who == b.index(p);
        boolean done = last != null && last.no == c.battle() && last.who.contains(p.getUUID()) && last.rows.get(last.who.indexOf(p.getUUID())).getAsJsonArray("takes").asList().stream().anyMatch(t -> t.getAsJsonObject().get("turn").getAsInt() == c.turn());
        if (live || done) for (ServerPlayer o : server.getPlayerList().getPlayers()) if (o != p && ServerPlayNetworking.canSend(o, Clip.TYPE)) ServerPlayNetworking.send(o, c);
    }
}
