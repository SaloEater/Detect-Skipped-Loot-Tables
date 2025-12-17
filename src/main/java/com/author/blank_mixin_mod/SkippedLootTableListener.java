package com.author.blank_mixin_mod;

import com.author.blank_mixin_mod.mixin.LootPoolAccessor;
import com.author.blank_mixin_mod.mixin.LootTableAccessor;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.level.storage.loot.LootDataManager;
import net.minecraft.world.level.storage.loot.LootDataType;
import net.minecraft.world.level.storage.loot.LootPool;
import org.slf4j.Logger;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;

/**
 * A reload listener that scans all available loot tables from resources,
 * compares them with what actually got loaded into LootDataManager,
 * and detects which ones were skipped due to overwrites.
 */
public class SkippedLootTableListener implements PreparableReloadListener {
    private static final Logger LOGGER = LogUtils.getLogger();

    private final LootDataManager lootDataManager;

    // Store all loot tables found in resources, grouped by ResourceLocation
    // If multiple tables have the same ResourceLocation, they're all stored here
    private final Map<ResourceLocation, List<LoadedLootTable>> allFoundTables = new HashMap<>();

    // Store which tables were skipped
    private final Map<ResourceLocation, List<LoadedLootTable>> skippedTables = new HashMap<>();

    public static class LoadedLootTable {
        public final ResourceLocation id;
        public final Object table;
        public final LootDataType<?> type;
        public final String source; // Which datapack/mod it came from
        public final long timestamp;

        public LoadedLootTable(ResourceLocation id, Object table, LootDataType<?> type, String source) {
            this.id = id;
            this.table = table;
            this.type = type;
            this.source = source;
            this.timestamp = System.currentTimeMillis();
        }

        @Override
        public String toString() {
            return "LoadedLootTable{id=" + id + ", type=" + type + ", source=" + source + "}";
        }
    }

    public SkippedLootTableListener(LootDataManager lootDataManager) {
        this.lootDataManager = lootDataManager;
    }

    @Override
    public CompletableFuture<Void> reload(PreparableReloadListener.PreparationBarrier preparationBarrier, ResourceManager resourceManager,
                                          ProfilerFiller preparationsProfiler, ProfilerFiller reloadProfiler,
                                          Executor backgroundExecutor, Executor gameExecutor) {

        // Scan all loot table types
        Map<LootDataType<?>, Map<ResourceLocation, List<Object>>> scannedData = new HashMap<>();

        CompletableFuture<?>[] futures = LootDataType.values().map(lootDataType -> {
            return scanLootDataType(lootDataType, resourceManager, backgroundExecutor, scannedData);
        }).toArray(CompletableFuture[]::new);

        return CompletableFuture.allOf(futures)
            .thenCompose(preparationBarrier::wait)
            .thenAcceptAsync(v -> {
                detectSkippedTables(scannedData);
            }, gameExecutor);
    }

    /**
     * Scan all resources for a specific LootDataType and collect ALL instances,
     * including duplicates
     */
    private <T> CompletableFuture<?> scanLootDataType(LootDataType<T> lootDataType, ResourceManager resourceManager,
                                                       Executor executor, Map<LootDataType<?>, Map<ResourceLocation, List<Object>>> result) {
        return CompletableFuture.runAsync(() -> {
            Map<ResourceLocation, List<Object>> foundTables = new HashMap<>();
            result.put(lootDataType, foundTables);

            // Use our custom scanDirectory that keeps ALL duplicates
            Map<ResourceLocation, List<JsonElement>> jsonElements = new HashMap<>();
            scanDirectoryKeepingDuplicates(resourceManager, lootDataType.directory(),
                lootDataType.parser(), jsonElements);

            LOGGER.info("Scanning {} total entries for type: {}",
                jsonElements.values().stream().mapToInt(List::size).sum(), lootDataType.directory());

            // Deserialize each JSON and track ALL occurrences
            jsonElements.forEach((location, jsonElementList) -> {
                for (JsonElement jsonElement : jsonElementList) {
                    lootDataType.deserialize(location, jsonElement, resourceManager).ifPresent(deserializedTable -> {
                        // Add to list - this preserves ALL tables even with duplicate ResourceLocations
                        foundTables.computeIfAbsent(location, k -> new ArrayList<>()).add(deserializedTable);

                        // Extract source information from ResourceManager
                        String source = extractSource(resourceManager, lootDataType, location);

                        // Also track in our global map
                        synchronized (allFoundTables) {
                            allFoundTables.computeIfAbsent(location, k -> new ArrayList<>())
                                .add(new LoadedLootTable(location, deserializedTable, lootDataType, source));
                        }
                    });
                }
            });

            LOGGER.info("Found {} unique ResourceLocations for type: {}", foundTables.size(), lootDataType.directory());

            // Log duplicates
            foundTables.forEach((location, tables) -> {
                if (tables.size() > 1) {
                    LOGGER.warn("Found {} tables with ResourceLocation: {}", tables.size(), location);
                }
            });
        }, executor);
    }

