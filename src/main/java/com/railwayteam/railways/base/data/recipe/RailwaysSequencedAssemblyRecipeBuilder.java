package com.railwayteam.railways.base.data.recipe;

import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipeBuilder;
import com.simibubi.create.content.trains.track.TrackMaterial;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.conditions.ModLoadedCondition;
import com.railwayteam.railways.Railways;

public class RailwaysSequencedAssemblyRecipeBuilder extends SequencedAssemblyRecipeBuilder {
    private TrackMaterial trackMaterial;

    public RailwaysSequencedAssemblyRecipeBuilder(ResourceLocation id) {
        super(id);
    }

    public RailwaysSequencedAssemblyRecipeBuilder conditionalMaterial(TrackMaterial trackMaterial) {
        this.trackMaterial = trackMaterial;
        return this;
    }

    @Override
    public void build(RecipeOutput consumer) {
        if (this.trackMaterial != null && !this.trackMaterial.id.getNamespace().equals(Railways.MOD_ID) && !this.trackMaterial.id.getNamespace().equals("minecraft") && !this.trackMaterial.id.getNamespace().equals("create")) {
            consumer = consumer.withConditions(new ModLoadedCondition(actualModId(this.trackMaterial.id.getNamespace())));
        }
        super.build(consumer);
    }

    /**
     * The material id may use a legacy/directory prefix that differs from the mod's actual id.
     * For example BYG tracks use the "byg" namespace but the modern mod id is "biomeswevegone".
     */
    private static String actualModId(String namespace) {
        return switch (namespace) {
            case "byg" -> "biomeswevegone";
            default -> namespace;
        };
    }
}
