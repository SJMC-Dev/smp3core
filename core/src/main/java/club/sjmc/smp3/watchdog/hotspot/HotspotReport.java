package club.sjmc.smp3.watchdog.hotspot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;

public final class HotspotReport {
	private HotspotReport() {}
	public record Pause(long start, long end) {}
	record Key(String type, HotspotRecorder.Kind kind) {}
	record Row(HotspotRecorder.Group group, long nanos, long maximum, long updates) {}
	record Category(Key key, List<Row> chunks, long nanos, long maximum, long updates) {}
	public record Result(List<Category> categories, int samples, long total, long jvm, long overhead, long difference) {
	}

	public static Result summarize(HotspotRecorder data, List<Pause> rawPauses) {
		var chunks = new LinkedHashMap<Key, List<Row>>();
		for (int i = 0; i < data.groups.size(); i++) {
			var group = data.groups.get(i);
			var value = data.totals.get(i);
			if (value.updates == 0)
				continue;
			chunks.computeIfAbsent(new Key(group.type(), group.kind()), ignored -> new ArrayList<>())
			    .add(new Row(group, value.nanos, value.maximum, value.updates));
		}
		var categories = new ArrayList<Category>();
		long attributed = 0;
		for (var entry : data.categories.entrySet()) {
			var value = entry.getValue();
			attributed += value.nanos;
			if (value.updates == 0)
				continue;
			var rows = chunks.get(entry.getKey());
			rows.sort(Comparator.comparingLong(Row::nanos).reversed());
			categories.add(new Category(entry.getKey(), List.copyOf(rows), value.nanos, value.maximum, value.updates));
		}
		categories.sort(Comparator.comparingLong(Category::nanos).reversed());
		// GC is a wall-window overlay. Aggregated phase times retain pauses rather than guessing their attribution.
		long jvm = overlap(merge(rawPauses), data.originNanos, data.finishedNanos);
		return new Result(List.copyOf(categories), data.samples, data.total, jvm, data.overhead,
		                  data.total - attributed - data.overhead);
	}

	static List<Pause> merge(List<Pause> input) {
		List<Pause> sorted = new ArrayList<>(input);
		sorted.sort(Comparator.comparingLong(Pause::start));
		List<Pause> result = new ArrayList<>();
		for (Pause pause : sorted) {
			if (pause.end <= pause.start)
				continue;
			if (!result.isEmpty() && pause.start <= result.getLast().end) {
				Pause previous = result.removeLast();
				result.add(new Pause(previous.start, Math.max(previous.end, pause.end)));
			} else
				result.add(pause);
		}
		return result;
	}

	static long overlap(List<Pause> pauses, long start, long end) {
		long sum = 0;
		for (Pause pause : pauses) {
			if (pause.start >= end)
				break;
			sum += Math.max(0, Math.min(end, pause.end) - Math.max(start, pause.start));
		}
		return sum;
	}

	public static List<Component> format(HotspotRecorder data, Result result, double minimum, boolean jvmAvailable) {
		var lines = header(data, result, jvmAvailable);
		if (result.samples > 0)
			lines.add(Component.literal("区块状态：")
			              .withStyle(ChatFormatting.GRAY)
			              .append(Component.literal("实体运算  ").withStyle(ChatFormatting.GREEN))
			              .append(Component.literal("方块运算（弱加载）  ").withStyle(ChatFormatting.GOLD))
			              .append(Component.literal("仅加载").withStyle(ChatFormatting.DARK_GRAY)));
		if (result.samples == 0)
			return List.copyOf(lines);
		double divisor = result.samples * 1e6;
		int shown = 0;
		long omitted = 0;
		for (Category category : result.categories) {
			if (category.nanos / divisor < minimum || shown == 10) {
				omitted += category.nanos;
				continue;
			}
			var details = Component.literal(category.key.type + "  " + operation(category.key.kind) + "\n" +
			                                metrics(category.nanos, category.maximum, category.updates, result));
			lines.add(Component.literal(++shown + ". ")
			              .withStyle(ChatFormatting.GRAY)
			              .append(name(category.key).copy().withStyle(ChatFormatting.WHITE))
			              .append(Component.literal("  " + operation(category.key.kind)).withStyle(ChatFormatting.GRAY))
			              .append(Component.literal(String.format(Locale.ROOT, "  %.2f ms/t", category.nanos / divisor))
			                          .withStyle(ChatFormatting.AQUA))
			              .withStyle(style -> style.withHoverEvent(new HoverEvent.ShowText(details))));
			for (Row row : category.chunks.subList(0, Math.min(3, category.chunks.size())))
				lines.add(
				    Component
				        .literal(
				            String.format(Locale.ROOT, "  %s  %.2f ms/t", position(row.group), row.nanos / divisor))
				        .withStyle(ChatFormatting.GRAY)
				        .append(row.group.kind() == HotspotRecorder.Kind.PHASE ? Component.empty() : state(row.group)));
			if (category.chunks.size() > 3)
				lines.add(Component.literal("  另有 " + (category.chunks.size() - 3) + " 个区块")
				              .withStyle(ChatFormatting.DARK_GRAY));
		}
		if (shown == 0)
			lines.add(Component.literal("没有达到显示阈值的类别").withStyle(ChatFormatting.GRAY));
		if (shown < result.categories.size())
			lines.add(Component
			              .literal(String.format(Locale.ROOT, "排名外：%d 类，合计 %.2f ms/t",
			                                     result.categories.size() - shown, omitted / divisor))
			              .withStyle(ChatFormatting.GRAY));
		return List.copyOf(lines);
	}

