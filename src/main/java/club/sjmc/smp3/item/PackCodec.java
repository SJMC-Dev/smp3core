package club.sjmc.smp3.item;

import java.util.IdentityHashMap;
import java.util.Map;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Dynamic;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.JsonOps;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;

// NBT has no boolean type. Store JSON as text there, while keeping object syntax in configuration files.
final class PackCodec implements Codec<JsonObject> {
	static final PackCodec INSTANCE = new PackCodec();

	@Override
	public <T> DataResult<Pair<JsonObject, T>> decode(DynamicOps<T> ops, T input) {
		try {
			var text = ops.getStringValue(input).result();
			JsonObject pack =
			    (text.isPresent() ? JsonParser.parseString(text.get()) : ops.convertTo(JsonOps.INSTANCE, input))
			        .getAsJsonObject()
			        .deepCopy();
			repairOptions(pack, ops);
			return DataResult.success(Pair.of(pack, ops.empty()));
		} catch (RuntimeException error) {
			return DataResult.error(() -> "Invalid pack: " + error.getMessage());
		}
	}

	@Override
	public <T> DataResult<T> encode(JsonObject pack, DynamicOps<T> ops, T prefix) {
		return ops.empty() instanceof Tag
		    ? Codec.STRING.encode(pack.toString(), ops, prefix)
			: Codec.PASSTHROUGH.encode(new Dynamic<>(JsonOps.INSTANCE, pack), ops, prefix);
	}

	private static void repairOptions(JsonObject pack, DynamicOps<?> ops) {
		if (!pack.has("options"))
			return;
		for (var option : pack.getAsJsonArray("options"))
			for (var element : option.getAsJsonObject().getAsJsonArray("grants")) {
				var grant = element.getAsJsonObject();
				switch (grant.get("type").getAsString()) {
				case "random" -> {
					if (grant.has("unique")) {
						var legacy = new LegacyBooleans();
						legacy.getBooleanValue(grant.get("unique"));
						grant.add("unique", legacy.restore(grant.get("unique")));
					}
					repairOptions(grant, ops);
				}
				case "item" -> repairItem(grant, ops);
				case "equipment" -> repairItem(grant.getAsJsonObject("item"), ops);
				default -> {
				}
				}
			}
	}

	private static void repairItem(JsonObject item, DynamicOps<?> ops) {
		if (!item.has("components"))
			return;
		for (var entry : item.getAsJsonObject("components").entrySet()) {
			if (entry.getKey().equals("smp3:pack")) {
				entry.setValue(INSTANCE
				                   .parse(ops instanceof RegistryOps<?> registry ? registry.withParent(JsonOps.INSTANCE)
				                                                                 : JsonOps.INSTANCE,
				                          entry.getValue())
				                   .getOrThrow());
				continue;
			}
			var id = Identifier.tryParse(entry.getKey());
			var type = id == null ? null : BuiltInRegistries.DATA_COMPONENT_TYPE.getValue(id);
			if (type == null || type.codec() == null)
				continue;
			var legacy = new LegacyBooleans();
			DynamicOps<JsonElement> reader =
			    ops instanceof RegistryOps<?> registry ? registry.withParent(legacy) : legacy;
			if (type.codec().parse(reader, entry.getValue()).result().isPresent())
				entry.setValue(legacy.restore(entry.getValue()));
		}
	}

	// Let each component's codec identify boolean fields; never reinterpret arbitrary numeric 0/1 values.
	private static final class LegacyBooleans extends JsonOps {
		private final Map<JsonElement, JsonElement> replacements = new IdentityHashMap<>();
		LegacyBooleans() { super(false); }

		@Override
		public DataResult<Boolean> getBooleanValue(JsonElement input) {
			if (input.isJsonPrimitive() && input.getAsJsonPrimitive().isNumber() &&
			    (input.getAsDouble() == 0 || input.getAsDouble() == 1)) {
				boolean value = input.getAsDouble() == 1;
				replacements.put(input, new JsonPrimitive(value));
				return DataResult.success(value);
			}
			return super.getBooleanValue(input);
		}

		JsonElement restore(JsonElement value) {
			if (replacements.isEmpty())
				return value;
			if (value.isJsonObject())
				value.getAsJsonObject().entrySet().forEach(entry -> entry.setValue(restore(entry.getValue())));
			else if (value.isJsonArray()) {
				var array = value.getAsJsonArray();
				for (int i = 0; i < array.size(); i++)
					array.set(i, restore(array.get(i)));
			}
			return replacements.getOrDefault(value, value);
		}
	}
}
