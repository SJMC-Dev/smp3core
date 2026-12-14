package club.sjmc.smp3.watchdog;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.watchdog.cleanup.CleanupScheduler;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.Container;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.entity.HopperBlockEntity;

final class CleanupStress {
	private final GameTestHelper test;
	private final ServerLevel level;
	private final WatchdogModule module = WatchdogModule.current();
	private final CleanupScheduler cleaner;
	private final List<ItemEntity> items = new ArrayList<>();
	private final List<BlockPos> blocks = new ArrayList<>();
	private final List<Long> ticks = new ArrayList<>(), baseline = new ArrayList<>();
	private final List<String> messages = new ArrayList<>();
	private final AtomicLong commandLatency = new AtomicLong();
	private final BlockPos center = new BlockPos(1920, 100, 1920);
	private final BlockPos weak = center.offset(16, 0, 0);
	private final CommandSourceStack console;
	private volatile boolean probing;
	private String scenario;
	private long started, enabledAt, firstRemoval, spawned, supplied, collected, nextProgress, drainedAt;
	private CleanupScheduler.Statistics before;
	private boolean done, enabled, cpu;

	CleanupStress(GameTestHelper test) throws Exception {
		this.test = test;
		level = test.getLevel();
		cleaner = (CleanupScheduler)field("cleanup").get(module);
		console = level.getServer().createCommandSourceStack().withSource(new CommandSource() {
			public void sendSystemMessage(Component message) { messages.add(message.getString()); }
			public boolean acceptsSuccess() { return true; }
			public boolean acceptsFailure() { return true; }
			public boolean shouldInformAdmins() { return false; }
		});
	}

