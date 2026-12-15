package com.example.client.renderer;

import com.example.blueprint.BlueprintBlock;
import com.example.blueprint.StructureBlueprint;
import com.example.network.SyncConstructionMissingPayload;
import com.example.network.SyncConstructionSessionPayload;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;

/**
 * Client-side tracker storing active in-world construction and deconstruction sessions,
 * per-session missing Survival resource highlights, and the crosshair-targeted missing block.
 */
public class ClientConstructionTracker {

	public record ActiveSessionClientData(
		UUID sessionId,
		BlockPos anchorPos,
		String blueprintId,
		int rotation,
		boolean isDismantle,
		int sizeX,
		int sizeY,
		int sizeZ,
		Set<Identifier> curatedBlockIds,
		List<BlueprintBlock> areaBlocks
	) {
		public ActiveSessionClientData(
			UUID sessionId,
			BlockPos anchorPos,
			String blueprintId,
			int rotation,
			boolean isDismantle,
			int sizeX,
			int sizeY,
			int sizeZ,
			Set<Identifier> curatedBlockIds
		) {
			this(sessionId, anchorPos, blueprintId, rotation, isDismantle, sizeX, sizeY, sizeZ, curatedBlockIds, List.of());
		}

		public ActiveSessionClientData(
			UUID sessionId,
			BlockPos anchorPos,
			String blueprintId,
			int rotation,
			boolean isDismantle,
			int sizeX,
			int sizeY,
			int sizeZ
		) {
			this(sessionId, anchorPos, blueprintId, rotation, isDismantle, sizeX, sizeY, sizeZ, Collections.emptySet(), List.of());
		}

		public ActiveSessionClientData(
			UUID sessionId,
			BlockPos anchorPos,
			String blueprintId,
			int rotation,
			boolean isDismantle
		) {
			this(sessionId, anchorPos, blueprintId, rotation, isDismantle, 0, 0, 0, Collections.emptySet(), List.of());
		}

		public boolean isBlockCurated(Identifier id) {
			if (curatedBlockIds == null || curatedBlockIds.isEmpty()) {
				return true;
			}
			return curatedBlockIds.contains(id);
		}
	}

	public record MissingEntryClientData(Identifier itemId, int missingCount) {}

	public record MissingSessionData(
		UUID sessionId,
		String blueprintName,
		Map<Identifier, MissingEntryClientData> entriesByItemId
	) {
		public boolean hasAnyMissing() {
			return this.entriesByItemId != null && !this.entriesByItemId.isEmpty();
		}

		public MissingEntryClientData getEntry(Item item) {
			if (item == null || item == Items.AIR || this.entriesByItemId == null || this.entriesByItemId.isEmpty()) {
				return null;
			}
			Identifier id = Registries.ITEM.getId(item);
			return id != null ? this.entriesByItemId.get(id) : null;
		}

		public MissingEntryClientData getSingleEntryIfOnlyOne() {
			if (this.entriesByItemId == null || this.entriesByItemId.size() != 1) {
				return null;
			}
			return this.entriesByItemId.values().iterator().next();
		}
	}

	public record TargetedMissingBlock(
		UUID sessionId,
		BlockPos pos,
		Identifier itemId,
		int missingCount,
		String blueprintName
	) {}

	private static final Map<UUID, ActiveSessionClientData> ACTIVE_SESSIONS = new ConcurrentHashMap<>();
	private static final Map<UUID, StructureBlueprint> AREA_BLUEPRINTS_BY_SESSION = new ConcurrentHashMap<>();
	private static final Map<UUID, MissingSessionData> MISSING_BY_SESSION = new ConcurrentHashMap<>();
	private static volatile TargetedMissingBlock targetedMissingBlock = null;

