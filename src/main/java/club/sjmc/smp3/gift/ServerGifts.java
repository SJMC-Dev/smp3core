package club.sjmc.smp3.gift;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.List;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.config.JsonConfig;
import club.sjmc.smp3.economy.Smp3AccountStore;
import club.sjmc.smp3.item.ItemDefinitions;
import club.sjmc.smp3.item.ItemDelivery;
import club.sjmc.smp3.time.ServerDates;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

public final class ServerGifts {
	private static final DateTimeFormatter FORMAT =
	    DateTimeFormatter.ofPattern("uuuu-MM-dd'T'HH:mm").withResolverStyle(ResolverStyle.STRICT);
	private record Gift(String id, Instant start, Instant expire, String message, List<JsonObject> items) {
		boolean active(Instant now) { return !now.isBefore(start) && now.isBefore(expire); }
	}
	private static List<Gift> gifts = List.of();
	private static Instant nextStart = Instant.MAX;

	private ServerGifts() {}

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			try {
				reload(server);
			} catch (Exception error) {
				Smp3Core.LOGGER.error("Cannot load server-gifts.json", error);
			}
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
			gifts = List.of();
			nextStart = Instant.MAX;
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> grant(handler.player, ServerDates.now()));
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			if (nextStart == Instant.MAX)
				return;
			Instant now = ServerDates.now();
			if (!now.isBefore(nextStart))
				refresh(server, now);
		});
	}

	public static void reload(MinecraftServer server) throws IOException {
		var root = JsonConfig.read(FabricLoader.getInstance().getConfigDir().resolve("smp3/server-gifts.json"),
		                           "/server-gifts.json");
		List<Gift> loaded = new ArrayList<>();
		for (String id : root.keySet()) {
			var value = JsonConfig.object(root, id);
			JsonConfig.fields(value, "items", "start expire message");
			var start = time(value, "start", Instant.MIN);
			var expire = time(value, "expire", Instant.MAX);
			JsonConfig.require(!id.isBlank() && start.isBefore(expire), "Invalid gift ID or time range: " + id);
			var items = new ArrayList<JsonObject>();
			for (var element : JsonConfig.array(value, "items")) {
				var item = element.getAsJsonObject();
				ItemDefinitions.validate(item, server.registryAccess());
				items.add(item);
			}
			JsonConfig.require(!items.isEmpty(), "Empty gift: " + id);
			loaded.add(
			    new Gift(id, start, expire, value.has("message") ? JsonConfig.text(value, "message") : "", items));
		}
		gifts = loaded;
		refresh(server, ServerDates.now());
	}

	private static Instant time(JsonObject value, String key, Instant fallback) {
		return value.has(key) ? LocalDateTime.parse(JsonConfig.text(value, key), FORMAT)
		                            .atZone(Smp3Core.serverConfig().timezone())
		                            .toInstant()
		                      : fallback;
	}

	private static void refresh(MinecraftServer server, Instant now) {
		nextStart = gifts.stream()
		                .map(Gift::start)
		                .filter(start -> start.isAfter(now))
		                .min(Instant::compareTo)
		                .orElse(Instant.MAX);
		for (var player : server.getPlayerList().getPlayers())
			grant(player, now);
	}

	private static void grant(ServerPlayer player, Instant now) {
		if (gifts.stream().noneMatch(gift -> gift.active(now)))
			return;
		List<Gift> granted = new ArrayList<>();
		try {
			Smp3AccountStore.updateRewards(player.getUUID(), rewards -> {
				var state = rewards.has("serverGifts") ? rewards.getAsJsonObject("serverGifts") : new JsonObject();
				var claimed = state.has("claimed") ? state.getAsJsonArray("claimed") : new JsonArray();
				var delivery = rewards.has(ItemDelivery.LEDGER_KEY) ? rewards.getAsJsonObject(ItemDelivery.LEDGER_KEY)
				                                                    : new JsonObject();
				for (Gift gift : gifts) {
					if (!gift.active(now) || claimed.contains(new JsonPrimitive(gift.id)))
						continue;
					claimed.add(gift.id);
					ItemDelivery.queue(delivery, gift.items);
					granted.add(gift);
				}
				state.add("claimed", claimed);
				rewards.add("serverGifts", state);
				rewards.add(ItemDelivery.LEDGER_KEY, delivery);
			});
		} catch (RuntimeException error) {
			Smp3Core.LOGGER.error("Failed to save gifts for {}", player.getUUID(), error);
			return;
		}
		if (granted.isEmpty())
			return;
		ItemDelivery.request(player);
		for (Gift gift : granted)
			if (!gift.message.isEmpty())
				player.sendSystemMessage(Component.literal(gift.message));
	}
}
