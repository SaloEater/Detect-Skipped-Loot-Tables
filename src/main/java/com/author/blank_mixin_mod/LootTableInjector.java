package com.author.blank_mixin_mod;

import com.google.common.collect.ImmutableMap;
import com.google.common.collect.ImmutableMultimap;
import com.google.common.collect.Multimap;
import com.mojang.logging.LogUtils;
import com.author.blank_mixin_mod.mixin.LootDataManagerAccessor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.loot.LootDataId;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Utility class to inject skipped loot tables back into LootDataManager
 */
public class LootTableInjector {
    private static final Logger LOGGER = LogUtils.getLogger();

    /**
     * Inject skipped loot tables back into the LootDataManager based on config
     *
     * @param lootDataManager The LootDataManager to inject into
     */
    public static void injectSkippedTables(LootDataManager lootDataManager) {
        if (!(lootDataManager instanceof LootDataManagerAccessor accessor)) {
            LOGGER.error("LootDataManager is not an instance of LootDataManagerAccessor! Injection failed.");
            return;
        }

        Map<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> skippedTables =
            LootTableRegistry.getSkippedTables();

        if (skippedTables.isEmpty()) {
            LOGGER.info("No skipped loot tables to inject");
            return;
        }

        int injectedCount = 0;

        // Get current elements and typeKeys
        Map<LootDataId<?>, ?> currentElements = accessor.getElements();
        Multimap<LootDataType<?>, ResourceLocation> currentTypeKeys = accessor.getTypeKeys();

        // Create mutable copies
        Map<LootDataId<?>, Object> newElements = new HashMap<>(currentElements);
        ImmutableMultimap.Builder<LootDataType<?>, ResourceLocation> newTypeKeysBuilder = ImmutableMultimap.builder();
        newTypeKeysBuilder.putAll(currentTypeKeys);

        LOGGER.info("Starting loot table injection process...");

        // Iterate through all skipped tables
        for (Map.Entry<ResourceLocation, List<SkippedLootTableListener.LoadedLootTable>> entry : skippedTables.entrySet()) {
            ResourceLocation originalLocation = entry.getKey();
            List<SkippedLootTableListener.LoadedLootTable> tables = entry.getValue();

            // Check if this location should be injected
            if (!LootTableInjectionConfig.shouldInject(originalLocation)) {
                LOGGER.debug("Skipping injection for {} (not in config)", originalLocation);
                continue;
            }

            LOGGER.info("Injecting {} skipped table(s) for: {}", tables.size(), originalLocation);

            // Inject each skipped table with a modified ID
            for (int i = 0; i < tables.size(); i++) {
                SkippedLootTableListener.LoadedLootTable skippedTable = tables.get(i);

                // Generate new ResourceLocation for the injected table
                ResourceLocation injectedLocation = LootTableInjectionConfig.generateInjectedLocation(originalLocation, i);

                // Create new LootDataId
                LootDataId<?> newId = new LootDataId<>(skippedTable.type, injectedLocation);

                // Add to elements map
                newElements.put(newId, skippedTable.table);

                // Add to typeKeys multimap
                newTypeKeysBuilder.put(skippedTable.type, injectedLocation);

                injectedCount++;

                LOGGER.info("  Injected: {} -> {} (type: {})",
                    originalLocation, injectedLocation, skippedTable.type.directory());
            }
        }

        if (injectedCount > 0) {
            // Update LootDataManager with new maps
            accessor.setElements(ImmutableMap.copyOf(newElements));
            accessor.setTypeKeys(newTypeKeysBuilder.build());

            LOGGER.info("==================================================");
            LOGGER.info("LOOT TABLE INJECTION COMPLETE");
            LOGGER.info("Total tables injected: {}", injectedCount);
            LOGGER.info("==================================================");
        } else {
            LOGGER.info("No loot tables were injected (none matched config)");
        }
    }
}
