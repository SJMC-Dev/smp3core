package club.sjmc.smp3.mixin;

import java.util.ArrayList;
import java.util.List;

import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.context.SuggestionContext;
import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.suggestion.Suggestions;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.multiplayer.ClientSuggestionProvider;

@Mixin(CommandSuggestions.class)
abstract class HomeSuggestionOrderMixin {
	@Shadow
	@Final
	private EditBox input;

	@Shadow
	private @Nullable ParseResults<ClientSuggestionProvider> currentParse;

	@Inject(method = "sortSuggestions", at = @At("RETURN"), cancellable = true)
	private void smp3$sortHomeSuggestions(Suggestions suggestions, CallbackInfoReturnable<List<Suggestion>> callback) {
		if (!smp3$firstHomeArgument())
			return;
		var ordered = new ArrayList<Suggestion>(callback.getReturnValue().size());
		var homes = new ArrayList<Suggestion>();
		for (var suggestion : callback.getReturnValue())
			if (smp3$isHomeCommand(suggestion))
				ordered.add(suggestion);
			else
				homes.add(suggestion);
		ordered.addAll(homes);
		callback.setReturnValue(ordered);
	}

	private boolean smp3$firstHomeArgument() {
		if (currentParse == null)
			return false;
		String command = input.getValue();
		if (command.length() <= 5 || !command.startsWith("/home") || !Character.isWhitespace(command.charAt(5)))
			return false;
		SuggestionContext<ClientSuggestionProvider> context =
		    currentParse.getContext().findSuggestionContext(input.getCursorPosition());
		return context.parent.getName().equals("home");
	}

	private static boolean smp3$isHomeCommand(Suggestion suggestion) {
		return suggestion.getText().equals("set") || suggestion.getText().equals("tp") ||
		    suggestion.getText().equals("unset");
	}
}
