package rymcraft;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.*;

/** Przedmioty moda: zwykłe itemy z dopiskiem w danych, więc nie wymagają nowych rejestracji ani tekstur. */
public final class Items {
    private static final String KEY = "rymcraft";
    public static final String NOTE = "note", CREEPER = "creeper";

    /** Rodzaj przedmiotu moda albo pusty tekst. Działa po obu stronach. */
    public static String kind(ItemStack s) {
        CustomData d = s.get(DataComponents.CUSTOM_DATA);
        return d == null ? "" : d.copyTag().getStringOr(KEY, "");
    }

    private static ItemStack make(Item i, String kind, ChatFormatting color, String name, String lore) {
        ItemStack s = new ItemStack(i);
        CompoundTag t = new CompoundTag();
        t.putString(KEY, kind);
        CustomData.set(DataComponents.CUSTOM_DATA, s, t);
        s.set(DataComponents.CUSTOM_NAME, Component.literal(name).withStyle(x -> x.withColor(color).withItalic(false)));
        s.set(DataComponents.LORE, new ItemLore(List.of(Component.literal(lore).withStyle(x -> x.withColor(ChatFormatting.GRAY).withItalic(false)))));
        return s;
    }

    static ItemStack note(String lang) {
        return lang.equals("en") ? make(net.minecraft.world.item.Items.PAPER, NOTE, ChatFormatting.GOLD, "Cheat sheet", "Right-click in a battle: a ready line and rhymes for it. Four make a full verse")
            : make(net.minecraft.world.item.Items.PAPER, NOTE, ChatFormatting.GOLD, "Pisanka", "Prawy klik w bitwie: gotowy wers i rymy do niego. Cztery to cała zwrotka");
    }

    static ItemStack creeper(String lang) {
        return lang.equals("en") ? make(net.minecraft.world.item.Items.CREEPER_HEAD, CREEPER, ChatFormatting.GREEN, "Disarmed creeper", "Right-click throws it. On your head: Shift+R")
            : make(net.minecraft.world.item.Items.CREEPER_HEAD, CREEPER, ChatFormatting.GREEN, "Rozbrojony creeper", "Prawy klik rzuca. Z głowy: Shift+R");
    }
}
