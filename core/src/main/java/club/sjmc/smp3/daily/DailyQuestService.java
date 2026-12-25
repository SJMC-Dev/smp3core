package club.sjmc.smp3.daily;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.random.RandomGenerator;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.item.ItemDefinitions;
import club.sjmc.smp3.item.ItemDelivery;
import club.sjmc.smp3.item.RewardBundle;
import club.sjmc.smp3.time.ServerDates;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

public final class DailyQuestService {
	public enum Status { STALE, COMPLETE, LIMIT_REACHED, NO_CANDIDATE, REROLLED }

	public record Outcome(Status status, String taskName) {
		Outcome(Status status) { this(status, null); }
		public boolean success() { return status == Status.REROLLED; }
	}
	public final QuestConfig config;
	private final DailyQuestData data;
	private final RandomGenerator random;
	private boolean failed;

	DailyQuestService(QuestConfig config, DailyQuestData data, RandomGenerator random) {
		this.config = config;
		this.data = data;
		this.random = random;
	}

	public QuestDay state(ServerPlayer player) { return state(player, ServerDates.today().toEpochDay()); }

	QuestDay current(ServerPlayer player) { return failed ? null : data.players.get(player.getUUID()); }

	private QuestDay state(ServerPlayer player, long today) {
		if (failed)
			return null;
		try {
			QuestDay previous = data.player(player.getUUID());
			if (previous != null && previous.reconciled && today <= previous.date)
				return previous;
			var progress = QuestRewards.progress(player);
			if (previous != null && player.level().getGameTime() < previous.retryAt)
				return previous;
			if (previous != null) {
				for (int slot = 0; slot < previous.assignments.size(); slot++) {
					var task = previous.assignments.get(slot);
					if (progress.completed(previous.date, slot))
						task.progress = task.target;
					if (task.complete() && !progress.completed(previous.date, slot)) {
						try {
							QuestRewards.complete(player, previous.date, slot, task.definition.name(), task.reward);
						} catch (RuntimeException e) {
							retry(player, previous, e);
							return previous;
						}
					}
				}
			}
			QuestDay day = previous;
			if (previous == null || today > previous.date) {
				var milestones = new HashSet<String>();
				config.milestones().forEach((name, id) -> {
					var advancement = player.level().getServer().getAdvancements().get(Identifier.parse(id));
					if (advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone())
						milestones.add(name);
				});
				day = QuestDay.forDate(previous, today, QuestRewards.progress(player).completed(),
				                       player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 72000.0,
				                       milestones, config, random, player);
			}
			if (day != previous) {
				data.players.put(player.getUUID(), day);
				QuestMovement.reset(player, day);
				DailyQuestEvents.inventoryChanged(player);
				data.setDirty(player.getUUID());
			}
			for (int slot = 0; slot < day.assignments.size(); slot++) {
				QuestDay.Assignment assignment = day.assignments.get(slot);
				if (!assignment.claimed && progress.paid(day.date, slot)) {
					assignment.progress = assignment.target;
					assignment.claimed = true;
					day.revision++;
					data.setDirty(player.getUUID());
				}
			}
			day.reconciled = true;
			day.settlementPending = true;
			return day;
		} catch (RuntimeException e) {
			failed = true;
			Smp3Core.LOGGER.error("[SMP3] 每日任务存储不可用，停止任务操作", e);
			return null;
		}
	}

	public void record(ServerPlayer player, QuestDefinition.Event event) {
		long today = ServerDates.today().toEpochDay();
		QuestDay day = state(player, today);
		if (day != null && day.date == today && day.record(event)) {
			if (day.tracksInventory())
				DailyQuestEvents.inventoryChanged(player);
			changed(player, day);
		}
	}

	private void changed(ServerPlayer player, QuestDay day) {
		data.setDirty(player.getUUID());
		if (day.assignments.stream().noneMatch(a -> a.complete() && !a.claimed))
			return;
		day.settlementPending = true;
		if (player.level().getGameTime() >= day.retryAt) {
			try {
				var progress = QuestRewards.progress(player);
				for (int slot = 0; slot < day.assignments.size(); slot++) {
					var task = day.assignments.get(slot);
					if (task.complete() && !progress.completed(day.date, slot))
						QuestRewards.complete(player, day.date, slot, task.definition.name(), task.reward);
				}
			} catch (RuntimeException e) {
				retry(player, day, e);
			}
		}
	}

	public boolean forceComplete(ServerPlayer player, int slot) {
		QuestDay day = state(player);
		if (day == null || day.date != ServerDates.today().toEpochDay())
			throw new IllegalStateException("今日任务暂不可用，请稍后重试");
		var task = day.assignments.get(slot);
		if (task.complete())
			return false;
		task.finish();
		day.revision++;
		changed(player, day);
		settle(player, day);
		return true;
	}

	public int reset(ServerPlayer player, int requested) {
		QuestDay previous = state(player);
		if (previous == null)
			throw new IllegalStateException("每日任务不可用");
		QuestDay next = DailyQuestData.JSON.fromJson(DailyQuestData.JSON.toJsonTree(previous), QuestDay.class);
		int slots = requested < 0 ? 15 : 1 << requested;
		for (int slot = 0; slot < next.assignments.size(); slot++)
			if ((slots & 1 << slot) != 0)
				next.assignments.get(slot).reset();
		next.revision = previous.revision + 1;
		data.players.put(player.getUUID(), next);
		data.setDirty(player.getUUID());
		try {
			QuestRewards.reset(player, next, slots);
		} catch (RuntimeException error) {
			data.players.put(player.getUUID(), previous);
			data.setDirty(player.getUUID());
			throw error;
		}
		QuestStructures.forget(player.getUUID());
		QuestMovement.reset(player, next);
		inventoryChanged(player);
		return Integer.bitCount(slots);
	}