	public static void addSession(SyncConstructionSessionPayload payload) {
		if (payload == null) return;
		Set<Identifier> curated = payload.curatedBlockIds() != null && !payload.curatedBlockIds().isEmpty()
			? new LinkedHashSet<>(payload.curatedBlockIds())
			: Collections.emptySet();
		List<BlueprintBlock> areaBlocks = payload.areaBlocks() != null && !payload.areaBlocks().isEmpty()
			? List.copyOf(payload.areaBlocks())
			: List.of();
		ACTIVE_SESSIONS.put(
			payload.sessionId(),
			new ActiveSessionClientData(
				payload.sessionId(),
				payload.anchorPos(),
				payload.blueprintId(),
				payload.rotation(),
				payload.isDismantle(),
				payload.sizeX(),
				payload.sizeY(),
				payload.sizeZ(),
				curated,
				areaBlocks
			)
		);
		if (!areaBlocks.isEmpty()) {
			AREA_BLUEPRINTS_BY_SESSION.put(
				payload.sessionId(),
				StructureBlueprint.createFromClientCells(
					payload.blueprintId(),
					payload.sizeX(),
					payload.sizeY(),
					payload.sizeZ(),
					areaBlocks
				)
			);
		} else {
			AREA_BLUEPRINTS_BY_SESSION.remove(payload.sessionId());
		}
	}

	public static StructureBlueprint getAreaBlueprint(UUID sessionId) {
		return sessionId != null ? AREA_BLUEPRINTS_BY_SESSION.get(sessionId) : null;
	}

	public static void updateMissingResources(SyncConstructionMissingPayload payload) {
		if (payload == null || payload.sessionId() == null) {
			return;
		}
		if (payload.missingItems() == null || payload.missingItems().isEmpty()) {
			MISSING_BY_SESSION.remove(payload.sessionId());
			TargetedMissingBlock current = targetedMissingBlock;
			if (current != null && payload.sessionId().equals(current.sessionId())) {
				targetedMissingBlock = null;
			}
			return;
		}
		Map<Identifier, MissingEntryClientData> map = new LinkedHashMap<>();
		for (SyncConstructionMissingPayload.MissingEntry entry : payload.missingItems()) {
			if (entry != null && entry.itemId() != null && entry.missingCount() > 0) {
				map.put(entry.itemId(), new MissingEntryClientData(entry.itemId(), entry.missingCount()));
			}
		}
		if (map.isEmpty()) {
			MISSING_BY_SESSION.remove(payload.sessionId());
		} else {
			MISSING_BY_SESSION.put(
				payload.sessionId(),
				new MissingSessionData(payload.sessionId(), payload.blueprintName(), Collections.unmodifiableMap(map))
			);
		}
	}

	public static MissingSessionData getMissingData(UUID sessionId) {
		return sessionId != null ? MISSING_BY_SESSION.get(sessionId) : null;
	}

	public static boolean hasAnyMissingSession() {
		return !MISSING_BY_SESSION.isEmpty();
	}

	public static void setTargetedMissingBlock(TargetedMissingBlock targeted) {
		targetedMissingBlock = targeted;
	}

	public static TargetedMissingBlock getTargetedMissingBlock() {
		return targetedMissingBlock;
	}

	public static void removeSession(UUID sessionId) {
		if (sessionId != null) {
			ACTIVE_SESSIONS.remove(sessionId);
			AREA_BLUEPRINTS_BY_SESSION.remove(sessionId);
			MISSING_BY_SESSION.remove(sessionId);
			TargetedMissingBlock current = targetedMissingBlock;
			if (current != null && sessionId.equals(current.sessionId())) {
				targetedMissingBlock = null;
			}
		}
	}

	public static Collection<ActiveSessionClientData> getActiveSessions() {
		return ACTIVE_SESSIONS.values();
	}

	public static ActiveSessionClientData getSession(UUID sessionId) {
		return sessionId != null ? ACTIVE_SESSIONS.get(sessionId) : null;
	}

	public static void clear() {
		ACTIVE_SESSIONS.clear();
		AREA_BLUEPRINTS_BY_SESSION.clear();
		MISSING_BY_SESSION.clear();
		targetedMissingBlock = null;
	}
}