	public static String text(HotspotRecorder data, Result result, boolean jvmAvailable) {
		var text = new StringBuilder("SMP3 性能记录  ").append(data.originInstant).append("\n");
		for (var line : header(data, result, jvmAvailable))
			text.append(line.getString()).append('\n');
		text.append("顶部平均耗时使用全部 ticks；各项耗时使用采样 ticks。\n")
		    .append("各项耗时不重复计算；GC 暂停与操作耗时重叠，请勿相加。\n")
		    .append("更新次数按调用累计，同一个实体可以计入多次。\n");
		if (data.finishedNanos - data.originNanos > data.requestedNanos())
			text.append(String.format(Locale.ROOT, "等待最后一个 tick 完成，记录延长了 %.2f ms。\n",
			                          (data.finishedNanos - data.originNanos - data.requestedNanos()) / 1e6));
		if (result.samples > 0) {
			for (Category category : result.categories) {
				text.append('\n')
				    .append(name(category.key).getString())
				    .append(" (")
				    .append(category.key.type)
				    .append(")  ")
				    .append(operation(category.key.kind))
				    .append("\n  ")
				    .append(metrics(category.nanos, category.maximum, category.updates, result))
				    .append('\n');
				for (Row row : category.chunks)
					text.append("  ")
					    .append(position(row.group))
					    .append(row.group.kind() == HotspotRecorder.Kind.PHASE ? "" : state(row.group).getString())
					    .append("\n    ")
					    .append(metrics(row.nanos, row.maximum, row.updates, result))
					    .append('\n');
			}
		}
		return text.toString();
	}

	private static ArrayList<Component> header(HotspotRecorder data, Result result, boolean jvmAvailable) {
		var lines = new ArrayList<Component>();
		lines.add(
		    Component
		        .literal(String.format(Locale.ROOT, "SMP3 性能  %.1f 秒  采样 %d/%d ticks",
				                       (data.finishedNanos - data.originNanos) / 1e9, data.samples, data.observedTicks))
		        .withStyle(ChatFormatting.AQUA));
		if (data.observedTicks > 0)
			lines.add(
			    Component
			        .literal(String.format(Locale.ROOT, "平均耗时 %.2f ms/t  p95≈%.2f ms  p99≈%.2f ms  最大 %.2f ms",
					                       data.elapsed / (data.observedTicks * 1e6), data.percentile(.95) / 1e6,
					                       data.percentile(.99) / 1e6, data.maximum / 1e6))
			        .withStyle(ChatFormatting.GRAY));
		lines.add(Component
		              .literal("GC 暂停总计：" +
		                       (jvmAvailable ? String.format(Locale.ROOT, "%.2f ms", result.jvm / 1e6) : "不可用"))
		              .withStyle(ChatFormatting.GRAY));
		if (data.discarded > 0)
			lines.add(Component.literal("有 " + data.discarded + " 个 tick 未能完成分类，整体耗时已保留。")
			              .withStyle(ChatFormatting.YELLOW));
		if (data.groupOverflows > 0)
			lines.add(Component.literal("类别过多：" + data.groupOverflows + " 次更新合并到上级分类。")
			              .withStyle(ChatFormatting.YELLOW));
		if (data.depthOverflows > 0)
			lines.add(Component.literal("调用层级过深：" + data.depthOverflows + " 次更新合并到上级分类。")
			              .withStyle(ChatFormatting.YELLOW));
		if (result.samples == 0) {
			lines.add(Component.literal("没有采集到分类数据").withStyle(ChatFormatting.YELLOW));
		} else {
			double divisor = result.samples * 1e6;
			lines.add(Component
			              .literal(String.format(Locale.ROOT, "采样平均 %.2f ms/t  分析器开销 %.2f ms/t",
			                                     result.total / divisor, result.overhead / divisor))
			              .withStyle(ChatFormatting.GRAY));
			if (result.difference != 0)
				lines.add(
				    Component.literal(String.format(Locale.ROOT, "未分类耗时 %.3f ms/t", result.difference / divisor))
				        .withStyle(ChatFormatting.YELLOW));
			if (result.samples < 20)
				lines.add(Component.literal("采样不足 20 次，可延长记录时间。").withStyle(ChatFormatting.YELLOW));
		}

		return lines;
	}

