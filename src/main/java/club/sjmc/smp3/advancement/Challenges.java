package club.sjmc.smp3.advancement;

import static club.sjmc.smp3.advancement.AdvancementModule.award;
import static club.sjmc.smp3.advancement.AdvancementModule.unlocked;
import static club.sjmc.smp3.advancement.AdvancementModule.witnesses;

import java.util.HashSet;

import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.equine.Llama;
import net.minecraft.world.entity.animal.happyghast.HappyGhast;
import net.minecraft.world.entity.projectile.throwableitemprojectile.AbstractThrownPotion;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;

public final class Challenges {
	private Challenges() {}
	static void register() {
		ArrowJourney.register();
		ServerLivingEntityEvents.AFTER_DEATH.register((victim, source) -> {
			if (victim instanceof ServerPlayer player && source.is(DamageTypes.THORNS) && source.getEntity() != null &&
			    source.getEntity().is(EntityTypes.ARMOR_STAND))
				award(player, "challenge/thorns");
			if (!(source.getEntity() instanceof ServerPlayer player))
				return;
			if (victim.is(EntityTypes.GHAST) && onGhast(player))
				award(player, "challenge/ghast");
			if (victim.is(EntityTypes.ENDERMAN) && source.getDirectEntity() instanceof AbstractThrownPotion potion) {
				var contents = potion.getItem().get(DataComponents.POTION_CONTENTS);
				if (contents != null && contents.is(Potions.WATER))
					award(player, "challenge/water");
			}
		});
	}

	private static boolean onGhast(ServerPlayer player) {
		if (player.getVehicle() instanceof HappyGhast)
			return true;
		return player.onGround() &&
		    !player.level()
		         .getEntitiesOfClass(HappyGhast.class, player.getBoundingBox().move(0, -0.1, 0),
		                             ghast -> Math.abs(ghast.getBoundingBox().maxY - player.getY()) < 0.1)
		         .isEmpty();
	}

	public static void mounted(Entity passenger, Entity vehicle) {
		if (vehicle.level().isClientSide())
			return;
		if (passenger.is(EntityTypes.PIGLIN) && vehicle.getRootVehicle() instanceof LivingEntity root &&
		    root.is(EntityTypes.HOGLIN) && root.isBaby()) {
			Entity current = root;
			for (int i = 0; i < 3; i++) {
				if (!(current.getFirstPassenger() instanceof LivingEntity next) || !next.is(EntityTypes.PIGLIN) ||
				    !next.isBaby())
					return;
				current = next;
			}
			witnesses(root, "challenge/piglins");
		}
		if (!(passenger instanceof ServerPlayer player) || !unlocked(player))
			return;
		if (vehicle instanceof Llama llama && llama.getInventorySize() == 15) {
			var colors = new HashSet<Item>();
			colors.add(llama.getBodyArmorItem().getItem());
			for (int i = 0; i < 15; i++)
				colors.add(llama.getSlot(Llama.INVENTORY_SLOT_OFFSET + i).get().getItem());
			if (colors.containsAll(Items.CARPET.asList()))
				award(player, "collection/wardrobe");
		}
		int bit;
		if (vehicle instanceof AbstractBoat)
			bit = 1;
		else if (vehicle.is(EntityTypes.CAMEL) || vehicle.is(EntityTypes.CAMEL_HUSK))
			bit = 2;
		else if (vehicle instanceof HappyGhast)
			bit = 4;
		else
			return;
		for (var other : vehicle.getPassengers())
			if (other != player && other instanceof ServerPlayer partner && unlocked(partner))
				TravelData.get(player).ride(player, partner, bit);
	}
}
