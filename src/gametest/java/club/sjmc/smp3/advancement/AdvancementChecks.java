package club.sjmc.smp3.advancement;

import static club.sjmc.smp3.advancement.AdvancementModule.done;
import static club.sjmc.smp3.advancement.AdvancementModule.id;
import static club.sjmc.smp3.advancement.AdvancementModule.unlocked;

import java.util.List;

import net.minecraft.advancements.triggers.CriteriaTriggers;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.level.storage.TagValueInput;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.phys.Vec3;

public final class AdvancementChecks {
	public static void run(GameTestHelper test, ServerPlayer player) {
		var manager = player.level().getServer().getAdvancements();
		var progress = player.getAdvancements();
		var story = manager.getAllAdvancements()
		                .stream()
		                .filter(h -> h.id().toString().startsWith("minecraft:story/"))
		                .toList();
		var last = story.getLast();
		for (var key : last.value().criteria().keySet())
			progress.revoke(last, key);
		for (var h : story.subList(0, story.size() - 1))
			for (var key : h.value().criteria().keySet())
				progress.award(h, key);

		var hay = new ItemStack(Items.HAY_BLOCK, 64);
		CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), hay);
		player.awardStat(Stats.MINECART_ONE_CM, 10_000_000);
		test.assertTrue(!unlocked(player) && !done(player, id("collection/hay")), "Progress before story completion");
		for (var key : last.value().criteria().keySet())
			progress.award(last, key);
		test.assertTrue(unlocked(player) && done(player, id("challenge/root")) && done(player, id("social/root")),
		                "Missing unlocked tab");
		CriteriaTriggers.INVENTORY_CHANGED.trigger(player, player.getInventory(), hay);
		test.assertTrue(done(player, id("collection/hay")), "Inventory listener missing after unlock");
		player.awardStat(Stats.MINECART_ONE_CM, 9_999_999);
		test.assertTrue(!done(player, id("collection/rail")), "Pre-unlock rail distance counted");
		player.awardStat(Stats.MINECART_ONE_CM, 1);
		test.assertTrue(done(player, id("collection/rail")), "Missing rail advancement");
		arrowJourney(test, player);
	}

	private static void arrowJourney(GameTestHelper test, ServerPlayer player) {
		var level = player.level();
		var arrow = new Arrow(level, player, new ItemStack(Items.ARROW), null);
		Projectile.spawnProjectile(arrow, level, new ItemStack(Items.ARROW));
		for (var key : List.of(Level.NETHER, Level.OVERWORLD, Level.END, Level.OVERWORLD)) {
			var dest = level.getServer().getLevel(key);
			arrow = (Arrow)arrow.teleport(new TeleportTransition(dest, player.position().add(0, 5, 0), Vec3.ZERO, 0, 0,
			                                                     TeleportTransition.DO_NOTHING));
			if (key == Level.NETHER) {
				var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, dest.registryAccess());
				arrow.save(output);
				arrow.discard();
				arrow = new Arrow(EntityTypes.ARROW, dest);
				arrow.load(
				    TagValueInput.create(ProblemReporter.DISCARDING, dest.registryAccess(), output.buildResult()));
				dest.addFreshEntity(arrow);
			}
		}
		ArrowJourney.hit(arrow, player);
		arrow.discard();
		test.assertTrue(done(player, id("challenge/journey")), "Arrow lost its route on save or dimension change");
	}
}
