package club.sjmc.smp3.watchdog.hotspot;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

public final class HotspotRecorder {
	public enum Kind { ENTITY, BLOCK_ENTITY, BLOCK, BLOCK_EVENT, FLUID, NEIGHBOR, SHAPE, PLAYER, ITEM, PHASE }
	public enum Phase {
		SERVER("服务器循环调度与回调"),
		PACKETS("入站数据包处理"),
		TICK("服务器调度与模组回调"),
		FUNCTIONS("命令函数"),
		WORLD("世界管理与回调"),
		CHUNKS("区块管理与同步"),
		SPAWNING("自然生物生成"),
		RANDOM_TICKS("区块随机刻与天气"),
		ENTITY_MANAGEMENT("实体加载与存储"),
		CONNECTION("连接维护"),
		PLAYERS("玩家列表维护"),
		CHUNK_SEND("区块发送"),
		SAVE("自动保存"),
		ENTITIES("实体遍历与消失检查"),
		BLOCK_ENTITIES("方块实体遍历"),
		SCHEDULED("计划更新调度"),
		BLOCK_EVENTS("方块事件调度");
		public final String label;
		Phase(String label) { this.label = label; }
	}
	record Group(String dimension, long chunk, String type, Kind kind, ChunkGroups chunkGroups) {
		Group(String dimension, long chunk, String type, Kind kind) {
			this(dimension, chunk, type, kind, new ChunkGroups());
		}
	}
	static final class ChunkGroups {
		@SuppressWarnings("unchecked")
		final Object2IntOpenHashMap<Object>[] kinds = new Object2IntOpenHashMap[Kind.values().length];
		int stamp = -1, states, pendingState;
	}
	static final class Totals {
		long nanos, maximum, updates, current, calls;
		void commit() {
			nanos += current;
			maximum = Math.max(maximum, current);
			updates += calls;
			clear();
		}
		void clear() { current = calls = 0; }
	}
	private static final int MAX_GROUPS = 8192;
	final ArrayList<Group> groups = new ArrayList<>();
	final ArrayList<Totals> totals = new ArrayList<>();
	final Map<HotspotReport.Key, Totals> categories = new HashMap<>();
	private final ArrayList<Totals> categoryByGroup = new ArrayList<>();
	private final Map<Object, Long2ObjectOpenHashMap<ChunkGroups>> lookup = new HashMap<>();
	private final ArrayList<ChunkGroups> observedChunks = new ArrayList<>();
	private final int[] stack = new int[128];
	private final long[] histogram = new long[4096];
	private final long duration;
	Instant originInstant;
	long originNanos, finishedNanos;
	private long deadline, tickStart, resumed, tickOverhead;
	private int depth, skippedDepth, stamp;
	int samples, discarded, observedTicks;
	long total, overhead, elapsed, maximum, groupOverflows, depthOverflows;
	private boolean selected, invalid, ticking;

	public HotspotRecorder(int seconds) { duration = seconds * 1_000_000_000L; }
	public Instant originInstant() { return originInstant; }
	public boolean expired() {
		if (!expired(System.nanoTime()))
			return false;
		finishedNanos = Math.max(finishedNanos, deadline);
		return true;
	}
	boolean expired(long now) { return originNanos != 0 && now >= deadline; }
	public boolean active() { return selected && !invalid; }

	public void beginTick() { beginTick(ThreadLocalRandom.current().nextInt(10) == 0); }
	void beginTick(boolean select) {
		long now = System.nanoTime();
		if (originNanos == 0) {
			originNanos = now;
			originInstant = Instant.now();
			deadline = now + duration;
		}
		if (expired(now))
			return;
		ticking = true;
		tickStart = now;
		observedTicks++;
		selected = select;
		if (!selected)
			return;
		stamp++;
		depth = skippedDepth = 0;
		invalid = false;
		tickOverhead = 0;
		observedChunks.clear();
		stack[depth++] = group("", 0, Phase.SERVER.name(), Kind.PHASE);
		resumed = now;
		totals.get(stack[0]).calls++;
		categoryByGroup.get(stack[0]).calls++;
	}

	public void phase(Object dimension, Phase phase) { enter(dimension, 0, phase.name(), Kind.PHASE); }

