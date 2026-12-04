package club.sjmc.smp3.daily.ui;

import java.util.List;
import java.util.Locale;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;

import club.sjmc.smp3.Smp3Core;
import club.sjmc.smp3.daily.DailyQuestModule;
import club.sjmc.smp3.daily.DailyQuestService;
import club.sjmc.smp3.daily.QuestDay;
import club.sjmc.smp3.daily.QuestRewards;
import club.sjmc.smp3.perm.Permissions;
import club.sjmc.smp3.time.ServerDates;

import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;

public final class DailyQuestCommand {
	public static final String RESET_PERMISSION = "smp.dailyquest.reset";
	public static final String COMPLETE_PERMISSION = "smp.dailyquest.complete";
	public static final String INFO_PERMISSION = "smp.dailyquest.info";
	private DailyQuestCommand() {}

	public static void register(LiteralArgumentBuilder<CommandSourceStack> root) {
		var command =
		    Commands.literal("dailyquest")
		        .then(Commands.argument("player", EntityArgument.player())
				          .requires(source
				                    -> Permissions.isAdmin(source, RESET_PERMISSION) ||
				                           Permissions.isAdmin(source, COMPLETE_PERMISSION) ||
				                           Permissions.isAdmin(source, INFO_PERMISSION))
				          .then(operation("reset"))
				          .then(operation("reroll"))
				          .then(Commands.literal("complete")
				                    .requires(source -> Permissions.isAdmin(source, COMPLETE_PERMISSION))
				                    .then(slot("complete")))
				          .then(Commands.literal("info")
				                    .requires(source -> Permissions.isAdmin(source, INFO_PERMISSION))
				                    .executes(context
				                              -> execute(context.getSource(),
				                                         EntityArgument.getPlayer(context, "player"), -1, "info"))))
		        .build();
		root.then(command);
	}

	private static LiteralArgumentBuilder<CommandSourceStack> operation(String name) {
		return Commands.literal(name)
		    .requires(source -> Permissions.isAdmin(source, RESET_PERMISSION))
		    .executes(context -> execute(context.getSource(), EntityArgument.getPlayer(context, "player"), -1, name))
		    .then(slot(name));
	}

	private static RequiredArgumentBuilder<CommandSourceStack, Integer> slot(String operation) {
		return Commands.argument("slot", IntegerArgumentType.integer(1, 4))
		    .suggests((context, builder) -> SharedSuggestionProvider.suggest(List.of("1", "2", "3", "4"), builder))
		    .executes(context
		              -> execute(context.getSource(), EntityArgument.getPlayer(context, "player"),
		                         IntegerArgumentType.getInteger(context, "slot") - 1, operation));
	}

	private static int execute(CommandSourceStack source, ServerPlayer target, int slot, String operation) {
		if (operation.equals("reroll"))
			return reroll(source, target, slot);
		try {
			var service = DailyQuestModule.current();
			if (service == null)
				throw new IllegalStateException("每日任务不可用");
			if (operation.equals("info"))
				return info(source, target, service);
			if (operation.equals("complete")) {
				if (!service.forceComplete(target, slot)) {
					source.sendFailure(Component.literal("该任务已完成，无需重复操作"));
					return 0;
				}
				source.sendSuccess(()
				                       -> Component.literal("已完成 " + target.getName().getString() + " 的槽位 " +
				                                            (slot + 1) + " 任务"),
				                   false);
				target.sendSystemMessage(Component.literal("管理员已完成你的槽位 " + (slot + 1) + " 任务"));
				Smp3Core.LOGGER.info("Quest completion operator={} target={} slot={}", source.getTextName(),
				                     target.getUUID(), slot + 1);
				DailyQuestView.refresh(target);
				return 1;
			}
			int changed = service.reset(target, slot);
			source.sendSuccess(
			    ()
			        -> Component.literal("已重置 " + target.getName().getString() + " 的 " + changed + " 项每日任务"),
			    false);
			target.sendSystemMessage(Component.literal("管理员已重置你的 " + changed + " 项每日任务"));
			Smp3Core.LOGGER.info("Quest reset operator={} target={} slot={}", source.getTextName(), target.getUUID(),
			                     slot + 1);
			return changed;
		} catch (RuntimeException error) {
			Smp3Core.LOGGER.error("Quest command failed: operation={} target={}", operation, target.getUUID(), error);
			source.sendFailure(Component.literal("操作失败：" + error.getMessage()));
			return 0;
		}
	}

	private static int info(CommandSourceStack source, ServerPlayer target, DailyQuestService service) {
		QuestDay day = service.state(target);
		if (day == null || day.date != ServerDates.today().toEpochDay())
			throw new IllegalStateException("今日任务暂不可用，请稍后重试");
		long completed = QuestRewards.progress(target).completed();
		double hours = target.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) / 72000.0;
		double score = service.config.progression().score(completed, hours);
		String details = String.format(Locale.ROOT,
		                               "\nTier 分数：%.2f\n今日固定档位：%d\n累计完成任务：%d"
		                                   + "\n游戏时长：%.1f 小时\n剩余刷新次数：%d",
		                               score, day.tier(), completed, hours, day.remaining(service.config));
		var message = Component.literal(target.getName().getString() + " 的每日任务")
		                  .withStyle(ChatFormatting.AQUA)
		                  .append(Component.literal(details).withStyle(ChatFormatting.GRAY));
		source.sendSuccess(() -> message, false);
		return 1;
	}

	private static int reroll(CommandSourceStack source, ServerPlayer target, int requested) {
		DailyQuestService service = DailyQuestModule.current();
		QuestDay day = service == null ? null : service.state(target);
		if (day == null) {
			source.sendFailure(Component.literal("每日任务不可用"));
			return 0;
		}
		int changed = 0;
		boolean attempted = false;
		for (int slot = 0; slot < 4; slot++) {
			if (requested >= 0 && slot != requested)
				continue;
			QuestDay.Assignment assignment = day.assignments().get(slot);
			if (requested < 0 && assignment.complete())
				continue;
			attempted = true;
			DailyQuestService.Outcome result = service.reroll(target, day.date, slot, assignment.token, true);
			Component message = Component.literal(target.getName().getString() + " 槽位 " + (slot + 1) + "：" +
			                                      QuestMessages.message(result));
			if (result.success()) {
				changed++;
				source.sendSuccess(() -> message, false);
			} else
				source.sendFailure(message);
			Smp3Core.LOGGER.info("[SMP3] 管理员任务刷新 operator={} target={} slot={} result={}", source.getTextName(),
			                     target.getUUID(), slot + 1, QuestMessages.message(result));
		}
		if (!attempted)
			source.sendFailure(Component.literal("该玩家没有未完成任务"));
		if (changed > 0)
			target.sendSystemMessage(Component.literal("管理员已更换你的 " + changed + " 项每日任务"));
		return changed;
	}
}
