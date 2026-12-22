package com.example.barrier;

import com.example.ExampleMod;
import com.example.barrier.ProtectedStorageManager.ProtectedStorageState;
import com.example.barrier.ProtectedStorageManager.StorageAccessMode;
import com.example.barrier.StorageOrganizeManager.VirtualContainer;
import com.example.barrier.StorageOrganizeManager.VirtualSlot;
import com.example.barrier.StorageOrganizeManager.VirtualTransfer;
import com.example.client.gui.BarrierOverviewModalScreen;
import com.example.client.renderer.ClientProtectedStorageTracker;
import com.example.network.OrganizeStoragePayload;
import com.example.network.QueryOrganizeStatusPayload;
import com.example.network.SyncOrganizeStatusPayload;
import com.example.network.SyncProtectedStoragePayload;
import com.example.network.ToggleDrainStoragePayload;
import io.netty.buffer.Unpooled;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.registry.DynamicRegistryManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests for Drain chest persistence/eligibility, Organize routing & edge cases,
 * build/mine preemption contracts, payloads, and non-overlapping modal geometry.
 */
public class StorageOrganizeAndDrainTest {

	private static List<VirtualSlot> emptySlots(int size) {
		List<VirtualSlot> list = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			list.add(new VirtualSlot(null, 0, 64));
		}
		return list;
	}

	@Test
	@DisplayName("Organize and Drain payloads serialize and keep backward compatibility")
	void testOrganizeAndDrainPayloads() {
		BlockPos pos = new BlockPos(12, 64, -8);
		ToggleDrainStoragePayload drainPayload = new ToggleDrainStoragePayload(pos);
		Assertions.assertEquals(pos, drainPayload.pos());
		Assertions.assertEquals(ExampleMod.MOD_ID, ToggleDrainStoragePayload.ID.id().getNamespace());

		RegistryByteBuf buf1 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		ToggleDrainStoragePayload.PACKET_CODEC.encode(buf1, drainPayload);
		Assertions.assertEquals(drainPayload, ToggleDrainStoragePayload.PACKET_CODEC.decode(buf1));

		OrganizeStoragePayload orgPayload = new OrganizeStoragePayload(false);
		RegistryByteBuf buf2 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		OrganizeStoragePayload.PACKET_CODEC.encode(buf2, orgPayload);
		Assertions.assertEquals(orgPayload, OrganizeStoragePayload.PACKET_CODEC.decode(buf2));

		SyncOrganizeStatusPayload statusPayload = new SyncOrganizeStatusPayload(true, false);
		RegistryByteBuf buf3 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		SyncOrganizeStatusPayload.PACKET_CODEC.encode(buf3, statusPayload);
		Assertions.assertEquals(statusPayload, SyncOrganizeStatusPayload.PACKET_CODEC.decode(buf3));

		// Legacy 3-arg SyncProtectedStoragePayload defaults drainPositions to empty
		SyncProtectedStoragePayload legacySync = new SyncProtectedStoragePayload(List.of(pos), List.of(), List.of());
		Assertions.assertTrue(legacySync.drainPositions().isEmpty());

		SyncProtectedStoragePayload fullSync = new SyncProtectedStoragePayload(List.of(), List.of(pos), List.of(), List.of(pos));
		RegistryByteBuf buf4 = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		SyncProtectedStoragePayload.PACKET_CODEC.encode(buf4, fullSync);
		Assertions.assertEquals(fullSync, SyncProtectedStoragePayload.PACKET_CODEC.decode(buf4));
	}

	@Test
	@DisplayName("ProtectedStorageState NBT round-trips Drains and ClientProtectedStorageTracker enforces eligibility")
	void testDrainNbtAndClientTrackerEligibility() {
		try {
			ClientProtectedStorageTracker.clear();
			UUID owner = UUID.randomUUID();
			BlockPos drainPos = new BlockPos(10, 70, 20);
			BlockPos lockedPos = new BlockPos(14, 70, 20);
			BlockPos filteredPos = new BlockPos(18, 70, 20);

			ProtectedStorageState state = new ProtectedStorageState();
			state.drainData.computeIfAbsent("minecraft:overworld", k -> new HashMap<>())
				.put(owner, Set.of(drainPos));
			NbtCompound saved = state.writeNbt(new NbtCompound(), DynamicRegistryManager.EMPTY);
			ProtectedStorageState loaded = ProtectedStorageState.fromNbt(saved, DynamicRegistryManager.EMPTY);
			Assertions.assertTrue(loaded.drainData.get("minecraft:overworld").get(owner).contains(drainPos));

			// Client tracker enforces LOCKED exclusion while allowing Drain on Filtered and Take-Only chests
			ClientProtectedStorageTracker.setStorageState(
				List.of(lockedPos),
				List.of(drainPos),
				List.of(new SyncProtectedStoragePayload.FilterEntry(filteredPos, List.of(Identifier.ofVanilla("oak_planks")))),
				List.of(drainPos, lockedPos, filteredPos)
			);
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEligible(null, drainPos));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEnabled(null, drainPos));
			Assertions.assertFalse(ClientProtectedStorageTracker.isDrainEligible(null, lockedPos));
			Assertions.assertFalse(ClientProtectedStorageTracker.isDrainEnabled(null, lockedPos));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEligible(null, filteredPos));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEnabled(null, filteredPos));

			// Applying an item filter preserves Drain
			ClientProtectedStorageTracker.setOptimisticItemFilter(List.of(drainPos), List.of(Identifier.ofVanilla("cobblestone")));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEnabled(null, drainPos));
			Assertions.assertEquals(StorageAccessMode.OPEN, ClientProtectedStorageTracker.getAccessMode(null, drainPos));

			// Cycling OPEN -> TAKE_ONLY -> LOCKED clears Drain on LOCKED
			BlockPos openDrain = new BlockPos(25, 70, 20);
			ClientProtectedStorageTracker.setStorageState(List.of(), List.of(), List.of(), List.of(openDrain));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEnabled(null, openDrain));
			Assertions.assertEquals(StorageAccessMode.TAKE_ONLY, ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(openDrain)));
			Assertions.assertTrue(ClientProtectedStorageTracker.isDrainEnabled(null, openDrain));
			Assertions.assertEquals(StorageAccessMode.LOCKED, ClientProtectedStorageTracker.cycleOptimisticPositions(List.of(openDrain)));
			Assertions.assertFalse(ClientProtectedStorageTracker.isDrainEnabled(null, openDrain));
		} finally {
			ClientProtectedStorageTracker.clear();
		}
	}

	@Test
	@DisplayName("Organize routing: Drain, Filtered mismatch, Full-chest skip, Non-Drain Take-Only untouched, and concurrent claims")
	void testOrganizeRoutingAndEdgeCases() {
		Identifier oakId = Identifier.ofVanilla("oak_planks");
		Identifier cobbleId = Identifier.ofVanilla("cobblestone");
		Identifier dirtId = Identifier.ofVanilla("dirt");
		Identifier ironId = Identifier.ofVanilla("iron_ingot");
		Identifier stoneId = Identifier.ofVanilla("stone");

		// 1. Drain TAKE_ONLY chest -> Filtered Oak chest, and Dirt fallback -> Free Open chest
		List<VirtualSlot> drainTakeOnlySlots = emptySlots(27);
		drainTakeOnlySlots.set(0, new VirtualSlot(oakId, 16, 64));
		drainTakeOnlySlots.set(1, new VirtualSlot(dirtId, 12, 64));

		List<VirtualSlot> oakFilteredSlots = emptySlots(27);
		oakFilteredSlots.set(0, new VirtualSlot(cobbleId, 8, 64)); // Disallowed inside Oak chest!

		List<VirtualSlot> freeOpenSlots = emptySlots(27);
		List<VirtualSlot> nonDrainTakeOnlySlots = emptySlots(27);
		nonDrainTakeOnlySlots.set(0, new VirtualSlot(oakId, 32, 64)); // Not marked Drain -> must stay put

		List<VirtualSlot> cobbleFilteredSlots = emptySlots(1);
		cobbleFilteredSlots.set(0, new VirtualSlot(cobbleId, 64, 64)); // Completely FULL!

		VirtualContainer drainTakeOnly = new VirtualContainer(new BlockPos(0, 64, 0), StorageAccessMode.TAKE_ONLY, Set.of(), true, drainTakeOnlySlots, false, 1.0D);
		VirtualContainer oakFiltered = new VirtualContainer(new BlockPos(2, 64, 0), StorageAccessMode.OPEN, Set.of(oakId), false, oakFilteredSlots, false, 4.0D);
		VirtualContainer freeOpen = new VirtualContainer(new BlockPos(4, 64, 0), StorageAccessMode.OPEN, Set.of(), false, freeOpenSlots, false, 9.0D);
		VirtualContainer nonDrainTakeOnly = new VirtualContainer(new BlockPos(6, 64, 0), StorageAccessMode.TAKE_ONLY, Set.of(), false, nonDrainTakeOnlySlots, false, 16.0D);
		VirtualContainer cobbleFilteredFull = new VirtualContainer(new BlockPos(8, 64, 0), StorageAccessMode.OPEN, Set.of(cobbleId), false, cobbleFilteredSlots, false, 25.0D);

		List<VirtualContainer> containers = List.of(drainTakeOnly, oakFiltered, freeOpen, nonDrainTakeOnly, cobbleFilteredFull);
		Set<String> fullKeys = new HashSet<>();

		// Step 1: Drain chest Oak Planks -> Oak Filtered chest
		VirtualTransfer t1 = StorageOrganizeManager.planVirtualTransfer(containers, Map.of(), fullKeys, UUID.randomUUID(), 100L);
		Assertions.assertNotNull(t1);
		Assertions.assertEquals(drainTakeOnly.pos, t1.sourcePos());
		Assertions.assertEquals(oakFiltered.pos, t1.destPos());
		Assertions.assertEquals(oakId, t1.plannedSlot().itemId);

		// Concurrent claim check: while builder 1 holds claim on drainTakeOnly slot 0, builder 2 claims slot 1 (Dirt -> freeOpen)
		VirtualTransfer tConcurrent = StorageOrganizeManager.planVirtualTransfer(
			containers, Map.of(t1.minionUuid(), t1), fullKeys, UUID.randomUUID(), 100L
		);
		Assertions.assertNotNull(tConcurrent);
		Assertions.assertEquals(drainTakeOnly.pos, tConcurrent.sourcePos());
		Assertions.assertEquals(freeOpen.pos, tConcurrent.destPos());
		Assertions.assertEquals(dirtId, tConcurrent.plannedSlot().itemId);

		// Execute t1 & tConcurrent
		drainTakeOnlySlots.set(0, new VirtualSlot(null, 0, 64));
		oakFilteredSlots.set(1, new VirtualSlot(oakId, 16, 64));
		drainTakeOnlySlots.set(1, new VirtualSlot(null, 0, 64));
		freeOpenSlots.set(0, new VirtualSlot(dirtId, 12, 64));

		// Step 2: Disallowed Cobblestone inside Oak Filtered chest -> Cobble Filtered is FULL, so falls back to Free Open!
		VirtualTransfer t2 = StorageOrganizeManager.planVirtualTransfer(containers, Map.of(), fullKeys, UUID.randomUUID(), 101L);
		Assertions.assertNotNull(t2);
		Assertions.assertEquals(oakFiltered.pos, t2.sourcePos());
		Assertions.assertEquals(freeOpen.pos, t2.destPos());
		Assertions.assertEquals(cobbleId, t2.plannedSlot().itemId);
		oakFilteredSlots.set(0, new VirtualSlot(null, 0, 64));
		freeOpenSlots.set(1, new VirtualSlot(cobbleId, 8, 64));

		// Step 3: FreeOpen has Dirt + Cobble (whose filtered chest is FULL), nonDrainTakeOnly has Oak, oakFiltered has ONLY allowed Oak -> stops cleanly!
		VirtualTransfer t3 = StorageOrganizeManager.planVirtualTransfer(containers, Map.of(), fullKeys, UUID.randomUUID(), 102L);
		Assertions.assertNull(t3, "Full filtered destination and non-Drain Take-Only must stop cleanly with zero loops");

		// 2. When a filtered chest is full for Item A in Free Open, Item B in Free Open whose filtered chest HAS room still moves!
		List<VirtualSlot> ironFilteredSlots = emptySlots(27);
		VirtualContainer ironFiltered = new VirtualContainer(new BlockPos(10, 64, 0), StorageAccessMode.OPEN, Set.of(ironId), false, ironFilteredSlots, false, 36.0D);
		freeOpenSlots.set(2, new VirtualSlot(ironId, 10, 64));
		List<VirtualContainer> withIron = List.of(drainTakeOnly, oakFiltered, freeOpen, nonDrainTakeOnly, cobbleFilteredFull, ironFiltered);
		VirtualTransfer t4 = StorageOrganizeManager.planVirtualTransfer(withIron, Map.of(), fullKeys, UUID.randomUUID(), 103L);
		Assertions.assertNotNull(t4);
		Assertions.assertEquals(freeOpen.pos, t4.sourcePos());
		Assertions.assertEquals(ironFiltered.pos, t4.destPos());
		Assertions.assertEquals(ironId, t4.plannedSlot().itemId);

		// 3. Multi-builder slot-reservation safety: destination has ONLY 1 empty slot; two builders must NOT both claim into it
		List<VirtualSlot> singleSlotFiltered = emptySlots(1);
		VirtualContainer tightFiltered = new VirtualContainer(new BlockPos(12, 64, 0), StorageAccessMode.OPEN, Set.of(oakId, ironId), false, singleSlotFiltered, false, 2.0D);
		List<VirtualSlot> openTwoItems = emptySlots(2);
		openTwoItems.set(0, new VirtualSlot(oakId, 16, 64));
		openTwoItems.set(1, new VirtualSlot(ironId, 16, 64));
		VirtualContainer openSrc = new VirtualContainer(new BlockPos(14, 64, 0), StorageAccessMode.OPEN, Set.of(), false, openTwoItems, false, 4.0D);
		VirtualTransfer b1 = StorageOrganizeManager.planVirtualTransfer(List.of(tightFiltered, openSrc), Map.of(), new HashSet<>(), UUID.randomUUID(), 104L);
		Assertions.assertNotNull(b1);
		VirtualTransfer b2 = StorageOrganizeManager.planVirtualTransfer(List.of(tightFiltered, openSrc), Map.of(b1.minionUuid(), b1), new HashSet<>(), UUID.randomUUID(), 104L);
		Assertions.assertNull(b2, "Second builder must see that the 1 remaining empty slot is already reserved by Builder 1");

		// 4. When ALL destinations are full (including Free Open), Drain leaves item in place (never crashes or loops)
		List<VirtualSlot> fullOpenSlots = emptySlots(1);
		fullOpenSlots.set(0, new VirtualSlot(stoneId, 64, 64));
		List<VirtualSlot> drainAllFullSlots = emptySlots(1);
		drainAllFullSlots.set(0, new VirtualSlot(dirtId, 16, 64));
		VirtualContainer drainAllFull = new VirtualContainer(new BlockPos(0, 65, 0), StorageAccessMode.OPEN, Set.of(), true, drainAllFullSlots, false, 1.0D);
		VirtualContainer openFull = new VirtualContainer(new BlockPos(2, 65, 0), StorageAccessMode.OPEN, Set.of(), false, fullOpenSlots, false, 4.0D);
		Assertions.assertNull(StorageOrganizeManager.planVirtualTransfer(List.of(drainAllFull, openFull), Map.of(), new HashSet<>(), UUID.randomUUID(), 105L));

		// 5. Gear-safe backpack offload during Organize: routes to matching Filtered first, then non-Drain Open, skips Drain/Take-Only
		List<VirtualSlot> bagSlots = emptySlots(9);
		bagSlots.set(0, new VirtualSlot(oakId, 24, 64));
		bagSlots.set(1, new VirtualSlot(dirtId, 10, 64));
		List<VirtualSlot> filteredOakDestSlots = emptySlots(1);
		List<VirtualSlot> drainOpenDestSlots = emptySlots(27);
		List<VirtualSlot> nonDrainOpenDestSlots = emptySlots(27);
		VirtualContainer filteredOakDest = new VirtualContainer(new BlockPos(20, 64, 0), StorageAccessMode.OPEN, Set.of(oakId), false, filteredOakDestSlots, false, 1.0D);
		VirtualContainer drainOpenDest = new VirtualContainer(new BlockPos(22, 64, 0), StorageAccessMode.OPEN, Set.of(), true, drainOpenDestSlots, false, 2.0D);
		VirtualContainer nonDrainOpenDest = new VirtualContainer(new BlockPos(24, 64, 0), StorageAccessMode.OPEN, Set.of(), false, nonDrainOpenDestSlots, false, 4.0D);
		List<VirtualContainer> bagDests = List.of(filteredOakDest, drainOpenDest, nonDrainOpenDest);

		VirtualTransfer bagT1 = StorageOrganizeManager.planVirtualBackpackOffload(bagSlots, bagDests, Map.of(), new HashSet<>(), UUID.randomUUID(), 106L, null);
		Assertions.assertNotNull(bagT1);
		Assertions.assertNull(bagT1.sourcePos(), "Backpack offload must have null sourcePos");
		Assertions.assertEquals(filteredOakDest.pos, bagT1.destPos());
		Assertions.assertEquals(oakId, bagT1.plannedSlot().itemId);

		// Dirt falls back to non-Drain Open (never deposits into drainOpenDest)
		bagSlots.set(0, new VirtualSlot(null, 0, 64));
		VirtualTransfer bagT2 = StorageOrganizeManager.planVirtualBackpackOffload(bagSlots, bagDests, Map.of(), new HashSet<>(), UUID.randomUUID(), 107L, null);
		Assertions.assertNotNull(bagT2);

		// 6. Filtered + Drain OPEN chest: drains BOTH allowed and disallowed items, and is NEVER chosen as a destination
		List<VirtualSlot> filteredDrainSlots = emptySlots(27);
		filteredDrainSlots.set(0, new VirtualSlot(oakId, 16, 64)); // Allowed by filter, but chest is marked Drain!
		filteredDrainSlots.set(1, new VirtualSlot(dirtId, 8, 64)); // Disallowed by filter too
		List<VirtualSlot> bulkOakSlots = emptySlots(27);
		List<VirtualSlot> openFallbackSlots = emptySlots(27);
		openFallbackSlots.set(0, new VirtualSlot(oakId, 4, 64)); // Should NOT route into filteredDrain!

		VirtualContainer filteredDrain = new VirtualContainer(new BlockPos(30, 64, 0), StorageAccessMode.OPEN, Set.of(oakId), true, filteredDrainSlots, false, 1.0D);
		VirtualContainer bulkOakDest = new VirtualContainer(new BlockPos(32, 64, 0), StorageAccessMode.OPEN, Set.of(oakId), false, bulkOakSlots, false, 4.0D);
		VirtualContainer openFallback = new VirtualContainer(new BlockPos(34, 64, 0), StorageAccessMode.OPEN, Set.of(), false, openFallbackSlots, false, 9.0D);

		List<VirtualContainer> filteredDrainSet = List.of(filteredDrain, bulkOakDest, openFallback);
		VirtualTransfer fd1 = StorageOrganizeManager.planVirtualTransfer(filteredDrainSet, Map.of(), new HashSet<>(), UUID.randomUUID(), 110L);
		Assertions.assertNotNull(fd1, "Filtered + Drain must drain its allowed Oak Planks");
		Assertions.assertEquals(filteredDrain.pos, fd1.sourcePos());
		Assertions.assertEquals(bulkOakDest.pos, fd1.destPos(), "Allowed items drain into matching non-Drain filtered chest first");
		Assertions.assertEquals(oakId, fd1.plannedSlot().itemId);

		filteredDrainSlots.set(0, new VirtualSlot(null, 0, 64));
		bulkOakSlots.set(0, new VirtualSlot(oakId, 16, 64));
		VirtualTransfer fd2 = StorageOrganizeManager.planVirtualTransfer(filteredDrainSet, Map.of(), new HashSet<>(), UUID.randomUUID(), 111L);
		Assertions.assertNotNull(fd2, "Filtered + Drain must also drain disallowed Dirt");
		Assertions.assertEquals(filteredDrain.pos, fd2.sourcePos());
		Assertions.assertEquals(openFallback.pos, fd2.destPos());
		Assertions.assertEquals(dirtId, fd2.plannedSlot().itemId);

		// When only filteredDrain and openFallback exist (no other Oak chest), openFallback must NOT push Oak into filteredDrain
		filteredDrainSlots.set(1, new VirtualSlot(null, 0, 64));
		VirtualTransfer fdNoLoop = StorageOrganizeManager.planVirtualTransfer(
			List.of(filteredDrain, openFallback), Map.of(), new HashSet<>(), UUID.randomUUID(), 112L
		);
		Assertions.assertNull(fdNoLoop, "Organize must never deposit into a Filtered + Drain chest");
		Assertions.assertEquals(nonDrainOpenDest.pos, bagT2.destPos());
		Assertions.assertEquals(dirtId, bagT2.plannedSlot().itemId);
	}

	@Test
	@DisplayName("Drain lives only in ChestItemFilterModalScreen with zero text overflow, and BarrierOverviewModalScreen geometry/preemption/gear-protection contracts are wired")
	void testModalLayoutGeometryAndContracts() throws Exception {
		Assertions.assertEquals(448, BarrierOverviewModalScreen.WINDOW_WIDTH);
		Assertions.assertEquals(256, BarrierOverviewModalScreen.WINDOW_HEIGHT);

		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierOverviewModalScreen.java"));
		Assertions.assertTrue(modalSrc.contains("organizeBtn"), "BarrierOverviewModalScreen must include dedicated Organize button");
		Assertions.assertFalse(modalSrc.contains("drainBtn"), "Drain button must live only in ChestItemFilterModalScreen, not BarrierOverviewModalScreen");
		Assertions.assertTrue(modalSrc.contains("startX + 218, startY + 4, 58, 16"));
		Assertions.assertTrue(modalSrc.contains("startX + 196, footerY, 96, 18"));
		Assertions.assertTrue(modalSrc.contains("startX + WINDOW_WIDTH - 148, footerY, 64, 18"));

		String filterSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestItemFilterModalScreen.java"));
		Assertions.assertTrue(filterSrc.contains("this.drainBtn = ButtonWidget.builder("),
			"ChestItemFilterModalScreen must own the Drain toggle button");
		Assertions.assertTrue(filterSrc.contains("ModClientNetworking.sendToggleDrainStorage(this.targetPos)"),
			"ChestItemFilterModalScreen Drain button must send ToggleDrainStoragePayload");
		Assertions.assertTrue(filterSrc.contains("public void onMatchedContentsPreview("),
			"Match Chest must preview server-matched items without applying until Apply is clicked");
		Assertions.assertTrue(filterSrc.contains("this.textRenderer.trimToWidth(Text.literal(hintLine), WINDOW_WIDTH - 24)"),
			"ChestItemFilterModalScreen description must be trimmed strictly inside WINDOW_WIDTH - 24 so it never overflows the modal");
		Assertions.assertTrue(filterSrc.contains("this.winX + 12, footerY, 104, 18"));
		Assertions.assertTrue(filterSrc.contains("this.winX + 120, footerY, 72, 18"));
		Assertions.assertTrue(filterSrc.contains("this.winX + 196, footerY, 76, 18"));
		Assertions.assertTrue(filterSrc.contains("this.winX + 276, footerY, 62, 18"));
		Assertions.assertTrue(filterSrc.contains("this.winX + 342, footerY, 54, 18"));

		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("manager.readContainerContents(world, pos)")
			&& netSrc.contains("new SyncMatchedContainerItemsPayload(pos, matched)"),
			"Match Chest handler must read container contents without saving/auto-opening until Apply");

		String hologramSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BarrierHologramRenderer.java"));
		Assertions.assertTrue(hologramSrc.contains("renderDrainFunnelIcon("),
			"BarrierHologramRenderer must render the subtle downward funnel icon above Drain chests");
		Assertions.assertTrue(hologramSrc.contains("\"Filter / Drain\"") && hologramSrc.contains("\"Filter / Edit Drain\""),
			"BarrierHologramRenderer hover hint must mention Drain on eligible chests");

		List<String> barrierHudLines = com.example.client.renderer.BuildModeControlsHudRenderer.buildControlLines(
			com.example.component.CommandMode.BUILD,
			com.example.component.BuildingMode.BARRIER,
			com.example.component.MiningMode.DIRECT,
			false, false, true, false
		);
		Assertions.assertFalse(barrierHudLines.stream().anyMatch(s -> s.contains("[ / ]") || s.contains("±1")),
			"BUILD -> BARRIER HUD must not advertise unused [ / ] ±1 / ±5 height shortcuts");

		String orgSrc = Files.readString(Path.of("src/main/java/com/example/barrier/StorageOrganizeManager.java"));
		Assertions.assertTrue(orgSrc.contains("isPositionProtectedByOtherOwner(world, canonical, ownerUuid)"),
			"Organize must include chests inside the player's own Sovereign Barrier and only exclude other players' barriers");
		Assertions.assertTrue(orgSrc.contains("public static final int ORGANIZE_VERTICAL_RADIUS = 32;"),
			"Organize vertical radius must be 32m to support hovering/flying players");

		// Unreachable source skip in Organize planner keeps other chests organizing cleanly
		Identifier plankId = Identifier.of("minecraft", "oak_planks");
		List<VirtualSlot> srcWallSlots = emptySlots(1);
		srcWallSlots.set(0, new VirtualSlot(plankId, 16, 64));
		List<VirtualSlot> dstFreeSlots = emptySlots(1);
		VirtualContainer walledDrain = new VirtualContainer(new BlockPos(5, 64, 5), StorageAccessMode.TAKE_ONLY, Set.of(), true, srcWallSlots, false, 1.0D);
		VirtualContainer freeDest = new VirtualContainer(new BlockPos(8, 64, 5), StorageAccessMode.OPEN, Set.of(plankId), false, dstFreeSlots, false, 4.0D);
		Assertions.assertNotNull(StorageOrganizeManager.planVirtualTransfer(
			List.of(walledDrain, freeDest), Map.of(), new HashSet<>(), Set.of(), UUID.randomUUID(), 200L, null));
		Assertions.assertNull(StorageOrganizeManager.planVirtualTransfer(
			List.of(walledDrain, freeDest), Map.of(), new HashSet<>(), Set.of(walledDrain.pos), UUID.randomUUID(), 201L, null));

		// ActionBarHudRenderer top-left stacking and flight-overwrite suppression contracts
		com.example.client.renderer.ActionBarHudRenderer.resetFlightSuppressionForTesting();
		Assertions.assertEquals(8, com.example.client.renderer.ActionBarHudRenderer.computeStackTopY(0, 0));
		Assertions.assertEquals(96, com.example.client.renderer.ActionBarHudRenderer.computeStackTopY(91, 0));
		Assertions.assertEquals(43, com.example.client.renderer.ActionBarHudRenderer.computeStackTopY(0, 38));
		Assertions.assertEquals(131, com.example.client.renderer.ActionBarHudRenderer.computeStackTopY(91, 126));

		net.minecraft.text.Text alert = net.minecraft.text.Text.literal("§c✦ Cleared Sovereign Barrier boundary nodes.");
		net.minecraft.text.Text flight = net.minecraft.text.Text.literal("§b✦ Arcane Build Flight §8| §fFree Flight");
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.isFlightStatusMessage(flight));
		Assertions.assertFalse(com.example.client.renderer.ActionBarHudRenderer.isFlightStatusMessage(alert));
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.shouldAcceptOverlayMessageAt(alert, 1000L));
		Assertions.assertFalse(com.example.client.renderer.ActionBarHudRenderer.shouldAcceptOverlayMessageAt(flight, 2000L));
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.shouldAcceptOverlayMessageAt(flight, 5000L));

		// Safe Descent Engaged notice must display without blocking an immediate re-flight banner after landing
		net.minecraft.text.Text safeDescent = net.minecraft.text.Text.literal("§a✦ Safe Descent Engaged");
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.isFlightTransitionNotice(safeDescent));
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.shouldAcceptOverlayMessageAt(safeDescent, 6000L));
		Assertions.assertTrue(com.example.client.renderer.ActionBarHudRenderer.shouldAcceptOverlayMessageAt(flight, 6500L));

		// BuildFlightManager.FlightBannerState: show once on entering flight (waiting if menu open), never blink mid-air,
		// avoid false triggers when releasing Sneak at ground level, and reappear only after touching ground & flying again
		com.example.client.BuildFlightManager.FlightBannerState tracker = new com.example.client.BuildFlightManager.FlightBannerState();
		com.example.component.CommandMode buildMode = com.example.component.CommandMode.BUILD;
		com.example.component.CommandMode mineMode = com.example.component.CommandMode.MINE;
		com.example.component.CommandMode followMode = com.example.component.CommandMode.FOLLOW;
		// Clicking BUILD inside CommandScepterScreen defers banner until screen closes
		Assertions.assertFalse(tracker.updateAndShouldShow(true, buildMode, true, false, false, 64.0D, 0.0D, true));
		Assertions.assertTrue(tracker.updateAndShouldShow(true, buildMode, true, false, false, 64.0D, 0.0D, false));
		// Lifting off right afterward must not double-show
		Assertions.assertFalse(tracker.updateAndShouldShow(true, buildMode, false, false, true, 64.6D, 0.6D, false));
		for (int i = 0; i < 200; i++) {
			Assertions.assertFalse(tracker.updateAndShouldShow(true, buildMode, false, false, false, 70.0D, 6.0D, false));
		}
		// Briefly exiting to FOLLOW in mid-air without touching ground and re-entering BUILD does not re-spam
		Assertions.assertFalse(tracker.updateAndShouldShow(false, followMode, false, false, false, 70.0D, 6.0D, false));
		Assertions.assertFalse(tracker.updateAndShouldShow(true, buildMode, false, false, false, 69.5D, 5.5D, false));
		// Switching into a distinct flight mode (MINE) while airborne shows Quarry banner once
		Assertions.assertTrue(tracker.updateAndShouldShow(true, mineMode, false, false, false, 69.5D, 5.5D, false));
		Assertions.assertFalse(tracker.updateAndShouldShow(true, mineMode, false, false, false, 69.5D, 5.5D, false));
		// Touching down with Sneak onto ground arms takeoff, and merely releasing Sneak at ground height must NOT trigger
		Assertions.assertFalse(tracker.updateAndShouldShow(true, mineMode, true, true, false, 64.0D, 0.0D, false));
		Assertions.assertFalse(tracker.updateAndShouldShow(true, mineMode, false, false, false, 64.02D, 0.02D, false));
		// Flying upward again (Space / >=0.45m or >=0.9m clearance) re-shows once and then stays silent
		Assertions.assertTrue(tracker.updateAndShouldShow(true, mineMode, false, false, true, 64.5D, 0.5D, false));
		Assertions.assertFalse(tracker.updateAndShouldShow(true, mineMode, false, false, false, 66.0D, 2.0D, false));
		// Touching ground outside flight (FOLLOW) then switching back to BUILD re-shows once
		Assertions.assertFalse(tracker.updateAndShouldShow(false, followMode, true, false, false, 64.0D, 0.0D, false));
		Assertions.assertTrue(tracker.updateAndShouldShow(true, buildMode, true, false, false, 64.0D, 0.0D, false));

		String goalSrcCheck = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionOrganizeGoal.java"));
		Assertions.assertTrue(goalSrcCheck.contains("safeAddToBackpackOrDrop(") && goalSrcCheck.contains("markSourceUnreachable("),
			"MinionOrganizeGoal must never drop items on full backpacks and must break unreachable navigation loops");
		Assertions.assertTrue(goalSrcCheck.contains("steerThroughAirAndWalls(") && goalSrcCheck.contains("ensureClearOfSolidWall("),
			"MinionOrganizeGoal must levitate and phase through walls like build/mine mode and clear solid walls safely on stop");

		String minionEntitySrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		Assertions.assertTrue(minionEntitySrc.contains("this.matchesRole(MinionRole.BUILDER) && this.activelyOrganizing")
			&& minionEntitySrc.contains("this.activelyBuilding || this.exitingBuilding || this.activelyOrganizing"),
			"MinionEntity.isPhasingBlocks and levitation trails must include activelyOrganizing");
		Assertions.assertTrue(minionEntitySrc.contains("public boolean ensureClearOfSolidWall(ServerWorld serverWorld)"),
			"MinionEntity must expose immediate wall clearance helper on phasing exit");

		String directiveHelperSrc = Files.readString(Path.of("src/main/java/com/example/item/custom/ScepterCommandDirectiveHelper.java"));
		Assertions.assertTrue(directiveHelperSrc.contains("StorageOrganizeManager.getInstance().cancelForRetreat(")
			&& directiveHelperSrc.contains("if (isEmergencyCitadelCall)"),
			"Cmd/Ctrl + R Emergency Citadel Call must cancel active chest organization and clear wall-phasing safely");

		// Verify owner's own sealed Sovereign Barrier allows Organize while foreign owner's barrier still protects chests
		BarrierManager bm = BarrierManager.getInstance();
		UUID ownerA = UUID.randomUUID();
		UUID ownerB = UUID.randomUUID();
		bm.clearActiveZone(ownerA);
		bm.addNodeToActiveZone(ownerA, new BlockPos(0, 0, 0));
		bm.addNodeToActiveZone(ownerA, new BlockPos(20, 0, 0));
		bm.addNodeToActiveZone(ownerA, new BlockPos(20, 0, 20));
		bm.addNodeToActiveZone(ownerA, new BlockPos(0, 0, 20));
		BarrierZone sealed = bm.sealActiveZone(ownerA, 0, "Base", 50, 80);
		Assertions.assertNotNull(sealed);
		try {
			BlockPos insideBase = new BlockPos(10, 64, 10);
			Assertions.assertTrue(bm.isPositionProtected(null, insideBase, ownerA), "Block harvesting protection inside own barrier stays active");
			Assertions.assertFalse(bm.isPositionProtectedByOtherOwner(null, insideBase, ownerA), "Owner's own chests inside own barrier must be allowed for Organize");
			Assertions.assertTrue(bm.isPositionProtectedByOtherOwner(null, insideBase, ownerB), "Foreign player's chests inside barrier remain protected");
		} finally {
			bm.deleteZone(ownerA, sealed.getId());
		}

		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		Assertions.assertTrue(cmSrc.contains("StorageOrganizeManager.getInstance().cancelForConstructionStart("));
		Assertions.assertTrue(cmSrc.contains("public boolean hasActiveSessionForOwner("));
		Assertions.assertTrue(cmSrc.contains("public boolean hasNonStalledActiveSessionForOwner("));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionOrganizeGoal.java"));
		Assertions.assertTrue(goalSrc.contains("ConstructionManager.getInstance().hasNonStalledActiveSessionForOwner("));
		Assertions.assertFalse(goalSrc.contains("deployAutonomousChest"),
			"Organize must never deploy/craft new chests when destinations are full");

		String storageHelperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		Assertions.assertTrue(storageHelperSrc.contains("public static boolean isOrganizeOffloadableBackpackItem(ItemStack stack)"));
		Assertions.assertTrue(storageHelperSrc.contains("Items.SHIELD") && storageHelperSrc.contains("Items.ARROW"));
	}

	@Test
	@DisplayName("QueryOrganizeStatusPayload and completeSession unlock Organize immediately after build/mine finishes")
	void testPostCompletionOrganizeUnlockAndLiveQuery() throws Exception {
		QueryOrganizeStatusPayload queryPayload = new QueryOrganizeStatusPayload();
		RegistryByteBuf qBuf = new RegistryByteBuf(Unpooled.buffer(), DynamicRegistryManager.EMPTY);
		QueryOrganizeStatusPayload.PACKET_CODEC.encode(qBuf, queryPayload);
		Assertions.assertEquals(queryPayload, QueryOrganizeStatusPayload.PACKET_CODEC.decode(qBuf));

		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		int completeIdx = cmSrc.indexOf("public void completeSession(");
		Assertions.assertTrue(completeIdx > 0);
		String completeBody = cmSrc.substring(completeIdx, Math.min(cmSrc.length(), completeIdx + 650));
		Assertions.assertTrue(
			completeBody.contains("StorageOrganizeManager.syncBlockedStatusToOwner("),
			"completeSession must immediately sync unblocked Organize state to the session owner"
		);
		Assertions.assertTrue(
			cmSrc.contains("!session.isCompleted()"),
			"hasNonStalledActiveSessionForOwner must treat completed sessions as non-blocking immediately"
		);

		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		Assertions.assertTrue(netSrc.contains("QueryOrganizeStatusPayload.ID"),
			"ModNetworking must register and handle QueryOrganizeStatusPayload");

		String overviewSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/BarrierOverviewModalScreen.java"));
		Assertions.assertTrue(overviewSrc.contains("ModClientNetworking.sendQueryOrganizeStatus()"),
			"Opening or scanning BarrierOverviewModalScreen must request a fresh server Organize status sync");

		String helperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		int orgIdx = helperSrc.indexOf("public static boolean isOrganizeOffloadableBackpackItem(ItemStack stack)");
		Assertions.assertTrue(orgIdx > 0);
		String orgBody = helperSrc.substring(orgIdx, Math.min(helperSrc.length(), orgIdx + 360));
		Assertions.assertTrue(orgBody.contains("isProtectedBaseEquipment(stack)"),
			"isOrganizeOffloadableBackpackItem must reuse base equipment protection");
		Assertions.assertFalse(orgBody.contains("isMinedMaterial(stack)"),
			"isOrganizeOffloadableBackpackItem must offload food items like potatoes/bread into chests rather than skipping FOOD");
		int baseEquipIdx = helperSrc.indexOf("private static boolean isProtectedBaseEquipment(ItemStack stack)");
		int minedIdx = helperSrc.indexOf("public static boolean isMinedMaterial(ItemStack stack)");
		Assertions.assertTrue(baseEquipIdx > 0 && minedIdx > baseEquipIdx);
		String baseEquipBody = helperSrc.substring(baseEquipIdx, minedIdx);
		Assertions.assertFalse(baseEquipBody.contains("Items.TORCH") || baseEquipBody.contains("Items.LANTERN"),
			"isProtectedBaseEquipment must not block Organize from offloading torches and lanterns");
		String minedBody = helperSrc.substring(minedIdx, orgIdx);
		Assertions.assertTrue(
			minedBody.contains("Items.TORCH") && minedBody.contains("Items.SOUL_TORCH")
				&& minedBody.contains("Items.LANTERN") && minedBody.contains("Items.SOUL_LANTERN"),
			"isMinedMaterial must still preserve torches and lanterns during mining/build offloads"
		);
	}

	@Test
	@DisplayName("Multiplayer isolation: owner-only missing-resource sync, owner-scoped Drain/filters, and foreign barrier edit guards")
	void testMultiplayerStorageAndMissingSyncIsolation() throws Exception {
		String cmSrc = Files.readString(Path.of("src/main/java/com/example/construction/ConstructionManager.java"));
		Assertions.assertTrue(
			cmSrc.contains("Objects.equals(session.getOwnerUuid(), player.getUuid())"),
			"ConstructionManager.syncToPlayer must send missing-resource payloads only to the session owner"
		);

		String psmSrc = Files.readString(Path.of("src/main/java/com/example/barrier/ProtectedStorageManager.java"));
		Assertions.assertTrue(psmSrc.contains("public synchronized Set<Identifier> getAllowedItems(World world, BlockPos pos, UUID ownerUuid)"));
		Assertions.assertTrue(psmSrc.contains("public synchronized boolean hasItemFilterForOtherOwner(World world, BlockPos pos, UUID ownerUuid)"));
		Assertions.assertTrue(psmSrc.contains("public boolean canStoreItem(World world, BlockPos pos, Item item, UUID ownerUuid)"));
		Assertions.assertTrue(psmSrc.contains("public synchronized boolean isDrainEnabled(World world, BlockPos pos, UUID ownerUuid)"));
		Assertions.assertTrue(psmSrc.contains("!hasItemFilterForOtherOwner(world, pos, ownerUuid)"),
			"canStoreItem must refuse dumping into a container filtered exclusively by another owner");

		String orgSrc = Files.readString(Path.of("src/main/java/com/example/barrier/StorageOrganizeManager.java"));
		Assertions.assertTrue(orgSrc.contains("storageMgr.hasItemFilterForOtherOwner(world, canonical, ownerUuid)"),
			"StorageOrganizeManager must skip containers filtered by another player");
		Assertions.assertTrue(orgSrc.contains("storageMgr.getAllowedItems(world, canonical, ownerUuid)"));
		Assertions.assertTrue(orgSrc.contains("storageMgr.isDrainEnabled(world, canonical, ownerUuid)"));

		String goalSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/goal/MinionOrganizeGoal.java"));
		Assertions.assertTrue(goalSrc.contains("canStoreItemInStorage(world, destPos, destBe, this.carryingStack.getItem(), this.minion.getOwnerUuid())"),
			"MinionOrganizeGoal must pass the minion owner UUID when validating deposit destination");

		String helperSrc = Files.readString(Path.of("src/main/java/com/example/entity/ai/logistics/MinionInventoryStorageHelper.java"));
		Assertions.assertTrue(helperSrc.contains("public static boolean canStoreItemInStorage(ServerWorld world, BlockPos pos, BlockEntity be, Item item, UUID ownerUuid)"));
		Assertions.assertTrue(helperSrc.contains("tryDepositStackIntoPrioritizedStorages(ItemStack stack, ServerWorld world, List<BlockPos> storagePositions, UUID ownerUuid)"));
		Assertions.assertTrue(helperSrc.contains("isPositionProtectedByOtherOwner(world, pos, ownerUuid)"),
			"findNearbyChestWithSpace must skip containers inside another player's sealed Sovereign Barrier");

		String netSrc = Files.readString(Path.of("src/main/java/com/example/network/ModNetworking.java"));
		int barrierGuardCount = netSrc.split("isPositionProtectedByOtherOwner\\(world, pos, player\\.getUuid\\(\\)\\)", -1).length - 1;
		Assertions.assertTrue(barrierGuardCount >= 3,
			"ModNetworking must block foreign edits/content reads on storage locks, filters/matchContents, and drain inside another player's sealed barrier");
	}

	@Test
	@DisplayName("Shulker Boxes support Drain and Organize as both sources and destinations without nesting shulker items")
	void testShulkerBoxesEnabledForDrainAndOrganizeWithoutNesting() throws Exception {
		Identifier shulkerItem = Identifier.ofVanilla("red_shulker_box");
		Identifier cobble = Identifier.ofVanilla("cobblestone");

		// Drain Shulker source with both a regular item and a shulker item
		List<StorageOrganizeManager.VirtualSlot> srcSlots = List.of(
			new StorageOrganizeManager.VirtualSlot(cobble, 16, 64),
			new StorageOrganizeManager.VirtualSlot(shulkerItem, 1, 1)
		);
		StorageOrganizeManager.VirtualContainer shulkerSrc = new StorageOrganizeManager.VirtualContainer(
			new BlockPos(0, 64, 0),
			ProtectedStorageManager.StorageAccessMode.OPEN,
			Set.of(),
			true,
			srcSlots,
			false,
			1.0D,
			true
		);
		StorageOrganizeManager.VirtualContainer shulkerDest = new StorageOrganizeManager.VirtualContainer(
			new BlockPos(2, 64, 0),
			ProtectedStorageManager.StorageAccessMode.OPEN,
			Set.of(),
			false,
			List.of(new StorageOrganizeManager.VirtualSlot(null, 0, 64)),
			false,
			4.0D,
			true
		);
		StorageOrganizeManager.VirtualContainer chestDest = new StorageOrganizeManager.VirtualContainer(
			new BlockPos(5, 64, 0),
			ProtectedStorageManager.StorageAccessMode.OPEN,
			Set.of(),
			false,
			List.of(new StorageOrganizeManager.VirtualSlot(null, 0, 64)),
			false,
			25.0D,
			false
		);

		// Shulker destination accepts regular items, rejects shulker box items
		Assertions.assertEquals(16, StorageOrganizeManager.computeVirtualInsertableCount(
			shulkerDest, new StorageOrganizeManager.VirtualSlot(cobble, 16, 64), List.of()));
		Assertions.assertEquals(0, StorageOrganizeManager.computeVirtualInsertableCount(
			shulkerDest, new StorageOrganizeManager.VirtualSlot(shulkerItem, 1, 1), List.of()));
		// Chest destination accepts shulker box items normally
		Assertions.assertEquals(1, StorageOrganizeManager.computeVirtualInsertableCount(
			chestDest, new StorageOrganizeManager.VirtualSlot(shulkerItem, 1, 1), List.of()));

		// Regular item routes into closer Shulker Box destination
		StorageOrganizeManager.VirtualTransfer regularTransfer = StorageOrganizeManager.planVirtualTransfer(
			List.of(shulkerSrc, shulkerDest, chestDest),
			Map.of(),
			new HashSet<>(),
			UUID.randomUUID(),
			10L,
			null
		);
		Assertions.assertNotNull(regularTransfer);
		Assertions.assertEquals(shulkerDest.pos, regularTransfer.destPos());
		Assertions.assertEquals(cobble, regularTransfer.plannedSlot().itemId);

		// Shulker item skips Shulker Box destination and routes into Chest destination
		StorageOrganizeManager.VirtualContainer shulkerOnlySrc = new StorageOrganizeManager.VirtualContainer(
			new BlockPos(0, 64, 0),
			ProtectedStorageManager.StorageAccessMode.OPEN,
			Set.of(),
			true,
			List.of(new StorageOrganizeManager.VirtualSlot(shulkerItem, 1, 1)),
			false,
			1.0D,
			true
		);
		StorageOrganizeManager.VirtualTransfer shulkerTransfer = StorageOrganizeManager.planVirtualTransfer(
			List.of(shulkerOnlySrc, shulkerDest, chestDest),
			Map.of(),
			new HashSet<>(),
			UUID.randomUUID(),
			11L,
			null
		);
		Assertions.assertNotNull(shulkerTransfer);
		Assertions.assertEquals(chestDest.pos, shulkerTransfer.destPos());
		Assertions.assertEquals(shulkerItem, shulkerTransfer.plannedSlot().itemId);

		// Source contracts confirm Shulker exclusions are removed across Drain & Organize UI/managers
		String psmSrc = Files.readString(Path.of("src/main/java/com/example/barrier/ProtectedStorageManager.java"));
		Assertions.assertFalse(psmSrc.contains("be instanceof net.minecraft.block.entity.ShulkerBoxBlockEntity"));

		String trackerSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/ClientProtectedStorageTracker.java"));
		Assertions.assertFalse(trackerSrc.contains("ShulkerBoxBlockEntity"));

		String modalSrc = Files.readString(Path.of("src/client/java/com/example/client/gui/ChestItemFilterModalScreen.java"));
		Assertions.assertFalse(modalSrc.contains("Shulker Boxes cannot be drained."));

		String rendererSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BarrierHologramRenderer.java"));
		Assertions.assertFalse(rendererSrc.contains("hoveredIsShulker"));

		String orgSrc = Files.readString(Path.of("src/main/java/com/example/barrier/StorageOrganizeManager.java"));
		Assertions.assertFalse(orgSrc.contains("if (be instanceof ShulkerBoxBlockEntity) {\n\t\t\t\t\t\tcontinue;\n\t\t\t\t\t}"));
	}

	@Test
	@DisplayName("ChestItemFilterModalScreen groups items by World (Overworld, Nether, End, Modded) and MinionEntity auto-clears SELECTED on sit/guard")
	void testChestFilterWorldSectionsAndSelectedAutoClear() throws Exception {
		// Exercises Set.of(...) initialization + classification for all 4 world sections
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.OVERWORLD,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.ofVanilla("cobblestone"))
		);
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.NETHER,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.ofVanilla("netherrack"))
		);
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.NETHER,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.ofVanilla("crimson_planks"))
		);
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.END,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.ofVanilla("end_stone"))
		);
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.END,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.ofVanilla("red_shulker_box"))
		);
		Assertions.assertEquals(
			com.example.client.gui.MinionTargetFilterModalScreen.WorldSection.OTHER,
			com.example.client.gui.ChestItemFilterModalScreen.classifyWorldSection(Identifier.of("create", "andesite_alloy"))
		);

		List<com.example.client.gui.ChestItemFilterModalScreen.ItemEntry> sample = List.of(
			new com.example.client.gui.ChestItemFilterModalScreen.ItemEntry(Identifier.ofVanilla("cobblestone"), null, null, "Cobblestone", "cobblestone"),
			new com.example.client.gui.ChestItemFilterModalScreen.ItemEntry(Identifier.ofVanilla("netherrack"), null, null, "Netherrack", "netherrack"),
			new com.example.client.gui.ChestItemFilterModalScreen.ItemEntry(Identifier.ofVanilla("end_stone"), null, null, "End Stone", "end_stone"),
			new com.example.client.gui.ChestItemFilterModalScreen.ItemEntry(Identifier.of("create", "andesite_alloy"), null, null, "Andesite Alloy", "andesite alloy")
		);
		List<com.example.client.gui.ChestItemFilterModalScreen.DisplayRow> rows =
			com.example.client.gui.ChestItemFilterModalScreen.buildDisplayRows(
				sample,
				Set.of(Identifier.ofVanilla("end_stone")),
				true
			);
		// Selected header + item row, then Overworld header + row, Nether header + row, Modded header + row
		Assertions.assertEquals(8, rows.size());
		Assertions.assertTrue(rows.get(0).isHeader() && rows.get(0).headerLabel().contains("Selected"));
		Assertions.assertEquals(Identifier.ofVanilla("end_stone"), rows.get(1).items().get(0).id());
		Assertions.assertTrue(rows.get(2).isHeader() && rows.get(2).headerLabel().contains("Overworld"));
		Assertions.assertTrue(rows.get(4).isHeader() && rows.get(4).headerLabel().contains("Nether"));
		Assertions.assertTrue(rows.get(6).isHeader() && rows.get(6).headerLabel().contains("Modded"));

		String minionSrc = Files.readString(Path.of("src/main/java/com/example/entity/custom/MinionEntity.java"));
		int guardIdx = minionSrc.indexOf("public void setGuardAnchorPos(BlockPos guardAnchorPos)");
		Assertions.assertTrue(guardIdx > 0 && minionSrc.substring(guardIdx, guardIdx + 320).contains("this.dataTracker.set(SELECTED, false);"),
			"setGuardAnchorPos(non-null) must auto-clear SELECTED");
		int sitIdx = minionSrc.indexOf("public void setSitting(boolean sitting)");
		Assertions.assertTrue(sitIdx > 0 && minionSrc.substring(sitIdx, sitIdx + 420).contains("this.dataTracker.set(SELECTED, false);"),
			"setSitting(true) must auto-clear SELECTED");
	}

	@Test
	@DisplayName("Composters and non-storage blocks cannot keep or render Drain marks")
	void testCompostersRejectedFromDrainEligibilityAndRendering() throws Exception {
		String psmSrc = Files.readString(Path.of("src/main/java/com/example/barrier/ProtectedStorageManager.java"));
		int psmIdx = psmSrc.indexOf("public boolean isDrainEligible(World world, BlockPos pos)");
		Assertions.assertTrue(psmIdx > 0);
		String psmBody = psmSrc.substring(psmIdx, Math.min(psmSrc.length(), psmIdx + 700));
		Assertions.assertTrue(psmBody.contains("ComposterBlock") && psmBody.contains("isAllowedStorageBlockEntity"),
			"ProtectedStorageManager.isDrainEligible must reject ComposterBlock and non-storage blocks (auto-pruning legacy Drain marks)");

		String trackerSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/ClientProtectedStorageTracker.java"));
		int trackerIdx = trackerSrc.indexOf("public static synchronized boolean isDrainEligible(");
		Assertions.assertTrue(trackerIdx > 0);
		String trackerBody = trackerSrc.substring(trackerIdx, Math.min(trackerSrc.length(), trackerIdx + 650));
		Assertions.assertTrue(trackerBody.contains("ComposterBlock") && trackerBody.contains("isAllowedVanillaStorage"),
			"ClientProtectedStorageTracker.isDrainEligible must reject ComposterBlock and non-storage blocks");

		String rendererSrc = Files.readString(Path.of("src/client/java/com/example/client/renderer/BarrierHologramRenderer.java"));
		int loopIdx = rendererSrc.indexOf("for (BlockPos drainPos : ClientProtectedStorageTracker.getDrainPositions())");
		Assertions.assertTrue(loopIdx > 0);
		String loopHead = rendererSrc.substring(loopIdx, Math.min(rendererSrc.length(), loopIdx + 420));
		Assertions.assertTrue(loopHead.contains("if (!ClientProtectedStorageTracker.isDrainEnabled(client.world, drainPos)) {\n\t\t\t\tcontinue;\n\t\t\t}"),
			"BarrierHologramRenderer must gate both drainOpenContainers badge and drainIconRoots funnel behind isDrainEnabled");
	}
}
