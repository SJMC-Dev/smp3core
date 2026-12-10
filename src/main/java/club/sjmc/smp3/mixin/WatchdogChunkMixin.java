package club.sjmc.smp3.mixin;
import java.util.List;
import java.util.function.BooleanSupplier;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import club.sjmc.smp3.watchdog.WatchdogModule;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder.Phase;

import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.LocalMobCapCalculator;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;

@Mixin(ServerChunkCache.class)
public abstract class WatchdogChunkMixin {
	@Shadow
	@Final
	private ServerLevel level;

	@WrapMethod(method = "tick")
	private void smp3$chunks(BooleanSupplier haveTime, boolean tickChunks, Operation<Void> original) {
		var recorder = WatchdogModule.active(level);
		if (recorder == null) {
			original.call(haveTime, tickChunks);
			return;
		}
		recorder.phase(level, Phase.CHUNKS);
		try {
			original.call(haveTime, tickChunks);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(
	    method = "tickChunks(Lnet/minecraft/util/profiling/ProfilerFiller;)V",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/level/NaturalSpawner;createState(ILnet/minecraft/server/level/"
	                      + "ServerLevel;Lnet/minecraft/world/level/NaturalSpawner$ChunkGetter;Lnet/minecraft/world/"
	                      + "level/LocalMobCapCalculator;)Lnet/minecraft/world/level/NaturalSpawner$SpawnState;"))
	private NaturalSpawner.SpawnState
	smp3$spawnCounts(int count, ServerLevel world, NaturalSpawner.ChunkGetter chunks, LocalMobCapCalculator caps,
	                 Operation<NaturalSpawner.SpawnState> original) {
		var recorder = WatchdogModule.active(world);
		if (recorder == null)
			return original.call(count, world, chunks, caps);
		recorder.phase(world, Phase.SPAWNING);
		try {
			return original.call(count, world, chunks, caps);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tickSpawningChunk",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/world/level/NaturalSpawner;spawnForChunk(Lnet/minecraft/server/"
	                                 + "level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/"
	                                 + "world/level/NaturalSpawner$SpawnState;Ljava/util/List;)V"))
	private void
	smp3$spawn(ServerLevel world, LevelChunk chunk, NaturalSpawner.SpawnState state, List<MobCategory> categories,
	           Operation<Void> original) {
		var recorder = WatchdogModule.active(world);
		if (recorder == null) {
			original.call(world, chunk, state, categories);
			return;
		}
		recorder.phase(world, Phase.SPAWNING);
		try {
			original.call(world, chunk, state, categories);
		} finally {
			recorder.exit();
		}
	}
}