	// Keep exclusive per-tick totals, not an ever-growing history of individual probe intervals.
	public void enter(Object dimension, long chunk, Object type, Kind kind) {
		if (skippedDepth > 0) {
			skippedDepth++;
			return;
		}
		long start = System.nanoTime();
		closeSegment(start);
		int id;
		if (depth == stack.length) {
			depthOverflows++;
			id = -1;
		} else
			id = group(dimension, chunk, type, kind);
		if (id < 0)
			skippedDepth = 1;
		else {
			stack[depth++] = id;
			totals.get(id).calls++;
			categoryByGroup.get(id).calls++;
		}
		resumed = System.nanoTime();
		tickOverhead += resumed - start;
	}

	public void exit() {
		if (invalid)
			return;
		if (skippedDepth > 0) {
			skippedDepth--;
			return;
		}
		if (depth <= 1) {
			invalid = true;
			return;
		}
		long start = System.nanoTime();
		closeSegment(start);
		depth--;
		resumed = System.nanoTime();
		tickOverhead += resumed - start;
	}

	private void closeSegment(long end) {
		int id = stack[depth - 1];
		long nanos = end - resumed;
		totals.get(id).current += nanos;
		categoryByGroup.get(id).current += nanos;
	}

	private int group(Object dimension, long chunk, Object type, Kind kind) {
		Object key = dimension instanceof ServerLevel level ? level.dimension().identifier() : dimension;
		var world = lookup.computeIfAbsent(key, ignored -> new Long2ObjectOpenHashMap<>());
		ChunkGroups local = world.get(chunk);
		if (local == null) {
			if (groups.size() == MAX_GROUPS) {
				groupOverflows++;
				return -1;
			}
			local = new ChunkGroups();
			world.put(chunk, local);
		}
		if (kind != Kind.PHASE && local.stamp != stamp && dimension instanceof ServerLevel level) {
			local.stamp = stamp;
			int x = (int)chunk, z = (int)(chunk >>> 32);
			observedChunks.add(local);
			local.pendingState = level.isPositionEntityTicking(new BlockPos(x * 16, 0, z * 16)) ? 1
			                     : level.shouldTickBlocksAt(chunk)                              ? 2
			                     : level.getChunkSource().getChunkNow(x, z) != null             ? 4
			                                                                                    : 8;
		}
		var types = local.kinds[kind.ordinal()];
		if (types != null) {
			int id = types.getInt(type);
			if (id >= 0)
				return id;
		}
		if (groups.size() == MAX_GROUPS) {
			groupOverflows++;
			return -1;
		}
		if (types == null) {
			types = new Object2IntOpenHashMap<>();
			types.defaultReturnValue(-1);
			local.kinds[kind.ordinal()] = types;
		}
		int id = groups.size();
		groups.add(new Group(key.toString(), chunk, type.toString(), kind, local));
		totals.add(new Totals());
		categoryByGroup.add(
		    categories.computeIfAbsent(new HotspotReport.Key(type.toString(), kind), ignored -> new Totals()));
		types.put(type, id);
		return id;
	}

	public void endTick() {
		if (!ticking)
			return;
		ticking = false;
		long now = System.nanoTime();
		finishedNanos = now;
		long nanos = now - tickStart;
		elapsed += nanos;
		maximum = Math.max(maximum, nanos);
		histogram[(int)Math.min(histogram.length - 1, (nanos + 249_999) / 250_000)]++;
		if (!selected)
			return;
		if (invalid || depth != 1 || skippedDepth != 0) {
			discarded++;
			totals.forEach(Totals::clear);
			categories.values().forEach(Totals::clear);
		} else {
			closeSegment(now);
			totals.forEach(Totals::commit);
			categories.values().forEach(Totals::commit);
			for (ChunkGroups chunk : observedChunks)
				chunk.states |= chunk.pendingState;
			total += nanos;
			overhead += tickOverhead;
			samples++;
		}
		selected = false;
	}

	long percentile(double fraction) {
		long target = (long)Math.ceil(observedTicks * fraction), count = 0;
		for (int i = 0; i < histogram.length; i++) {
			count += histogram[i];
			if (count >= target)
				return i == histogram.length - 1 ? maximum : i * 250_000L;
		}
		return 0;
	}
	long requestedNanos() { return duration; }
}
