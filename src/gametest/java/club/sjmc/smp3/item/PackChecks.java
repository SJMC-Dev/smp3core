package club.sjmc.smp3.item;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.netty.buffer.Unpooled;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;

public final class PackChecks {
	public static void run(GameTestHelper test) {
		var registries = test.getLevel().registryAccess();
		var definition = JsonParser.parseString("""
		    {"id":"smp3:choice_pack","count":2,"components":{"smp3:pack":{"options":[{
		      "name":"Nested pack","grants":[{"type":"item","id":"smp3:random_pack","count":2,"components":{
		        "minecraft:custom_name":{"text":"Pack II","italic":false,"bold":true},
		        "minecraft:custom_model_data":{"flags":[false,true],"floats":[0,1]},
		        "minecraft:custom_data":{"zero":0,"one":1},
		        "smp3:pack":{"options":[{"name":"Distinct items","weight":1,"grants":[{
		          "type":"random","unique":true,"draws":2,"options":[
		            {"name":"Iron","grants":[{"type":"item","id":"minecraft:iron_ingot","count":1}]},
		            {"name":"Gold","grants":[{"type":"item","id":"minecraft:gold_ingot","count":1}]}]
		        }]}]}
		      }}]
		    }]}}}
		    """).getAsJsonObject();
		var fresh = ItemDefinitions.stack(definition, registries);
		var expected = fresh.get(ItemDefinitions.PACK);
		var ops = registries.createSerializationContext(NbtOps.INSTANCE);
		var saved = (CompoundTag)ItemStack.CODEC.encodeStart(ops, fresh).getOrThrow();
		var restored = ItemStack.CODEC.parse(ops, saved).getOrThrow();
		test.assertTrue(ItemStack.matches(fresh, restored), "Pack NBT round-trip changed contents or quantity");

		// Simulate the old codec, including corrupted definitions copied into account JSON checkpoints.
		var legacy = JsonOps.INSTANCE.convertTo(NbtOps.INSTANCE, expected);
		saved.getCompoundOrEmpty("components").put("smp3:pack", legacy);
		restored = ItemStack.CODEC.parse(ops, saved).getOrThrow();
		test.assertTrue(ItemStack.matches(fresh, restored), "Legacy NBT pack repair changed rewards or quantity");
		definition.getAsJsonObject("components").add("smp3:pack", NbtOps.INSTANCE.convertTo(JsonOps.INSTANCE, legacy));
		var checkpoint = ItemDefinitions.stack(definition, registries);
		test.assertTrue(ItemStack.matches(fresh, checkpoint), "Account JSON did not recover the same pack");
		ItemDefinitions.validate(ItemDefinitions.json(checkpoint, registries), registries);
		var nested = expected.getAsJsonArray("options")
		                 .get(0)
		                 .getAsJsonObject()
		                 .getAsJsonArray("grants")
		                 .get(0)
		                 .getAsJsonObject()
		                 .getAsJsonObject("components");
		test.assertTrue(nested.getAsJsonObject("minecraft:custom_data").get("one").getAsJsonPrimitive().isNumber(),
		                "Repair changed an ordinary number into a boolean");
		var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
		try {
			ItemDefinitions.PACK.streamCodec().encode(buffer, expected);
			test.assertTrue(expected.equals(ItemDefinitions.PACK.streamCodec().decode(buffer)),
			                "Pack network round-trip changed JSON types");
		} finally {
			buffer.release();
		}
	}
}