    /**
     * Compare what we found vs what's in LootDataManager to detect skipped tables
     */
    private void detectSkippedTables(Map<LootDataType<?>, Map<ResourceLocation, List<Object>>> scannedData) {
        skippedTables.clear();

        int totalFound = 0;
        int totalSkipped = 0;

        // For each loot data type
        for (Map.Entry<LootDataType<?>, Map<ResourceLocation, List<Object>>> typeEntry : scannedData.entrySet()) {
            LootDataType<?> type = typeEntry.getKey();
            Map<ResourceLocation, List<Object>> foundForType = typeEntry.getValue();

            // For each ResourceLocation
            for (Map.Entry<ResourceLocation, List<Object>> locationEntry : foundForType.entrySet()) {
                ResourceLocation location = locationEntry.getKey();
                List<Object> allTables = locationEntry.getValue();
                totalFound += allTables.size();

                // Only 1 table can be loaded (the last one)
                if (allTables.size() > 1) {
                    // Get all LoadedLootTable instances for this location from our global map
                    List<LoadedLootTable> allLoadedTables = allFoundTables.get(location);

                    if (allLoadedTables != null && allLoadedTables.size() > 1) {
                        // All but the last one are skipped
                        List<LoadedLootTable> skipped = new ArrayList<>();

                        // The last table in the list is the one that "won"
                        // All previous ones were overwritten
                        for (int i = 0; i < allLoadedTables.size() - 1; i++) {
                            skipped.add(allLoadedTables.get(i));
                        }

                        skippedTables.put(location, skipped);
                        totalSkipped += skipped.size();

                        // Get the "winning" table's source
                        LoadedLootTable winner = allLoadedTables.get(allLoadedTables.size() - 1);

                        LOGGER.warn("LOOT TABLE OVERWRITE DETECTED!");
                        LOGGER.warn("  ResourceLocation: {}", location);
                        LOGGER.warn("  Type: {}", type.directory());
                        LOGGER.warn("  Total found: {}, Skipped: {}, Loaded: 1", allTables.size(), skipped.size());
                        LOGGER.warn("  Winning source: {}", winner.source);
                        LOGGER.warn("  Overwritten sources:");
                        for (LoadedLootTable skippedTable : skipped) {
                            LOGGER.warn("    - {}", skippedTable.source);
                        }
                    }
                }
            }
        }

        if (!skippedTables.isEmpty()) {
            LOGGER.warn("==================================================");
            LOGGER.warn("LOOT TABLE OVERWRITE SUMMARY");
            LOGGER.warn("Total loot tables found: {}", totalFound);
            LOGGER.warn("Total loot tables skipped: {}", totalSkipped);
            LOGGER.warn("Unique ResourceLocations with overwrites: {}", skippedTables.size());
            LOGGER.warn("==================================================");

            // Build a summary by source (mod/datapack)
            Map<String, List<ResourceLocation>> skippedBySource = new HashMap<>();
            skippedTables.forEach((location, tables) -> {
                LOGGER.warn("  {} - {} table(s) skipped", location, tables.size());
                for (LoadedLootTable table : tables) {
                    skippedBySource.computeIfAbsent(table.source, k -> new ArrayList<>()).add(table.id);
                }
            });

            LOGGER.warn("==================================================");
            LOGGER.warn("SKIPPED TABLES BY SOURCE (Mods/Datapacks to contact):");
            skippedBySource.entrySet().stream()
                .sorted((e1, e2) -> Integer.compare(e2.getValue().size(), e1.getValue().size())) // Sort by count descending
                .forEach(entry -> {
                    String source = entry.getKey();
                    List<ResourceLocation> locations = entry.getValue();
                    LOGGER.warn("  {} - {} table(s) were overwritten:", source, locations.size());

                    // Show each overwritten ResourceLocation
                    for (ResourceLocation loc : locations) {
                        LOGGER.warn("    - {}", loc);
                    }
                });
            LOGGER.warn("==================================================");
        } else {
            LOGGER.info("No loot table overwrites detected");
        }

        // Store results for later access
        LootTableRegistry.setSkippedTables(skippedTables);
        LootTableRegistry.setAllFoundTables(allFoundTables);

        // Automatically merge all skipped loot tables with existing ones
        if (!skippedTables.isEmpty()) {
            LOGGER.info("==================================================");
            LOGGER.info("AUTOMATIC MERGING OF SKIPPED LOOT TABLES");
            LOGGER.info("==================================================");

            int mergedCount = injectSkippedTablesWithEntries(skippedTables);

            if (mergedCount > 0) {
                LOGGER.info("Successfully merged {} loot table(s) with their skipped versions", mergedCount);
                LOGGER.info("All loot pools from overwritten tables have been combined!");
            } else {
                LOGGER.info("No loot tables were merged (all skipped tables were empty)");
            }
            LOGGER.info("==================================================");
        }
    }

