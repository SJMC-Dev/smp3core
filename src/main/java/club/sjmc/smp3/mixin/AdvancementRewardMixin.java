package club.sjmc.smp3.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import club.sjmc.smp3.advancement.AdvancementModule;
import club.sjmc.smp3.milestone.MilestoneModule;

import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementNode;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementTree;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;

@Mixin(PlayerAdvancements.class)
abstract class AdvancementRewardMixin {
	@Shadow
	private ServerPlayer player;

	@Shadow
	private AdvancementTree tree;
	@Shadow
	public abstract AdvancementProgress getOrStartProgress(AdvancementHolder holder);
	@Shadow
	private void registerListeners(AdvancementHolder holder) {
		throw new AssertionError();
	}

	@Unique
	private boolean smp3$locked(AdvancementHolder holder) {
		if (!holder.id().getNamespace().equals("smp3"))
			return false;
		var node = tree.get(holder);
		if (node == null || node.isRoot())
			return false;
		var root = node.root();
		return AdvancementModule.tab(root) && !getOrStartProgress(root.holder()).isDone();
	}

	@Inject(method = "registerListeners(Lnet/minecraft/advancements/AdvancementHolder;)V", at = @At("HEAD"),
	        cancellable = true)
	private void
	smp3$listen(AdvancementHolder holder, CallbackInfo ci) {
		if (smp3$locked(holder))
			ci.cancel();
	}

	@Unique
	private void smp3$enable(AdvancementNode node) {
		for (var child : node.children()) {
			registerListeners(child.holder());
			smp3$enable(child);
		}
	}

	@Inject(method = "award", at = @At("HEAD"), cancellable = true)
	private void smp3$gate(AdvancementHolder holder, String criterion, CallbackInfoReturnable<Boolean> result) {
		if (smp3$locked(holder))
			result.setReturnValue(false);
	}

	@Inject(method = "award", at = @At("RETURN"))
	private void onAward(AdvancementHolder advancement, String criterion, CallbackInfoReturnable<Boolean> result) {
		if (!result.getReturnValueZ() || !getOrStartProgress(advancement).isDone())
			return;
		if (advancement.id().getNamespace().equals("smp3")) {
			var node = tree.get(advancement);
			if (AdvancementModule.tab(node))
				smp3$enable(node);
		} else
			AdvancementModule.changed(player, advancement.id());
		MilestoneModule.advancementChanged(player, advancement.id());
	}
}
