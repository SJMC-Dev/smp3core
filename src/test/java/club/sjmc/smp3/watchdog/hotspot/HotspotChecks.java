package club.sjmc.smp3.watchdog.hotspot;

import java.util.List;

import club.sjmc.smp3.watchdog.WatchdogConfig;

public final class HotspotChecks {
	public static void run() {
		groupedReport();
		var defaults = WatchdogConfig.parse(WatchdogConfig.DEFAULTS);
		assert defaults.mode() == WatchdogConfig.Mode.WHITELIST_FIRST;
		assert WatchdogConfig.parse(WatchdogConfig.DEFAULTS.replace("  \"mode\": \"whitelist-first\",\n", "")).mode() ==
		    defaults.mode();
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
		HotspotRecorder data = new HotspotRecorder(10);
		data.groups.add(new HotspotRecorder.Group("minecraft:overworld", -1L, "minecraft:hopper",
		                                          HotspotRecorder.Kind.BLOCK_ENTITY));
		data.groups.add(
		    new HotspotRecorder.Group("minecraft:overworld", 0, "minecraft:item", HotspotRecorder.Kind.ENTITY));
		data.samples = 2;
		data.tickStarts[0] = 0;
		data.tickEnds[0] = 100;
		data.tickStarts[1] = 200;
		data.tickEnds[1] = 300;
		data.segments = 3;
		data.starts[0] = 10;
		data.ends[0] = 30;
		data.groupIds[0] = 0;
		data.invocations[0] = true;
		data.starts[1] = 30;
		data.ends[1] = 70;
		data.groupIds[1] = 1;
		data.invocations[1] = true;
		data.starts[2] = 70;
		data.ends[2] = 90;
		data.groupIds[2] = 0;
		var result =
		    HotspotReport.summarize(data, List.of(new HotspotReport.Pause(20, 40), new HotspotReport.Pause(35, 50)));
		data.groups.getFirst().chunkGroups().states = 2;
		assert HotspotReport.text(data, result, true).contains("方块运算/弱加载");
		data.groups.getFirst().chunkGroups().states = 3;
		assert HotspotReport.text(data, result, true).contains("状态变化：实体运算/弱加载");
		assert result.total() == 200 && result.jvm() == 30 && result.unattributed() == 120;
		assert result.categories().getFirst().nanos() == 30 && result.categories().getFirst().updates() == 1;
		assert result.categories().get(1).nanos() == 20 && result.categories().get(1).maximum() == 20;
		assert result.samples() == 2;
		assert HotspotReport.summarize(data, List.of()).jvm() == 0;
		assert HotspotReport.format(data, HotspotReport.summarize(data, List.of()), 0, true)
		    .stream()
		    .anyMatch(line -> line.getString().contains("X=-16 Z=-16"));

		HotspotRecorder nested = new HotspotRecorder(10);
		nested.beginTick(true);
		nested.enter("world", 0, "parent", HotspotRecorder.Kind.BLOCK_EVENT);
		nested.enter("world", 0, "child", HotspotRecorder.Kind.NEIGHBOR);
		nested.exit();
		nested.exit();
		nested.endTick();
		var calls = HotspotReport.summarize(nested, List.of());
		assert calls.categories().size() == 2 && calls.categories().stream().allMatch(row -> row.updates() == 1);
		assert calls.categories().stream().mapToLong(HotspotReport.Category::nanos).sum() <= calls.total();
		nested.beginTick(true);
		nested.enter("world", 0, "parent", HotspotRecorder.Kind.BLOCK_EVENT);
		nested.enter("world", 0, "child", HotspotRecorder.Kind.NEIGHBOR);
		// An interrupted child has no return hook; its enclosing scope must not hide the incomplete tick.
		nested.exit();
		nested.endTick();
		assert nested.samples == 1 && nested.discarded == 1;
		assert HotspotReport.summarize(nested, List.of()).equals(calls);
		nested.beginTick(true);
		nested.exit();
		nested.endTick();
		assert nested.samples == 1 && nested.discarded == 2;
		assert HotspotReport.summarize(nested, List.of()).equals(calls);
		nested.beginTick(true);
		for (int i = 0; i < 20_001; i++) {
			nested.enter("world", 0, "parent", HotspotRecorder.Kind.BLOCK_EVENT);
			nested.exit();
		}
		nested.endTick();
		assert nested.samples == 1 && nested.discarded == 3;
		assert HotspotReport.summarize(nested, List.of()).equals(calls);
	}
	private static void groupedReport() {
		var data = new HotspotRecorder(5);
		for (var group : List.of(
		         new HotspotRecorder.Group("minecraft:overworld", 0, "minecraft:zombie", HotspotRecorder.Kind.ENTITY),
		         new HotspotRecorder.Group("minecraft:overworld", -1L, "minecraft:zombie", HotspotRecorder.Kind.ENTITY),
		         new HotspotRecorder.Group("minecraft:the_nether", 0, "minecraft:zombie", HotspotRecorder.Kind.ENTITY),
		         new HotspotRecorder.Group("minecraft:overworld", 0, "minecraft:totem_of_undying",
				                           HotspotRecorder.Kind.ITEM),
		         new HotspotRecorder.Group("minecraft:overworld", 0, "minecraft:stone", HotspotRecorder.Kind.ITEM),
		         new HotspotRecorder.Group("minecraft:overworld", 32, "minecraft:zombie", HotspotRecorder.Kind.ENTITY)))
			data.groups.add(group);
		data.samples = 3;
		for (int tick = 0; tick < 3; tick++) {
			data.tickStarts[tick] = tick * 20_000_000L;
			data.tickEnds[tick] = data.tickStarts[tick] + 20_000_000L;
		}
		int[][] segments = {{0, 0, 6}, {0, 1, 1}, {0, 2, 2}, {0, 3, 3}, {1, 0, 1},
		                    {1, 1, 8}, {1, 5, 1}, {1, 3, 2}, {1, 4, 4}};
		long cursor = 0;
		int previous = 0;
		for (var segment : segments) {
			int i = data.segments++;
			if (segment[0] != previous)
				cursor = data.tickStarts[segment[0]];
			previous = segment[0];
			data.ticks[i] = segment[0];
			data.groupIds[i] = segment[1];
			data.starts[i] = cursor;
			cursor += segment[2] * 1_000_000L;
			data.ends[i] = cursor;
			data.invocations[i] = true;
		}
		var result = HotspotReport.summarize(data, List.of());
		var zombies = result.categories().getFirst();
		assert zombies.chunks().size() == 4 && zombies.nanos() == 19_000_000 && zombies.maximum() == 10_000_000;
		assert zombies.updates() == 6 && result.categories().size() == 3;
		assert zombies.chunks().stream().mapToLong(HotspotReport.Row::nanos).sum() == zombies.nanos();
		var filtered = HotspotReport.format(data, result, 4, true);
		assert filtered.stream().filter(line -> line.getStyle().getHoverEvent() != null).count() == 1;
		assert filtered.stream().anyMatch(
		    line -> line.getString().contains("3.00 ms/t") && line.getString().contains("排名外"));
		String report = HotspotReport.text(data, result, true);
		assert report.contains("minecraft:totem_of_undying") && report.contains("minecraft:stone");
		assert report.contains("下界 [0, 0]") && report.contains("X=-16 Z=-16");
		assert report.contains("X=512 Z=0") && report.contains("6.333 ms/t") && report.contains("峰值 10.000 ms");
		data.limited = true;
		assert HotspotReport.text(data, result, false).contains("已达到记录上限");
		assert HotspotReport
		    .text(new HotspotRecorder(5), HotspotReport.summarize(new HotspotRecorder(5), List.of()), false)
		    .contains("没有有效样本");
	}
}
