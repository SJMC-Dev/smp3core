package club.sjmc.smp3.watchdog.hotspot;

import java.util.List;

import club.sjmc.smp3.watchdog.WatchdogConfig;

public final class HotspotChecks {
	public static void run() {
		groupedReport();
		var config = WatchdogConfig.parse(WatchdogConfig.DEFAULTS);
		var defaults = config.items();
		assert !config.projectiles().enabled() && config.projectiles().mode() == WatchdogConfig.Mode.BLACKLIST_FIRST;
		assert defaults.mode() == WatchdogConfig.Mode.WHITELIST_FIRST;
		assert WatchdogConfig.parse(WatchdogConfig.DEFAULTS.replace("    \"mode\": \"whitelist-first\",\n", ""))
		        .items()
		        .mode() == defaults.mode();
		assert !defaults.enabled() && defaults.rules().getFirst().entitiesPerChunk() == 256;
		for (String invalid :
		     List.of(WatchdogConfig.DEFAULTS.replace("false", "0"), WatchdogConfig.DEFAULTS.replace("128", "256"),
		             WatchdogConfig.DEFAULTS.replace("240", "-1"), WatchdogConfig.DEFAULTS.replace("240", "1.5"),
		             WatchdogConfig.DEFAULTS.replace("blacklist", "unknown"),
		             WatchdogConfig.DEFAULTS.replace("whitelist-first", "unknown"),
		             WatchdogConfig.DEFAULTS.replace("\"whitelist-first\"", "true"),
		             WatchdogConfig.DEFAULTS.replace("\"whitelist-first\"", "null"))) {
			try {
				WatchdogConfig.parse(invalid);
				throw new AssertionError("Invalid watchdog configuration accepted");
			} catch (IllegalArgumentException expected) {
			}
		}
		nestedAndLimits();
	}

	private static void nestedAndLimits() {
		var data = new HotspotRecorder(30);
		data.beginTick(true);
		data.phase("world", HotspotRecorder.Phase.CHUNKS);
		data.enter("world", 0, "minecraft:zombie", HotspotRecorder.Kind.ENTITY);
		data.exit();
		data.exit();
		data.endTick();
		var report = HotspotReport.summarize(data, List.of());
		assert report.difference() == 0;
		assert report.categories().stream().mapToLong(HotspotReport.Category::nanos).sum() + report.overhead() ==
		    report.total();
		var withGc =
		    HotspotReport.summarize(data, List.of(new HotspotReport.Pause(data.originNanos, data.finishedNanos)));
		assert withGc.categories().equals(report.categories()) && withGc.jvm() == data.finishedNanos - data.originNanos;
		long before = data.elapsed;
		data.beginTick(true);
		data.enter("world", 0, "broken", HotspotRecorder.Kind.BLOCK);
		data.endTick();
		assert data.samples == 1 && data.discarded == 1 && data.elapsed > before;
		assert HotspotReport.summarize(data, List.of()).categories().equals(report.categories());
		// More than the former per-tick call and whole-session segment limits, with fixed group storage.
		for (int tick = 0; tick < 12; tick++) {
			data.beginTick(true);
			for (int i = 0; i < 30_000; i++) {
				data.enter("world", 0, "minecraft:zombie", HotspotRecorder.Kind.ENTITY);
				data.exit();
			}
			data.endTick();
		}
		assert data.samples == 13 && data.groups.size() == 4;
		assert !data.expired(data.originNanos + 29_999_999_999L);
		assert data.expired(data.originNanos + 30_000_000_000L);
		// Capacity pressure falls back to the enclosing scope and leaves the recording active.
		data.beginTick(true);
		for (int i = 0; i < 9000; i++) {
			data.enter("world", i, "minecraft:stone", HotspotRecorder.Kind.BLOCK);
			data.exit();
		}
		data.endTick();
		assert data.groupOverflows > 0 && data.samples == 14 && data.groups.size() == 8192;
		data.beginTick(true);
		for (int i = 0; i < 140; i++)
			data.phase("", HotspotRecorder.Phase.SERVER);
		for (int i = 0; i < 140; i++)
			data.exit();
		data.endTick();
		assert data.depthOverflows > 0 && data.samples == 15;
		assert HotspotReport.summarize(data, List.of()).difference() == 0;
	}

	private static void groupedReport() {
		var data = new HotspotRecorder(30);
		data.beginTick(true);
		for (int tick = 0; tick < 3; tick++) {
			if (tick > 0)
				data.beginTick(true);
			for (long chunk : new long[] {-1, 0, 32}) {
				data.enter("minecraft:overworld", chunk, "minecraft:zombie", HotspotRecorder.Kind.ENTITY);
				data.exit();
			}
			data.enter("minecraft:the_nether", 0, "minecraft:zombie", HotspotRecorder.Kind.ENTITY);
			data.exit();
			for (String item : List.of("minecraft:totem_of_undying", "minecraft:stone")) {
				data.enter("minecraft:overworld", 0, item, HotspotRecorder.Kind.ITEM);
				data.exit();
			}
			data.endTick();
		}
		var result = HotspotReport.summarize(data, List.of());
		var zombies = result.categories()
		                  .stream()
		                  .filter(c -> c.key().type().equals("minecraft:zombie"))
		                  .findFirst()
		                  .orElseThrow();
		assert zombies.chunks().size() == 4 && zombies.updates() == 12;
		assert zombies.chunks().stream().mapToLong(HotspotReport.Row::nanos).sum() == zombies.nanos();
		assert zombies.maximum() <= zombies.nanos();
		data.groups.get(1).chunkGroups().states = 3;
		String text = HotspotReport.text(data, result, true);
		assert text.contains("minecraft:totem_of_undying") && text.contains("minecraft:stone");
		assert text.contains("X=-16 Z=-16") && text.contains("X=512 Z=0") && text.contains("下界 [0, 0]");
		assert text.contains("状态变化：实体运算/弱加载");
		assert HotspotReport.format(data, result, Double.MAX_VALUE, true)
		    .stream()
		    .anyMatch(c -> c.getString().contains("排名外"));
		assert HotspotReport.merge(List.of(new HotspotReport.Pause(20, 40), new HotspotReport.Pause(35, 50)))
		    .equals(List.of(new HotspotReport.Pause(20, 50)));
	}
}
