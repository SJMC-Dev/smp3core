package club.sjmc.smp3.time;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Clock;
import java.time.LocalDateTime;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.economy.Smp3AccountStore;
import club.sjmc.smp3.gift.ServerGifts;
import club.sjmc.smp3.item.ItemDelivery;

import net.fabricmc.loader.api.FabricLoader;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;

public final class ServerGiftChecks {
	public static void run(GameTestHelper test, ServerPlayer player) throws IOException {
		var path = FabricLoader.getInstance().getConfigDir().resolve("smp3/server-gifts.json");
		var server = player.level().getServer();
		var previous = ServerDates.clock;
		var original = Files.readString(path);
		var zone = Smp3Core.serverConfig().timezone();
		int pending = ItemDelivery.pending(player).size();
		try {
			Files.writeString(path, """
                {
                  "start":{"start":"2030-01-01T04:00","items":[{"id":"minecraft:bread"}]},
                  "end":{"expire":"2030-01-01T04:00","items":[{"id":"minecraft:stone"}]}
                }
                """);
			ServerDates.clock = Clock.fixed(LocalDateTime.of(2030, 1, 1, 4, 0).atZone(zone).toInstant(), zone);
			ServerGifts.reload(server);
			ServerGifts.reload(server);
			var claims = Smp3AccountStore.rewardState(player.getUUID(), "serverGifts").getAsJsonArray("claimed");
			var queue = ItemDelivery.pending(player);
			test.assertTrue(claims.size() == 1 && claims.get(0).getAsString().equals("start") &&
			                    queue.size() == pending + 1 && queue.getLast().is(Items.BREAD),
			                "Reload at the gift boundary must queue only the starting gift once");
		} finally {
			ServerDates.clock = previous;
			Files.writeString(path, original);
			ServerGifts.reload(server);
		}
	}
}
