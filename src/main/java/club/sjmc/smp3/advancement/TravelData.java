package club.sjmc.smp3.advancement;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.UUIDUtil;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class TravelData extends SavedData {
	private static final Identifier RAIL = AdvancementModule.id("collection/rail");
	private static final Codec<TravelData> CODEC = RecordCodecBuilder.create(
	    i
	    -> i.group(
	            Codec.unboundedMap(Codec.STRING, Codec.INT).fieldOf("rides").forGetter(data -> data.rides),
	            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.STRING).fieldOf("names").forGetter(data -> data.names),
	            Codec.unboundedMap(UUIDUtil.STRING_CODEC, Codec.INT).fieldOf("rail").forGetter(data -> data.rail))
	           .apply(i, TravelData::new));
	private static final SavedDataType<TravelData> TYPE = new SavedDataType<>(
	    AdvancementModule.id("travel"), () -> new TravelData(Map.of(), Map.of(), Map.of()), CODEC, null);

	private final Map<String, Integer> rides;
	private final Map<UUID, String> names;
	private final Map<UUID, Integer> rail;

	private TravelData(Map<String, Integer> rides, Map<UUID, String> names, Map<UUID, Integer> rail) {
		this.rides = new HashMap<>(rides);
		this.names = new HashMap<>(names);
		this.rail = new HashMap<>(rail);
	}

	public static TravelData get(ServerPlayer player) {
		return player.level().getServer().overworld().getDataStorage().computeIfAbsent(TYPE);
	}

	public void minecart(ServerPlayer player, int cm) {
		if (!AdvancementModule.unlocked(player) || AdvancementModule.done(player, RAIL))
			return;
		if (rail.merge(player.getUUID(), cm, Integer::sum) >= 10_000_000) {
			AdvancementModule.award(player, "collection/rail");
			rail.remove(player.getUUID());
		}
		setDirty();
	}

	private static String pair(UUID a, UUID b) { return a.compareTo(b) < 0 ? a + "/" + b : b + "/" + a; }

	void ride(ServerPlayer first, ServerPlayer second, int bit) {
		String key = pair(first.getUUID(), second.getUUID());
		int previous = rides.getOrDefault(key, 0);
		int current = previous | bit;
		if (current == previous)
			return;
		rides.put(key, current);
		if (current == 7) {
			for (var player : List.of(first, second)) {
				names.put(player.getUUID(), player.getGameProfile().name());
				AdvancementModule.award(player, "social/together");
			}
		}
		setDirty();
	}

	public List<String> partners(UUID player) {
		if (!names.containsKey(player))
			return List.of();
		return names.keySet()
		    .stream()
		    .filter(other -> rides.getOrDefault(pair(player, other), 0) == 7)
		    .map(names::get)
		    .sorted(String.CASE_INSENSITIVE_ORDER)
		    .toList();
	}
}
