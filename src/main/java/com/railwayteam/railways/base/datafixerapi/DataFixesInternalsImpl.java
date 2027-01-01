/*
 * Copyright 2022 QuiltMC
 * Modified by the Steam 'n' Rails (Railways) team
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.railwayteam.railways.base.datafixerapi;

import com.mojang.datafixers.DataFixer;
import com.mojang.datafixers.schemas.Schema;
import com.mojang.serialization.Dynamic;
import com.railwayteam.railways.Railways;
import com.railwayteam.railways.registry.CRDataFixers;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.schemas.NamespacedSchema;
import org.jetbrains.annotations.ApiStatus;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.jetbrains.annotations.Range;

import java.util.NoSuchElementException;

@ApiStatus.Internal
public final class DataFixesInternalsImpl extends DataFixesInternals {
    private static final String RAILWAYS_NAMESPACE_PREFIX = Railways.MOD_ID + ":";

    private final @NotNull Schema latestVanillaSchema;

    private volatile DataFixerEntry dataFixer;

    public DataFixesInternalsImpl(@NotNull Schema latestVanillaSchema) {
        this.latestVanillaSchema = latestVanillaSchema;

        this.dataFixer = null;
    }

    @Override
    public void registerFixer(@Range(from = 0, to = Integer.MAX_VALUE) int currentVersion,
                              @NotNull DataFixer dataFixer) {
        if (this.dataFixer != null) {
            throw new IllegalArgumentException("Railways already has a registered data fixer");
        }

        this.dataFixer = new DataFixerEntry(dataFixer, currentVersion);
    }

    @Override
    public @Nullable DataFixerEntry getFixerEntry() {
        return dataFixer;
    }

    @Override
    public @NotNull Schema createBaseSchema() {
        try {
            return new NamespacedSchema(0, this.latestVanillaSchema);
        } catch (NoSuchElementException e) {
            Railways.LOGGER.warn("[Railways DFU] Failed to create base schema, falling back to no-op", e);
            return new Schema(0, null);
        }
    }

    @Override
    public @NotNull CompoundTag updateWithAllFixers(@NotNull DataFixTypes dataFixTypes, @NotNull CompoundTag compound) {
        DataFixerEntry entry = this.dataFixer;
        if (entry == null) {
            return compound;
        }

        int modDataVersion = DataFixesInternals.getModDataVersion(compound);
        if (modDataVersion >= entry.currentVersion()) {
            return compound;
        }

        if (entry.currentVersion() <= CRDataFixers.BLOCK_STATE_ONLY_MAX_VERSION
            && !mayContainRailwaysBlockState(dataFixTypes, compound)) {
            return compound;
        }

        var current = new Dynamic<>(NbtOps.INSTANCE, compound);
        current = dataFixTypes.update(entry.dataFixer(), current, modDataVersion, entry.currentVersion());
        return (CompoundTag) current.getValue();
    }

    /**
     * Checks whether {@code compound} could contain any {@code References.BLOCK_STATE} entry in the
     * {@code railways:} namespace along paths traversed by Minecraft's DFU schema for {@code dataFixTypes}.
     * All currently registered Railways fixers (up to {@link CRDataFixers#BLOCK_STATE_ONLY_MAX_VERSION})
     * exclusively match {@code References.BLOCK_STATE} entries whose {@code Name} starts with {@code railways:}.
     */
    static boolean mayContainRailwaysBlockState(@NotNull DataFixTypes dataFixTypes, @NotNull CompoundTag compound) {
        return switch (dataFixTypes) {
            case STRUCTURE -> structureMayContainRailwaysBlockState(compound);
            case CHUNK -> chunkMayContainRailwaysBlockState(compound);
            case ENTITY_CHUNK -> tagMayContainRailwaysBlockState(compound.get("Entities"));
            case PLAYER -> playerMayContainRailwaysBlockState(compound);
            case HOTBAR -> tagMayContainRailwaysBlockState(compound);
            case LEVEL,
                 OPTIONS,
                 STATS,
                 SAVED_DATA_COMMAND_STORAGE,
                 SAVED_DATA_FORCED_CHUNKS,
                 SAVED_DATA_MAP_DATA,
                 SAVED_DATA_MAP_INDEX,
                 SAVED_DATA_RAIDS,
                 SAVED_DATA_RANDOM_SEQUENCES,
                 SAVED_DATA_SCOREBOARD,
                 SAVED_DATA_STRUCTURE_FEATURE_INDICES,
                 ADVANCEMENTS,
                 POI_CHUNK,
                 WORLD_GEN_SETTINGS -> false;
            default -> true;
        };
    }

    private static boolean structureMayContainRailwaysBlockState(@NotNull CompoundTag structure) {
        if (paletteContainsRailwaysBlock(structure.get("palette"))) {
            return true;
        }
        if (palettesContainRailwaysBlock(structure.get("palettes"))) {
            return true;
        }
        if (structureEntriesContainRailwaysBlockState(structure.get("blocks"))) {
            return true;
        }
        return structureEntriesContainRailwaysBlockState(structure.get("entities"));
    }

    private static boolean structureEntriesContainRailwaysBlockState(@Nullable Tag tag) {
        if (!(tag instanceof ListTag entries) || entries.getElementType() != Tag.TAG_COMPOUND) {
            return false;
        }
        for (int i = 0, size = entries.size(); i < size; i++) {
            if (entries.get(i) instanceof CompoundTag entry) {
                Tag nbt = entry.get("nbt");
                if (nbt instanceof CompoundTag && tagMayContainRailwaysBlockState(nbt)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean chunkMayContainRailwaysBlockState(@NotNull CompoundTag chunk) {
        if (chunkSectionsContainRailwaysBlock(chunk.get("sections"))) {
            return true;
        }
        if (tagMayContainRailwaysBlockState(chunk.get("block_entities"))) {
            return true;
        }
        if (tagMayContainRailwaysBlockState(chunk.get("entities"))) {
            return true;
        }
        // Legacy pre-1.18 chunk layout (Level.Sections[].Palette, Level.TileEntities, Level.Entities)
        if (chunk.get("Level") instanceof CompoundTag level) {
            if (legacyChunkSectionsContainRailwaysBlock(level.get("Sections"))) {
                return true;
            }
            if (tagMayContainRailwaysBlockState(level.get("TileEntities"))) {
                return true;
            }
            if (tagMayContainRailwaysBlockState(level.get("Entities"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean chunkSectionsContainRailwaysBlock(@Nullable Tag sectionsTag) {
        if (!(sectionsTag instanceof ListTag sections) || sections.getElementType() != Tag.TAG_COMPOUND) {
            return false;
        }
        for (int i = 0, size = sections.size(); i < size; i++) {
            if (sections.get(i) instanceof CompoundTag section
                && section.get("block_states") instanceof CompoundTag blockStates
                && paletteContainsRailwaysBlock(blockStates.get("palette"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean legacyChunkSectionsContainRailwaysBlock(@Nullable Tag sectionsTag) {
        if (!(sectionsTag instanceof ListTag sections) || sections.getElementType() != Tag.TAG_COMPOUND) {
            return false;
        }
        for (int i = 0, size = sections.size(); i < size; i++) {
            if (sections.get(i) instanceof CompoundTag section
                && paletteContainsRailwaysBlock(section.get("Palette"))) {
                return true;
            }
        }
        return false;
    }

    private static boolean playerMayContainRailwaysBlockState(@NotNull CompoundTag player) {
        if (player.get("RootVehicle") instanceof CompoundTag rootVehicle
            && tagMayContainRailwaysBlockState(rootVehicle.get("Entity"))) {
            return true;
        }
        if (tagMayContainRailwaysBlockState(player.get("Inventory"))) {
            return true;
        }
        if (tagMayContainRailwaysBlockState(player.get("EnderItems"))) {
            return true;
        }
        if (tagMayContainRailwaysBlockState(player.get("ShoulderEntityLeft"))) {
            return true;
        }
        return tagMayContainRailwaysBlockState(player.get("ShoulderEntityRight"));
    }

    private static boolean palettesContainRailwaysBlock(@Nullable Tag tag) {
        if (!(tag instanceof ListTag palettes) || palettes.getElementType() != Tag.TAG_LIST) {
            return false;
        }
        for (int i = 0, size = palettes.size(); i < size; i++) {
            if (paletteContainsRailwaysBlock(palettes.get(i))) {
                return true;
            }
        }
        return false;
    }

    private static boolean paletteContainsRailwaysBlock(@Nullable Tag tag) {
        if (!(tag instanceof ListTag palette) || palette.getElementType() != Tag.TAG_COMPOUND) {
            return false;
        }
        for (int i = 0, size = palette.size(); i < size; i++) {
            if (palette.get(i) instanceof CompoundTag entry && isRailwaysBlockState(entry)) {
                return true;
            }
        }
        return false;
    }

    private static boolean tagMayContainRailwaysBlockState(@Nullable Tag tag) {
        if (tag instanceof CompoundTag compound) {
            if (compound.isEmpty()) {
                return false;
            }
            if (isRailwaysBlockState(compound)) {
                return true;
            }
            for (String key : compound.getAllKeys()) {
                Tag child = compound.get(key);
                if ((child instanceof CompoundTag || child instanceof ListTag)
                    && tagMayContainRailwaysBlockState(child)) {
                    return true;
                }
            }
        } else if (tag instanceof ListTag list) {
            byte elementType = list.getElementType();
            if (elementType == Tag.TAG_COMPOUND || elementType == Tag.TAG_LIST) {
                for (int i = 0, size = list.size(); i < size; i++) {
                    if (tagMayContainRailwaysBlockState(list.get(i))) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean isRailwaysBlockState(@NotNull CompoundTag compound) {
        Tag nameTag = compound.get("Name");
        return nameTag instanceof StringTag && nameTag.getAsString().startsWith(RAILWAYS_NAMESPACE_PREFIX);
    }

    @Override
    public @NotNull CompoundTag addModDataVersions(@NotNull CompoundTag compound) {
        DataFixerEntry entry = this.dataFixer;
        if (entry != null)
            compound.putInt("Railways_DataVersion", entry.currentVersion());

        return compound;
    }
}