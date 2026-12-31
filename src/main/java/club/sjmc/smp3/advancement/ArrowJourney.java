package club.sjmc.smp3.advancement;

import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.event.Event;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;

public record ArrowJourney(UUID shooter, int dimensions) {
	private static final AttachmentType<ArrowJourney> TRIP = AttachmentRegistry.createPersistent(
	    AdvancementModule.id("arrow_journey"),
	    RecordCodecBuilder.create(i
		                          -> i.group(UUIDUtil.CODEC.fieldOf("shooter").forGetter(ArrowJourney::shooter),
		                                     Codec.INT.fieldOf("dimensions").forGetter(ArrowJourney::dimensions))
		                                 .apply(i, ArrowJourney::new)));

	static void register() {
		// Fabric copies attachments during the default phase and can overwrite earlier changes.
		var event = ServerEntityLevelChangeEvents.AFTER_ENTITY_CHANGE_LEVEL;
		var phase = AdvancementModule.id("arrow_journey");
		event.addPhaseOrdering(Event.DEFAULT_PHASE, phase);
		event.register(phase, (before, after, from, to) -> {
			if (!(after instanceof AbstractArrow))
				return;
			var trip = after.getAttached(TRIP);
			if (trip != null)
				after.setAttached(TRIP, new ArrowJourney(trip.shooter, trip.dimensions | dimension(to)));
		});
	}

	private static int dimension(Level level) {
		var key = level.dimension();
		return key == Level.OVERWORLD ? 1 : key == Level.NETHER ? 2 : key == Level.END ? 4 : 0;
	}

	public static void shot(AbstractArrow arrow, ServerPlayer player) {
		if (!AdvancementModule.unlocked(player) ||
		    !(arrow.is(EntityTypes.ARROW) || arrow.is(EntityTypes.SPECTRAL_ARROW)))
			return;
		CollectionTrigger.fired(player, arrow.getPickupItemStackOrigin());
		if (!AdvancementModule.done(player, AdvancementModule.id("challenge/journey")))
			arrow.setAttached(TRIP, new ArrowJourney(player.getUUID(), dimension(player.level())));
	}

	public static void hit(Entity arrow, ServerPlayer player) {
		var trip = arrow.getAttached(TRIP);
		if (trip != null && trip.dimensions == 7 && trip.shooter.equals(player.getUUID()))
			AdvancementModule.award(player, "challenge/journey");
	}
}
