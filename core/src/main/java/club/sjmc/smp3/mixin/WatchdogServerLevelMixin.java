package club.sjmc.smp3.mixin;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import club.sjmc.smp3.watchdog.WatchdogModule;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder.Phase;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.entity.EntityTickList;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelTicks;

@Mixin(ServerLevel.class)
public abstract class WatchdogServerLevelMixin {
	@WrapMethod(method = "tick")
	private void smp3$world(BooleanSupplier haveTime, Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call(haveTime);
			return;
		}
		recorder.phase(this, Phase.WORLD);
		try {
			original.call(haveTime);
		} finally {
			recorder.exit();
		}
	}

	@WrapMethod(method = "tickChunk")
	private void smp3$random(LevelChunk chunk, int speed, Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call(chunk, speed);
			return;
		}
		recorder.phase(this, Phase.RANDOM_TICKS);
		try {
			original.call(chunk, speed);
		} finally {
			recorder.exit();
		}
	}

	@WrapMethod(method = "runBlockEvents")
	private void smp3$events(Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call();
			return;
		}
		recorder.phase(this, Phase.BLOCK_EVENTS);
		try {
			original.call();
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(
	    method = "tick",
	    at = @At(value = "INVOKE",
		         target = "Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V"))
	private void
	smp3$entities(EntityTickList list, Consumer<Entity> action, Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call(list, action);
			return;
		}
		recorder.phase(this, Phase.ENTITIES);
		try {
			original.call(list, action);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tick",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/world/level/entity/PersistentEntitySectionManager;tick()V"))
	private void
	smp3$entityManagement(PersistentEntitySectionManager<Entity> manager, Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call(manager);
			return;
		}
		recorder.phase(this, Phase.ENTITY_MANAGEMENT);
		try {
			original.call(manager);
		} finally {
			recorder.exit();
		}
	}

	@WrapOperation(method = "tick",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/world/ticks/LevelTicks;tick(JILjava/util/function/BiConsumer;)V"))
	private <T> void
	smp3$scheduled(LevelTicks<T> ticks, long time, int max, BiConsumer<BlockPos, T> action, Operation<Void> original) {
		var recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder == null) {
			original.call(ticks, time, max, action);
			return;
		}
		recorder.phase(this, Phase.SCHEDULED);
		try {
			original.call(ticks, time, max, action);
		} finally {
			recorder.exit();
		}
	}

	@Inject(method = "tickNonPassenger", at = @At("HEAD"))
	private void smp3$entity(Entity entity, CallbackInfo ci) {
		ServerLevel level = (ServerLevel)(Object)this;
		HotspotRecorder recorder = WatchdogModule.active(level);
		if (recorder == null)
			return;
		recorder.enter(level, entity.chunkPosition().pack(),
		               entity instanceof ItemEntity item ? BuiltInRegistries.ITEM.getKey(item.getItem().getItem())
		                                                 : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
		               entity instanceof ItemEntity ? HotspotRecorder.Kind.ITEM : HotspotRecorder.Kind.ENTITY);
	}

	@Inject(method = "tickPassenger", at = @At("HEAD"))
	private void smp3$passenger(Entity vehicle, Entity entity, CallbackInfo ci) {
		ServerLevel level = (ServerLevel)(Object)this;
		HotspotRecorder recorder = WatchdogModule.active(level);
		if (recorder == null)
			return;
		recorder.enter(level, entity.chunkPosition().pack(),
		               entity instanceof ItemEntity item ? BuiltInRegistries.ITEM.getKey(item.getItem().getItem())
		                                                 : BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()),
		               entity instanceof ItemEntity ? HotspotRecorder.Kind.ITEM : HotspotRecorder.Kind.ENTITY);
	}

	@Inject(method = "tickBlock", at = @At("HEAD"))
	private void smp3$block(BlockPos pos, Block block, CallbackInfo ci) {
		ServerLevel level = (ServerLevel)(Object)this;
		HotspotRecorder recorder = WatchdogModule.active(level);
		if (recorder == null)
			return;
		recorder.enter(level, ChunkPos.pack(pos), BuiltInRegistries.BLOCK.getKey(block), HotspotRecorder.Kind.BLOCK);
	}

	@Inject(method = "tickFluid", at = @At("HEAD"))
	private void smp3$fluid(BlockPos pos, Fluid fluid, CallbackInfo ci) {
		ServerLevel level = (ServerLevel)(Object)this;
		HotspotRecorder recorder = WatchdogModule.active(level);
		if (recorder == null)
			return;
		recorder.enter(level, ChunkPos.pack(pos), BuiltInRegistries.FLUID.getKey(fluid), HotspotRecorder.Kind.FLUID);
	}

	@Inject(method = {"tickNonPassenger", "tickPassenger", "tickBlock", "tickFluid"}, at = @At("RETURN"))
	private void smp3$end(CallbackInfo ci) {
		HotspotRecorder recorder = WatchdogModule.active((ServerLevel)(Object)this);
		if (recorder != null)
			recorder.exit();
	}

	@WrapOperation(method = "doBlockEvent",
	               at = @At(value = "INVOKE",
	                        target = "Lnet/minecraft/world/level/block/state/BlockState;triggerEvent(Lnet/minecraft/"
	                                 + "world/level/Level;Lnet/minecraft/core/BlockPos;II)Z"))
	private boolean
	smp3$blockEvent(BlockState state, Level level, BlockPos pos, int type, int data, Operation<Boolean> original) {
		HotspotRecorder recorder = WatchdogModule.active(level);
		if (recorder == null)
			return original.call(state, level, pos, type, data);
		recorder.enter(level, ChunkPos.pack(pos), BuiltInRegistries.BLOCK.getKey(state.getBlock()),
		               HotspotRecorder.Kind.BLOCK_EVENT);
		try {
			return original.call(state, level, pos, type, data);
		} finally {
			recorder.exit();
		}
	}
}
