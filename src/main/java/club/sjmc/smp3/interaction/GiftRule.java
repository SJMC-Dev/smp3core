package club.sjmc.smp3.interaction;

import java.time.OffsetDateTime;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.config.JsonConfig;
import club.sjmc.smp3.time.ServerDates;

import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;

record GiftRule(Identifier id, CompoundTag marker, String senderMessage, String recipientMessage,
                SimpleParticleType particle) {
	static GiftRule parse(Identifier id, JsonObject json) {
		JsonConfig.fields(json, "item customData senderMessage recipientMessage particle", "");
		var marker = CompoundTag.CODEC.parse(JsonOps.INSTANCE, JsonConfig.object(json, "customData")).getOrThrow();
		JsonConfig.require(!marker.isEmpty(), "Empty gift marker");
		var particle = BuiltInRegistries.PARTICLE_TYPE.getValue(Identifier.parse(JsonConfig.text(json, "particle")));
		if (!(particle instanceof SimpleParticleType simple))
			throw new IllegalArgumentException("Expected simple particle");
		return new GiftRule(id, marker, JsonConfig.text(json, "senderMessage"),
		                    JsonConfig.text(json, "recipientMessage"), simple);
	}

	void received(DroppedItemOwnership.Sender from, ServerPlayer recipient, int count) {
		var level = recipient.level();
		var sender = level.getServer().getPlayerList().getPlayer(from.uuid());
		String name = recipient.getGameProfile().name();
		recipient.sendSystemMessage(Component.literal(recipientMessage.replace("{sender}", from.name())));
		if (sender != null) {
			sender.sendSystemMessage(Component.literal(senderMessage.replace("{recipient}", name)));
			if (sender.level() == level) {
				var middle = recipient.position().lerp(sender.position(), 0.5);
				level.sendParticles(particle, middle.x, middle.y + 1, middle.z, 5, 0.24, 0.15, 0.24, 0.0);
			}
		}
		Smp3Core.LOGGER.info("[SMP3] {} time={} sender={} sender_uuid={} recipient={} recipient_uuid={} count={}",
		                     id.getPath(),
		                     OffsetDateTime.ofInstant(ServerDates.now(), Smp3Core.serverConfig().timezone()),
		                     from.name(), from.uuid(), name, recipient.getUUID(), count);
	}
}
