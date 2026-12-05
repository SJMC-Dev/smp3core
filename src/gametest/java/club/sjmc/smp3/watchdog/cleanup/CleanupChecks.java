package club.sjmc.smp3.watchdog.cleanup;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import club.sjmc.smp3.watchdog.WatchdogConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

public final class CleanupChecks {
	public static void run(GameTestHelper test) {
		var now = new AtomicLong();
		var service = new ItemCleanupService(now::get);
		var pos = test.absolutePos(new BlockPos(1, 2, 1));
		var item = item(test, pos);
		service.configure(policy(1, 2));
		service.add(item);
		service.tick();
		long inspected = service.statistics().inspections();
		for (int i = 0; i < 100; i++)
			service.tick();
		test.assertTrue(service.statistics().inspections() == inspected, "Idle calls rescanned young items");
		now.set(1_000_000_000L);
		var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, test.getLevel().registryAccess());
		item.saveWithoutId(output);
		service.remove(item);
		now.set(100_000_000_000L);
		var restored = item(test, pos);
		restored.load(
		    TagValueInput.create(ProblemReporter.DISCARDING, test.getLevel().registryAccess(), output.buildResult()));
		service.add(restored);
		service.tick();
		test.assertTrue(!restored.isRemoved(), "Offline time advanced cleanup age");
		now.addAndGet(1_000_000_000L);
		service.tick();
		test.assertTrue(restored.isRemoved(), "Saved loaded time or non-ticking age was lost");
		service.clear();

		service.configure(policy(128, 0));
		for (int i = 0; i < 2048; i++) {
			var entry = item(test, pos);
			service.add(entry);
		}
		var other = item(test, pos.offset(16, 0, 0));
		for (int i = 0; i < 128; i++)
			service.add(i == 0 ? other : item(test, pos.offset(16, 0, 0)));
		long removedBefore = service.statistics().removedEntities();
		for (int i = 0; i < 10 && service.statistics().tracked() >= 256; i++) {
			now.addAndGet(200_000_000L);
			service.tick();
		}
		test.assertTrue(service.statistics().removedEntities() - removedBefore > 32 &&
		                    service.statistics().tracked() == 254,
		                "Global batches did not drain both chunks to threshold");
		test.assertTrue(other.isRemoved(), "Second chunk was starved");
		service.clear();

		var protectedItem = item(test, pos);
		protectedItem.setItem(new ItemStack(Items.DIAMOND));
		service.configure(policy(1, 0));
		service.add(protectedItem);
		now.addAndGet(200_000_000L);
		service.tick();
		inspected = service.statistics().inspections();
		for (int i = 0; i < 4; i++) {
			now.addAndGet(200_000_000L);
			service.tick();
		}
		test.assertTrue(!protectedItem.isRemoved() && service.statistics().inspections() == inspected,
		                "Protected pile was scanned too frequently");
		protectedItem.setItem(new ItemStack(Items.STONE));
		now.addAndGet(200_000_000L);
		service.tick();
		test.assertTrue(protectedItem.isRemoved(), "Changed item eligibility was never reconsidered");
		service.clear();

		var moved = item(test, pos);
		service.configure(policy(2, 0));
		service.add(moved);
		service.add(item(test, pos));
		moved.setPos(pos.getX() + 16, pos.getY(), pos.getZ());
		service.moved(moved);
		now.addAndGet(200_000_000L);
		service.tick();
		test.assertTrue(service.statistics().tracked() == 2 && !moved.isRemoved(),
		                "Movement did not update density before deletion");
		service.configure(new WatchdogConfig.Policy(false, WatchdogConfig.Mode.WHITELIST_FIRST, Set.of(), Set.of(),
		                                            List.of(new WatchdogConfig.Rule(1, 0))));
		now.addAndGet(200_000_000L);
		service.tick();
		test.assertTrue(!moved.isRemoved(), "Disable retained an active deletion decision");
		service.clear();
	}

	private static WatchdogConfig.Policy policy(int count, int age) {
		return new WatchdogConfig.Policy(true, WatchdogConfig.Mode.WHITELIST_FIRST, Set.of(Items.DIAMOND), Set.of(),
		                                 List.of(new WatchdogConfig.Rule(count, age)));
	}

	private static ItemEntity item(GameTestHelper test, BlockPos pos) {
		return new ItemEntity(test.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
	}
}
