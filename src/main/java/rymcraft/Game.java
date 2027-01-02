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
    static final int BARS = 4, VS = 75, SOLO_VS = 50, GAP = 25, TAKE_TIMEOUT = 120 * 20, ASK = 30 * 20, MISSED_RHYME = 20;
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    /** Wers, na który ktoś zagłosował. */
    static class Line { String text = "", who = "", name = "", block = ""; Set<String> votes = new TreeSet<>(); }
    private record Later(long at, Runnable run) {}
    /** Propozycja dla jednego gracza, przyjmowana klawiszem R: rewanż o blok albo bitwa o stawkę. */
    record Ask(UUID from, UUID to, BlockTypes.Type type, Runnable yes, long until) {}

    final MinecraftServer server;
    private final Path rulesFile = FabricLoader.getInstance().getConfigDir().resolve("rymcraft-rules.json"), dataFile, linesFile;
    final Map<UUID, PlayerData> players = new HashMap<>();
    private final List<Line> lines = new ArrayList<>();
    private final Set<UUID> ready = new HashSet<>();         // gracze z gotowym rozpoznawaniem głosu
    private final Set<UUID> calm = new HashSet<>();          // gracze, którzy nie chcą widzieć ani słyszeć cudzych bitew
    private final Map<UUID, String> ui = new HashMap<>();    // język napisów
    private final List<Later> later = new ArrayList<>();
    final List<Battle> battles = new ArrayList<>();
    private final Deque<Outcome> outcomes = new ArrayDeque<>(); // od najnowszej
    private final List<Ask> asks = new ArrayList<>();
    Rules rules = new Rules();
    final Tree tree = new Tree(this);
    final Ranks ranks = new Ranks(this);
    final Mobs mobs = new Mobs(this);
    final Bosses bosses = new Bosses(this);
    final Meetups meetups = new Meetups(this);
    final Chests chests = new Chests(this);
    final Stakes stakes = new Stakes(this);
    final Speedrun run;
    public final History history;
    private int counter = (int) (System.currentTimeMillis() / 1000 % 1_000_000);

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
        run = new Speedrun(this, dataFile.resolveSibling("rymcraft-speedrun.json"));
        history = new History(this, dataFile.resolveSibling("rymcraft-bitwy"));
    }

    void save() { write(dataFile, players); write(linesFile, lines); run.save(); }

    static void write(Path f, Object o) {
        try {
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            Files.writeString(tmp, GSON.toJson(o));
            Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) { RhymeMod.LOG.error("Nie udało się zapisać {}", f, e); }
    }

    // ---- pomocnicze ----

    PlayerData data(ServerPlayer p) { return players.computeIfAbsent(p.getUUID(), k -> new PlayerData()); }
    /** Język rapu jest jeden dla całego serwera, napisy każdy ma swoje. */
    String lang() { return rules.lang; }
    String ui(ServerPlayer p) { return ui.getOrDefault(p.getUUID(), "pl"); }
    String tr(ServerPlayer p, String pl, String en) { return ui(p).equals("en") ? en : pl; }
    static String name(ServerPlayer p) { return p.getGameProfile().name(); }
    void tell(ServerPlayer p, String pl, String en) { p.sendSystemMessage(Component.literal("♪ " + tr(p, pl, en)).withStyle(ChatFormatting.GOLD)); }
    void tellAll(String pl, String en) { for (ServerPlayer p : online()) tell(p, pl, en); }
    /** Wiadomość o bitwie: uczestnicy zawsze, reszta, jeśli nie ukryła cudzych bitew. */
    void tellBattle(Collection<UUID> who, String pl, String en) { for (ServerPlayer p : online()) if (who.contains(p.getUUID()) || !calm.contains(p.getUUID())) tell(p, pl, en); }
    static List<UUID> ids(Battle b) { return b.rappers.stream().map(ServerPlayer::getUUID).toList(); }
    void send(ServerPlayer p, Msg m) { if (ServerPlayNetworking.canSend(p, Msg.TYPE)) ServerPlayNetworking.send(p, m); }
    List<ServerPlayer> online() { return server.getPlayerList().getPlayers(); }
    ServerPlayer player(UUID u) { return server.getPlayerList().getPlayer(u); }
    int nextNo() { return counter++; }
    void after(int ticks, Runnable r) { later.add(new Later(now() + ticks, r)); }

    /** Kto widzi i słyszy bitwę: uczestnicy, zaproszeni i ci z okolicy, którzy nie są zajęci inną. */
    List<ServerPlayer> audience(Battle b) {
        List<ServerPlayer> r = new ArrayList<>();
        for (ServerPlayer p : online()) {
            UUID u = p.getUUID();
            if (b.has(p)) { r.add(p); continue; }
            if (calm.contains(u)) { if (b.seen.remove(u)) send(p, Msg.of("clear")); continue; }
            if (battles.stream().anyMatch(x -> x != b && (x.has(p) || x.seen.contains(u) && !b.seen.contains(u)))) { b.seen.remove(u); continue; }
            boolean near = b.rappers.stream().anyMatch(x -> x.level() == p.level() && x.distanceTo(p) < rules.range);
            if (near || b.phase == Battle.Phase.OPEN && b.rivals.contains(u)) { b.seen.add(u); r.add(p); }
            else if (b.seen.remove(u)) send(p, Msg.of("clear"));
        }
        return r;
    }
    private void sendAll(Battle b, Msg m) { for (ServerPlayer p : audience(b)) send(p, m); }
    long now() { return server.overworld().getGameTime(); }

    private int cooldownLeft(ServerPlayer p, BlockTypes.Type t) {
        PlayerData.State st = data(p).peek(t.id());
        if (st.lostAt == null) return 0;
        long full = rules.cooldown[t.tier()] * (st.cd2 ? 40L : st.solo ? rules.soloCooldown / 5L : 20L); // solo: procent zwykłego cooldownu
        return (int) Math.max(0, (st.lostAt + full - now() + 19) / 20);
    }

    private int threshold(ServerPlayer p, BlockTypes.Type t) {
        return (int) Math.round(rules.threshold[t.tier()] * Math.pow(0.9, data(p).peek(t.id()).fails));
    }

    /** Admin moda: host i wybrani przez niego gracze, a na serwerze dedykowanym także opowie. W LAN samo włączenie komend nikogo adminem nie robi. */
    boolean canEdit(ServerPlayer p) {
        return server.isSingleplayerOwner(p.nameAndId()) || data(p).admin || server.isDedicatedServer() && p.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER);
    }

    private static MutableComponent key(String s) { return Component.literal(s).withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD); }

    /** Czy nawijka tego gracza może trafić do zapisów i historii innych. */
    boolean shared(UUID u) { PlayerData d = players.get(u); return rules.shareAll || d == null || !d.noShare; }

    private void ui(ServerPlayer p, JsonObject o) {
        if (o.has("share")) data(p).noShare = !o.get("share").getAsBoolean();
        if (o.has("others")) { if (o.get("others").getAsBoolean()) calm.remove(p.getUUID()); else calm.add(p.getUUID()); }
        if (o.has("ui")) ui.put(p.getUUID(), o.get("ui").getAsString().equals("en") ? "en" : "pl");
    }

    void syncAll() { for (ServerPlayer p : server.getPlayerList().getPlayers()) sync(p); }

    void sync(ServerPlayer p) {
        PlayerData d = data(p);
        d.name = name(p);
        Map<String, Object> types = new LinkedHashMap<>();
        for (BlockTypes.Type t : BlockTypes.ALL.values()) {
            if (t.gate() && !rules.gates()) continue;
            PlayerData.State st = d.peek(t.id());
            types.put(t.id(), Map.of("open", st.unlocked, "need", threshold(p, t), "cd", cooldownLeft(p, t), "x2", st.x2, "rematch", canRematch(st),
                "owners", players.values().stream().filter(o -> o != d && o.peek(t.id()).unlocked).map(o -> o.name.isEmpty() ? "?" : o.name).sorted().toList(), "first", first(t.id())));
        }
        String me = p.getUUID().toString();
        send(p, Msg.of("state", "types", types, "rules", rules, "edit", canEdit(p), "host", server.getSingleplayerProfile() == null ? "" : server.getSingleplayerProfile().name(), "stats", d.stats,
            "mine", best(lines.stream().filter(l -> l.who.equals(me)), 3), "top", best(lines.stream(), 5),
            "ranks", ranks.table(), "title", Ranks.level(d.stats.respect), "tree", tree.view(d), "picks", d.picks, "hearts", d.hearts, "admins", players.values().stream().filter(x -> x.admin).map(x -> x.name).toList()));
    }

    /** Kto pierwszy na serwerze zdobył ten typ. */
    String first(String id) { return players.values().stream().filter(d -> d.firsts.contains(id)).map(d -> d.name).findFirst().orElse(""); }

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
                : tr(p, t.pl() + " jest zablokowany. Nawijaj: [R] (próg " + threshold(p, t) + ")",
                    t.en() + " is locked. Rap: [R] (need " + threshold(p, t) + ")")).withStyle(ChatFormatting.RED));
        }
        return false;
    }

    /** Po obronie w rewanżu blok daje drugi drop, ale tylko postawiony przez świat, inaczej dałoby się go rozmnażać. */
    void broken(ServerPlayer p, ServerLevel l, BlockPos pos, BlockState s, BlockEntity be) {
        BlockTypes.Type t = BlockTypes.of(s);
        if (t == null || Placed.remove(l, pos) || p.isCreative() || !p.hasCorrectToolForDrops(s)) return;
        int bonus = new int[]{0, 15, 10, 5}[ranks.top(p.getUUID())]; // pierwsza trójka rankingu ma trochę więcej dropu
        if (!data(p).peek(t.id()).x2 && l.getRandom().nextInt(100) >= bonus) return;
        for (ItemStack i : Block.getDrops(s, l, pos, be, p, p.getMainHandItem())) Block.popResource(l, pos, i);
    }

    // ---- początek bitwy ----

    Battle of(ServerPlayer p) { return battles.stream().filter(b -> b.has(p)).findFirst().orElse(null); }

    /** Zwraca powód, dla którego gracz nie może teraz nawijać, albo null. */
    private String[] refuse(ServerPlayer p, BlockTypes.Type t) {
        if (data(p).peek(t.id()).unlocked) return new String[]{t.pl() + ": już to masz odblokowane.", t.en() + " is already unlocked."};
        int cd = cooldownLeft(p, t);
        if (cd > 0) return new String[]{t.pl() + ": cooldown jeszcze " + cd + " s.", t.en() + ": cooldown, " + cd + " s left."};
        return notReady(p);
    }

    String[] notReady(ServerPlayer p) {
        if (of(p) != null) return new String[]{name(p) + " jest już w bitwie.", name(p) + " is already in a battle."};
        return ready.contains(p.getUUID()) ? null : new String[]{"Rozpoznawanie głosu jeszcze się ładuje (" + name(p) + "), zaczekaj chwilę.", "Speech recognition is still loading (" + name(p) + "), wait a moment."};
    }
    boolean free(ServerPlayer p) { return notReady(p) == null && p.isAlive() && !p.isSpectator(); }

    /** Klawisz R: przyjmij propozycję, wejdź do bitwy, zażądaj rewanżu zaraz po porażce, a poza tym nawijaj o to, na co patrzysz. */
    void press(ServerPlayer p) {
        Ask a = asks.stream().filter(x -> x.to.equals(p.getUUID())).findFirst().orElse(null);
        if (a != null && of(p) == null) { asks.remove(a); a.yes.run(); return; }
        if (of(p) != null) { tell(p, "Jesteś już w bitwie.", "You are already in a battle."); return; }
        if (open(p) != null) { contest(p); return; }
        if (p.isShiftKeyDown() && mobs.throwWorn(p)) return;
        Outcome o = last(p);
        if (o != null && o.mode == Battle.Mode.BLOCK && now() - o.at < 20 * 20 && o.who.contains(p.getUUID()) && canRematch(data(p).peek(o.type.id()))) { rematch(p, null); return; }
        BlockTypes.Type t = null;
        if (p.pick(6, 1, false) instanceof BlockHitResult h && h.getType() == HitResult.Type.BLOCK) {
            if (chests.press(p, h.getBlockPos())) return;
            t = aimed(p.level().getBlockState(h.getBlockPos()));
        }
        if ((t == null || data(p).peek(t.id()).unlocked) && bosses.press(p)) return;
        if (t == null) { tell(p, "Spójrz na zablokowany blok, portal, skrzynkę albo bossa i wciśnij [R].", "Look at a locked block, a portal, a chest or a boss and press [R]."); return; }
        String[] no = refuse(p, t);
        if (no != null) { tell(p, no[0], no[1]); return; }
        start(p, t);
    }

    private BlockTypes.Type aimed(BlockState s) {
        if (!rules.gates()) return BlockTypes.of(s);
        return s.is(net.minecraft.world.level.block.Blocks.NETHER_PORTAL) ? BlockTypes.ALL.get("nether")
            : s.is(net.minecraft.world.level.block.Blocks.END_PORTAL) || s.is(net.minecraft.world.level.block.Blocks.END_PORTAL_FRAME) ? BlockTypes.ALL.get("end") : BlockTypes.of(s);
    }

    private void start(ServerPlayer p, BlockTypes.Type t) {
        Battle b = new Battle(counter++, t, Battle.Mode.BLOCK, false, rules);
        b.rappers.add(p);
        if (!data(p).peek(t.id()).contested)
            for (ServerPlayer o : online()) if (o != p && !data(o).peek(t.id()).contested && refuse(o, t) == null) b.rivals.add(o.getUUID());
        battles.add(b);
        for (ServerPlayer o : online()) {
            if (o != p && calm.contains(o.getUUID())) continue;
            MutableComponent m = Component.literal("♪ " + tr(o, name(p) + " walczy o: " + t.pl() + " (próg solo " + threshold(p, t) + ") ",
                name(p) + " raps for: " + t.en() + " (solo needs " + threshold(p, t) + ") ")).withStyle(ChatFormatting.GOLD);
            if (b.rivals.contains(o.getUUID())) m.append(key(tr(o, "[R] wejdź do bitwy", "[R] join the battle")));
            o.sendSystemMessage(m);
        }
        if (b.rivals.isEmpty()) { begin(b); return; } // nie ma na kogo czekać
        b.timer = rules.contestSeconds * 20;
        b.thought = true;
        prepMsg(b);
    }

    /** Najnowsza bitwa, do której ten gracz może teraz wejść. */
    private Battle open(ServerPlayer p) { return battles.reversed().stream().filter(x -> x.phase == Battle.Phase.OPEN && x.rivals.contains(p.getUUID())).findFirst().orElse(null); }

    void contest(ServerPlayer p) {
        Battle b = open(p);
        if (b == null || of(p) != null) { tell(p, "Nie ma teraz bitwy, do której możesz wejść.", "There is no battle you can join right now."); return; }
        String[] no = refuse(p, b.type);
        if (no != null) { tell(p, no[0], no[1]); return; }
        b.rivals.remove(p.getUUID());
        for (Battle x : battles) { x.rivals.remove(p.getUUID()); x.seen.remove(p.getUUID()); }
        b.rappers.add(p);
        if (b.rivals.isEmpty()) b.timer = Math.min(b.timer, 10); // są wszyscy, więc zaczynamy bez czekania
        tellBattle(ids(b), name(p) + " kontestuje! Najlepsza zwrotka bierze: " + b.type.pl(), name(p) + " contests! The best verse takes: " + b.type.en());
        prepMsg(b);
    }

    private static boolean canRematch(PlayerData.State s) { return s.lostTo != null && !s.unlocked; }

    /** Tekst, w którym nazwy przedmiotów stoją między znacznikami jako klucze tłumaczeń. */
    private static net.minecraft.network.chat.MutableComponent text(String s) {
        net.minecraft.network.chat.MutableComponent c = Component.empty();
        String[] a = s.split("\u0001");
        for (int i = 0; i < a.length; i++) c.append(i % 2 == 1 ? Component.translatable(a[i]) : Component.literal(a[i]));
        return c;
    }

    /** Propozycja z panelem i przyciskiem na czacie. false = gracz ma już jedną na głowie. */
    boolean ask(ServerPlayer from, ServerPlayer to, BlockTypes.Type t, String pl, String en, String infoPl, String infoEn, Runnable yes) {
        if (asks.stream().anyMatch(x -> x.to.equals(to.getUUID()) || x.from.equals(from.getUUID()))) { tell(from, "Ktoś już czeka na odpowiedź, spróbuj za chwilę.", "Another request is pending, try again in a moment."); return false; }
        asks.add(new Ask(from.getUUID(), to.getUUID(), t, yes, now() + ASK));
        to.sendSystemMessage(text("♪ " + name(from) + tr(to, pl + " " + infoPl + " ", en + " " + infoEn + " ")).withStyle(ChatFormatting.GOLD).append(key(tr(to, "[R] przyjmij", "[R] accept"))));
        send(to, Msg.of("ask", "name", name(from), "uuid", from.getUUID().toString(), "title", tr(to, pl, en), "info", tr(to, infoPl, infoEn), "item", t.icon(), "seconds", ASK / 20));
        return true;
    }

    /** Przegrany prosi o rewanż. Ta sama komenda przyjmuje też każdą propozycję. */
    void rematch(ServerPlayer p, String id) {
        Ask a = asks.stream().filter(x -> x.to.equals(p.getUUID())).findFirst().orElse(null);
        if (a != null) { asks.remove(a); a.yes.run(); return; }
        PlayerData d = data(p);
        String best = id != null && canRematch(d.peek(id)) ? id : id != null ? null : d.types.entrySet().stream().filter(e -> canRematch(e.getValue()))
            .max(Comparator.comparingLong(e -> e.getValue().lostAt == null ? 0 : e.getValue().lostAt)).map(Map.Entry::getKey).orElse(null);
        BlockTypes.Type t = best == null ? null : BlockTypes.ALL.get(best);
        if (t == null) { tell(p, "Nie masz o co rzucić rewanżu. Rewanż jest jeden po każdym przegranym pojedynku.", "No rematch available. You get one after each lost battle."); return; }
        ServerPlayer o = player(UUID.fromString(d.peek(best).lostTo));
        if (o == null) { tell(p, "Zwycięzcy nie ma teraz na serwerze.", "The winner is not online right now."); return; }
        UUID pu = p.getUUID(), ou = o.getUUID();
        if (ask(p, o, t, " chce rewanżu o: " + t.pl() + ".", " wants a rematch for " + t.en() + ".", "Obronisz = podwójny drop.", "Defend it = double drop.", () -> pair(pu, ou, t, Battle.Mode.BLOCK, true, b -> {})))
            tell(p, "Rzucasz rewanż: " + name(o) + ", " + t.pl() + ". Czekamy na odpowiedź.", "Rematch sent to " + name(o) + " for " + t.en() + ". Waiting for an answer.");
    }

    /** Pojedynek dwóch graczy, którzy się na niego zgodzili. */
    Battle pair(UUID from, UUID to, BlockTypes.Type t, Battle.Mode mode, boolean rematch, java.util.function.Consumer<Battle> setup) {
        ServerPlayer a = player(from), c = player(to);
        if (a == null || c == null) return null;
        for (ServerPlayer x : List.of(a, c)) { String[] no = notReady(x); if (no != null) { tell(a, no[0], no[1]); tell(c, no[0], no[1]); return null; } }
        Battle b = new Battle(counter++, t, mode, rematch, rules);
        b.rappers.add(a);
        b.rappers.add(c);
        setup.accept(b);
        battles.add(b);
        begin(b);
        return b;
    }

    /** Bitwa jednego gracza z czymś, co ma próg: mob, skrzynka. */
    Battle solo(ServerPlayer p, BlockTypes.Type t, Battle.Mode mode, int need, java.util.function.Consumer<Battle> setup) {
        Battle b = new Battle(counter++, t, mode, false, rules);
        b.rappers.add(p);
        b.need = need;
        setup.accept(b);
        battles.add(b);
        begin(b);
        return b;
    }

    // ---- przebieg ----

    private List<String> hints(Battle b) {
        List<String> r = new ArrayList<>();
        if (b.giveRhyme) for (int i = 0; i < b.rounds; i++) r.add(Words.hint(lang(), b.seed + i * 7));
        return r;
    }

    /** Kto stoi naprzeciwko, gdy nie jest to inny gracz: blok, mob, boss albo skrzynka z progiem. */
    private Object foe(boolean duel, String entity, BlockTypes.Type t, int need, ServerPlayer viewer) {
        return duel ? null : Map.of("entity", entity, "item", t.icon(), "name", t.name(ui(viewer)), "need", need);
    }
    private static String entity(Battle b) { return b.foe == null ? "" : net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(b.foe.getType()).toString(); }
    private int need(Battle b) { return b.mode == Battle.Mode.BLOCK ? threshold(b.rappers.getFirst(), b.type) : b.need; }

    void prepMsg(Battle b) {
        boolean open = b.phase == Battle.Phase.OPEN;
        for (ServerPlayer o : audience(b)) send(o, Msg.of("prep", "no", b.no, "block", b.type.name(ui(o)), "item", b.type.icon(),
            "uuids", b.rappers.stream().map(r -> r.getUUID().toString()).toList(), "names", b.rappers.stream().map(Game::name).toList(), "seconds", b.timer / 20.0, "foe", foe(open || b.duel(), entity(b), b.type, open ? 0 : need(b), o),
            "contest", open && b.rivals.contains(o.getUUID()), "rounds", b.rappers.size() > 1 && open ? rules.rounds : b.rounds, "word", b.needWord ? b.type.name(lang()) : "", "hints", hints(b)));
    }

    /** Skład jest zamknięty: układa kolejkę czwórek i losuje bit. */
    void begin(Battle b) {
        boolean duel = b.duel();
        b.rounds = duel ? rules.rounds : 1;
        b.beat = rules.pickBeat();
        b.bpm = rules.tempo > 0 ? rules.tempo : Beats.ALL.get(b.beat).bpm();
        if (b.mode != Battle.Mode.BOSS) for (int r = 0; r < b.rounds; r++) for (int i = 0; i < b.rappers.size(); i++) add(b, i, r);
        if (duel && b.mode == Battle.Mode.BLOCK && !b.rematch) for (ServerPlayer r : b.rappers) data(r).at(b.type.id()).contested = true;
        b.rivals.clear();
        b.phase = Battle.Phase.VS;
        b.timer = duel || b.mode == Battle.Mode.BOSS ? VS : SOLO_VS;
        for (ServerPlayer o : audience(b)) send(o, Msg.of("vs", "no", b.no, "mode", b.mode.name(), "block", b.type.name(ui(o)), "item", b.type.icon(), "rematch", b.rematch, "seconds", b.timer / 20.0, "foe", foe(duel, entity(b), b.type, need(b), o),
            "uuids", b.rappers.stream().map(r -> r.getUUID().toString()).toList(), "names", b.rappers.stream().map(Game::name).toList()));
    }

    Battle.Turn add(Battle b, int who, int round) {
        Battle.Turn t = new Battle.Turn(who, round);
        t.score = t.take.thenCompose(k -> judge(k, b.type));
        b.turns.add(t);
        return t;
    }

    void tick() {
        for (Later l : List.copyOf(later)) if (now() >= l.at) { later.remove(l); l.run.run(); }
        for (Ask a : List.copyOf(asks)) if (now() > a.until) {
            asks.remove(a);
            ServerPlayer p = player(a.from);
            if (p != null) tell(p, "Brak odpowiedzi. Możesz spróbować później.", "No answer. You can try again later.");
        }
        for (Battle b : battles) b.rappers.replaceAll(r -> { ServerPlayer p = player(r.getUUID()); return p == null ? r : p; }); // po śmierci gracz to nowy obiekt
        for (Battle b : List.copyOf(battles)) tick(b);
        mobs.tick();
        meetups.tick();
        run.tick();
    }

    private void tick(Battle b) {
        b.timer--;
        if (b.mode == Battle.Mode.MOB && !mobs.hold(b)) return;
        if (b.mode == Battle.Mode.BOSS && !bosses.tick(b)) return;
        if (b.phase == Battle.Phase.JUDGE && b.turns.stream().allMatch(t -> t.score.isDone())) { finish(b); return; }
        if (b.phase == Battle.Phase.TALK && b.mode == Battle.Mode.MOB) mobs.talk(b);
        if (b.timer > 0) return;
        switch (b.phase) {
            case OPEN -> begin(b);
            case VS -> {
                if (b.mode == Battle.Mode.MOB) { mobs.speak(b); return; }
                if (b.mode == Battle.Mode.BOSS) { bosses.speak(b); return; }
                if (!b.duel() && b.thought) { next(b); return; }
                think(b);
            }
            case TALK -> { if (b.mode == Battle.Mode.BOSS && !bosses.opening(b)) next(b); else think(b); }
            case THINK -> next(b);
            case GAP -> { if (b.mode == Battle.Mode.BOSS) bosses.gap(b); else next(b); }
            case RAP -> pause(b);
            case JUDGE -> {
                b.timer = TAKE_TIMEOUT;
                for (Battle.Turn t : b.turns) silence(b, t);
            }
        }
    }

    private void think(Battle b) {
        b.phase = Battle.Phase.THINK;
        b.timer = rules.thinkSeconds * 20;
        prepMsg(b);
    }

    /** Klient nie odpowiedział: czwórka liczy się jako cisza. */
    void silence(Battle b, Battle.Turn t) {
        if (t.take.isDone()) return;
        tellBattle(ids(b), name(b.rappers.get(t.who)) + ": brak nagrania.", name(b.rappers.get(t.who)) + ": no recording received.");
        t.take.complete(new Judge.Take("", lang(), new double[0], b.bpm, BARS));
    }

    private void pause(Battle b) { b.phase = Battle.Phase.GAP; b.timer = b.mode == Battle.Mode.BOSS || b.turn + 1 < b.turns.size() ? GAP : 1; }

    private void next(Battle b) {
        if (b.mode == Battle.Mode.BOSS && !bosses.turn(b)) return;
        if (++b.turn >= b.turns.size()) {
            b.phase = Battle.Phase.JUDGE;
            b.timer = TAKE_TIMEOUT;
            sendAll(b, Msg.of("judging", "no", b.no));
            return;
        }
        b.phase = Battle.Phase.RAP;
        b.timer = (int) ((BARS + 1) * 240.0 / b.bpm * 20) + 12 * 20; // zapas na wolny start mikrofonu
        Battle.Turn t = b.now();
        ServerPlayer r = b.rappers.get(t.who);
        List<String> h = hints(b);
        for (ServerPlayer o : audience(b))
            send(o, Msg.of("perform", "no", b.no, "turn", b.turn, "in", b.has(o), "who", r.getUUID().toString(), "name", name(r), "slot", t.who, "block", b.type.name(ui(o)), "item", b.type.icon(), "bpm", b.bpm, "bars", BARS, "foe", foe(b.duel(), entity(b), b.type, need(b), o),
                "beat", b.beat, "seed", b.seed, "round", t.round + 1, "rounds", b.rounds, "word", b.needWord ? b.type.name(lang()) : "", "hint", h.isEmpty() ? "" : h.get(t.round), "lang", lang()));
    }

    private CompletableFuture<Judge.Score> judge(Judge.Take k, BlockTypes.Type t) {
        String url = rules.ollamaUrl, model = rules.ollamaModel;
        return CompletableFuture.supplyAsync(() -> LocalAi.refine(Judge.judge(k, t.topic()), t.en() + " (" + t.pl() + ")", k.lang(), url, model), r -> Thread.ofVirtual().start(r)).exceptionally(e -> {
            RhymeMod.LOG.error("Błąd oceny", e);
            return new Judge.Score(0, 0, 0, -1, -1, "Błąd oceny / scoring error", List.of(), new int[0][]);
        });
    }

    // ---- wynik ----

    private void finish(Battle b) {
        Outcome o = new Outcome();
        o.no = b.no;
        o.beat = b.beat;
        o.bpm = b.bpm;
        o.seed = b.seed;
        o.at = now();
        o.type = b.type;
        o.mode = b.mode;
        o.foe = entity(b);
        o.end = b.end;
        o.rematch = b.rematch;
        o.needWord = b.needWord;
        o.giveRhyme = b.giveRhyme;
        o.need = b.duel() ? 0 : need(b);
        for (Battle.Turn t : b.turns) { o.turns.add(t); o.takes.add(t.take.join()); o.scores.add(t.score.join()); }
        for (ServerPlayer p : b.rappers) { o.who.add(p.getUUID()); o.names.add(name(p)); }
        for (ServerPlayer p : audience(b)) o.seen.add(p.getUUID());
        b.sheets.forEach((u, n) -> { if (n >= 4) o.sheet.add(u); });
        battles.remove(b);
        grade(o);
        if (b.forced >= 0) { o.result = b.forced; o.rows.forEach(r -> r.addProperty("word", true)); }
        else for (int k = 0; k < o.turns.size(); k++) { // wyniki z narzędzi testowych nie wchodzą do statystyk
            PlayerData.Stats st = players.get(o.who.get(o.turns.get(k).who)).stats;
            int total = o.points[k];
            if (total > 0) { st.verses++; st.sum += total; }
            if (total > st.best) { st.best = total; st.bestBlock = o.type.id(); st.bestLines = o.scores.get(k).lines(); }
        }
        for (UUID u : o.who) o.before.add(players.get(u).peek(o.type.id()).copy());
        outcomes.addFirst(o);
        while (outcomes.size() > 30) outcomes.removeLast();
        apply(o);
        history.put(o);
        b.clips.forEach((t, u) -> history.clip(o.no, t, u));
        boolean duel = o.who.size() > 1;
        after(duel ? 75 : 40, () -> { if (!o.changed) announce(o); }); // czat nie zdradza wyniku przed animacją
        if (o.mode != Battle.Mode.BLOCK) after(o.mode == Battle.Mode.STAKE ? Stakes.WAIT : duel ? 75 : 40, () -> settle(o));
        sendResult(o, false);
        syncAll();
        save();
    }

    private void settle(Outcome o) {
        if (o.paid) return;
        o.late = o.result < 0 && (o.mode == Battle.Mode.LOCK || o.mode == Battle.Mode.CHEST); // skrzynkę da się jeszcze zaliczyć za zgodą
        if (o.late) return;
        o.paid = true;
        o.end.accept(o);
        syncAll();
    }

    /** Walka z bossem zapisana jak każda bitwa: wyniki, teksty i nagrania są w menu i w historii. Nagrody rozdaje Bosses. */
    void bossOutcome(Battle b, boolean won, Map<UUID, Double> dealt) {
        Outcome o = new Outcome();
        o.no = b.no; o.beat = b.beat; o.bpm = b.bpm; o.seed = b.seed;
        o.at = now();
        o.type = b.type;
        o.mode = b.mode;
        o.foe = entity(b);
        o.need = b.need;
        o.paid = true;
        List<Integer> seat = new ArrayList<>(); // gracze, którzy nie zdążyli nawinąć, nie mają czego pokazać
        for (Battle.Turn t : b.turns) if (!seat.contains(t.who)) seat.add(t.who);
        if (seat.isEmpty()) return;
        for (int i : seat) { o.who.add(b.rappers.get(i).getUUID()); o.names.add(name(b.rappers.get(i))); }
        for (Battle.Turn t : b.turns) {
            Battle.Turn x = new Battle.Turn(seat.indexOf(t.who), t.round);
            x.words = t.words;
            x.onsets = t.onsets;
            o.turns.add(x);
            boolean done = t.take.isDone() && t.score.isDone(); // walka mogła się skończyć, zanim przyszła ostatnia ocena
            o.takes.add(done ? t.take.join() : new Judge.Take("", lang(), new double[0], b.bpm, BARS));
            o.scores.add(done ? t.score.join() : new Judge.Score(0, 0, 0, -1, -1, "", List.of(), new int[0][]));
        }
        for (ServerPlayer p : audience(b)) o.seen.add(p.getUUID());
        grade(o);
        o.result = won ? java.util.stream.IntStream.range(0, o.who.size()).boxed().max(Comparator.comparingDouble(i -> dealt.getOrDefault(o.who.get(i), 0.0))).orElse(-1) : -1; // przy kilku graczach wygrywa ten, kto zadał najwięcej
        o.respect = new int[o.who.size()];
        for (UUID u : o.who) o.before.add(players.get(u).peek(o.type.id()).copy());
        outcomes.addFirst(o);
        while (outcomes.size() > 30) outcomes.removeLast();
        history.put(o);
        b.clips.forEach((t, u) -> history.clip(o.no, t, u));
        sendResult(o, true);
    }

    /** Liczy wiersze wyniku i zwycięzcę z ocen wszystkich czwórek. */
    private void grade(Outcome o) {
        boolean duel = o.who.size() > 1;
        List<Judge.Score> s = new ArrayList<>(o.scores);
        // oceny modelu liczą się tylko, gdy ocenił wszystkie zwrotki, inaczej skale byłyby nierówne
        if (s.stream().anyMatch(x -> x.total() > 0 && x.punch() < 0)) s.replaceAll(Judge::withoutAi);
        o.rows.clear();
        o.points = new int[s.size()];
        o.result = -1;
        long top = 0;
        for (int i = 0; i < o.who.size(); i++) {
            String who = o.who.get(i).toString();
            JsonArray takes = new JsonArray();
            JsonArray missed = new JsonArray();
            boolean word = !o.needWord;
            int n = 0, best = -1, bestAt = 0;
            double[] sum = new double[5];
            for (int k = 0; k < o.turns.size(); k++) {
                Battle.Turn u = o.turns.get(k);
                if (u.who != i) continue;
                Judge.Take take = o.takes.get(k);
                Judge.Score x = s.get(k);
                int total = Judge.strict(x.total(), rules.strict);
                word |= Words.says(take.text(), take.lang(), o.type.words());
                if (o.giveRhyme && total > 0) {
                    String h = Words.hint(take.lang(), o.seed + u.round * 7);
                    if (!o.sheet.contains(o.who.get(i)) && !Words.saysWhole(take.text(), take.lang(), h)) { missed.add(h); total = Math.max(0, total - MISSED_RHYME); }
                }
                o.points[k] = total;
                double[] v = {total, x.rhymes(), x.flow(), x.sense(), x.punch()};
                for (int j = 0; j < 5; j++) sum[j] += v[j];
                if (total > best) { best = total; bestAt = n; }
                n++;
                JsonObject j = new JsonObject();
                j.addProperty("turn", k);
                j.addProperty("total", total);
                j.addProperty("rhymes", x.rhymes());
                j.addProperty("flow", x.flow());
                j.addProperty("comment", x.comment());
                j.addProperty("text", take.text());
                if (u.words != null) j.add("words", u.words);
                if (u.onsets != null) j.add("onsets", u.onsets);
                j.add("lines", Msg.GSON.toJsonTree(x.lines()));
                j.add("marks", Msg.GSON.toJsonTree(x.marks()));
                j.add("votes", Msg.GSON.toJsonTree(x.lines().stream().mapToInt(t -> lines.stream().filter(l -> l.who.equals(who) && l.text.equals(t)).mapToInt(l -> l.votes.size()).sum()).toArray()));
                takes.add(j);
            }
            JsonObject row = new JsonObject();
            String[] keys = {"total", "rhymes", "flow", "sense", "punch"};
            for (int j = 0; j < 5; j++) row.addProperty(keys[j], (int) Math.round(sum[j] / n));
            row.addProperty("name", o.names.get(i));
            row.addProperty("uuid", who);
            row.addProperty("word", word);
            row.addProperty("hidden", !shared(o.who.get(i)));
            row.add("missed", missed);
            row.addProperty("best", bestAt);
            row.add("takes", takes);
            o.rows.add(row);
            int total = row.get("total").getAsInt();
            if (!word || total == 0) continue;
            long key = duel ? total * 10_000L + row.get("rhymes").getAsInt() * 101L + row.get("flow").getAsInt() : total >= o.need ? 1 : 0;
            if (key > top) { top = key; o.result = i; }
            else if (key == top && key > 0) o.result = -1; // remis na szczycie
        }
    }

    /** Ustawia stan graczy według o.result. Przy zmianie wyniku najpierw cofa to, co dał poprzedni. */
    private void apply(Outcome o) {
        boolean duel = o.who.size() > 1;
        if (o.respect != null) tally(o, -1);
        o.respect = new int[o.who.size()];
        String key = o.mode == Battle.Mode.BLOCK ? o.type.id() : o.mode == Battle.Mode.MOB ? "mob:" + o.type.id() : "";
        if (o.firstBy >= 0) { players.get(o.who.get(o.firstBy)).firsts.remove(key); o.firstBy = -1; } // wynik się zmienił
        if (o.result >= 0 && !key.isEmpty() && first(key).isEmpty()) { players.get(o.who.get(o.result)).firsts.add(key); o.firstBy = o.result; }
        for (int i = 0; i < o.who.size(); i++) if (o.result == i && rules.ranks()) o.respect[i] = ranks.gain(o, i);
        o.counted = o.result;
        tally(o, 1);
        if (o.mode != Battle.Mode.BLOCK) return;
        for (int i = 0; i < o.who.size(); i++) {
            PlayerData d = players.get(o.who.get(i));
            PlayerData.State s = o.before.get(i).copy();
            d.types.put(o.type.id(), s);
            boolean won = o.result == i;
            if (!duel) {
                if (won) s.unlock();
                else { s.fails++; s.lostAt = o.at; s.solo = true; s.cd2 = false; }
            } else if (o.rematch) { // 0 = wyzywający, 1 = obrońca, który bloku nie traci w żadnym wypadku
                if (i == 0) {
                    s.lostTo = null;
                    if (won) s.unlock();
                    else if (o.result == 1) { s.lostAt = o.at; s.cd2 = true; s.solo = false; }
                } else if (won) s.x2 = true;
            } else if (won) s.unlock();
            else if (o.result >= 0) { s.lostAt = o.at; s.solo = false; s.lostTo = o.who.get(o.result).toString(); }
            if (won) s.paid = true;
            if (won) { ServerPlayer p = player(o.who.get(i)); if (p != null) run.event("unlock:" + o.type.id(), name(p)); }
        }
    }

    private void tally(Outcome o, int k) {
        boolean duel = o.who.size() > 1;
        for (int i = 0; i < o.who.size(); i++) {
            PlayerData d = players.get(o.who.get(i));
            boolean won = o.counted == i;
            d.stats.respect += k * o.respect[i];
            if (duel) { d.stats.duels += k; if (won) d.stats.duelWins += k; }
            else if (o.mode == Battle.Mode.MOB) { if (won) d.stats.mobs += k; }
            else { d.stats.solos += k; if (won) d.stats.soloWins += k; }
            if (duel && won) for (UUID u : o.who) if (!u.equals(o.who.get(i))) d.beaten.merge(u.toString(), k, Integer::sum);
        }
    }

    private void announce(Outcome o) {
        BlockTypes.Type t = o.type;
        String w = o.result < 0 ? "" : o.names.get(o.result), me = o.names.getFirst(), r = o.result < 0 || o.respect[o.result] == 0 ? "" : " +" + o.respect[o.result] + " Respect" + (o.firstBy >= 0 && rules.firstBonus > 1 ? " (x" + rules.firstBonus + ")." : ".");
        boolean solo = o.who.size() == 1, word = o.rows.getFirst().get("word").getAsBoolean();
        if (o.mode == Battle.Mode.BLOCK && solo && o.result < 0) {
            int n = (int) Math.round(rules.threshold[t.tier()] * Math.pow(0.9, players.get(o.who.getFirst()).peek(t.id()).fails));
            if (!word) tellBattle(o.who, me + ": nie padło słowo " + t.pl() + ". Następny próg: " + n, me + " never said: " + t.en() + ". Next target: " + n);
            else tellBattle(o.who, me + ": próg " + o.need + " nieprzebity. Następny próg: " + n, me + " missed the target of " + o.need + ". Next target: " + n);
        } else if (o.mode == Battle.Mode.BLOCK && o.result < 0) tellBattle(o.who, "Nikt nie wygrywa: " + t.pl() + " zostaje jak było.", "Nobody wins: " + t.en() + " stays as it was.");
        else if (o.mode == Battle.Mode.BLOCK && o.rematch && o.result == 1) tellBattle(o.who, w + " broni: " + t.pl() + "! Od teraz ma podwójny drop." + r, w + " defends " + t.en() + "! Double drop from now on." + r);
        else if (o.mode == Battle.Mode.BLOCK) tellBattle(o.who, w + " odblokowuje: " + t.pl() + "!" + (o.firstBy >= 0 ? " Pierwszy na serwerze!" : "") + r, w + " unlocks: " + t.en() + "!" + (o.firstBy >= 0 ? " First on the server!" : "") + r);
        else if (o.mode == Battle.Mode.MOB && o.firstBy >= 0) tellBattle(o.who, me + " pierwszy na serwerze przegaduje: " + t.pl() + "!" + r, me + " is the first on the server to out-rap: " + t.en() + "!" + r);
        else if (solo) tellBattle(o.who, me + (o.result < 0 ? " przegrywa: " : " wygrywa: ") + t.pl() + " (" + o.total(0) + (o.need > 1 ? "/" + o.need : "") + ")." + r, me + (o.result < 0 ? " loses: " : " wins: ") + t.en() + " (" + o.total(0) + (o.need > 1 ? "/" + o.need : "") + ")." + r);
        else tellBattle(o.who, t.pl() + ": " + (o.result < 0 ? "remis, nikt nie wygrywa." : "wygrywa " + w + "!" + r), t.en() + ": " + (o.result < 0 ? "a tie, nobody wins." : w + " wins!" + r));
    }

    /** Ostatnia bitwa, w której ten gracz brał udział albo ją oglądał. */
    Outcome last(ServerPlayer p) { return outcomes.stream().filter(o -> o.who.contains(p.getUUID()) || o.seen.contains(p.getUUID())).findFirst().orElse(null); }

    /** quiet = tylko odświeżenie danych w menu, bez pokazywania wyników od nowa. */
    private void sendResult(Outcome o, boolean quiet) {
        for (ServerPlayer p : online()) {
            if (last(p) != o) continue;
            boolean in = o.who.contains(p.getUUID());
            send(p, Msg.of("result", "no", o.no, "mode", o.mode.name(), "beat", o.beat, "bpm", o.bpm, "seed", o.seed, "bars", BARS, "type", o.type.id(), "block", o.type.name(ui(p)), "item", o.type.icon(), "need", o.need, "foe", foe(o.who.size() > 1, o.foe, o.type, o.need, p),
                "result", o.result, "rows", o.rows, "quiet", quiet, "edit", !o.paid && (in || o.who.size() == 1), "respect", o.respect, "rematch", in && o.mode == Battle.Mode.BLOCK && canRematch(data(p).peek(o.type.id())),
                "ask", o.plan == null ? "" : tr(p, o.plan.pl(), o.plan.en()), "agree", o.plan == null ? 0 : o.plan.yes().size(), "of", jury(o).size(), "agreed", o.plan != null && o.plan.yes().contains(p.getUUID())));
        }
    }

    /** Pisanka: na ustawce jest stawką, a w bitwie każda odkrywa kolejny wers gotowej zwrotki i rymy do niego. */
    void note(ServerPlayer p, ItemStack s) {
        if (!rules.notes()) { tell(p, "Pisanki są wyłączone.", "Cheat sheets are off."); return; }
        Battle b = of(p);
        if (b == null) {
            if (!meetups.stake(p, s)) tell(p, "Użyj Pisanki w trakcie bitwy albo postaw ją na ustawce.", "Use the cheat sheet during a battle or put it up at a meetup.");
            return;
        }
        int round = b.turn < 0 || b.turn >= b.turns.size() ? 0 : b.now().round;
        String w = !b.needWord && b.giveRhyme ? Words.hint(lang(), b.seed + round * 7) : b.type.name(lang());
        int n = b.sheets.getOrDefault(p.getUUID(), 0);
        if (n >= 4) { tell(p, "Masz już całą zwrotkę, więcej Pisanek w tej bitwie nie trzeba.", "You already have the full verse, no more sheets needed in this battle."); return; }
        b.sheets.put(p.getUUID(), ++n);
        String[] verse = Texts.sheet(b.type.id(), lang(), b.seed + b.index(p));
        if (n % 2 == 1) w = verse[n - 1].substring(verse[n - 1].lastIndexOf(' ') + 1); // do tego wersu trzeba dorymować następny
        Rhymes.Tip t = Rhymes.suggest(lang(), w);
        s.shrink(1);
        send(p, Msg.of("note", "word", w, "rhymes", t.rhymes(), "near", t.near(), "lines", List.of(verse).subList(0, n)));
    }

    /** Portal do zablokowanego wymiaru nie działa. Powrót do zwykłego świata działa zawsze. */
    public boolean mayEnter(ServerPlayer p, net.minecraft.world.level.block.Portal portal) {
        String id = portal instanceof net.minecraft.world.level.block.EndPortalBlock ? "end" : portal instanceof net.minecraft.world.level.block.NetherPortalBlock ? "nether" : "";
        if (id.isEmpty() || !rules.gates() || p.isCreative() || p.level().dimension() != net.minecraft.world.level.Level.OVERWORLD || data(p).peek(id).unlocked) return true;
        BlockTypes.Type t = BlockTypes.ALL.get(id);
        if (now() % 20 == 0) p.sendOverlayMessage(Component.literal(tr(p, t.pl() + " jest zablokowany. Spójrz na portal i wciśnij [R].", t.en() + " is locked. Look at the portal and press [R].")).withStyle(ChatFormatting.RED));
        return false;
    }

    // ---- poprawki za zgodą wszystkich ----

    /** Kto musi się zgodzić: uczestnicy bitwy, a przy solo wszyscy na serwerze. Kto wyszedł, tego nie pytamy. */
    private List<ServerPlayer> jury(Outcome o) { return online().stream().filter(p -> o.who.size() == 1 || o.who.contains(p.getUUID())).toList(); }

    private void propose(ServerPlayer p, Outcome o, String key, String pl, String en, Runnable run) {
        if (jury(o).stream().noneMatch(x -> x == p)) { tell(p, "Zmiany proponują tylko uczestnicy tej bitwy.", "Only players from this battle can suggest changes."); return; }
        if (o.plan == null || !o.plan.key().equals(key)) o.plan = new Outcome.Plan(key, pl, en, run, new HashSet<>());
        o.plan.yes().add(p.getUUID());
        for (ServerPlayer x : jury(o)) if (!o.plan.yes().contains(x.getUUID())) x.sendSystemMessage(Component.literal("♪ " + tr(x, name(p) + " proponuje zmianę: " + pl + ". ", name(p) + " suggests a change: " + en + ". "))
            .withStyle(ChatFormatting.GOLD).append(key(tr(x, "[K] Bitwy, Zgadzam się", "[K] Battles, Agree"))));
        if (!settled(o)) { tell(p, "Propozycja wysłana. Wejdzie, gdy zgodzą się wszyscy.", "Proposal sent. It applies once everyone agrees."); sendResult(o, true); }
    }

    /** Zgoda na ostatnią propozycję. */
    void agree(ServerPlayer p) {
        Outcome o = last(p);
        if (o == null || o.plan == null || !jury(o).contains(p)) { tell(p, "Nie ma propozycji do przyjęcia.", "There is no proposal to accept."); return; }
        o.plan.yes().add(p.getUUID());
        if (!settled(o)) sendResult(o, true);
    }

    private boolean settled(Outcome o) {
        if (o.plan == null || o.paid || !jury(o).stream().allMatch(x -> o.plan.yes().contains(x.getUUID()))) return false;
        Runnable r = o.plan.run();
        o.plan = null;
        r.run();
        return true;
    }

    /** Propozycja innego wyniku. r = -1: nikt. */
    void verdict(ServerPlayer p, int r, boolean force) {
        Outcome o = last(p);
        if (o == null || r < -1 || r >= o.who.size()) { tell(p, "Nie ma wyniku do zmiany.", "There is no result to change."); return; }
        if (o.paid) { tell(p, "Tego wyniku nie da się już zmienić, nagroda jest wydana.", "This result can't change anymore, the prize has been paid out."); return; }
        if (r == o.result) { tell(p, "Ten wynik już obowiązuje.", "That is already the result."); return; }
        boolean duel = o.who.size() > 1;
        String pl = r < 0 ? duel ? "nikt nie wygrywa" : "niezaliczone" : duel ? "wygrywa " + o.names.get(r) : "zaliczone", en = r < 0 ? duel ? "nobody wins" : "failed" : duel ? o.names.get(r) + " wins" : "passed";
        Runnable run = () -> { o.result = r; changed(o, pl, en); };
        if (force) run.run(); else propose(p, o, "r" + r, pl, en, run);
    }

    private void changed(Outcome o, String pl, String en) {
        o.changed = true;
        o.plan = null;
        apply(o);
        if (o.late) settle(o);
        history.put(o);
        tellAll("Zmiana wyniku (" + o.type.pl() + "): " + pl + ".", "Result changed (" + o.type.en() + "): " + en + ".");
        sendResult(o, true);
        syncAll();
        save();
    }

    /** Głos na wers z ostatniej bitwy; drugi raz = cofnięcie. Na swoje się nie głosuje. */
    private void vote(ServerPlayer p, int row, int take, int line) {
        Outcome o = last(p);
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

    /** id = typ bloku, rodzaj moba albo "all", who = gracz, którego to dotyczy. Wspólne dla komend i zakładki w menu. */
    void test(ServerPlayer p, String op, String id, ServerPlayer who) {
        if (!canEdit(p)) { tell(p, "To mogą tylko host i operatorzy.", "Only the host and operators can do that."); return; }
        if (who == null) who = p;
        List<BlockTypes.Type> t = id.equals("all") ? List.copyOf(BlockTypes.ALL.values()) : BlockTypes.ALL.containsKey(id) ? List.of(BlockTypes.ALL.get(id)) : List.of();
        PlayerData d = data(who);
        Battle run = of(who) != null ? of(who) : battles.isEmpty() ? null : battles.getLast();
        String n = name(who);
        switch (op) {
            case "unlock" -> { for (BlockTypes.Type x : t) d.at(x.id()).unlock(); tell(p, "Odblokowane: " + n, "Unlocked for " + n); }
            case "lock" -> { for (BlockTypes.Type x : t) { d.types.remove(x.id()); d.firsts.remove(x.id()); } tell(p, "Zablokowane od zera: " + n, "Locked and reset for " + n); }
            case "cooldown" -> {
                for (PlayerData.State s : d.types.values()) { s.lostAt = null; s.cd2 = false; s.contested = false; s.fails = 0; }
                tell(p, "Cooldowny i próby wyczyszczone: " + n, "Cooldowns and attempts cleared for " + n);
            }
            case "battle" -> {
                if (t.isEmpty()) return;
                Battle b = new Battle(counter++, t.getFirst(), Battle.Mode.BLOCK, false, rules);
                for (ServerPlayer o : online()) if (free(o)) b.rappers.add(o);
                if (b.rappers.isEmpty()) { String[] no = notReady(p); if (no != null) tell(p, no[0], no[1]); return; }
                battles.add(b);
                begin(b);
            }
            case "win" -> {
                if (run == null) { if (last(p) != null) verdict(p, last(p).who.indexOf(who.getUUID()), true); return; }
                if (run.mode == Battle.Mode.BOSS) { bosses.kill(run, who); return; }
                if (!run.has(who)) { tell(p, n + " nie bierze udziału w tej bitwie.", n + " is not in this battle."); return; }
                if (run.turns.isEmpty()) begin(run);
                run.forced = run.index(who);
                for (Battle.Turn x : run.turns) if (!x.take.isDone()) { // brakujące czwórki dostają udawany wynik
                    boolean w = x.who == run.forced;
                    String line = tr(p, "wers na próbę numer ", "test line number ");
                    x.score = CompletableFuture.completedFuture(new Judge.Score(w ? 78 : 46, w ? 80 : 40, w ? 75 : 50, -1, -1, "Test", List.of(line + 1, line + 2, line + 3, line + 4), new int[][]{{}, {}, {}, {}}));
                    x.take.complete(new Judge.Take("", lang(), new double[0], run.bpm, BARS));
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
            case "admin" -> { d.admin ^= true; tell(p, n + (d.admin ? " zarządza teraz modem." : " nie zarządza już modem."), n + (d.admin ? " is now a mod admin." : " is no longer a mod admin.")); }
            case "respect" -> { d.stats.respect += 50; tell(p, "+50 Respectu: " + n, "+50 Respect for " + n); }
            case "reset" -> { d.stats.respect = d.stats.spent = 0; d.beaten.clear(); d.tree.clear(); d.picks = 0; d.hearts = 0; stakes.hearts(who); tell(p, "Respect, drzewko i serca od zera: " + n, "Respect, tree and hearts reset for " + n); }
            case "pick" -> { d.picks++; tell(p, "Darmowy wybór w drzewku: " + n, "Free tree pick for " + n); }
            case "mob" -> mobs.summon(who, id);
            case "boss" -> bosses.summon(who, id);
            case "meetup" -> meetups.start(true);
            case "meetupnow" -> meetups.hurry();
            case "note" -> give(who, Items.note(ui(who)));
            case "creeper" -> give(who, Items.creeper(ui(who)));
            case "heart" -> { d.hearts = d.hearts <= -Stakes.MAX ? Stakes.MAX : d.hearts - 1; stakes.hearts(who); tell(p, n + ": serca " + d.hearts, n + ": hearts " + d.hearts); }
            case "chest" -> chests.clear(who);
            case "run" -> this.run.command(p, "start", "");
            case "runreset" -> this.run.command(p, "reset", "");
            default -> {}
        }
        syncAll();
        save();
    }

    static void give(ServerPlayer p, ItemStack s) { if (!p.getInventory().add(s)) Block.popResource(p.level(), p.blockPosition(), s); }

    /** Przerywa bitwę bez kary i bez zużycia kontestowania. */
    void cancel(Battle b) {
        List<ServerPlayer> a = audience(b);
        battles.remove(b);
        if (b.mode == Battle.Mode.BLOCK && !b.rematch) for (ServerPlayer r : b.rappers) data(r).at(b.type.id()).contested = false;
        b.undo.run();
        for (ServerPlayer p : a) send(p, Msg.of("clear"));
    }

    void left(ServerPlayer p) {
        ready.remove(p.getUUID());
        asks.removeIf(a -> a.from.equals(p.getUUID()) || a.to.equals(p.getUUID()));
        for (Battle b : battles) { b.seen.remove(p.getUUID()); b.rivals.remove(p.getUUID()); }
        for (Outcome o : List.copyOf(outcomes)) if (!o.paid && o.mode == Battle.Mode.STAKE && o.who.contains(p.getUUID())) settle(o); // stawka musi dojść, zanim gracz zniknie
        Battle b = of(p);
        if (b == null) { after(1, () -> outcomes.stream().filter(o -> o.plan != null).toList().forEach(this::settled)); return; }
        if (b.mode == Battle.Mode.BOSS) return; // reszta ekipy walczy dalej
        cancel(b);
        tellBattle(ids(b), name(p) + " wyszedł, bitwa przerwana.", name(p) + " left, battle cancelled.");
    }

    void stop() {
        for (Battle b : List.copyOf(battles)) cancel(b);
        for (Later l : List.copyOf(later)) { later.remove(l); l.run.run(); } // stawki i nagrody muszą dojść przed zapisem świata
        meetups.stop();
        save();
        history.close();
    }

    void joined(ServerPlayer p) {
        if (data(p).joined == 0) data(p).joined = System.currentTimeMillis();
        sync(p);
        after(2, this::syncAll); // dopiero teraz gracz jest na liście, więc ranking i tytuły u wszystkich się zgadzają
        stakes.hearts(p);
        if (of(p) == null && (data(p).home != null || Arena.in(p.level()))) after(1, () -> Arena.home(this, p)); // walka skończyła się bez niego
        run.send(p);
        meetups.send(p);
    }

    // ---- pakiety od klienta ----

    void receive(ServerPlayer p, Msg m) {
        try {
            JsonObject o = m.data();
            switch (o.get("t").getAsString()) {
                case "ready" -> { ready.add(p.getUUID()); ui(p, o); }
                case "notready" -> { ready.remove(p.getUUID()); ui(p, o); }
                case "ui" -> { ui(p, o); sync(p); }
                case "test" -> test(p, o.get("op").getAsString(), o.get("id").getAsString(), player(UUID.fromString(o.get("who").getAsString())));
                case "rap" -> press(p);
                case "rematch" -> rematch(p, o.get("id").getAsString());
                case "sync" -> sync(p);
                case "verdict" -> verdict(p, o.get("r").getAsInt(), false);
                case "agree" -> agree(p);
                case "history" -> history.page(p, o.get("who").getAsString(), o.get("page").getAsInt());
                case "open" -> history.open(p, o.get("no").getAsInt());
                case "listen" -> history.listen(p, o.get("no").getAsInt(), o.get("turn").getAsInt());
                case "feedback" -> history.feedback(p, o.get("no").getAsInt(), o.get("text").getAsString());
                case "pair" -> history.pair(p);
                case "compare" -> history.compare(p, o.get("noA").getAsInt(), o.get("turnA").getAsInt(), o.get("noB").getAsInt(), o.get("turnB").getAsInt(), o.get("pick").getAsInt());
                case "chest" -> chests.edit(p, o);
                case "tree" -> tree.buy(p, o.get("id").getAsString());
                case "stake" -> stakes.challenge(p, player(UUID.fromString(o.get("who").getAsString())), o.get("give").getAsString().equals("item"), o.get("take").getAsString().equals("item"));
                case "run" -> run.command(p, o.get("op").getAsString(), o.get("name").getAsString());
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
                    b.turns.get(k).onsets = o.get("onsets");
                    if (o.has("words") && o.get("words").toString().length() < 6000) b.turns.get(k).words = o.get("words");
                    b.turns.get(k).take.complete(new Judge.Take(text.substring(0, Math.min(1500, text.length())), lang(), on, b.bpm, BARS));
                }
                case "rules" -> {
                    if (!canEdit(p)) return;
                    Rules n = Msg.GSON.fromJson(o.get("rules"), Rules.class);
                    n.ollamaUrl = rules.ollamaUrl; // adres tylko z pliku na serwerze
                    n.ollamaModel = rules.ollamaModel;
                    n.clamp();
                    rules = n;
                    online().forEach(stakes::hearts);
                    write(rulesFile, rules);
                    syncAll();
                }
                default -> {}
            }
        } catch (RuntimeException e) { RhymeMod.LOG.warn("Zły pakiet od {}: {}", name(p), e.toString()); }
    }

    /** Nagranie własnej czwórki z trwającej albo ostatniej bitwy, do historii serwera. */
    void clip(ServerPlayer p, Clip c) {
        if (!shared(p.getUUID())) return;
        Battle b = of(p);
        if (b != null && b.no == c.battle() && c.turn() >= 0 && c.turn() < b.turns.size() && b.turns.get(c.turn()).who == b.index(p)) { b.clips.put(c.turn(), c.audio()); return; }
        Outcome o = last(p);
        if (o != null && o.no == c.battle() && c.turn() >= 0 && c.turn() < o.turns.size() && o.who.get(o.turns.get(c.turn()).who).equals(p.getUUID())) history.clip(o.no, c.turn(), c.audio());
    }

    /** Głos na żywo: w trakcie nawijki słyszy go publiczność tej bitwy, a zwykła rozmowa idzie do graczy w pobliżu. */
    void voice(ServerPlayer p, Voice v) {
        if (!rules.voice || v.audio().length > Voice.MAX) return;
        Voice out = new Voice(p.getUUID(), v.battle(), v.at(), v.audio());
        List<ServerPlayer> to;
        if (v.battle() != 0) {
            Battle b = of(p);
            if (b == null || b.no != v.battle() || b.phase != Battle.Phase.RAP || b.now().who != b.index(p)) return;
            to = audience(b);
        } else to = online().stream().filter(x -> x.level() == p.level() && x.distanceTo(p) < rules.range).toList();
        for (ServerPlayer x : to) if (x != p && ServerPlayNetworking.canSend(x, Voice.TYPE)) ServerPlayNetworking.send(x, out);
    }
}
