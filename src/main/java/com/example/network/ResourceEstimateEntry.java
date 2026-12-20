package com.example.network;

import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;

/**
 * Represents an individual material requirement and its live inventory availability
 * across the player's personal inventory, nearby minion backpacks, and nearby containers/chests.
 *
 * @param itemId        Resource identifier string (e.g. "minecraft:stone_bricks").
 * @param requiredCount Total quantity required by the blueprint.
 * @param playerCount   Quantity currently carried in the commander's personal inventory.
 * @param minionCount   Quantity aggregated across nearby allied minion backpacks within 64m.
 * @param chestCount    Quantity aggregated across nearby containers (chests, barrels, etc.) within 48m.
 * @param harvestable   Whether builder minions can autonomously quarry, smelt, or synthesize this resource.
 */
public record ResourceEstimateEntry(
	String itemId,
	int requiredCount,
	int playerCount,
	int minionCount,
	int chestCount,
	boolean harvestable,
	int craftableCount,
	String missingHint
) {

	public ResourceEstimateEntry {
		craftableCount = Math.max(0, craftableCount);
		missingHint = missingHint != null ? missingHint : "";
	}

	public ResourceEstimateEntry(
		String itemId,
		int requiredCount,
		int playerCount,
		int minionCount,
		int chestCount,
		boolean harvestable
	) {
		this(itemId, requiredCount, playerCount, minionCount, chestCount, harvestable, 0, "");
	}

	public ResourceEstimateEntry(
		String itemId,
		int requiredCount,
		int playerCount,
		int minionCount,
		boolean harvestable
	) {
		this(itemId, requiredCount, playerCount, minionCount, 0, harvestable, 0, "");
	}

	public static final PacketCodec<RegistryByteBuf, ResourceEstimateEntry> PACKET_CODEC = PacketCodec.of(
		(entry, buf) -> {
			PacketCodecs.STRING.encode(buf, entry.itemId());
			buf.writeInt(entry.requiredCount());
			buf.writeInt(entry.playerCount());
			buf.writeInt(entry.minionCount());
			buf.writeInt(entry.chestCount());
			buf.writeBoolean(entry.harvestable());
			buf.writeInt(entry.craftableCount());
			PacketCodecs.STRING.encode(buf, entry.missingHint());
		},
		buf -> new ResourceEstimateEntry(
			PacketCodecs.STRING.decode(buf),
			buf.readInt(),
			buf.readInt(),
			buf.readInt(),
			buf.readInt(),
			buf.readBoolean(),
			buf.readInt(),
			PacketCodecs.STRING.decode(buf)
		)
	);

	/**
	 * Returns the combined direct quantity available across the commander, nearby minions, and nearby containers.
	 */
	public int totalAvailable() {
		return this.playerCount + this.minionCount + this.chestCount;
	}

	/** Returns direct stock plus units craftable from the shared nearby material pool. */
	public int totalWithCraftable() {
		return totalAvailable() + this.craftableCount;
	}

	/**
	 * Returns the net delta (positive/zero if satisfied, negative if deficient).
	 */
	public int delta() {
		return totalWithCraftable() - this.requiredCount;
	}

	/**
	 * Returns true if direct + craftable inventory meets or exceeds the required count.
	 */
	public boolean isSatisfied() {
		return totalWithCraftable() >= this.requiredCount;
	}
}
