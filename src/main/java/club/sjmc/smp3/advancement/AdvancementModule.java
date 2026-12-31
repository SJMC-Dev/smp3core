package club.sjmc.smp3.advancement;

import java.util.Set;
import java.util.stream.Collectors;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

public final class AdvancementModule {

	private static final Identifier ROOT = id("collection/root");
	private static final Set<Identifier> TABS = Set.of(ROOT, id("challenge/root"), id("social/root"));
	private static Set<Identifier> story = Set.of();

	private AdvancementModule() {}

	public static void register() {
		CollectionTrigger.register();
		Challenges.register();
		ServerLifecycleEvents.SERVER_STARTED.register(AdvancementModule::load);
		ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
			if (success)
				load(server);
		});
		ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> unlock(handler.player));
	}

	private static void load(MinecraftServer server) {
		var tree = server.getAdvancements().tree();
		var root = tree.get(Identifier.parse("minecraft:story/root"));
		story = server.getAdvancements()
		            .getAllAdvancements()
		            .stream()
		            .map(AdvancementHolder::id)
		            .filter(key
		                    -> key.getNamespace().equals("minecraft") && tree.get(key) != null &&
		                           tree.get(key).root() == root)
		            .collect(Collectors.toUnmodifiableSet());
		server.getPlayerList().getPlayers().forEach(AdvancementModule::unlock);
	}

	public static void changed(ServerPlayer player, Identifier advancement) {
		if (story.contains(advancement))
			unlock(player);
	}

	private static void unlock(ServerPlayer player) {
		if (!story.isEmpty() && story.stream().allMatch(key -> done(player, key))) {
			for (var tab : TABS)
				award(player, tab.getPath());
		}
	}

	public static boolean tab(AdvancementNode node) { return node != null && TABS.contains(node.holder().id()); }

	static Identifier id(String path) { return Identifier.fromNamespaceAndPath("smp3", path); }
	public static boolean unlocked(ServerPlayer player) { return done(player, ROOT); }
	public static boolean done(ServerPlayer player, Identifier id) {
		var holder = player.level().getServer().getAdvancements().get(id);
		return holder != null && player.getAdvancements().getOrStartProgress(holder).isDone();
	}

	public static void award(ServerPlayer player, String path) { award(player, path, "done"); }
	public static void award(ServerPlayer player, String path, String criterion) {
		var holder = player.level().getServer().getAdvancements().get(id(path));
		if (holder != null && !player.getAdvancements().getOrStartProgress(holder).isDone())
			player.getAdvancements().award(holder, criterion);
	}

	public static void witnesses(Entity subject, String path) {
		if (subject.level() instanceof ServerLevel level)
			for (var player : level.players())
				if (!player.isSpectator() && subject.distanceToSqr(player) <= 32 * 32)
					award(player, path);
	}
}