	private static String metrics(long nanos, long maximum, long updates, Result result) {
		return String.format(Locale.ROOT, "%.3f ms/t (%.1f%%)，峰值 %.3f ms，采样更新次数 %d",
		                     nanos / (result.samples * 1e6), result.total == 0 ? 0 : nanos * 100.0 / result.total,
		                     maximum / 1e6, updates);
	}

	private static String position(HotspotRecorder.Group group) {
		int x = (int)group.chunk(), z = (int)(group.chunk() >>> 32);
		String dimension = switch (group.dimension()) {
			case "minecraft:overworld" -> "主世界";
			case "minecraft:the_nether" -> "下界";
			case "minecraft:the_end" -> "末地";
			default -> group.dimension();
		};
		if (group.kind() == HotspotRecorder.Kind.PHASE)
			return dimension.isEmpty() ? "服务端" : dimension;
		return String.format(Locale.ROOT, "%s [%d, %d]  X=%d Z=%d", dimension, x, z, x * 16, z * 16);
	}

	private static Component state(HotspotRecorder.Group group) {
		int states = group.chunkGroups().states;
		String text = switch (states) {
			case 1 -> "实体运算";
			case 2 -> "方块运算/弱加载";
			case 4 -> "仅加载";
			case 8 -> "未就绪";
			case 0 -> "未记录";
			default -> "状态变化：" + String.join("/", stateNames(states));
		};
		var color = switch (states) {
			case 1 -> ChatFormatting.GREEN;
			case 2 -> ChatFormatting.GOLD;
			case 0, 4, 8 -> ChatFormatting.DARK_GRAY;
			default -> ChatFormatting.YELLOW;
		};
		return Component.literal("  [" + text + "]").withStyle(color);
	}

	private static List<String> stateNames(int states) {
		var names = new ArrayList<String>();
		if ((states & 1) != 0)
			names.add("实体运算");
		if ((states & 2) != 0)
			names.add("弱加载");
		if ((states & 4) != 0)
			names.add("仅加载");
		if ((states & 8) != 0)
			names.add("未就绪");
		return names;
	}

	private static Component name(Key key) {
		if (key.kind == HotspotRecorder.Kind.PHASE)
			return Component.literal(HotspotRecorder.Phase.valueOf(key.type).label);
		String prefix = switch (key.kind) {
			case ENTITY, PLAYER -> "entity.";
			case ITEM -> "item.";
			default -> "block.";
		};
		// Block items use block translation keys; the client resolves the fallback when needed.
		String id = key.type.replace(':', '.');
		if (key.kind == HotspotRecorder.Kind.ITEM)
			return Component.translatableWithFallback(prefix + id, "%s",
			                                          Component.translatableWithFallback("block." + id, key.type));
		return Component.translatableWithFallback(prefix + id, key.type);
	}

	private static String operation(HotspotRecorder.Kind kind) {
		return switch (kind) {
			case ENTITY -> "实体 tick";
			case ITEM -> "掉落物 tick";
			case PLAYER -> "玩家更新";
			case BLOCK_ENTITY -> "方块实体 tick";
			case BLOCK -> "计划方块 tick";
			case BLOCK_EVENT -> "方块事件";
			case FLUID -> "计划流体 tick";
			case NEIGHBOR -> "邻居更新";
			case SHAPE -> "邻居形状更新";
			case PHASE -> "耗时";
		};
	}
}
