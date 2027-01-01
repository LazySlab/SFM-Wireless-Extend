package dev.sfmwirelessextend.registry;

import dev.sfmwirelessextend.SfmWirelessExtend;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;

public final class ModCreativeTabs {
    public static final CreativeModeTab MAIN = new CreativeModeTab(SfmWirelessExtend.MOD_ID) {
        @Override
        public ItemStack makeIcon() {
            return ModItems.WIRELESS_ANTENNA.get().getDefaultInstance();
        }
    };

    private ModCreativeTabs() {
    }
}
