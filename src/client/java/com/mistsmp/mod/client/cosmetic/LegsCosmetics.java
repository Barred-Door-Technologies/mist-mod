package com.mistsmp.mod.client.cosmetic;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mistsmp.mod.client.cosmetic.def.CosmeticDefinition;
import com.mistsmp.mod.client.cosmetic.def.CosmeticDefinitions;
import com.mistsmp.mod.client.cosmetic.def.CosmeticTransform;
import com.mistsmp.mod.client.network.ClientSession;
import com.mistsmp.mod.cosmetic.CosmeticSlot;

import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

/**
 * LEGS model style (3D pieces on the legs, mod 0.9.6): shows while leggings are worn and hides them. Drawn on
 * the leg bones by BodyCosmeticLayer, so the pieces follow walking.
 *
 * Built on feet_reference like boots: the leg is [6,0,6]-[10,12,10], foot at y=0, hip at y=12, the front
 * toward +Z. items/cosmetic/legs/<key>.json goes on the RIGHT leg (-X is its outside). An optional
 * <key>_left.json goes on the left leg (+X is its outside), for pieces worn on both legs.
 *
 * A piece worn on the left leg only sets "leg": "left" in its definition, and then <key>.json goes on the
 * left leg:
 *   assets/mistsmp/cosmetics/legs/<key>.json   { "legs": { "leg": "left" } }
 *
 * A LEGS cosmetic with no model uses the texture style instead (ArmorCosmetics).
 */
public final class LegsCosmetics {

    private LegsCosmetics() {
    }

    public static void apply(LivingEntity entity, HumanoidRenderState state, float partialTick, ItemModelResolver itemModelResolver) {
        CosmeticRenderState cosmeticState = (CosmeticRenderState) state;
        cosmeticState.mistsmp$getRightLegItem().clear();
        cosmeticState.mistsmp$getLeftLegItem().clear();
        cosmeticState.mistsmp$setLegTransform(null);

        if (!(entity instanceof Player) || !ClientSession.isWelcomed()) {
            return;
        }
        ItemStack worn = entity.getItemBySlot(EquipmentSlot.LEGS);
        if (worn.isEmpty()) {
            return;
        }
        Identifier cosmetic = LoadoutCache.get(entity.getUUID(), CosmeticSlot.LEGS);
        if (cosmetic == null || !CosmeticModels.has(cosmetic)) {
            return;
        }

        state.legsEquipment = ItemStack.EMPTY;

        CosmeticDefinition definition = CosmeticDefinitions.get(cosmetic);
        Identifier main = HeadCosmetics.frameFor(entity, cosmetic, definition);
        if (leftOnly(definition)) {
            itemModelResolver.updateForLiving(cosmeticState.mistsmp$getLeftLegItem(), HeadCosmetics.stackFor(main), ItemDisplayContext.NONE, entity);
        } else {
            itemModelResolver.updateForLiving(cosmeticState.mistsmp$getRightLegItem(), HeadCosmetics.stackFor(main), ItemDisplayContext.NONE, entity);
            Identifier left = main.withSuffix("_left");
            if (!CosmeticModels.has(left)) {
                left = cosmetic.withSuffix("_left");
            }
            if (CosmeticModels.has(left)) {
                itemModelResolver.updateForLiving(cosmeticState.mistsmp$getLeftLegItem(), HeadCosmetics.stackFor(left), ItemDisplayContext.NONE, entity);
            }
        }
        cosmeticState.mistsmp$setLegTransform(CosmeticTransform.compute(definition, entity, partialTick));
    }

    /** "legs": { "leg": "left" } puts the main model on the left leg. */
    private static boolean leftOnly(CosmeticDefinition definition) {
        JsonObject raw = definition.raw();
        if (raw == null || !raw.has("legs") || !raw.get("legs").isJsonObject()) {
            return false;
        }
        JsonElement leg = raw.getAsJsonObject("legs").get("leg");
        return leg != null && leg.isJsonPrimitive() && "left".equalsIgnoreCase(leg.getAsString().trim());
    }
}