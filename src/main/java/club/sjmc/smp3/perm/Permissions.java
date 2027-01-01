package club.sjmc.smp3.perm;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import net.luckperms.api.LuckPermsProvider;
import net.luckperms.api.model.user.User;
import net.luckperms.api.node.Node;
import net.luckperms.api.util.Tristate;

import club.sjmc.smp3.Smp3Core;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;

public final class Permissions {
	private static boolean warned;

	private Permissions() {}

	public static User user(ServerPlayer player) {
		return LuckPermsProvider.get().getUserManager().getUser(player.getUUID());
	}

	public static boolean has(ServerPlayer player, String node, boolean warn) { return has(player, node, warn, false); }

	public static boolean has(ServerPlayer player, String node, boolean warn, boolean fallback) {
		try {
			User user = user(player);
			var result =
			    user == null ? Tristate.UNDEFINED : user.getCachedData().getPermissionData().checkPermission(node);
			return result == Tristate.UNDEFINED ? fallback : result.asBoolean();
		} catch (Throwable e) {
			if (warn && !warned) {
				warned = true;
				Smp3Core.LOGGER.warn("[SMP3] LuckPerms 不可用，全部玩家按普通身份处理：{}", e.toString());
			}
			return fallback;
		}
	}

	public static boolean isAdmin(CommandSourceStack source, String node) {
		return source.getEntity() == null ||
		    source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS)) ||
		    source.getEntity() instanceof ServerPlayer player && has(player, node, true);
	}
	public static CompletableFuture<Void> grant(ServerPlayer player, String node) {
		return grant(player, List.of(node));
	}
	public static CompletableFuture<Void> grant(ServerPlayer player, Collection<String> nodes) {
		var grants = new HashMap<String, Instant>();
		nodes.forEach(node -> grants.put(node, null));
		return grant(player, grants);
	}
	public static CompletableFuture<Void> grant(ServerPlayer player, Map<String, Instant> grants) {
		try {
			User user = user(player);
			if (user == null)
				throw new IllegalStateException("LuckPerms player data is not loaded: " + player.getUUID());
			grants.forEach((node, expiry) -> {
				var builder = Node.builder(node).value(true);
				if (expiry != null)
					builder.expiry(expiry);
				user.data().add(builder.build());
			});
			return LuckPermsProvider.get().getUserManager().saveUser(user);
		} catch (RuntimeException | LinkageError error) {
			return CompletableFuture.failedFuture(error);
		}
	}
}
