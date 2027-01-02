package rymcraft;

import com.google.gson.*;
import com.google.gson.reflect.TypeToken;
import java.nio.file.*;
import java.util.*;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Drzewko craftingów kupowane za Respect. Zawartość jest w config/rymcraft-drzewko.json, więc da się ją zmienić bez ruszania kodu. */
public final class Tree {
    /** branch 0 narzędzia, 1 walka, 2 magia i podróże, 3 tylko z ustawek. after = pole, które trzeba mieć wcześniej. */
    static class Node {
        String id, after, pl, en, icon;
        int branch, cost;
        List<String> items;
        Node(String id, int branch, int cost, String after, String pl, String en, String items) {
            this.id = id; this.branch = branch; this.cost = cost; this.after = after; this.pl = pl; this.en = en;
            this.items = List.of(items.split(" "));
            icon = this.items.getFirst();
        }
    }

    private static List<Node> draft() {
        return List.of(
            new Node("automaty", 0, 30, "", "Automaty", "Machines", "piston sticky_piston hopper dispenser dropper observer crafter"),
            new Node("diament", 0, 80, "automaty", "Diamentowe narzędzia", "Diamond tools", "diamond_pickaxe diamond_axe diamond_shovel diamond_hoe"),
            new Node("netheryt", 0, 150, "diament", "Netherytowe narzędzia", "Netherite tools", "netherite_pickaxe netherite_axe netherite_shovel netherite_hoe"),
            new Node("dystans", 1, 30, "", "Kusza i TNT", "Crossbow and TNT", "crossbow tnt spectral_arrow"),
            new Node("zbroja", 1, 90, "dystans", "Diamentowa zbroja", "Diamond armor", "diamond_chestplate diamond_helmet diamond_leggings diamond_boots diamond_sword"),
            new Node("netherzbroja", 1, 170, "zbroja", "Netherytowa zbroja", "Netherite armor", "netherite_chestplate netherite_helmet netherite_leggings netherite_boots netherite_sword"),
            new Node("czary", 2, 40, "", "Zaklęcia", "Enchanting", "enchanting_table anvil"),
            new Node("mikstury", 2, 80, "czary", "Mikstury i jabłka", "Potions and apples", "brewing_stand golden_apple ender_chest"),
            new Node("podroze", 2, 140, "mikstury", "Podróże", "Travel", "shulker_box firework_rocket lodestone beacon"),
            new Node("buzdygan", 3, 0, "", "Buzdygan", "Mace", "mace"),
            new Node("kompas", 3, 0, "", "Kompas powrotu", "Recovery compass", "recovery_compass"),
            new Node("kotwica", 3, 0, "", "Kotwica odrodzenia", "Respawn anchor", "respawn_anchor"));
    }

    private final Game g;
    private final List<Node> nodes = new ArrayList<>();
    private final Map<String, Node> byItem = new HashMap<>();

    Tree(Game g) {
        this.g = g;
        Path f = FabricLoader.getInstance().getConfigDir().resolve("rymcraft-drzewko.json");
        try {
            if (!Files.exists(f)) Game.write(f, draft());
            List<Node> l = new Gson().fromJson(Files.readString(f), new TypeToken<List<Node>>() {}.getType());
            for (Node n : l) if (n.id != null && n.items != null && !n.items.isEmpty()) {
                if (n.after == null) n.after = "";
                if (n.icon == null) n.icon = n.items.getFirst();
                if (n.pl == null) n.pl = n.id;
                if (n.en == null) n.en = n.pl;
                nodes.add(n);
            }
        } catch (Exception e) {
            RhymeMod.LOG.error("Nie udało się wczytać drzewka, używam domyślnego", e);
            nodes.clear();
            nodes.addAll(draft());
        }
        for (Node n : nodes) for (String i : n.items) byItem.put("minecraft:" + i, n);
    }

    boolean has(ItemStack s) { return g.rules.tree() && byItem.containsKey(BuiltInRegistries.ITEM.getKey(s.getItem()).toString()); }

    /** Czy gracz może wziąć to ze stołu. Gdy nie, mówi mu, czego brakuje. */
    public boolean mayCraft(ServerPlayer p, ItemStack s) {
        if (s.isEmpty() || !g.rules.tree() || p.isCreative()) return true;
        Node n = byItem.get(BuiltInRegistries.ITEM.getKey(s.getItem()).toString());
        if (n == null || g.data(p).tree.contains(n.id)) return true;
        g.send(p, Msg.of("toast", "title", g.tr(p, "Zablokowane w drzewku", "Locked in the tree"), "text", g.tr(p, n.pl + (n.branch == 3 ? ": tylko z ustawki" : ": " + n.cost + " Respectu, menu K"), n.en + (n.branch == 3 ? ": meetups only" : ": " + n.cost + " Respect, menu K"))));
        return false;
    }

    /** Darmowy wybór z ustawki bierze dowolne pole, za Respect po kolei i bez tych z ustawek. */
    void buy(ServerPlayer p, String id) {
        PlayerData d = g.data(p);
        Node n = nodes.stream().filter(x -> x.id.equals(id)).findFirst().orElse(null);
        if (n == null || d.tree.contains(id) || !g.rules.tree()) return;
        int have = d.stats.respect - d.stats.spent;
        boolean ready = n.after.isEmpty() || d.tree.contains(n.after);
        if (n.branch != 3 && ready && have >= n.cost) d.stats.spent += n.cost;
        else if (d.picks > 0) d.picks--;
        else {
            if (n.branch == 3) g.tell(p, "To pole zdobywa się tylko na ustawkach.", "You can only get this one at a meetup.");
            else if (!ready) g.tell(p, "Najpierw poprzednie pole w tej gałęzi.", "Get the previous one in this branch first.");
            else g.tell(p, "Brakuje Ci " + (n.cost - have) + " Respectu.", "You need " + (n.cost - have) + " more Respect.");
            return;
        }
        d.tree.add(id);
        g.tellAll(Game.name(p) + " odblokowuje w drzewku: " + n.pl + ".", Game.name(p) + " unlocks in the tree: " + n.en + ".");
        g.syncAll();
        g.save();
    }

    List<Object> view(PlayerData d) {
        List<Object> r = new ArrayList<>();
        if (g.rules.tree()) for (Node n : nodes) r.add(Map.of("id", n.id, "branch", n.branch, "cost", n.cost, "after", n.after, "pl", n.pl, "en", n.en, "items", n.items, "icon", "minecraft:" + n.icon, "open", d.tree.contains(n.id)));
        return r;
    }
}
