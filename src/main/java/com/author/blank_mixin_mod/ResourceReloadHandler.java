package com.author.blank_mixin_mod;

import com.author.blank_mixin_mod.mixin.ReloadableServerResourcesAccessor;
import com.mojang.logging.LogUtils;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraftforge.event.AddReloadListenerEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Event handler for registering our custom reload listener
 */
@Mod.EventBusSubscriber(modid = BlankMixinMod.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public class ResourceReloadHandler {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Register our custom loot table listener
     * This runs AFTER the vanilla LootDataManager has loaded
     */
    @SubscribeEvent(priority = EventPriority.LOWEST) // Run last to ensure LootDataManager is already registered
    public static void onAddReloadListener(AddReloadListenerEvent event) {
        LOGGER.info("Registering SkippedLootTableListener");

        try {
            // Get the LootDataManager from ReloadableServerResources
            LootDataManager lootDataManager = getLootDataManager(event);

            if (lootDataManager != null) {
                // Create and register our listener
                SkippedLootTableListener listener = new SkippedLootTableListener(lootDataManager);
                event.addListener(listener);

                LOGGER.info("Successfully registered SkippedLootTableListener");
            } else {
                LOGGER.error("Failed to get LootDataManager - skipped table detection will not work");
            }
        } catch (Exception e) {
            LOGGER.error("Error registering SkippedLootTableListener", e);
        }
    }

    /**
     * Extract the LootDataManager from the reload event using accessor mixin
     * We need this to compare our scanned tables with what actually loaded
     */
    private static LootDataManager getLootDataManager(AddReloadListenerEvent event) {
        Object dataPackResources = event.getServerResources();

        if (dataPackResources instanceof ReloadableServerResources serverResources) {
            // Use accessor mixin to access the private lootData field
            if (serverResources instanceof ReloadableServerResourcesAccessor accessor) {
                return accessor.getLootData();
            } else {
                LOGGER.error("ReloadableServerResources does not implement accessor mixin!");
            }
        } else {
            LOGGER.warn("ServerResources is not an instance of ReloadableServerResources");
        }

        return null;
    }
}