    /**
     * Merge skipped loot tables with existing ones by directly adding pools to the existing table.
     * This modifies the winning table in-place using its addPool() method.
     *
     * @param skippedTables Map of skipped loot tables
     * @return Number of tables merged
     */
    private int injectSkippedTablesWithEntries(Map<ResourceLocation, List<LoadedLootTable>> skippedTables) {
        if (!(lootDataManager instanceof com.author.blank_mixin_mod.mixin.LootDataManagerAccessor accessor)) {
            LOGGER.error("LootDataManager is not an instance of LootDataManagerAccessor! Cannot merge skipped tables.");
            return 0;
        }

        int mergedCount = 0;
        int totalPoolsAdded = 0;

        // Get current elements (no need for mutable copy - we modify in place!)
        Map<net.minecraft.world.level.storage.loot.LootDataId<?>, ?> currentElements = accessor.getElements();

        // Iterate through all skipped tables
        for (Map.Entry<ResourceLocation, List<LoadedLootTable>> entry : skippedTables.entrySet()) {
            ResourceLocation originalLocation = entry.getKey();
            List<LoadedLootTable> skippedTablesList = entry.getValue();

            LOGGER.debug("Processing {} skipped table(s) for: {}", skippedTablesList.size(), originalLocation);

            // Get the winning (currently loaded) table
            net.minecraft.world.level.storage.loot.LootDataId<?> currentId =
                new net.minecraft.world.level.storage.loot.LootDataId<>(
                    net.minecraft.world.level.storage.loot.LootDataType.TABLE, originalLocation);

            Object currentTable = currentElements.get(currentId);

            // Only merge if the current table exists and is a LootTable
            if (!(currentTable instanceof net.minecraft.world.level.storage.loot.LootTable winningTable)) {
                LOGGER.debug("Current table for {} is not a LootTable, skipping merge", originalLocation);
                continue;
            }

            // Check if table is frozen - if so, we need to unfreeze it first
            if (winningTable.isFrozen()) {
                if (winningTable instanceof com.author.blank_mixin_mod.mixin.LootTableAccessor accessor2) {
                    accessor2.setFrozen(false);
                    LOGGER.debug("Unfroze table {} for merging", originalLocation);
                } else {
                    LOGGER.error("Cannot unfreeze table {} - accessor not available", originalLocation);
                    continue;
                }
            }

            int poolsAddedForThisTable = 0;

            // Add pools from all skipped tables that have entries
            for (LoadedLootTable skippedTable : skippedTablesList) {
                if (skippedTable.table instanceof net.minecraft.world.level.storage.loot.LootTable lootTable) {
                    if (!hasLootEntries(lootTable)) {
                        LOGGER.debug("Skipping empty table from: {}", skippedTable.source);
                        continue;
                    }

                    LOGGER.info("  Merging pools from: {} (source: {})", originalLocation, skippedTable.source);

                    // Extract pools from the skipped table and add them to the winning table
                    var skippedAccessor = (LootTableAccessor) lootTable;
                        List<LootPool> pools = skippedAccessor.getPools();

                        for (LootPool pool : pools) {
                            try {
                                // Directly add the pool to the winning table!
                                var poolAccessor = (LootPoolAccessor) pool;
                                poolAccessor.setName(skippedTable.source + "_" + pool.getName());
                                winningTable.addPool(pool);
                                poolsAddedForThisTable++;
                                totalPoolsAdded++;
                            } catch (Exception e) {
                                LOGGER.error("Failed to add pool from {} (source: {}): {}",
                                    originalLocation, skippedTable.source, e.getMessage());
                            }
                        }
                }
            }

            if (poolsAddedForThisTable > 0) {
                mergedCount++;
                LOGGER.info("  Successfully added {} pool(s) to: {}", poolsAddedForThisTable, originalLocation);

                // Re-freeze the table if needed
                if (!winningTable.isFrozen()) {
                    winningTable.freeze();
                    LOGGER.debug("Re-froze table {}", originalLocation);
                }
            }
        }

        if (mergedCount > 0) {
            LOGGER.info("Total: Added {} pool(s) across {} table(s)", totalPoolsAdded, mergedCount);
        }

        return mergedCount;
    }


