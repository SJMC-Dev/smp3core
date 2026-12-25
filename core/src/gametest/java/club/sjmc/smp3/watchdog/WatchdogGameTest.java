package club.sjmc.smp3.watchdog;

import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import com.google.gson.JsonParser;
import com.mojang.brigadier.exceptions.CommandSyntaxException;

import club.sjmc.smp3.watchdog.cleanup.CleanupScheduler;
import club.sjmc.smp3.watchdog.cleanup.CleanupChecks;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder;
import club.sjmc.smp3.watchdog.hotspot.HotspotReport;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;

public final class WatchdogGameTest {
	@GameTest(maxTicks = 100000)
	public void commandsAndCleanup(GameTestHelper test) throws Exception {
		if (Boolean.getBoolean("smp3.watchdog.idle")) {
			test.succeed();
			return;
		}
		CleanupChecks.run(test);
		checkBlockEvents(test);
		var module = WatchdogModule.current();
		var configField = WatchdogModule.class.getDeclaredField("config");
		configField.setAccessible(true);
		var occupied = WatchdogModule.class.getDeclaredField("occupied");
		occupied.setAccessible(true);
		Path file = FabricLoader.getInstance().getConfigDir().resolve("smp3/watchdog.json");
		List<String> messages = new ArrayList<>();
		boolean[] reportRejected = new boolean[1];
		CommandSourceStack console =
		    test.getLevel().getServer().createCommandSourceStack().withSource(new CommandSource() {
			    public void sendSystemMessage(Component message) {
				    messages.add(message.getString());
				    if (message.getString().startsWith("SMP3 性能  "))
					    reportRejected[0] =
					        module.top(test.getLevel().getServer().createCommandSourceStack(), 5, 0) == 0;
			    }
			    public boolean acceptsSuccess() { return true; }
			    public boolean acceptsFailure() { return true; }
			    public boolean shouldInformAdmins() { return false; }
		    });
		var dispatcher = test.getLevel().getServer().getCommands().getDispatcher();
		var player = (ServerPlayer)test.makeMockServerPlayer(GameType.SURVIVAL);
		try {
			dispatcher.execute("smp3 perf cleanup items on", player.createCommandSourceStack());
			throw new AssertionError("Unauthorized watchdog command accepted");
		} catch (CommandSyntaxException expected) {
		}
		List<ItemEntity> items = new ArrayList<>();
		String legacy = JsonParser.parseString(WatchdogConfig.DEFAULTS).getAsJsonObject().get("items").toString();
		byte[][] original = new byte[1][];
		var writable = new AtomicReference<Set<PosixFilePermission>>();
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			try {
				if (writable.get() != null)
					Files.setPosixFilePermissions(file.getParent(), writable.get());
				if (original[0] != null)
					Files.write(file, original[0]);
			} catch (Exception e) {
				throw new RuntimeException(e);
			}
		});
		test.startSequence()
		    .thenWaitUntil(
		        () -> test.assertTrue(read(configField, module) != null, "Waiting for initial watchdog config"))
		    .thenExecute(() -> {
			    try {
				    original[0] = Files.readAllBytes(file);
				    Files.writeString(file,
					                  legacy
					                      .replace("\"blacklist\":[]",
					                               "\"blacklist\": [\"minecraft:diamond\", \"minecraft:cobblestone\"]")
					                      .replace("\"whitelist\":[]", "\"whitelist\": [\"minecraft:cobblestone\"]")
					                      .replace("128", "2")
					                      .replace("240", "60"));
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }
			    module.change(console, "items", true);
		    })
		    .thenWaitUntil(()
			                   -> test.assertTrue(((WatchdogConfig)read(configField, module)).items().enabled(),
			                                      "Waiting for enabled cleanup"))
		    .thenExecute(() -> {
			    try {
				    var active = read(configField, module);
				    String saved = Files.readString(file);
				    test.assertTrue(dispatcher.execute("smp3 perf cleanup", console) == 1,
					                "Cleanup status command failed");
				    test.assertTrue(read(configField, module) == active && Files.readString(file).equals(saved),
					                "Status command changed configuration");
				    test.assertTrue(messages.stream().anyMatch(line -> line.contains("掉落物  开启")) &&
					                    messages.stream().anyMatch(line -> line.contains("≥2 个 / 60 秒")),
					                "Status does not show the applied configuration");
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }

			    var policy = ((WatchdogConfig)read(configField, module)).resolve().items();
			    test.assertTrue(!policy.eligible(Items.DIAMOND) && policy.eligible(Items.COBBLESTONE) &&
				                    policy.eligible(Items.STONE),
				                "List precedence changed");
			    for (String mode : List.of("whitelist-first", "blacklist-first")) {
				    boolean[] expected = mode.equals("whitelist-first") ? new boolean[] {true, false, true, true}
					                                                    : new boolean[] {false, false, true, false};
				    for (int mask = 0; mask < 4; mask++) {
					    boolean black = (mask & 1) != 0, white = (mask & 2) != 0;
					    String json = legacy.replace("whitelist-first", mode)
						                  .replace("\"blacklist\":[]",
						                           "\"blacklist\": " + (black ? "[\"#minecraft:planks\"]" : "[]"))
						                  .replace("\"whitelist\":[]",
						                           "\"whitelist\": " + (white ? "[\"minecraft:oak_planks\"]" : "[]"));
					    var tagged = WatchdogConfig.parse(json).resolve().items();
					    test.assertTrue(tagged.eligible(Items.OAK_PLANKS) == expected[mask],
						                "Mode/item/tag precedence: " + mode + "/" + mask);
					    test.assertTrue(tagged.eligible(Items.BIRCH_PLANKS) ==
						                    (mode.equals("whitelist-first") && !black),
						                "Tag-only match changed");
				    }
			    }
			    test.assertTrue(policy.minimumAge(256) == 120000 && policy.minimumAge(255) == 60000 &&
				                    policy.minimumAge(1) == Long.MAX_VALUE,
				                "Threshold fallback changed");
			    for (Item item : List.of(Items.DIAMOND, Items.COBBLESTONE, Items.STONE, Items.GOLD_INGOT)) {
				    BlockPos pos = test.absolutePos(new BlockPos(1, 2, 1));
				    ItemEntity entity = new ItemEntity(test.getLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5,
					                                   new ItemStack(item, 64));
				    entity.setNoGravity(true);
				    entity.setDeltaMovement(0, 0, 0);
				    if (item == Items.GOLD_INGOT)
					    entity.setUnlimitedLifetime();
				    else if (item != Items.STONE) {
					    try {
						    var age = ItemEntity.class.getDeclaredField("age");
						    age.setAccessible(true);
						    age.setInt(entity, 2000);
					    } catch (Exception e) {
						    throw new RuntimeException(e);
					    }
				    }
				    test.getLevel().addFreshEntity(entity);
				    items.add(entity);
			    }
		    })
		    .thenWaitUntil(() -> test.assertTrue(items.get(1).isRemoved(), "Eligible old item was not cleaned"))
		    .thenExecute(() -> {
			    test.assertTrue(!items.get(0).isRemoved() && !items.get(2).isRemoved() && !items.get(3).isRemoved(),
				                "Cleanup removed protected, young or non-expiring item");
			    try {
				    var root = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
				    var json = root.getAsJsonObject("items");
				    json.addProperty("mode", "blacklist-first");
				    json.add("whitelist", JsonParser.parseString("[\"minecraft:stone\"]"));
				    json.getAsJsonArray("rules").get(0).getAsJsonObject().addProperty("minimumAgeSeconds", 0);
				    Files.writeString(file, root.toString());
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }
			    module.reload(console);
		    })
		    .thenWaitUntil(()
			                   -> test.assertTrue(((WatchdogConfig)read(configField, module)).items().mode() ==
			                                          WatchdogConfig.Mode.BLACKLIST_FIRST,
			                                      "Mode reload pending"))
		    .thenWaitUntil(() -> test.assertTrue(items.get(2).isRemoved(), "Reloaded mode/lists/age did not apply"))
		    .thenExecute(() -> {
			    test.assertTrue(!items.get(0).isRemoved() && !items.get(3).isRemoved(),
				                "Reload removed protected items");
			    module.change(console, "items", false);
			    try {
				    dispatcher.execute("smp3 perf cleanup projectiles on", console);
			    } catch (CommandSyntaxException e) {
				    throw new AssertionError(e);
			    }
			    module.change(console, "items", true);
			    module.change(console, "items", false);
		    })
		    .thenWaitUntil(()
			                   -> test.assertTrue(messages.stream().filter(s -> s.endsWith("cleanup off")).count() == 2,
			                                      "Ordered toggles not complete"))
		    .thenExecute(() -> {
			    try {
				    if (Files.getFileStore(file).supportsFileAttributeView("posix")) {
					    writable.set(Files.getPosixFilePermissions(file.getParent()));
					    Files.setPosixFilePermissions(file.getParent(), PosixFilePermissions.fromString("r-xr-xr-x"));
					    if (Files.isWritable(file.getParent())) {
						    Files.setPosixFilePermissions(file.getParent(), writable.get());
						    writable.set(null);
					    } else
						    module.change(console, "items", true);
				    }
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }
		    })
		    .thenWaitUntil(()
			                   -> test.assertTrue(writable.get() == null ||
			                                          messages.stream().anyMatch(
		                                                  s -> s.startsWith("Watchdog configuration unchanged:")),
			                                      "Write failure not reported"))
		    .thenExecute(() -> {
			    try {
				    if (writable.get() != null)
					    Files.setPosixFilePermissions(file.getParent(), writable.get());
				    test.assertTrue(!((WatchdogConfig)read(configField, module)).items().enabled(),
					                "Write failure changed runtime state");
				    messages.clear();
				    var disk = WatchdogConfig.parse(Files.readString(file));
				    test.assertTrue(!disk.items().enabled() && disk.projectiles().enabled(),
					                "Toggle was not persisted");
				    Files.writeString(
				        file, WatchdogConfig.DEFAULTS.replace("minecraft:snowball", "minecraft:unknown_projectile"));
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }
			    module.reload(console);
		    })
		    .thenWaitUntil(()
			                   -> test.assertTrue(
		                           messages.stream().anyMatch(s -> s.startsWith("Watchdog configuration unchanged:")),
		                           "Invalid reload did not report failure"))
		    .thenExecute(() -> {
			    test.assertTrue(((WatchdogConfig)read(configField, module)).projectiles().enabled(),
				                "Invalid reload changed runtime state");
			    BlockPos pos = test.absolutePos(new BlockPos(1, 2, 1));
			    var totem = new ItemEntity(test.getLevel(), pos.getX() + .5, pos.getY(), pos.getZ() + .5,
				                           new ItemStack(Items.TOTEM_OF_UNDYING));
			    totem.setUnlimitedLifetime();
			    totem.setNoGravity(true);
			    totem.setDeltaMovement(0, 0, 0);
			    test.getLevel().addFreshEntity(totem);
			    items.add(totem);
			    try {
				    test.assertTrue(dispatcher.execute("smp3 perf record 5", console) == 1,
					                "Recording failed to start");
			    } catch (CommandSyntaxException error) {
				    throw new RuntimeException(error);
			    }
			    test.assertTrue(module.top(console.withEntity(player), 5, 0) == 0,
				                "Second source started a conflicting recording");
			    try {
				    dispatcher.execute("seed", console);
			    } catch (CommandSyntaxException e) {
				    throw new RuntimeException(e);
			    }
		    })
		    .thenWaitUntil(() -> test.assertTrue(!(boolean)read(occupied, module), "Recording/report still active"))
		    .thenExecute(() -> {
			    test.assertTrue(reportRejected[0], "Second recording accepted during report delivery");
			    try {
				    Path report = Path.of(messages.stream()
					                          .filter(s -> s.startsWith("报告已保存："))
					                          .findFirst()
					                          .orElseThrow()
					                          .substring("报告已保存：".length()));
				    String text = Files.readString(report);
				    test.assertTrue(text.contains("minecraft:totem_of_undying") &&
					                    text.contains("minecraft:gold_ingot") && text.contains("采样更新次数") &&
					                    text.contains("分析器开销"),
					                "Incomplete exported report");
				    Files.delete(report);
			    } catch (Exception error) {
				    throw new RuntimeException(error);
			    }
			    items.forEach(ItemEntity::discard);
			    var ordered = new CleanupScheduler();
			    ordered.configure(CleanupChecks.policy(3, 0));
			    List<ItemEntity> candidates = new ArrayList<>();
			    for (int i = 0; i < 3; i++) {
				    BlockPos pos = test.absolutePos(new BlockPos(1, 2, 1));
				    var item = new ItemEntity(test.getLevel(), pos.getX(), pos.getY(), pos.getZ(),
					                          new ItemStack(Items.STONE, i == 2 ? 1 : 64));
				    try {
					    var age = ItemEntity.class.getDeclaredField("age");
					    age.setAccessible(true);
					    age.setInt(item, i == 0 ? 0 : 2000);
				    } catch (Exception e) {
					    throw new RuntimeException(e);
				    }
				    test.getLevel().addFreshEntity(item);
				    candidates.add(item);
				    ordered.add(item);
			    }
			    ordered.tick();
			    test.assertTrue(candidates.get(2).isRemoved() && !candidates.get(1).isRemoved() &&
				                    !candidates.get(0).isRemoved(),
				                "Cleanup ordering or threshold recheck changed");
			    candidates.forEach(ItemEntity::discard);
			    ordered.clear();
			    player.discard();
			    try {
				    Files.write(file, original[0]);
			    } catch (Exception e) {
				    throw new RuntimeException(e);
			    }
			    module.reload(console);
		    })
		    .thenWaitUntil(
		        ()
		            -> test.assertTrue(((WatchdogConfig)read(configField, module)).items().blacklist().isEmpty(),
					                   "Config restore pending"))
		    .thenSucceed();
	}

	private static void checkBlockEvents(GameTestHelper test) throws Exception {
		var level = test.getLevel();
		var module = WatchdogModule.current();
		var slot = WatchdogModule.class.getDeclaredField("recorder");
		slot.setAccessible(true);
		var begin = HotspotRecorder.class.getDeclaredMethod("beginTick", boolean.class);
		begin.setAccessible(true);
		var dispatch = ServerLevel.class.getDeclaredMethod("doBlockEvent", BlockEventData.class);
		dispatch.setAccessible(true);
		BlockPos pos = test.absolutePos(new BlockPos(1, 2, 3));
		level.setBlockAndUpdate(pos, Blocks.PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.UP));
		level.setBlockAndUpdate(pos.above(), Blocks.STONE.defaultBlockState());
		HotspotRecorder data = new HotspotRecorder(5);
		slot.set(module, data);
		try {
			begin.invoke(data, true);
			test.assertTrue(!(boolean)dispatch.invoke(level, new BlockEventData(pos, Blocks.NOTE_BLOCK, 0, 1)),
			                "Stale event executed");
			data.endTick();
			test.assertTrue(HotspotReport.format(data, HotspotReport.summarize(data, List.of()), 0, true)
			                    .stream()
			                    .noneMatch(line -> line.getString().contains("方块事件")),
			                "Skipped event was counted");
			begin.invoke(data, true);
			test.assertTrue(!(boolean)dispatch.invoke(level, new BlockEventData(pos, Blocks.PISTON, 0, 1)),
			                "Unpowered extension return changed");
			data.endTick();
			level.setBlockAndUpdate(pos.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
			begin.invoke(data, true);
			test.assertTrue((boolean)dispatch.invoke(level, new BlockEventData(pos, Blocks.PISTON, 0, 1)),
			                "Powered extension failed");
			data.endTick();
			test.assertTrue(level.getBlockState(pos).getValue(PistonBaseBlock.EXTENDED),
			                "Probe changed piston movement");
			test.assertTrue(HotspotReport.format(data, HotspotReport.summarize(data, List.of()), 0, true)
			                    .stream()
			                    .anyMatch(line
			                              -> line.getStyle().getHoverEvent() instanceof HoverEvent.ShowText details &&
			                                     details.value().getString().contains("minecraft:piston  方块事件") &&
			                                     details.value().getString().endsWith("采样更新次数 2")),
			                "Executed callbacks missing or duplicated");
		} finally {
			slot.set(module, null);
			for (int y = 2; y >= -1; y--)
				level.setBlockAndUpdate(pos.above(y), Blocks.AIR.defaultBlockState());
		}
	}

	private static Object read(Field field, Object target) {
		try {
			return field.get(target);
		} catch (IllegalAccessException e) {
			throw new RuntimeException(e);
		}
	}
}