	void run() {
		for (int i = 0; i < 4; i++) {
			BlockPos pos = center.offset(i * 160, 0, 0);
			level.setChunkForced(pos.getX() >> 4, pos.getZ() >> 4, true);
			level.getChunk(pos.offset(32, 0, 0));
		}
		var sequence = test.startSequence()
		                   .thenWaitUntil(() -> {
			                   test.assertTrue(read("config") != null && level.isPositionEntityTicking(center) &&
							                       level.areEntitiesLoaded(ChunkPos.pack(weak.offset(16, 0, 0))),
							                   "Waiting for chunks/config");
			                   test.assertTrue(!level.isPositionEntityTicking(weak) &&
							                       level.shouldTickBlocksAt(ChunkPos.pack(weak)),
							                   "Weak fixture is not block-ticking");
		                   })
		                   .thenExecute(this::startProbe);
		for (String name : System.getProperty("smp3.watchdog.stressCases").split(",")) {
			if (name.equals("projectiles")) {
				projectiles(sequence);
				continue;
			}
			if (name.equals("lifecycle")) {
				lifecycle(sequence);
				continue;
			}
			sequence.thenExecute(() -> prepare(name))
			    .thenWaitUntil(() -> test.assertTrue(done, "Stress scenario running: " + scenario))
			    .thenExecute(this::report);
		}
		sequence.thenExecute(this::close).thenSucceed();
		test.onEachTick(this::tick);
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			probing = false;
			clear();
		});
	}

	private void projectiles(GameTestSequence sequence) {
		sequence
		    .thenExecute(() -> {
			    clear();
			    done = true;
			    scenario = "projectiles";
			    before = cleaner.statistics();
			    var settings = WatchdogConfig.parse(WatchdogConfig.DEFAULTS.replace("false", "true")).resolve();
			    cleaner.configure(new WatchdogConfig.Policies(policy(true).items(), settings.projectiles()));
			    for (int i = 0; i < 128; i++)
				    add(false);
			    var stack = new ItemStack(Items.SNOWBALL);
			    for (int i = 0; i < 50000; i++)
				    level.addFreshEntity(
				        new Snowball(level, weak.getX() + .5, weak.getY() + 6, weak.getZ() + .5, stack));
			    test.assertTrue(cleaner.statistics().projectiles() == 50000, "Missing loaded snowballs");
			    enabledAt = System.nanoTime();
			    commandLatency.set(0);
		    })
		    .thenWaitUntil(() -> test.assertTrue(cleaner.statistics().projectiles() == 256, "Draining snowballs"))
		    .thenExecute(() -> {
			    var after = cleaner.statistics();
			    test.assertTrue(after.removedProjectiles() - before.removedProjectiles() == 49744 &&
				                    after.removedStacks() - before.removedStacks() == 1,
				                "Incorrect mixed cleanup totals");
			    Smp3Core.LOGGER.info("CLEANUP STRESS 50000 snowballs to 256 in {} ms, cleanup {} ms, max command {} ms",
				                     (System.nanoTime() - enabledAt) / 1e6,
				                     (after.processingNanos() - before.processingNanos()) / 1e6,
				                     commandLatency.get() / 1e6);
			    cleaner.configure(
			        WatchdogConfig.parse(WatchdogConfig.DEFAULTS.replace("false", "true").replace("120", "1"))
			            .resolve());
		    })
		    .thenWaitUntil(
		        () -> test.assertTrue(cleaner.statistics().projectiles() == 0, "Waiting for weak chunk timeout"));
	}

	private void lifecycle(GameTestSequence sequence) {
		var id = new UUID[1];
		sequence
		    .thenExecute(() -> {
			    clear();
			    done = true;
			    scenario = "lifecycle";
			    add(false);
			    id[0] = items.getFirst().getUUID();
			    level.setChunkForced(center.getX() >> 4, center.getZ() >> 4, false);
		    })
		    .thenWaitUntil(
		        () -> test.assertTrue(!level.areEntitiesLoaded(ChunkPos.pack(weak)), "Waiting for real unload"))
		    .thenExecute(() -> {
			    test.assertTrue(cleaner.statistics().trackedItems() == 0, "Unload retained item references");
			    level.setChunkForced(center.getX() >> 4, center.getZ() >> 4, true);
		    })
		    .thenWaitUntil(() -> test.assertTrue(level.getEntity(id[0]) != null, "Waiting for saved item reload"))
		    .thenExecute(() -> {
			    test.assertTrue(cleaner.statistics().trackedItems() == 1, "Reload lost or duplicated membership");
			    var item = (ItemEntity)level.getEntity(id[0]);
			    item.setPos(center.getX() + .5, center.getY() + 8, center.getZ() + .5);
			    test.assertTrue(cleaner.statistics().trackedItems() == 1, "Cross-chunk movement duplicated membership");
			    item.discard();
			    test.assertTrue(cleaner.statistics().trackedItems() == 0, "Removal retained item references");
			    Smp3Core.LOGGER.info("CLEANUP STRESS lifecycle passed actual unload/save/reload/move/remove");
		    });
	}

	private void startProbe() {
		probing = true;
		Thread.ofVirtual().start(() -> {
			while (probing) {
				long sent = System.nanoTime();
				try {
					level.getServer()
					    .submit(() -> {
						    if (!probing)
							    return;
						    try {
							    level.getServer().getCommands().getDispatcher().execute("seed", console);
						    } catch (Exception e) {
							    throw new RuntimeException(e);
						    }
						    commandLatency.accumulateAndGet(System.nanoTime() - sent, Math::max);
					    })
					    .get(5, TimeUnit.SECONDS);
					Thread.sleep(250);
				} catch (Exception e) {
					if (probing)
						commandLatency.set(TimeUnit.SECONDS.toNanos(5));
					return;
				}
			}
		});
	}

	private void prepare(String name) {
		clear();
		scenario = name;
		done = enabled = false;
		cpu = name.equals("cpu");
		ticks.clear();
		baseline.clear();
		messages.clear();
		commandLatency.set(0);
		spawned = supplied = firstRemoval = collected = drainedAt = 0;
		cleaner.configure(policy(false));
		for (int i = 0; i < 16; i++) {
			BlockPos hopper = weak.offset(i % 4 * 3, 0, i / 4 * 3);
			place(hopper.below(), Blocks.CHEST.defaultBlockState());
			place(hopper, Blocks.HOPPER.defaultBlockState());
			((HopperBlockEntity)level.getBlockEntity(hopper)).setItem(0, new ItemStack(Items.STONE, 64));
		}
		BlockPos furnace = weak.offset(1, 3, 1);
		place(furnace, Blocks.FURNACE.defaultBlockState());
		var inventory = (AbstractFurnaceBlockEntity)level.getBlockEntity(furnace);
		inventory.setItem(0, new ItemStack(Items.RAW_IRON, 64));
		inventory.setItem(1, new ItemStack(Items.COAL, 64));
		int count = name.contains("65536")          ? 65536
		            : name.contains("32768") || cpu ? 32768
		            : name.equals("protected")      ? 32768
		                                            : 0;
		long spawnStart = System.nanoTime();
		for (int i = 0; i < count; i++)
			add(name.equals("protected"));
		Smp3Core.LOGGER.info("CLEANUP STRESS {} populationMs={}", name, (System.nanoTime() - spawnStart) / 1e6);
		started = System.nanoTime();
		nextProgress = started;
		before = cleaner.statistics();
		if (name.startsWith("active") || name.startsWith("distributed")) {
			enabled = true;
			enabledAt = started;
			cleaner.configure(policy(true));
		}
		if (name.equals("report") || name.equals("weak32768"))
			module.record(console, 5);
	}

	private void add(boolean protectedItem) {
		int index = (int)spawned++;
		BlockPos pos = scenario.startsWith("active")        ? center
		               : scenario.startsWith("border")      ? weak.offset(16, 0, 0)
		               : scenario.startsWith("distributed") ? center.offset(index % 4 * 160, 0, 0)
		                                                    : weak;
		var item =
		    new ItemEntity(level, pos.getX() + .5 + index % 14, pos.getY() + 8, pos.getZ() + .5 + index / 14 % 14,
			               new ItemStack(protectedItem ? Items.DIAMOND : Items.STONE, 64));
		item.setNoGravity(true);
		item.setDeltaMovement(0, 0, 0);
		level.addFreshEntity(item);
		items.add(item);
	}

	private void tick() {
		if (scenario == null || done)
			return;
		long now = System.nanoTime();
		double elapsed = (now - started) / 1e9;
		(enabled ? ticks : baseline)
		    .add(level.getServer().getTickTimesNanos()[(level.getServer().getTickCount() - 1) % 100]);
		if (cpu) {
			long end = System.nanoTime() + 60_000_000L;
			long value = 1;
			while (System.nanoTime() < end)
				value = Long.rotateLeft(value * 31 + 7, 3);
			collected ^= value;
		}
		boolean growth = scenario.startsWith("growth");
		if (growth && !enabled)
			for (int i = 0; i < 1024 && spawned < 32768; i++)
				add(false);
		if (!enabled && elapsed >= 2 && (!growth || spawned >= 32768)) {
			enabled = true;
			enabledAt = now;
			before = cleaner.statistics();
			cleaner.configure(policy(true));
		}
		if (!enabled)
			return;
		double activeSeconds = (now - enabledAt) / 1e9;
		if (now >= nextProgress) {
			nextProgress = now + 5_000_000_000L;
			Smp3Core.LOGGER.info("CLEANUP PROGRESS {} seconds={} stats={}", scenario, activeSeconds,
			                     cleaner.statistics());
		}
		if (growth && activeSeconds < 6) {
			int amount = activeSeconds < 3 ? (scenario.equals("growthOverload") ? 65536 : 4096) : 2;
			for (int i = 0; i < amount && cleaner.statistics().trackedItems() < 100000; i++) {
				add(false);
				supplied++;
			}
		}
		long removed = cleaner.statistics().removedStacks() - before.removedStacks();
		if (removed > 0 && firstRemoval == 0)
			firstRemoval = now;
		int target = scenario.startsWith("distributed") ? 4 * 128 : 128;
		if ((!growth || activeSeconds >= 6) && cleaner.statistics().trackedItems() < target && drainedAt == 0)
			drainedAt = now;
		done =
		    scenario.equals("report") ? activeSeconds >= 6 && !(boolean)read("occupied")
			: scenario.equals("protected") || scenario.equals("idle")
		        ? activeSeconds >= 4
		        : (!growth || activeSeconds >= 6) && activeSeconds >= 2 && cleaner.statistics().trackedItems() < target;
		test.assertTrue(activeSeconds < (scenario.contains("65536") ? 180 : 90),
		                "Cleanup exceeded 90-second acceptance ceiling: " + scenario);
	}

	private void report() {
		var after = cleaner.statistics();
		long[] durations = ticks.stream().mapToLong(Long::longValue).sorted().toArray();
		long remaining = items.stream().filter(ItemEntity::isAlive).count();
		long removed = after.removedStacks() - before.removedStacks();
		Smp3Core.LOGGER.info(
		    "CLEANUP STRESS {} tps={} spawned={} supplied={} remaining={} removed={} other={} firstMs={} drainMs={} "
		        + "cleanupMs={} runs={} inspections={} baselineMeanMs={} meanMs={} p95Ms={} p99Ms={} maxMs={} "
		        + "commandMs={}",
		    scenario, Integer.getInteger("smp3.watchdog.tps", 20), spawned, supplied, remaining, removed,
		    spawned - remaining - removed, firstRemoval == 0 ? 0 : (firstRemoval - enabledAt) / 1e6,
		    (drainedAt == 0 ? 0 : drainedAt - enabledAt) / 1e6,
		    (after.processingNanos() - before.processingNanos()) / 1e6, after.runs() - before.runs(),
		    after.inspections() - before.inspections(),
		    baseline.stream().mapToLong(Long::longValue).average().orElse(Double.NaN) / 1e6,
		    Arrays.stream(durations).average().orElse(0) / 1e6,
		    durations[(int)Math.ceil(durations.length * .95) - 1] / 1e6,
		    durations[(int)Math.ceil(durations.length * .99) - 1] / 1e6, durations[durations.length - 1] / 1e6,
		    commandLatency.get() / 1e6);
		test.assertTrue(commandLatency.get() < 1_000_000_000L, "Stress command latency exceeded one second");
		test.assertTrue(level.getBlockState(weak.offset(1, 3, 1)).getValue(AbstractFurnaceBlock.LIT),
		                "Weak furnace stopped");
		test.assertTrue(((HopperBlockEntity)level.getBlockEntity(weak)).getItem(0).getCount() < 64,
		                "Weak hopper stopped");
		if (scenario.equals("protected"))
			test.assertTrue(removed == 0 && remaining == 32768, "Protected pile was deleted");
		if (scenario.equals("idle"))
			test.assertTrue(after.inspections() == before.inspections(), "Idle cleanup scanned items");
		if (scenario.equals("report")) {
			messages.forEach(line -> Smp3Core.LOGGER.info("CLEANUP TOP {}", line));
			test.assertTrue(messages.stream().anyMatch(s -> s.contains("方块运算/弱加载")) &&
			                    messages.stream().anyMatch(s -> s.contains("minecraft:hopper")),
			                "Weak chunk attribution missing");
		}
	}

	private WatchdogConfig.Policies policy(boolean enabled) {
		return new WatchdogConfig.Policies(new WatchdogConfig.Policy<>(enabled, WatchdogConfig.Mode.WHITELIST_FIRST,
		                                                               Set.of(Items.DIAMOND), Set.of(),
		                                                               List.of(new WatchdogConfig.Rule(128, 0))),
		                                   ((WatchdogConfig)read("config")).resolve().projectiles());
	}
	private void place(BlockPos pos, BlockState state) {
		level.setBlockAndUpdate(pos, state);
		blocks.add(pos);
	}
	private void clear() {
		cleaner.configure(policy(false));
		items.forEach(ItemEntity::discard);
		items.clear();
		for (BlockPos pos : blocks) {
			if (level.getBlockEntity(pos) instanceof Container container)
				container.clearContent();
			level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
		}
		blocks.clear();
	}
	private void close() {
		probing = false;
		clear();
		cleaner.configure(((WatchdogConfig)read("config")).resolve());
		for (int i = 0; i < 4; i++)
			level.setChunkForced((center.getX() + i * 160) >> 4, center.getZ() >> 4, false);
	}
	private static Field field(String name) throws Exception {
		Field field = WatchdogModule.class.getDeclaredField(name);
		field.setAccessible(true);
		return field;
	}
	private Object read(String name) {
		try {
			return field(name).get(module);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
}
