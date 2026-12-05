package club.sjmc.smp3.watchdog.cleanup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.LongSupplier;

import com.mojang.serialization.Codec;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import club.sjmc.smp3.gacha.GachaModule;
import club.sjmc.smp3.watchdog.WatchdogConfig;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;

public final class ItemCleanupService {
	private static final long INTERVAL = 200_000_000L;
	private static final long BUDGET = 2_000_000L;
	private static final long EMERGENCY_BUDGET = 500_000_000L;
	private static final int EMERGENCY_DENSITY = 4096;
	private static final long RECONSIDER = 1_000_000_000L;
	private static final AttachmentType<Age> AGE =
	    AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("smp3", "cleanup_age"),
		                                    Codec.LONG.xmap(Age::new, age -> age.millis(age.clock.getAsLong())));
	private final Map<ItemEntity, Entry> entries = new IdentityHashMap<>();
	private final Map<ServerLevel, Long2ObjectOpenHashMap<Bucket>> worlds = new IdentityHashMap<>();
	private final TreeSet<Bucket> scheduled =
	    new TreeSet<>(Comparator.comparingLong((Bucket b) -> b.due).thenComparingLong(b -> b.turn));
	private final ArrayList<Entry> candidates = new ArrayList<>();
	private final LongSupplier clock;
	private WatchdogConfig.Policy policy;
	private Bucket active;
	private int candidateIndex;
	private long turn, nextRun, removedEntities, removedItems, processingNanos, inspections, runs;

	// The attachment serializes elapsed loaded time, never a process-local clock or offline time.
	private static final class Age {
		long accumulated, started;
		boolean loaded;
		LongSupplier clock = System::nanoTime;
		Age(long millis) { accumulated = millis; }
		long millis(long now) { return accumulated + (loaded ? (now - started) / 1_000_000 : 0); }
		void stop(long now) {
			accumulated = millis(now);
			loaded = false;
		}
	}
	private static final class Bucket {
		final ServerLevel level;
		final long chunk;
		Entry first, last, cursor;
		int size, remaining;
		long due, turn, nextDue;
		boolean queued, dirty;
		Bucket(ServerLevel level, long chunk) {
			this.level = level;
			this.chunk = chunk;
		}
	}
	private static final class Entry {
		final ItemEntity item;
		final Age age;
		Bucket bucket;
		Entry previous, next;
		Entry(ItemEntity item, Age age) {
			this.item = item;
			this.age = age;
		}
	}
	public record Statistics(int tracked, long removedEntities, long removedItems, long processingNanos,
	                         long inspections, long runs) {}

	public ItemCleanupService() { this(System::nanoTime); }
	ItemCleanupService(LongSupplier clock) { this.clock = clock; }

	public void configure(WatchdogConfig.Policy policy) {
		this.policy = policy;
		active = null;
		candidates.clear();
		candidateIndex = 0;
		scheduled.clear();
		long now = clock.getAsLong();
		nextRun = now;
		for (var world : worlds.values())
			for (Bucket bucket : world.values()) {
				bucket.queued = false;
				bucket.remaining = 0;
				wake(bucket, now);
			}
	}

	public Statistics statistics() {
		return new Statistics(entries.size(), removedEntities, removedItems, processingNanos, inspections, runs);
	}

	public void add(ItemEntity item) {
		if (item.isRemoved() || entries.containsKey(item))
			return;
		long now = clock.getAsLong();
		Age age = item.getAttached(AGE);
		if (age == null) {
			age = new Age(Math.max(0, item.getAge()) * 50L);
			item.setAttached(AGE, age);
		}
		age.clock = clock;
		if (!age.loaded) {
			age.started = now;
			age.loaded = true;
		}
		Entry entry = new Entry(item, age);
		entries.put(item, entry);
		attach(entry, now);
	}

	public void remove(ItemEntity item) {
		Entry entry = entries.remove(item);
		if (entry != null) {
			long now = clock.getAsLong();
			entry.age.stop(now);
			detach(entry, now);
		}
	}

	public void moved(ItemEntity item) {
		Entry entry = entries.get(item);
		if (entry != null &&
		    (entry.bucket.chunk != item.chunkPosition().pack() || entry.bucket.level != item.level())) {
			long now = clock.getAsLong();
			detach(entry, now);
			attach(entry, now);
		}
	}

	private void attach(Entry entry, long now) {
		ServerLevel level = (ServerLevel)entry.item.level();
		long chunk = entry.item.chunkPosition().pack();
		var world = worlds.computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
		Bucket bucket = world.computeIfAbsent(chunk, key -> new Bucket(level, key));
		entry.bucket = bucket;
		entry.previous = bucket.last;
		entry.next = null;
		if (bucket.last == null)
			bucket.first = entry;
		else
			bucket.last.next = entry;
		bucket.last = entry;
		bucket.size++;
		wake(bucket, now);
		if (policy != null && policy.enabled() && entries.size() >= EMERGENCY_DENSITY && eligible(entry) &&
		    entry.age.millis(now) >= policy.minimumAge(bucket.size))
			nextRun = Math.min(nextRun, now);
	}

	private void detach(Entry entry, long now) {
		Bucket bucket = entry.bucket;
		if (entry.previous == null)
			bucket.first = entry.next;
		else
			entry.previous.next = entry.next;
		if (entry.next == null)
			bucket.last = entry.previous;
		else
			entry.next.previous = entry.previous;
		if (bucket.cursor == entry)
			bucket.cursor = entry.next;
		bucket.size--;
		bucket.remaining = Math.min(bucket.remaining, bucket.size);
		if (bucket.size == 0) {
			var world = worlds.get(bucket.level);
			world.remove(bucket.chunk);
			if (world.isEmpty())
				worlds.remove(bucket.level);
		}
		wake(bucket, now);
	}

	private void wake(Bucket bucket, long now) {
		bucket.dirty = true;
		if (bucket == active)
			return;

		if (policy != null && policy.enabled() && policy.minimumAge(bucket.size) != Long.MAX_VALUE)
			schedule(bucket, now);
		else
			unschedule(bucket);
	}

	private void schedule(Bucket bucket, long due) {
		if (bucket.queued && bucket.due <= due)
			return;
		unschedule(bucket);
		bucket.due = due;
		bucket.turn = turn++;
		bucket.queued = true;
		scheduled.add(bucket);
	}

	private void unschedule(Bucket bucket) {
		if (bucket.queued) {
			scheduled.remove(bucket);
			bucket.queued = false;
		}
	}

	public void tick() {
		if (policy == null || !policy.enabled() || (active == null && scheduled.isEmpty()))
			return;
		long now = clock.getAsLong();
		if (now < nextRun || (active == null && scheduled.first().due > now))
			return;
		nextRun = now + INTERVAL;
		long start = System.nanoTime();
		boolean emergency = entries.size() >= EMERGENCY_DENSITY;
		long deadline = start + (emergency ? EMERGENCY_BUDGET : BUDGET);
		runs++;
		while (System.nanoTime() < deadline) {
			if (active == null) {
				if (scheduled.isEmpty() || scheduled.first().due > now)
					break;
				active = scheduled.pollFirst();
				active.queued = false;
				if (active.remaining == 0) {
					active.remaining = active.size;
					active.nextDue = Long.MAX_VALUE;
					active.dirty = false;
				}
				collect(now, deadline);
			}
			if (candidateIndex < candidates.size()) {
				Entry entry = candidates.get(candidateIndex++);
				ItemEntity item = entry.item;
				long minimum = policy.minimumAge(active.size);
				if (entries.get(item) == entry && entry.bucket == active &&
				    item.chunkPosition().pack() == active.chunk && eligible(entry) &&
				    entry.age.millis(now) >= minimum) {
					removedItems += item.getItem().getCount();
					removedEntities++;
					item.discard();
					remove(item);
				} else if (entries.get(item) == entry && entry.bucket == active) {
					active.nextDue = Math.min(active.nextDue, now + RECONSIDER);
				}
				continue;
			}
			Bucket bucket = active;
			active = null;
			candidates.clear();
			candidateIndex = 0;
			if (policy.minimumAge(bucket.size) != Long.MAX_VALUE) {
				long due = bucket.remaining > 0 || bucket.dirty ? now : bucket.nextDue;
				if (due != Long.MAX_VALUE)
					schedule(bucket, due);
			}
		}
		processingNanos += System.nanoTime() - start;
	}

	private void collect(long now, long deadline) {
		Bucket bucket = active;
		long minimum = policy.minimumAge(bucket.size);
		if (minimum == Long.MAX_VALUE) {
			bucket.remaining = 0;
			return;
		}
		// Larger piles receive larger visits, while every area shares the same global time slice.
		int batch = Math.min(bucket.remaining, Math.min(256, 32 + bucket.size / 128));
		for (int i = 0; i < batch && bucket.size > 0 && System.nanoTime() < deadline; i++) {
			if (bucket.cursor == null)
				bucket.cursor = bucket.first;
			Entry entry = bucket.cursor;
			bucket.cursor = entry.next;
			bucket.remaining--;
			inspections++;
			if (!entry.item.isAlive()) {
				remove(entry.item);
				continue;
			}
			if (!eligible(entry)) {
				bucket.nextDue = Math.min(bucket.nextDue, now + RECONSIDER);
				continue;
			}
			long delay = minimum - entry.age.millis(now);
			if (delay <= 0)
				candidates.add(entry);
			else
				bucket.nextDue = Math.min(bucket.nextDue, now + delay * 1_000_000L);
		}
		candidates.sort(Comparator.comparingLong((Entry e) -> e.age.millis(now))
		                    .reversed()
		                    .thenComparingInt(e -> e.item.getItem().getCount()));
	}

	private boolean eligible(Entry entry) {
		ItemEntity item = entry.item;
		return item.isAlive() && item.getAge() != -32768 && policy.eligible(item.getItem().getItem()) &&
		    !GachaModule.receiving(item);
	}

	public void clear() {
		long now = clock.getAsLong();
		entries.values().forEach(entry -> entry.age.stop(now));
		entries.clear();
		worlds.clear();
		scheduled.clear();
		candidates.clear();
		candidateIndex = 0;
		active = null;
	}
}
