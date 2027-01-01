package club.sjmc.smp3;

import java.time.LocalTime;
import java.time.ZoneId;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import club.sjmc.smp3.advancement.AdvancementModule;
import club.sjmc.smp3.anvil.AnvilModule;
import club.sjmc.smp3.config.ServerConfig;
import club.sjmc.smp3.daily.DailyQuestModule;
import club.sjmc.smp3.daily.ui.DailyQuestCommand;
import club.sjmc.smp3.daily.ui.DailyQuestView;
import club.sjmc.smp3.economy.Smp3EconomyProvider;
import club.sjmc.smp3.gacha.GachaModule;
import club.sjmc.smp3.gacha.ui.GachaCommand;
import club.sjmc.smp3.gift.ServerGifts;
import club.sjmc.smp3.home.HomeModule;
import club.sjmc.smp3.interaction.InteractionRules;
import club.sjmc.smp3.item.Smp3Items;
import club.sjmc.smp3.menu.ui.MenuCommand;
import club.sjmc.smp3.menu.ui.MenuView;
import club.sjmc.smp3.milestone.MilestoneModule;
import club.sjmc.smp3.milestone.ui.RewardCommand;
import club.sjmc.smp3.notice.NoticeModule;
import club.sjmc.smp3.notice.ui.NoticeCommand;
import club.sjmc.smp3.player.PlayerRiding;
import club.sjmc.smp3.shop.ShopModule;
import club.sjmc.smp3.shop.ui.ShopCommand;
import club.sjmc.smp3.sign.SignModule;
import club.sjmc.smp3.sign.ui.SignCommand;
import club.sjmc.smp3.time.ServerDates;
import club.sjmc.smp3.title.ui.TitleView;
import club.sjmc.smp3.ui.HudSettingsPayload;
import club.sjmc.smp3.watchdog.WatchdogModule;
import club.sjmc.smp3.watchdog.ui.SmpPerfCommand;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;

public final class Smp3Core implements ModInitializer {
	private static ServerConfig serverConfig = new ServerConfig(ZoneId.of("UTC"), LocalTime.MIDNIGHT);

	public static ServerConfig serverConfig() { return serverConfig; }

	public static final Logger LOGGER = LoggerFactory.getLogger("SMP3-Core");

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTING.register(server -> {
			try {
				serverConfig = ServerConfig.load(FabricLoader.getInstance().getConfigDir().resolve("smp3/server.json"));
				ServerDates.configure(serverConfig);
			} catch (Exception e) {
				throw new IllegalStateException("Invalid SMP3 server configuration", e);
			}
		});
		Smp3Items.init();
		AnvilModule.register();
		ShopModule.register();
		SignModule.register();
		AdvancementModule.register();
		MilestoneModule.register();
		ServerGifts.register();
		InteractionRules.register();
		Smp3EconomyProvider.register();

		DailyQuestModule.register();
		DailyQuestView.register();
		HomeModule.register();
		PlayerRiding.register();
		MenuView.register();
		WatchdogModule.register();
		NoticeModule.register();
		GachaModule.register();
		PayloadTypeRegistry.clientboundPlay().register(HudSettingsPayload.TYPE, HudSettingsPayload.CODEC);
		TitleView.register();

		CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
			var root =
			    Commands.literal("smp3")
			        .then(ShopCommand.command())
			        .then(GachaCommand.command())
			        .then(SignCommand.command())
			        .then(MenuCommand.command())
			        .then(RewardCommand.command())
			        .then(SmpPerfCommand.command())
			        .then(NoticeCommand.command())
			        .then(Commands.literal("hud").executes(context -> {
				        var player = context.getSource().getPlayerOrException();
				        if (!ServerPlayNetworking.canSend(player, HudSettingsPayload.TYPE)) {
					        LOGGER.info("[SMP3 HUD] server player={} uuid={} settingsChannel=false",
							            player.getName().getString(), player.getUUID());
					        context.getSource().sendFailure(Component.literal("请更新 SMP3 客户端以打开 HUD 设置"));
					        return 0;
				        }
				        ServerPlayNetworking.send(player, HudSettingsPayload.INSTANCE);
				        return DailyQuestModule.refreshHud(player) ? 1 : 0;
			        }));
			DailyQuestCommand.register(root);
			dispatcher.register(root);
		});

		LOGGER.info("[SMP3] 初始化完成");
	}
}