    /**
     * Check if a loot table has entries (pools with items)
     */
    private boolean hasLootEntries(Object table) {
        // For loot tables, check if they have any pools
        if (table instanceof net.minecraft.world.level.storage.loot.LootTable lootTable) {
            if (lootTable instanceof com.author.blank_mixin_mod.mixin.LootTableAccessor accessor) {
                java.util.List<net.minecraft.world.level.storage.loot.LootPool> pools = accessor.getPools();
                return pools != null && !pools.isEmpty();
            } else {
                LOGGER.debug("LootTable does not implement accessor, assuming it has entries");
                return true; // If we can't check, assume it has entries to be safe
            }
        }

        // For other types (predicates, modifiers), always inject
        return true;
    }

    public Map<ResourceLocation, List<LoadedLootTable>> getSkippedTables() {
        return Collections.unmodifiableMap(skippedTables);
    }

    public Map<ResourceLocation, List<LoadedLootTable>> getAllFoundTables() {
        return Collections.unmodifiableMap(allFoundTables);
    }

    /**
     * Custom implementation of scanDirectory that keeps ALL duplicates instead of throwing an exception.
     * Unlike SimpleJsonResourceReloadListener.scanDirectory which throws IllegalStateException on duplicates,
     * this method collects all instances in a List.
     *
     * @param resourceManager The resource manager to scan
     * @param directory The directory to scan (e.g., "loot_tables")
     * @param gson The Gson parser
     * @param result Map to store results - ResourceLocation -> List of all JsonElements found
     */
    private static void scanDirectoryKeepingDuplicates(ResourceManager resourceManager, String directory,
                                                       Gson gson, Map<ResourceLocation, List<JsonElement>> result) {
        FileToIdConverter converter = FileToIdConverter.json(directory);

        // Get all matching resources INCLUDING overridden ones using listMatchingResourceStacks
        for (Map.Entry<ResourceLocation, List<Resource>> entry : converter.listMatchingResourceStacks(resourceManager).entrySet()) {
            ResourceLocation fileLocation = entry.getKey();
            ResourceLocation dataId = converter.fileToId(fileLocation);
            List<Resource> resourceStack = entry.getValue();

            // Process EACH resource in the stack (this includes all overrides!)
            for (Resource resource : resourceStack) {
                try (BufferedReader reader = resource.openAsReader()) {
                    // Parse the JSON
                    JsonElement jsonElement = GsonHelper.fromJson(gson, reader, JsonElement.class);

                    // Add to list - collecting ALL instances including overridden ones!
                    result.computeIfAbsent(dataId, k -> new ArrayList<>()).add(jsonElement);

                } catch (IllegalArgumentException | IOException | JsonParseException e) {
                    LOGGER.error("Couldn't parse data file {} from {}", dataId, fileLocation, e);
                }
            }
        }
    }

    /**
     * Extract the source (mod/datapack name) for a loot table from the ResourceManager
     */
    private String extractSource(ResourceManager resourceManager, LootDataType<?> lootDataType, ResourceLocation location) {
        try {
            // Build the full resource path
            String path = lootDataType.directory() + "/" + location.getPath() + ".json";
            ResourceLocation resourcePath = new ResourceLocation(location.getNamespace(), path);

            // Try to get all resources with this location (there may be multiple if overridden)
            var resources = resourceManager.getResourceStack(resourcePath);

            if (!resources.isEmpty()) {
                // Get the topmost resource (the one that "won")
                var resource = resources.get(resources.size() - 1);

                // Try to extract the source name from the resource
                String sourceName = resource.sourcePackId();

                if (sourceName != null && !sourceName.isEmpty()) {
                    return sourceName;
                }
            }
        } catch (Exception e) {
            LOGGER.debug("Failed to extract source for {}: {}", location, e.getMessage());
        }

        // Fallback to namespace if we can't determine the exact source
        return location.getNamespace();
    }
}
