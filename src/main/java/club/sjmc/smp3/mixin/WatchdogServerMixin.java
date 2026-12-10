package club.sjmc.smp3.mixin;
import java.util.function.BooleanSupplier;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.watchdog.WatchdogModule;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder.Phase;

import net.minecraft.network.PacketProcessor;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ServerFunctionManager;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.players.PlayerList;

@Mixin(MinecraftServer.class)
public abstract class WatchdogServerMixin {
	@WrapMethod(method = "processPacketsAndTick")
	private void smp3$recordTick(boolean sprinting, Operation<Void> original) {
		MinecraftServer server = (MinecraftServer)(Object)this;
		WatchdogModule.beginTick(server);
		try {
			original.call(sprinting);
		} finally {
			WatchdogModule.endTick(server);
		}
	}

	@WrapMethod(method = "tickServer")
	private void smp3$tick(BooleanSupplier haveTime, Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call(haveTime);
			return;
		}
		recorder.phase("", Phase.TICK);
		try {
			original.call(haveTime);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "processPacketsAndTick",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/network/PacketProcessor;processQueuedPackets()V"))
	private void
	smp3$packets(PacketProcessor processor, Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call(processor);
			return;
		}
		recorder.phase("", Phase.PACKETS);
		try {
			original.call(processor);
		} finally {
			recorder.exit();
		}
	}

	@WrapMethod(method = "autoSave")
	private void smp3$save(Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call();
			return;
		}
		recorder.phase("", Phase.SAVE);
		try {
			original.call();
		} finally {
			recorder.exit();
		}
	}

	@WrapMethod(method = "tickConnection")
	private void smp3$connections(Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call();
			return;
		}
		recorder.phase("", Phase.CONNECTION);
		try {
			original.call();
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tickChildren",
	               at = @At(value = "INVOKE", target = "Lnet/minecraft/server/ServerFunctionManager;tick()V"))
	private void
	smp3$functions(ServerFunctionManager manager, Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call(manager);
			return;
		}
		recorder.phase("", Phase.FUNCTIONS);
		try {
			original.call(manager);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tickChildren",
	               at = @At(value = "INVOKE", target = "Lnet/minecraft/server/players/PlayerList;tick()V"))
	private void
	smp3$players(PlayerList players, Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call(players);
			return;
		}
		recorder.phase("", Phase.PLAYERS);
		try {
			original.call(players);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tickChildren",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/server/network/PlayerChunkSender;sendNextChunks(Lnet/minecraft/"
	                                 + "server/level/ServerPlayer;)V"))
	private void
	smp3$chunks(PlayerChunkSender sender, ServerPlayer player, Operation<Void> original) {
		var recorder = WatchdogModule.active();
		if (recorder == null) {
			original.call(sender, player);
			return;
		}
		recorder.phase(player.level(), Phase.CHUNK_SEND);
		try {
			original.call(sender, player);
		} finally {
			recorder.exit();
		}
	}
}
