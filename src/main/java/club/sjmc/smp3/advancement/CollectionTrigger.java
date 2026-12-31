package club.sjmc.smp3.advancement;

import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.advancements.triggers.SimpleCriterionTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;

public final class CollectionTrigger extends SimpleCriterionTrigger<CollectionTrigger.Target> {
	public static final CollectionTrigger PAINTING = new CollectionTrigger();
	public static final CollectionTrigger AGE_LOCK = new CollectionTrigger();
	private static final CollectionTrigger ARROW = new CollectionTrigger();
	private static final CollectionTrigger BARTER = new CollectionTrigger();

	static void register() {
		Registry.register(BuiltInRegistries.TRIGGER_TYPES, AdvancementModule.id("painting"), PAINTING);
		Registry.register(BuiltInRegistries.TRIGGER_TYPES, AdvancementModule.id("age_lock"), AGE_LOCK);
		Registry.register(BuiltInRegistries.TRIGGER_TYPES, AdvancementModule.id("arrow"), ARROW);
		Registry.register(BuiltInRegistries.TRIGGER_TYPES, AdvancementModule.id("barter"), BARTER);
	}

	public record Target(Identifier target) implements SimpleCriterionTrigger.SimpleInstance {
		public Optional<Holder<LootItemCondition>> player() { return Optional.empty(); }
	}

	private static final Codec<Target> CODEC = RecordCodecBuilder.create(
	    i -> i.group(Identifier.CODEC.fieldOf("target").forGetter(Target::target)).apply(i, Target::new));

	@Override
	public Codec<Target> codec() {
		return CODEC;
	}
	public void collect(ServerPlayer player, Identifier id) {
		trigger(player, criterion -> criterion.target().equals(id));
	}

	public static void barter(ServerPlayer player, List<ItemStack> loot) {
		for (var stack : loot) {
			var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
			var potion = stack.get(DataComponents.POTION_CONTENTS);
			if (potion != null) {
				var key = potion.potion().flatMap(Holder::unwrapKey);
				if (key.isPresent())
					id = id.withSuffix("/" + key.get().identifier().getPath());
			}
			BARTER.collect(player, id);
		}
	}

	static void fired(ServerPlayer player, ItemStack arrow) {
		if (arrow.is(Items.SPECTRAL_ARROW))
			ARROW.collect(player, Identifier.parse("minecraft:spectral_arrow"));
		var potion = arrow.get(DataComponents.POTION_CONTENTS);
		if (potion != null)
			potion.potion().flatMap(Holder::unwrapKey).ifPresent(key -> ARROW.collect(player, key.identifier()));
	}

	public static void bundle(ServerPlayer player, ItemStack stack) {
		var contents = stack.get(DataComponents.BUNDLE_CONTENTS);
		if (contents == null || contents.size() < 16)
			return;
		var colors = new HashSet<Item>();
		for (var item : contents.items())
			colors.add(item.item().value());
		if (colors.containsAll(Items.DYED_BUNDLE.asList()))
			AdvancementModule.award(player, "collection/bundles");
	}
}
