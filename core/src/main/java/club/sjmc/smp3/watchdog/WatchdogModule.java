package club.sjmc.smp3.watchdog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import com.google.gson.GsonBuilder;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.watchdog.cleanup.CleanupScheduler;
import club.sjmc.smp3.watchdog.hotspot.HotspotRecorder;
import club.sjmc.smp3.watchdog.hotspot.HotspotReport;
import club.sjmc.smp3.watchdog.hotspot.JvmPauses;

import net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;

public final class WatchdogModule {
	private static volatile WatchdogModule instance;
	private final MinecraftServer server;
	private final Path file;
	private final ThreadPoolExecutor worker =
	    new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16), runnable -> {
		    Thread thread = new Thread(runnable, "smp3-watchdog");
		    thread.setDaemon(true);
		    return thread;
	    });
	private final CleanupScheduler cleanup = new CleanupScheduler();
	private final Object commitLock = new Object();
	private volatile boolean running = true;
	private volatile JvmPauses jvm;
	private HotspotRecorder recorder;
	private boolean occupied;
	private CommandSourceStack recipient;
	private double minimum;
	private boolean saveReport;
	private CleanupScheduler.Statistics cleanupStart;
	private WatchdogConfig config;

	private WatchdogModule(MinecraftServer server) {
		this.server = server;
		this.file = FabricLoader.getInstance().getConfigDir().resolve("smp3/watchdog.json");
	}

	public static WatchdogModule current() { return instance; }

	public static void register() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> instance = new WatchdogModule(server));
		ServerLifecycleEvents.SERVER_STARTED.register(server -> instance.reload(server.createCommandSourceStack()));
		ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
			WatchdogModule current = instance;
			if (current == null)
				return;
			synchronized (current.commitLock) { current.running = false; }
			current.recorder = null;
			current.worker.shutdownNow();
			JvmPauses pauses = current.jvm;
			if (pauses != null)
				Thread.ofVirtual().start(pauses::close);
			current.cleanup.clear();
			instance = null;
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> {
			if (instance != null)
				instance.cleanup.add(entity);
		});
		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (instance != null && (entity instanceof ItemEntity || entity instanceof Projectile))
				instance.cleanup.remove(entity);
		});
		ServerTickEvents.START_SERVER_TICK.register(server -> {
			if (instance != null)
				instance.cleanup.tick();
		});
		CommonLifecycleEvents.TAGS_LOADED.register((registries, client) -> {
			WatchdogModule current = instance;
			if (!client && current != null && current.config != null)
				current.reload(current.server.createCommandSourceStack());
		});
	}

	public static void moved(Entity entity) {
		WatchdogModule current = instance;
		if (current != null && entity.level() instanceof ServerLevel)
			current.cleanup.moved(entity);
	}

	public static HotspotRecorder active(Level level) { return level instanceof ServerLevel ? active() : null; }

	public static HotspotRecorder active() {
		WatchdogModule current = instance;
		if (current == null)
			return null;
		HotspotRecorder data = current.recorder;
		return data != null && data.active() && current.server.isSameThread() ? data : null;
	}

	public static void beginTick(MinecraftServer server) {
		WatchdogModule current = instance;
		if (current != null && current.server == server && current.recorder != null)
			current.recorder.beginTick();
	}

	public static void endTick(MinecraftServer server) {
		WatchdogModule current = instance;
		if (current == null || current.server != server || current.recorder == null)
			return;
		HotspotRecorder data = current.recorder;
		data.endTick();
		if (!data.expired())
			return;
		current.recorder = null;
		var cleanupEnd = current.cleanup.statistics();
		if (!current.submit(current.recipient, () -> current.finish(data, cleanupEnd))) {
			JvmPauses pauses = current.jvm;
			current.jvm = null;
			if (pauses != null)
				Thread.ofVirtual().start(pauses::close);
			current.occupied = false;
			current.recipient = null;
		}
	}

	public int top(CommandSourceStack source, int seconds, double minimum) {
		return start(source, seconds, minimum, false);
	}

	public int record(CommandSourceStack source, int seconds) { return start(source, seconds, 0, true); }

	private int start(CommandSourceStack source, int seconds, double minimum, boolean saveReport) {
		if (!Double.isFinite(minimum) || minimum < 0) {
			source.sendFailure(Component.literal("minimumMillisPerTick must be finite and nonnegative"));
			return 0;
		}
		if (occupied) {
			source.sendFailure(
			    Component.literal("A server-wide recording is already starting, recording or preparing its report."));
			return 0;
		}
		occupied = true;
		recipient = source;
		this.minimum = minimum;
		this.saveReport = saveReport;
		source.sendSuccess(
		    () -> Component.literal("SMP3 性能记录开始：" + seconds + " 秒…").withStyle(ChatFormatting.AQUA), false);
		boolean queued = submit(source, () -> {
			try {
				try {
					jvm = new JvmPauses();
				} catch (RuntimeException e) {
					Smp3Core.LOGGER.warn("[SMP3] JVM pause recording unavailable", e);
				}
				if (!running) {
					if (jvm != null) {
						jvm.close();
						jvm = null;
					}
					return;
				}
				HotspotRecorder data = new HotspotRecorder(seconds);
				server.execute(() -> {
					if (!running)
						return;
					cleanupStart = cleanup.statistics();
					recorder = data;
				});
			} catch (RuntimeException e) {
				failRecording(e);
			}
		});
		if (!queued) {
			occupied = false;
			recipient = null;
		}
		return queued ? 1 : 0;
	}

	private void finish(HotspotRecorder data, CleanupScheduler.Statistics cleanupEnd) {
		long started = System.nanoTime();
		try {
			List<HotspotReport.Pause> pauses = List.of();
			boolean available = jvm != null;
			if (available) {
				try {
					pauses = jvm.finish(data);
				} catch (IOException | RuntimeException e) {
					available = false;
					Smp3Core.LOGGER.warn("[SMP3] JVM pause report unavailable", e);
				} finally {
					jvm.close();
					jvm = null;
				}
			}
			var result = HotspotReport.summarize(data, pauses);
			List<Component> lines = new ArrayList<>(HotspotReport.format(data, result, minimum, available));
			String details = String.format(Locale.ROOT,
			                               "记录期间清理：%d 个掉落实体 / %d 件物品，%d 个投射物\n清理耗时：共 %.3f ms"
			                                   + "\n报告计算：%.3f ms（工作线程）",
			                               cleanupEnd.removedStacks() - cleanupStart.removedStacks(),
			                               cleanupEnd.removedItems() - cleanupStart.removedItems(),
			                               cleanupEnd.removedProjectiles() - cleanupStart.removedProjectiles(),
			                               (cleanupEnd.processingNanos() - cleanupStart.processingNanos()) / 1e6,
			                               (System.nanoTime() - started) / 1e6);
			lines.add(
			    Component
			        .literal(String.format(
			            Locale.ROOT, "掉落物清理 %d 个，剩余 %d 个  投射物清理 %d 个，剩余 %d 个",
			            cleanupEnd.removedStacks() - cleanupStart.removedStacks(), cleanupEnd.trackedItems(),
			            cleanupEnd.removedProjectiles() - cleanupStart.removedProjectiles(), cleanupEnd.projectiles()))
			        .withStyle(ChatFormatting.GRAY)
			        .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(details)))));

			if (saveReport) {
				Path directory = FabricLoader.getInstance().getGameDir().resolve("reports/smp3/perf");
				Files.createDirectories(directory);
				String stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")
				                   .withZone(ZoneOffset.UTC)
				                   .format(data.originInstant());
				Path output = Files.createTempFile(directory, stamp + "-", ".txt");
				try {
					Files.writeString(output, HotspotReport.text(data, result, available) + "\n" +
					                              lines.getLast().getString() + "\n" + details + "\n");
				} catch (IOException error) {
					Files.deleteIfExists(output);
					throw error;
				}
				lines.add(Component.literal("报告已保存：" + output.toAbsolutePath()).withStyle(ChatFormatting.AQUA));
			}
			if (!running)
				return;
			server.execute(() -> {
				if (!running)
					return;
				try {
					lines.forEach(line -> send(recipient, line));
				} finally {
					occupied = false;
					recipient = null;
				}
			});
		} catch (IOException | RuntimeException e) {
			failRecording(e);
		}
	}

	private void failRecording(Exception error) {
		JvmPauses pauses = jvm;
		if (pauses != null) {
			pauses.close();
			jvm = null;
		}
		if (running)
			server.execute(() -> {
				if (!running)
					return;
				recipient.sendFailure(Component.literal("Recording failed: " + error.getMessage()));
				occupied = false;
				recipient = null;
				recorder = null;
			});
	}

	public int status(CommandSourceStack source) {
		if (config == null) {
			source.sendFailure(Component.literal("Cleanup configuration is not loaded. Use /smp3 perf reload."));
			return 0;
		}
		var stats = cleanup.statistics();
		status(source, "掉落物", config.items(), stats.trackedItems(), stats.removedStacks());
		status(source, "投射物", config.projectiles(), stats.projectiles(), stats.removedProjectiles());
		var chunk = cleanup.busiestProjectileChunk();
		if (chunk != null)
			send(source, Component
			                 .literal("投射物最多的区块  " + chunk.dimension() + "  X " + chunk.x() + "  Z " +
			                          chunk.z() + "  共 " + chunk.count() + " 个")
			                 .withStyle(ChatFormatting.GOLD));
		return 1;
	}

	private static void status(CommandSourceStack source, String name, WatchdogConfig.Section group, int count,
	                           long removed) {
		String mode = group.mode() == WatchdogConfig.Mode.WHITELIST_FIRST ? "白名单优先" : "黑名单优先";
		String lists = "黑名单 " + preview(group.blacklist()) + "\n白名单 " + preview(group.whitelist());
		send(source, Component.literal(name + "  ")
		                 .withStyle(ChatFormatting.AQUA)
		                 .append(Component.literal(group.enabled() ? "开启" : "关闭")
		                             .withStyle(group.enabled() ? ChatFormatting.GREEN : ChatFormatting.GRAY))
		                 .append(Component.literal("  " + mode + "  当前 " + count + "  已清理 " + removed)
		                             .withStyle(ChatFormatting.WHITE))
		                 .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(Component.literal(lists)))));
		String rules = group.rules()
		                   .stream()
		                   .limit(3)
		                   .map(rule -> "≥" + rule.entitiesPerChunk() + " 个 / " + rule.minimumAgeSeconds() + " 秒")
		                   .collect(Collectors.joining("    "));
		send(source, Component.literal(rules + (group.rules().size() > 3 ? " …" : "")).withStyle(ChatFormatting.GRAY));
	}

	private static String preview(List<String> entries) {
		return entries.isEmpty() ? "无"
		                         : entries.stream().limit(8).collect(Collectors.joining(", ")) +
		                               (entries.size() > 8 ? ", +" + (entries.size() - 8) + " 项" : "");
	}

	private static void send(CommandSourceStack source, Component line) {
		source.sendSuccess(()
		                       -> !(source.getEntity() instanceof ServerPlayer) &&
		                                  line.getStyle().getHoverEvent() instanceof HoverEvent.ShowText details
		                              ? line.copy().append("\n").append(details.value())
									  : line,
		                   false);
	}

	public int reload(CommandSourceStack source) { return change(source, null, false); }

	public int change(CommandSourceStack source, String group, boolean enabled) {
		source.sendSuccess(
		    () -> Component.literal("Watchdog configuration update queued.").withStyle(ChatFormatting.GRAY), false);
		boolean queued = submit(source, () -> {
			try {
				boolean missing = !Files.exists(file);
				if (!missing && Files.size(file) > 262_144)
					throw new IOException("watchdog.json exceeds 256 KiB");
				var root = WatchdogConfig.normalize(missing ? WatchdogConfig.DEFAULTS : Files.readString(file));
				if (group != null)
					root.getAsJsonObject(group).addProperty("enabled", enabled);
				WatchdogConfig next = WatchdogConfig.parse(root);
				var policy = server
				                 .submit(() -> {
					                 requireRunning();
					                 return next.resolve();
				                 })
				                 .get();
				if (group != null || missing)
					write(new GsonBuilder().setPrettyPrinting().create().toJson(root) + "\n");
				requireRunning();
				server
				    .submit(() -> {
					    if (!running)
						    return;
					    config = next;
					    cleanup.configure(policy);
					    String message = group == null ? "Watchdog configuration applied"
						                               : "Watchdog configuration applied: " + group + " cleanup " +
						                                     (enabled ? "on" : "off");
					    source.sendSuccess(() -> Component.literal(message).withStyle(ChatFormatting.GREEN), false);
				    })
				    .get();
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
				Smp3Core.LOGGER.warn("[SMP3] Watchdog configuration update failed", e);
				if (running)
					server.execute(() -> {
						if (running)
							source.sendFailure(
							    Component.literal("Watchdog configuration unchanged: " + e.getMessage()));
					});
			}
		});
		return queued ? 1 : 0;
	}

	private void write(String text) throws IOException {
		requireRunning();
		Files.createDirectories(file.getParent());
		Path temporary = Files.createTempFile(file.getParent(), "watchdog-", ".tmp");
		try {
			Files.writeString(temporary, text);
			synchronized (commitLock) {
				requireRunning();
				Files.move(temporary, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
			}
		} finally {
			Files.deleteIfExists(temporary);
		}
	}

	private void requireRunning() {
		if (!running || Thread.currentThread().isInterrupted())
			throw new IllegalStateException("Server is stopping");
	}

	private boolean submit(CommandSourceStack source, Runnable task) {
		try {
			worker.execute(task);
			return true;
		} catch (RejectedExecutionException e) {
			source.sendFailure(Component.literal("Watchdog work queue is full or stopping; retry shortly."));
			return false;
		}
	}
}
