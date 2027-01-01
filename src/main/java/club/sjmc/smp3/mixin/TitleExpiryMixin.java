package club.sjmc.smp3.mixin;

import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import club.sjmc.smp3.milestone.MilestoneModule;

import mod.fuji.module.initializer.title.service.TitleService;
import mod.fuji.module.initializer.title.structure.TitleDescriptor;

// Fuji resolves the active title by ID even after its LuckPerms node expires.
@Mixin(value = TitleService.class, remap = false)
abstract class TitleExpiryMixin {
	@Inject(method = "getTitle", at = @At("HEAD"), cancellable = true)
	private static void smp3$available(String id, CallbackInfoReturnable<Optional<TitleDescriptor>> result) {
		if (id != null && MilestoneModule.expired(id))
			result.setReturnValue(Optional.empty());
	}
}
