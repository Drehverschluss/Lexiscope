package com.drehverschluss.journeyscope.api;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** Only the outside of the class with this name in Journeyscope, to compile against. */
public record StructureFind(ResourceLocation structure, ResourceKey<Level> dimension, BlockPos pos, boolean done) {}
