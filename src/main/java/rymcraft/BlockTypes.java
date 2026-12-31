package rymcraft;

import java.util.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/** Zablokowane typy bloków. Wszystko spoza tej listy działa normalnie. Żeby dodać blok, dopisz linijkę. */
public final class BlockTypes {
    /** tier: 0 łatwy, 1 średni, 2 trudny, 3 hardkor. topic = początki słów "na temat". */
    public record Type(String id, int tier, String pl, String en, List<String> topic, String icon) {
        public String name(String lang) { return lang.equals("en") ? en : pl; }
    }

    public static final Map<String, Type> ALL = new LinkedHashMap<>();
    private static final Map<String, Type> BY_BLOCK = new HashMap<>();

    static {
        String wood = "drew drzew las siekier desk pień kor liś gałę wood tree log axe forest plank bark leaf chop";
        String mine = "kilof kop jaskini rud piec skał pickaxe mine mining cave ore dig furnace rock";
        add("oak", 0, "Dąb", "Oak", wood + " dąb dęb oak", "oak_log oak_wood stripped_oak_log stripped_oak_wood");
        add("birch", 0, "Brzoza", "Birch", wood + " brz birch white biał", "birch_log birch_wood stripped_birch_log stripped_birch_wood");
        add("spruce", 0, "Świerk", "Spruce", wood + " świerk choin spruce pine", "spruce_log spruce_wood stripped_spruce_log stripped_spruce_wood");
        add("dirt", 0, "Ziemia", "Dirt", "ziem traw łopat grun gleb brud błot kop dirt grass ground mud soil shovel dig earth", "dirt grass_block coarse_dirt");
        add("sand", 0, "Piasek", "Sand", "pias plaż pustyn szkł łopat sand beach desert glass shovel sun", "sand red_sand");
        add("stone", 1, "Kamień", "Stone", mine + " kamie kamo stone rock hard tward", "stone cobblestone deepslate cobbled_deepslate");
        add("coal", 1, "Węgiel", "Coal", mine + " węgl węgi czarn ogień ogni pal coal black fire burn torch", "coal_ore deepslate_coal_ore");
        add("iron", 1, "Żelazo", "Iron", mine + " żela stal zbroj miecz metal iron steel armor sword", "iron_ore deepslate_iron_ore");
        add("gold", 2, "Złoto", "Gold", mine + " złot bogat błysz sztab gold rich shin chain", "gold_ore deepslate_gold_ore");
        add("redstone", 2, "Redstone", "Redstone", mine + " redst czerw prąd kabl red power wire circuit", "redstone_ore deepslate_redstone_ore");
        add("diamond", 3, "Diament", "Diamond", mine + " diam błysz skarb niebies diamond shin treasure blue ice", "diamond_ore deepslate_diamond_ore");
    }

    private static void add(String id, int tier, String pl, String en, String topic, String blocks) {
        Type t = new Type(id, tier, pl, en, List.of(topic.split(" ")), "minecraft:" + blocks.split(" ")[0]);
        ALL.put(id, t);
        for (String b : blocks.split(" ")) BY_BLOCK.put("minecraft:" + b, t);
    }

    public static Type of(BlockState s) { return BY_BLOCK.get(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString()); }
}
