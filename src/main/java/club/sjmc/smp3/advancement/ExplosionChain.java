package club.sjmc.smp3.advancement;

import java.util.UUID;

import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.monster.cubemob.SulfurCube;

// Only entities primed by the same explosion share a counter. The last fuse releases it.
public final class ExplosionChain {
	private static final AttachmentType<ExplosionChain> CHAIN =
	    AttachmentRegistry.create(AdvancementModule.id("explosion_chain"));
	private final UUID owner;
	private int cubes;

	private ExplosionChain(UUID owner) { this.owner = owner; }

	public static void inherit(Entity source, Entity primed) {
		if (source == null)
			return;
		var chain = source.getAttached(CHAIN);
		if (chain != null)
			primed.setAttached(CHAIN, chain);
	}

	public static void explode(Entity source) {
		if (source instanceof PrimedTnt tnt && !tnt.hasAttached(CHAIN) &&
		    tnt.getOwner() instanceof ServerPlayer player && AdvancementModule.unlocked(player))
			tnt.setAttached(CHAIN, new ExplosionChain(player.getUUID()));
		if (source instanceof SulfurCube cube) {
			var chain = cube.getAttached(CHAIN);
			if (chain != null && ++chain.cubes == 2) {
				var player = cube.level().getServer().getPlayerList().getPlayer(chain.owner);
				if (player != null)
					AdvancementModule.award(player, "challenge/chain");
			}
		}
	}
}
