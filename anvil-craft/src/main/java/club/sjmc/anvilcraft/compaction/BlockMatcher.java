package club.sjmc.anvilcraft.compaction;

import com.mojang.serialization.Codec;

import io.netty.buffer.ByteBuf;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

public record BlockMatcher(Identifier id, boolean tag) {
	public static final Codec<BlockMatcher> CODEC = Codec.STRING.xmap(BlockMatcher::parse, BlockMatcher::serialize);
	public static final StreamCodec<ByteBuf, BlockMatcher> STREAM_CODEC =
	    ByteBufCodecs.STRING_UTF8.map(BlockMatcher::parse, BlockMatcher::serialize);

	public static BlockMatcher parse(String value) {
		if (value.startsWith("#"))
			return new BlockMatcher(Identifier.parse(value.substring(1)), true);
		return new BlockMatcher(Identifier.parse(value), false);
	}

	public static String serialize(BlockMatcher matcher) {
		return matcher.tag ? "#" + matcher.id : matcher.id.toString();
	}

	public boolean matches(BlockState state) {
		if (tag)
			return state.is(TagKey.create(Registries.BLOCK, id));
		return BuiltInRegistries.BLOCK.getOptional(id).map(block -> state.is(block)).orElse(false);
	}

	public BlockState state() {
		return BuiltInRegistries.BLOCK.getOptional(id).map(Block::defaultBlockState).orElse(null);
	}
}
