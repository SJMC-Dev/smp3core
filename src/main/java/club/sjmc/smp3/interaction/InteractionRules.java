package club.sjmc.smp3.interaction;

import java.util.function.BiConsumer;

import com.google.common.collect.ArrayListMultimap;
import com.google.common.collect.ListMultimap;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import club.sjmc.smp3.config.JsonConfig;

import net.fabricmc.fabric.api.loot.v3.LootTableEvents;
import net.fabricmc.fabric.api.resource.v1.DataResourceLoader;
import net.fabricmc.fabric.api.resource.v1.DataResourceStore;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.reloader.SimpleReloadListener;

import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.packs.resources.PreparableReloadListener.SharedState;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.functions.LootItemFunction;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;

public final class InteractionRules {
	private static final DataResourceStore.Key<InteractionRules> KEY = new DataResourceStore.Key<>();
	private record DropRule(TagKey<Block> blocks, LootItemFunction modifier) {}
	private final ListMultimap<Item, DropRule> drops = ArrayListMultimap.create();
	private final ListMultimap<Item, GiftRule> gifts = ArrayListMultimap.create();

	private InteractionRules(SharedState state) {
		var registries = state.get(ResourceLoader.REGISTRY_LOOKUP_KEY);
		read(state, "drops", (id, json) -> {
			JsonConfig.fields(json, "block item modifier", "");
			String tag = JsonConfig.text(json, "block");
			JsonConfig.require(tag.startsWith("#"), "Expected block tag");
			var blocks = TagKey.create(Registries.BLOCK, Identifier.parse(tag.substring(1)));
			var key = ResourceKey.create(Registries.ITEM_MODIFIER, Identifier.parse(JsonConfig.text(json, "modifier")));
			var modifier = registries.lookupOrThrow(Registries.ITEM_MODIFIER).getOrThrow(key).value();
			drops.put(item(json), new DropRule(blocks, modifier));
		});
		read(state, "gifting", (id, json) -> gifts.put(item(json), GiftRule.parse(id, json)));
	}

	private static Item item(JsonObject json) {
		return BuiltInRegistries.ITEM.getOptional(Identifier.parse(JsonConfig.text(json, "item"))).orElseThrow();
	}

	private static void read(SharedState state, String folder, BiConsumer<Identifier, JsonObject> parse) {
		var files = FileToIdConverter.json(folder);
		files.listMatchingResources(state.resourceManager()).forEach((path, resource) -> {
			if (!path.getNamespace().equals("smp3"))
				return;
			try (var reader = resource.openAsReader()) {
				parse.accept(files.fileToId(path), JsonParser.parseReader(reader).getAsJsonObject());
			} catch (Exception error) {
				throw new IllegalArgumentException("Invalid interaction rule " + path, error);
			}
		});
	}

	public static void register() {
		DroppedItemOwnership.register();
		DataResourceLoader.get().registerReloadListener(
		    Identifier.fromNamespaceAndPath("smp3", "interactions"), new SimpleReloadListener<InteractionRules>() {
			    @Override
			    protected InteractionRules prepare(SharedState state) {
				    return new InteractionRules(state);
			    }
			    @Override
			    protected void apply(InteractionRules rules, SharedState state) {
				    state.get(DataResourceLoader.DATA_RESOURCE_STORE_KEY).put(KEY, rules);
			    }
		    });
		LootTableEvents.MODIFY_DROPS.register((table, context, items) -> {
			if (items.isEmpty())
				return;
			var block = context.getOptional(LootContextParams.BLOCK_STATE);
			if (block == null)
				return;
			var rules = context.getLevel().getServer().getOrThrow(KEY).drops.asMap();
			if (rules.isEmpty())
				return;
			for (int i = 0; i < items.size(); i++) {
				var stack = items.get(i);
				var candidates = rules.get(stack.getItem());
				if (candidates == null || !stack.getComponentsPatch().isEmpty())
					continue;
				for (var rule : candidates)
					if (block.is(rule.blocks)) {
						items.set(i, rule.modifier.apply(stack, context));
						break;
					}
			}
		});
	}

	static GiftRule gift(ServerLevel level, ItemStack stack) {
		var marker = stack.get(DataComponents.CUSTOM_DATA);
		if (marker == null)
			return null;
		var candidates = level.getServer().getOrThrow(KEY).gifts.asMap().get(stack.getItem());
		if (candidates != null)
			for (var rule : candidates)
				if (marker.matchedBy(rule.marker()))
					return rule;
		return null;
	}
}
