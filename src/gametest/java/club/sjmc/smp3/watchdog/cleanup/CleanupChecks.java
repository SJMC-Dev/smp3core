package club.sjmc.smp3.watchdog.cleanup;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import club.sjmc.smp3.watchdog.WatchdogConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEgg;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;

public final class CleanupChecks {
	public static void run(GameTestHelper test) {
		var now = new AtomicLong();
		var service = new CleanupScheduler(now::get);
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
		long removedBefore = service.statistics().removedStacks();
		for (int i = 0; i < 10 && service.statistics().trackedItems() >= 256; i++) {
			now.addAndGet(200_000_000L);
			service.tick();
		}
		test.assertTrue(service.statistics().removedStacks() - removedBefore > 32 &&
		                    service.statistics().trackedItems() == 254,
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
		test.assertTrue(service.statistics().trackedItems() == 2 && !moved.isRemoved(),
		                "Movement did not update density before deletion");
		service.configure(WatchdogConfig.parse(WatchdogConfig.DEFAULTS).resolve());
		now.addAndGet(200_000_000L);
		service.tick();
		test.assertTrue(!moved.isRemoved(), "Disable retained an active deletion decision");
		service.clear();

		var egg = new ThrownEgg(test.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.EGG));
		service.add(egg);
		var stone = item(test, pos);
		service.add(stone);
		var oldest =
		    new Snowball(test.getLevel(), pos.getX() + 16, pos.getY(), pos.getZ(), new ItemStack(Items.SNOWBALL));
		service.add(oldest);
		now.addAndGet(1_000_000_000L);
		for (int i = 0; i < 299; i++)
			service.add(
			    new Snowball(test.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.SNOWBALL)));
		oldest.setPos(pos.getX(), pos.getY(), pos.getZ());
		service.moved(oldest);
		var enabled = WatchdogConfig.DEFAULTS.replace("false", "true");
		service.configure(WatchdogConfig.parse(enabled).resolve());
		for (int i = 0; i < 10 && service.statistics().projectiles() > 256; i++) {
			service.tick();
			now.addAndGet(200_000_000L);
		}
		test.assertTrue(service.statistics().projectiles() == 256 && service.statistics().removedProjectiles() == 44 &&
		                    oldest.isRemoved() && !stone.isRemoved() && !egg.isRemoved() &&
		                    service.busiestProjectileChunk().count() == 256,
		                "Mixed chunk counts or projectile threshold changed");
		service.configure(WatchdogConfig.parse(enabled.replace("minecraft:snowball", "minecraft:egg")).resolve());
		test.assertTrue(service.statistics().projectiles() == 1, "Reload did not reindex loaded projectiles");
		now.addAndGet(120_000_000_000L);
		service.tick();
		test.assertTrue(egg.isRemoved() && service.statistics().removedProjectiles() == 45,
		                "Projectile timeout or reload protection failed");
		service.clear();
	}

	public static WatchdogConfig.Policies policy(int count, int age) {
		return new WatchdogConfig.Policies(new WatchdogConfig.Policy<>(true, WatchdogConfig.Mode.WHITELIST_FIRST,
		                                                               Set.of(Items.DIAMOND), Set.of(),
		                                                               List.of(new WatchdogConfig.Rule(count, age))),
		                                   WatchdogConfig.parse(WatchdogConfig.DEFAULTS).resolve().projectiles());
	}

	private static ItemEntity item(GameTestHelper test, BlockPos pos) {
		return new ItemEntity(test.getLevel(), pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.STONE));
	}
}
