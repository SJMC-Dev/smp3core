package club.sjmc.smp3.watchdog.mixin;

import java.util.concurrent.locks.LockSupport;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import net.minecraft.gametest.framework.GameTestServer;

@Mixin(GameTestServer.class)
abstract class BenchmarkClockMixin {
	@Unique
	private long smp3$previous;

	// Keep wall-clock recordings within the test tick budget; benchmarks use the requested TPS.
	@WrapMethod(method = "waitUntilNextTick")
	private void pace(Operation<Void> original) {
		original.call();
		boolean benchmark = Boolean.getBoolean("smp3.watchdog.benchmark") || Boolean.getBoolean("smp3.watchdog.stress");
		long interval = benchmark ? 1_000_000_000L / Integer.getInteger("smp3.watchdog.tps", 20) : 1_000_000L;
		long remaining = interval - (System.nanoTime() - smp3$previous);
		while (remaining > 0) {
			LockSupport.parkNanos(remaining);
			remaining = interval - (System.nanoTime() - smp3$previous);
		}
		smp3$previous = System.nanoTime();
	}
}
