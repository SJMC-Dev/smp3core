package club.sjmc.smp3.watchdog.ui;

import com.mojang.brigadier.arguments.DoubleArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;

import club.sjmc.smp3.perm.Permissions;
import club.sjmc.smp3.watchdog.WatchdogModule;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.Permission;
import net.minecraft.server.permissions.PermissionLevel;

public final class SmpPerfCommand {
	public static final String ADMIN_PERMISSION = "smp.watchdog.admin";
	private SmpPerfCommand() {}

	public static LiteralArgumentBuilder<CommandSourceStack> command() {
		var top =
		    Commands.literal("top")
		        .executes(context -> WatchdogModule.current().top(context.getSource(), 10, 0))
		        .then(Commands.argument("durationSeconds", IntegerArgumentType.integer(5, 60))
				          .executes(
		                      context
		                      -> WatchdogModule.current().top(
		                          context.getSource(), IntegerArgumentType.getInteger(context, "durationSeconds"), 0))
				          .then(Commands.argument("minimumMillisPerTick", DoubleArgumentType.doubleArg(0))
				                    .executes(context
				                              -> WatchdogModule.current().top(
		                                          context.getSource(),
		                                          IntegerArgumentType.getInteger(context, "durationSeconds"),
		                                          DoubleArgumentType.getDouble(context, "minimumMillisPerTick")))));
		return Commands.literal("perf")
		    .requires(SmpPerfCommand::allowed)
		    .then(top)
		    .then(Commands.literal("record")
		              .executes(context -> WatchdogModule.current().record(context.getSource(), 10))
		              .then(Commands.argument("durationSeconds", IntegerArgumentType.integer(5, 60))
		                        .executes(context
		                                  -> WatchdogModule.current().record(
		                                      context.getSource(),
		                                      IntegerArgumentType.getInteger(context, "durationSeconds")))))
		    .then(Commands.literal("cleanup")
		              .executes(context -> WatchdogModule.current().status(context.getSource()))
		              .then(toggle("items"))
		              .then(toggle("projectiles")))
		    .then(Commands.literal("reload").executes(context -> WatchdogModule.current().reload(context.getSource())));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> toggle(String group) {
		return Commands.literal(group)
		    .then(Commands.literal("on").executes(
		        context -> WatchdogModule.current().change(context.getSource(), group, true)))
		    .then(Commands.literal("off").executes(
		        context -> WatchdogModule.current().change(context.getSource(), group, false)));
	}

	private static boolean allowed(CommandSourceStack source) {
		return source.getEntity() == null ||
		    source.getEntity() instanceof ServerPlayer player &&
		        (source.permissions().hasPermission(new Permission.HasCommandLevel(PermissionLevel.GAMEMASTERS)) ||
		         Permissions.has(player, ADMIN_PERMISSION, false));
	}
}
