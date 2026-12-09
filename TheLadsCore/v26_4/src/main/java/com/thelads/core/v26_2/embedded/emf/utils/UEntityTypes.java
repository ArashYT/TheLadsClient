package com.thelads.core.v26_2.embedded.emf.utils;

import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.block.entity.BlockEntityTypes;


import net.minecraft.resources.Identifier;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.entity.BlockEntityType;

public abstract class UEntityTypes {
    public static BlockEntityType<?> CHEST = BlockEntityTypes.CHEST;
    public static BlockEntityType<?> TRAPPED_CHEST = BlockEntityTypes.TRAPPED_CHEST;
    public static BlockEntityType<?> ENDER_CHEST = BlockEntityTypes.ENDER_CHEST;
    public static BlockEntityType<?> SHULKER_BOX = BlockEntityTypes.SHULKER_BOX;
    public static BlockEntityType<?> BELL = BlockEntityTypes.BELL;
    public static BlockEntityType<?> SIGN = BlockEntityTypes.SIGN;
    public static BlockEntityType<?> DECORATED_POT = BlockEntityTypes.DECORATED_POT;
    public static BlockEntityType<?> ENCHANTING_TABLE = BlockEntityTypes.ENCHANTING_TABLE;
    public static BlockEntityType<?> LECTERN = BlockEntityTypes.LECTERN;
    
    public static EntityType<?> SPECTRAL_ARROW = EntityTypes.SPECTRAL_ARROW;
    public static EntityType<?> BREEZE_WIND_CHARGE = EntityTypes.BREEZE_WIND_CHARGE;
    public static EntityType<?> VILLAGER = EntityTypes.VILLAGER;
    public static EntityType<?> HORSE = EntityTypes.HORSE;
    public static EntityType<?> BLAZE = EntityTypes.BLAZE;
    public static EntityType<?> CAMEL_HUSK = EntityTypes.CAMEL_HUSK;

    public static String getSpecifiedModel(BlockEntityType<?> type){
        // TODO DONT FORGET TO REPLICATE CHANGES IN SPECIAL RENDERERS
        if (UEntityTypes.ENCHANTING_TABLE.equals(type))
            return "enchanting_book";
        else if (UEntityTypes.LECTERN.equals(type))
            return "lectern_book";
        else if (UEntityTypes.CHEST.equals(type))
            return "chest";
        else if (UEntityTypes.ENDER_CHEST.equals(type))
            return "ender_chest";
        else if (UEntityTypes.TRAPPED_CHEST.equals(type))
            return "trapped_chest";
        //todo did deprecation start in 1.21.2?
        else if (type.builtInRegistryHolder() != null && type.builtInRegistryHolder().unwrapKey().isPresent()) {
            Identifier id = type.builtInRegistryHolder().unwrapKey().get().identifier();
            if (id.getNamespace().equals("minecraft")) {
                return id.getPath();
            } else {
                return id.getNamespace() + ":" + id.getPath();
            }
        }
        return "";
    }

    public static String getSpecifiedModel(EntityType<?> type){
        if(type.equals(UEntityTypes.SPECTRAL_ARROW)) {
            return "spectral_arrow";
        }else if (type.equals(UEntityTypes.BREEZE_WIND_CHARGE)) {
            return "breeze_wind_charge";
        }else if (type
                .builtInRegistryHolder()
                .is(EntityTypeTags.BOAT)) {
            //entity.minecraft.dark_oak_boat
            return "emf$boat$" //key to not override
                    + type.getDescriptionId()
                    .replaceAll("entity.minecraft.","")
                    .replaceAll("(_boat|_raft|_chest_boat)$","");
        }
         else if (type.equals(UEntityTypes.CAMEL_HUSK)) {
             // emf$ key so the saddle layers keep their own vanilla names (camel_husk_saddle, camel_husk_baby_saddle)
             return "emf$camel_husk";
         }
        return "";
    }
}
