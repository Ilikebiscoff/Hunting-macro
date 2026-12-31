package com.nablzz.addons.flint;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;

import java.util.function.Predicate;

/** Finds SkyBlock items in the hotbar by their id. */
final class Items {
    private Items() {}

    static final String FLINT_SHOVEL = "FLINT_SHOVEL", ROGUE_SWORD = "ROGUE_SWORD";

    /** SkyBlock id such as FLINT_SHOVEL, or "" for anything else. */
    static String id(ItemStack st) {
        var data = st.get(DataComponents.CUSTOM_DATA);
        return data == null ? "" : data.copyTag().getStringOr("id", "");
    }

    private static int find(LocalPlayer p, Predicate<ItemStack> test) {
        for (int i = 0; i < 9; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty() && test.test(st)) return i;
        }
        return -1;
    }

    static int find(LocalPlayer p, String id) {
        return find(p, st -> id(st).equals(id));
    }

    /** The Flint Shovel, or any other shovel when that is allowed. -1 when there is none. */
    static int shovel(LocalPlayer p) {
        int s = find(p, FLINT_SHOVEL);
        return s >= 0 || !Config.anyTool ? s : find(p, st -> st.is(net.minecraft.tags.ItemTags.SHOVELS));
    }

    static boolean hasFlintShovel(LocalPlayer p) {
        return find(p, FLINT_SHOVEL) >= 0;
    }
}
