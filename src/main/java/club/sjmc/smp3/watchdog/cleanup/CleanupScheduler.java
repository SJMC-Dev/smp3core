package club.sjmc.smp3.watchdog.cleanup;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ChunkPos;

public final class CleanupScheduler {
	private static final long INTERVAL = 200_000_000L;
	private static final long BUDGET = 2_000_000L;
	private static final long PROJECTILE_BUDGET = 10_000_000L;
	private static final long EMERGENCY_BUDGET = 500_000_000L;
	private static final int EMERGENCY_DENSITY = 4096;
	private static final long RECONSIDER = 1_000_000_000L;
	private static final AttachmentType<Age> AGE =
	    AttachmentRegistry.createPersistent(Identifier.fromNamespaceAndPath("smp3", "cleanup_age"),
		                                    Codec.LONG.xmap(Age::new, age -> age.millis(age.clock.getAsLong())));
	private final Map<Entity, Entry> entries = new IdentityHashMap<>();
	private final Map<ServerLevel, Long2ObjectOpenHashMap<Bucket>> items = new IdentityHashMap<>();
	private final Map<ServerLevel, Long2ObjectOpenHashMap<Bucket>> projectiles = new IdentityHashMap<>();
	private int trackedItems, eligibleProjectiles;
	private long removedProjectiles;
	private final TreeSet<Bucket> scheduled =
	    new TreeSet<>(Comparator.comparingLong((Bucket b) -> b.due).thenComparingLong(b -> b.turn));
	private final ArrayList<Entry> candidates = new ArrayList<>();
	private final LongSupplier clock;
	private WatchdogConfig.Policies policy;
	private Bucket active;
	private int candidateIndex;
	private long turn, nextRun, removedStacks, removedItems, processingNanos, inspections, runs;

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
		final TreeSet<Entry> shots;
		Entry first, last, cursor;
		int size, remaining;
		long due, turn, nextDue;
		boolean queued, dirty;
		Bucket(ServerLevel level, long chunk, boolean projectile) {
			shots = projectile
			            ? new TreeSet<>(
			                  Comparator.comparingLong((Entry e) -> e.age.started - e.age.accumulated * 1_000_000L)
			                      .thenComparingInt(e -> e.entity.getId()))
			            : null;
			this.level = level;
			this.chunk = chunk;
		}
	}
	private static final class Entry {
		final Entity entity;
		final Age age;
		Bucket bucket;
		Entry previous, next;
		Entry(Entity entity, Age age) {
			this.entity = entity;
			this.age = age;
		}
	}
	public record Statistics(int trackedItems, long removedStacks, long removedItems, long processingNanos,
	                         long inspections, long runs, int projectiles, long removedProjectiles) {}

	public CleanupScheduler() { this(System::nanoTime); }
	CleanupScheduler(LongSupplier clock) { this.clock = clock; }

	public void configure(WatchdogConfig.Policies policy) {
		var previous = this.policy;
		this.policy = policy;
		active = null;
		candidates.clear();
		candidateIndex = 0;
		scheduled.clear();
		long now = clock.getAsLong();
		nextRun = now;
		if (previous == null || !previous.projectiles().sameFilter(policy.projectiles())) {
			for (Entry entry : entries.values()) {
				if (!(entry.entity instanceof Projectile))
					continue;
				boolean eligible = policy.projectiles().eligible(entry.entity.getType());
				if (eligible && entry.bucket == null)
					attach(entry, now);
				if (!eligible && entry.bucket != null)
					detach(entry, now);
			}
		}
		for (var group : List.of(items, projectiles))
			for (var world : group.values())
				for (Bucket bucket : world.values()) {
					unschedule(bucket);
					bucket.remaining = 0;
					wake(bucket, now);
				}
	}

	public Statistics statistics() {
		return new Statistics(trackedItems, removedStacks, removedItems, processingNanos, inspections, runs,
		                      eligibleProjectiles, removedProjectiles);
	}

	public record Location(Identifier dimension, int x, int z, int count) {}

	public Location busiestProjectileChunk() {
		Bucket busiest = null;
		for (var world : projectiles.values())
			for (Bucket bucket : world.values())
				if (busiest == null || bucket.size > busiest.size)
					busiest = bucket;
		return busiest == null ? null
		                       : new Location(busiest.level.dimension().identifier(), ChunkPos.getX(busiest.chunk) << 4,
		                                      ChunkPos.getZ(busiest.chunk) << 4, busiest.size);
	}

	public void add(Entity entity) {
		if (!(entity instanceof ItemEntity || entity instanceof Projectile) || entity.isRemoved() ||
		    entries.containsKey(entity))
			return;
		long now = clock.getAsLong();
		Age age = entity.getAttached(AGE);
		if (age == null)
			age = new Age(entity instanceof ItemEntity item ? Math.max(0, item.getAge()) * 50L : 0);
		age.clock = clock;
		if (!age.loaded) {
			age.started = now;
			age.loaded = true;
		}
		Entry entry = new Entry(entity, age);
		entries.put(entity, entry);
		if (entity instanceof ItemEntity)
			trackedItems++;
		else if (policy == null || !policy.projectiles().eligible(entity.getType()))
			return;
		attach(entry, now);
	}

	public void remove(Entity entity) {
		Entry entry = entries.remove(entity);
		if (entry == null)
			return;
		long now = clock.getAsLong();
		if (entity instanceof ItemEntity)
			trackedItems--;
		if (entry.bucket != null)
			detach(entry, now);
		entry.age.stop(now);
	}

	public void moved(Entity entity) {
		Entry entry = entries.get(entity);
		if (entry != null && entry.bucket != null &&
		    (entry.bucket.chunk != entity.chunkPosition().pack() || entry.bucket.level != entity.level())) {
			long now = clock.getAsLong();
			detach(entry, now);
			attach(entry, now);
		}
	}

	private void attach(Entry entry, long now) {
		Entity entity = entry.entity;
		if (!entity.hasAttached(AGE))
			entity.setAttached(AGE, entry.age);
		ServerLevel level = (ServerLevel)entity.level();
		long chunk = entity.chunkPosition().pack();
		boolean shot = entity instanceof Projectile;
		var world = (shot ? projectiles : items).computeIfAbsent(level, ignored -> new Long2ObjectOpenHashMap<>());
		Bucket bucket = world.computeIfAbsent(chunk, key -> new Bucket(level, key, shot));
		entry.bucket = bucket;
		if (shot) {
			bucket.shots.add(entry);
			eligibleProjectiles++;
		} else {
			entry.previous = bucket.last;
			entry.next = null;
			if (bucket.last == null)
				bucket.first = entry;
			else
				bucket.last.next = entry;
			bucket.last = entry;
		}
		bucket.size++;
		wake(bucket, now);
		if (!shot && trackedItems >= EMERGENCY_DENSITY && entry.age.millis(now) >= minimumAge(bucket) &&
		    eligible((ItemEntity)entity))
			nextRun = Math.min(nextRun, now);
	}

	private void detach(Entry entry, long now) {
		Bucket bucket = entry.bucket;
		entry.bucket = null;
		if (bucket.shots != null) {
			bucket.shots.remove(entry);
			eligibleProjectiles--;
		} else {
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
		}
		bucket.size--;
		bucket.remaining = Math.min(bucket.remaining, bucket.size);
		if (bucket.size == 0) {
			var worlds = bucket.shots == null ? items : projectiles;
			var world = worlds.get(bucket.level);
			world.remove(bucket.chunk);
			if (world.isEmpty())
				worlds.remove(bucket.level);
		}
		wake(bucket, now);
	}

	private long minimumAge(Bucket bucket) {
		if (policy == null)
			return Long.MAX_VALUE;
		var rules = bucket.shots == null ? policy.items() : policy.projectiles();
		return rules.enabled() ? rules.minimumAge(bucket.size) : Long.MAX_VALUE;
	}

	private void wake(Bucket bucket, long now) {
		bucket.dirty = true;
		if (bucket == active)
			return;

		long minimum = minimumAge(bucket);
		if (minimum == Long.MAX_VALUE) {
			unschedule(bucket);
			return;
		}
		long delay = bucket.shots == null ? 0 : Math.max(0, minimum - bucket.shots.first().age.millis(now));
		schedule(bucket, now + delay * 1_000_000L);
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
		if (active == null && scheduled.isEmpty())
			return;
		long now = clock.getAsLong();
		if (now < nextRun || (active == null && scheduled.first().due > now))
			return;
		nextRun = now + INTERVAL;
		long start = System.nanoTime();
		long budget = BUDGET;
		if (eligibleProjectiles >= EMERGENCY_DENSITY && policy.projectiles().enabled())
			budget = PROJECTILE_BUDGET;
		if (trackedItems >= EMERGENCY_DENSITY && policy.items().enabled())
			budget = EMERGENCY_BUDGET;
		long deadline = start + budget;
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
				Entity entity = entry.entity;
				long minimum = minimumAge(active);
				if (entry.bucket == active && entity.chunkPosition().pack() == active.chunk && entity.isAlive() &&
				    (!(entity instanceof ItemEntity item) || eligible(item)) && entry.age.millis(now) >= minimum) {
					if (entity instanceof ItemEntity item) {
						removedItems += item.getItem().getCount();
						removedStacks++;
					} else
						removedProjectiles++;
					entity.discard();
					remove(entity);
				} else if (entry.bucket == active) {
					active.nextDue = Math.min(active.nextDue, now + RECONSIDER);
				}
				continue;
			}
			Bucket bucket = active;
			active = null;
			candidates.clear();
			candidateIndex = 0;
			if (minimumAge(bucket) != Long.MAX_VALUE) {
				long due = bucket.remaining > 0 || bucket.dirty ? now : bucket.nextDue;
				if (due != Long.MAX_VALUE)
					schedule(bucket, due);
			}
		}
		processingNanos += System.nanoTime() - start;
	}

	private void collect(long now, long deadline) {
		Bucket bucket = active;
		long minimum = minimumAge(bucket);
		if (minimum == Long.MAX_VALUE) {
			bucket.remaining = 0;
			return;
		}
		// Larger piles receive larger visits, while every area shares the same global time slice.
		int batch = Math.min(bucket.remaining, Math.min(256, 32 + bucket.size / 128));
		// Projectile types are immutable. Once the oldest is too young the whole chunk can sleep.
		if (bucket.shots != null) {
			bucket.remaining = 0;
			for (Entry entry : bucket.shots) {
				inspections++;
				long delay = minimum - entry.age.millis(now);
				if (delay > 0) {
					bucket.nextDue = now + delay * 1_000_000L;
					break;
				}
				candidates.add(entry);
				if (candidates.size() >= batch || System.nanoTime() >= deadline)
					break;
			}
			return;
		}
		for (int i = 0; i < batch && bucket.size > 0 && System.nanoTime() < deadline; i++) {
			if (bucket.cursor == null)
				bucket.cursor = bucket.first;
			Entry entry = bucket.cursor;
			bucket.cursor = entry.next;
			bucket.remaining--;
			inspections++;
			ItemEntity item = (ItemEntity)entry.entity;
			if (!item.isAlive()) {
				remove(item);
				continue;
			}
			if (!eligible(item)) {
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
		                    .thenComparingInt(e -> ((ItemEntity)e.entity).getItem().getCount()));
	}

	private boolean eligible(ItemEntity item) {
		return item.getAge() != -32768 && policy.items().eligible(item.getItem().getItem()) &&
		    !GachaModule.receiving(item);
	}

	public void clear() {
		long now = clock.getAsLong();
		entries.values().forEach(entry -> entry.age.stop(now));
		entries.clear();
		items.clear();
		projectiles.clear();
		trackedItems = eligibleProjectiles = 0;
		scheduled.clear();
		candidates.clear();
		candidateIndex = 0;
		active = null;
	}
}