	public Outcome reroll(ServerPlayer player, long date, int slot, String token, boolean admin) {
		long today = ServerDates.today().toEpochDay();
		QuestDay day = state(player, today);
		if (!valid(day, today, date, slot, token))
			return new Outcome(Status.STALE);
		QuestDay.Assignment previous = day.assignments.get(slot);
		if (previous.complete())
			return new Outcome(Status.COMPLETE);
		if (!admin && day.remaining(config) == 0)
			return new Outcome(Status.LIMIT_REACHED);
		if (!day.reroll(slot, token, admin, config, random, player))
			return new Outcome(Status.NO_CANDIDATE);
		data.setDirty(player.getUUID());
		QuestMovement.reset(player, day);
		DailyQuestEvents.inventoryChanged(player);
		Smp3Core.LOGGER.info("[SMP3] 任务刷新 player={} slot={} admin={} {} -> {}", player.getUUID(), slot + 1, admin,
		                     previous.definition.id(), day.assignments.get(slot).definition.id());
		return new Outcome(Status.REROLLED, day.assignments.get(slot).definition.name());
	}

	void inventoryChanged(ServerPlayer player) {
		if (!player.isAlive() || player.isCreative() || player.isSpectator())
			return;
		QuestDay day = state(player);
		if (day != null && day.date == ServerDates.today().toEpochDay() && day.tracksInventory() &&
		    day.updateInventory(DailyQuestEvents.inventory(player)))
			changed(player, day);
	}

	void settle(ServerPlayer player) { settle(player, state(player)); }

	void settle(ServerPlayer player, QuestDay day) {
		long today = ServerDates.today().toEpochDay();
		long now = player.level().getGameTime();
		if (day == null || day.date > today || now < day.retryAt ||
		    !day.settlementPending && day.assignments.stream().noneMatch(a -> a.complete() && !a.claimed))
			return;
		try {
			var completed = QuestRewards.progress(player);
			for (int slot = 0; slot < day.assignments.size(); slot++) {
				var task = day.assignments.get(slot);
				if (task.complete() && !completed.completed(day.date, slot))
					QuestRewards.complete(player, day.date, slot, task.definition.name(), task.reward);
			}
			for (var reward : QuestRewards.ready(player))
				pay(player, reward);
			var progress = QuestRewards.progress(player);
			for (int slot = 0; slot < day.assignments.size(); slot++) {
				var assignment = day.assignments.get(slot);
				if (!assignment.claimed && progress.paid(day.date, slot)) {
					assignment.claimed = true;
					day.revision++;
					data.setDirty(player.getUUID());
				}
			}
			day.settlementPending = false;
			day.retryAt = 0;
			day.rewardFailureReported = false;
		} catch (RuntimeException e) {
			retry(player, day, e);
		}
	}

	private static void retry(ServerPlayer player, QuestDay day, RuntimeException error) {
		day.retryAt = player.level().getGameTime() + 100;
		if (!day.rewardFailureReported) {
			day.rewardFailureReported = true;
			Smp3Core.LOGGER.error("[SMP3] 每日任务奖励提交失败，将自动重试 player={}", player.getUUID(), error);
			player.sendSystemMessage(Component.literal("任务奖励暂未到账，将自动重试"));
		}
	}

	private static void pay(ServerPlayer player, QuestRewards.DailyReward entitlement) {
		long date = entitlement.day();
		int slot = entitlement.slot();
		String name = entitlement.name();
		QuestReward reward = entitlement.reward();
		if (QuestRewards.progress(player).paid(date, slot))
			return;
		QuestRewards.grant(player, entitlement);
		Smp3Core.LOGGER.info("[SMP3] 任务奖励到账 player={} day={} slot={}", player.getUUID(), date, slot + 1);
		ItemDelivery.deliver(player);
		var parts = new ArrayList<Component>();
		if (reward.tongbao() > 0)
			parts.add(Component.literal("通宝 x " + reward.tongbao()));
		if (reward.coffeeStamp() > 0)
			parts.add(Component.literal("咖啡印章 x " + reward.coffeeStamp()));
		reward.items().forEach(item -> {
			var stack = ItemDefinitions.stack(item, player.registryAccess());
			parts.add(stack.getHoverName().copy().append(" x " + stack.getCount()));
		});
		reward.effects().forEach(effect -> parts.add(RewardBundle.description(effect, player.registryAccess())));
		var message = Component.literal("已完成「" + name + "」");
		for (int i = 0; i < parts.size(); i++)
			message.append(i == 0 ? "，奖励已结算：" : "，").append(parts.get(i));
		if (!ItemDelivery.pending(player).isEmpty())
			message.append("；背包不足，剩余物品保留待领取");
		if (!ItemDelivery.pendingEffects(player).isEmpty())
			message.append("；剩余奖励保留待发，生物需附近合适空间（水生生物需水域）");
		player.sendSystemMessage(message);
	}

	private static boolean valid(QuestDay day, long today, long date, int slot, String token) {
		return day != null && date == today && day.date == date && slot >= 0 && slot < 4 &&
		    day.assignments.get(slot).token.equals(token);
	}
}
