package com.example.client.gui;

import com.example.blueprint.BlueprintRegistry;
import com.example.blueprint.StructureBlueprint;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientConstructionTracker;
import com.example.network.ManageConstructionSessionPayload.Action;
import com.example.network.SyncConstructionSessionDetailPayload;
import com.example.network.SyncConstructionSessionDetailPayload.MissingDetailEntry;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;

/**
 * Unblurred modal opened when right-clicking an active unfinished blueprint while no blueprint is armed
 * on the Command Scepter ({@code BUILD -> BLUEPRINT} Unselected). Allows checking live material availability,
 * continuing immediately, cancelling the session while preserving already-placed blocks, or backing out untouched.
 */
public class UnfinishedBlueprintModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 348;
	public static final int WINDOW_HEIGHT = 232;
	public static final int PAGE_SIZE = 4;
	private static final int ROW_HEIGHT = 25;

	private final ClientConstructionTracker.ActiveSessionClientData sessionData;
	private String blueprintName;
	private int completedCount = 0;
	private int totalCount = 0;
	private boolean awaitingResources = false;
	private int waitRemainingSeconds = 0;
	private boolean detailLoaded = false;
	private final List<MissingDetailEntry> entries = new ArrayList<>();
	private int page = 0;

	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget continueBtn;
	private ButtonWidget cancelBuildBtn;
	private ButtonWidget backBtn;
	private ButtonWidget headerCloseBtn;

	public UnfinishedBlueprintModalScreen(ClientConstructionTracker.ActiveSessionClientData sessionData) {
		super(Text.literal("Unfinished Blueprint"));
		this.sessionData = sessionData;
		this.blueprintName = resolveInitialBlueprintName(sessionData);
		seedFallbackMissingEntries();
	}

	private static String resolveInitialBlueprintName(ClientConstructionTracker.ActiveSessionClientData data) {
		if (data == null) return "Blueprint";
		ClientConstructionTracker.MissingSessionData missing = ClientConstructionTracker.getMissingData(data.sessionId());
		if (missing != null && missing.blueprintName() != null && !missing.blueprintName().isBlank()) {
			return missing.blueprintName();
		}
		if (data.blueprintId() != null) {
			StructureBlueprint bp = BlueprintRegistry.get(data.blueprintId()).orElse(null);
			if (bp != null && bp.getName() != null && !bp.getName().isBlank()) {
				return bp.getName();
			}
			return data.blueprintId();
		}
		return "Blueprint";
	}

	private void seedFallbackMissingEntries() {
		this.entries.clear();
		if (this.sessionData == null) return;
		ClientConstructionTracker.MissingSessionData missing = ClientConstructionTracker.getMissingData(this.sessionData.sessionId());
		if (missing != null && missing.entriesByItemId() != null) {
			for (ClientConstructionTracker.MissingEntryClientData e : missing.entriesByItemId().values()) {
				if (e != null && e.itemId() != null && e.missingCount() > 0) {
					this.entries.add(new MissingDetailEntry(e.itemId(), e.missingCount(), 0));
				}
			}
		}
	}

	public void onDetailSynced(SyncConstructionSessionDetailPayload payload) {
		if (payload == null || this.sessionData == null || !this.sessionData.sessionId().equals(payload.sessionId())) {
			return;
		}
		this.blueprintName = payload.blueprintName();
		this.completedCount = payload.completedCount();
		this.totalCount = payload.totalCount();
		this.awaitingResources = payload.awaitingResources();
		this.waitRemainingSeconds = payload.waitRemainingSeconds();
		this.detailLoaded = true;
		this.entries.clear();
		this.entries.addAll(payload.missingItems());
		this.page = 0;
		updatePaginationButtons();
	}

	@Override
	protected void init() {
		super.init();
		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		this.headerCloseBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> this.close())
				.dimensions(startX + WINDOW_WIDTH - 28, startY + 4, 18, 16)
				.tooltip(Tooltip.of(Text.literal("Close without changing anything (Esc)")))
				.build();
		this.addDrawableChild(this.headerCloseBtn);

		int pageRowY = startY + 179;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				updatePaginationButtons();
			}
		})
				.dimensions(startX + 12, pageRowY, 20, 16)
				.build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			int totalPages = Math.max(1, (this.entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
			if (this.page + 1 < totalPages) {
				this.page++;
				updatePaginationButtons();
			}
		})
				.dimensions(startX + 92, pageRowY, 20, 16)
				.build();
		this.addDrawableChild(this.nextPageBtn);

		int footerY = startY + 202;
		this.continueBtn = ButtonWidget.builder(Text.literal("§a▶ Continue"), b -> handleContinue())
				.dimensions(startX + 12, footerY, 102, 20)
				.tooltip(Tooltip.of(Text.literal(
						"§a▶ Continue Building\n§7Wakes Builders/Auto minions to check chests now\n§7and keep building this blueprint.")))
				.build();
		this.addDrawableChild(this.continueBtn);

		this.cancelBuildBtn = ButtonWidget.builder(Text.literal("§c✕ Cancel Build"), b -> handleCancelBuild())
				.dimensions(startX + 122, footerY, 118, 20)
				.tooltip(Tooltip.of(Text.literal(
						"§c✕ Cancel Blueprint Session\n§7Removes the hologram & stops Builders.\n§aAll already-placed blocks stay in the world.")))
				.build();
		this.addDrawableChild(this.cancelBuildBtn);

		this.backBtn = ButtonWidget.builder(Text.literal("Back (Esc)"), b -> this.close())
				.dimensions(startX + 248, footerY, 88, 20)
				.tooltip(Tooltip.of(Text.literal("Leave everything untouched")))
				.build();
		this.addDrawableChild(this.backBtn);

		updatePaginationButtons();
		if (this.sessionData != null) {
			ModClientNetworking.sendManageConstructionSession(this.sessionData.sessionId(), Action.QUERY_STATUS);
		}
	}

	private void updatePaginationButtons() {
		int totalPages = Math.max(1, (this.entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.page >= totalPages) {
			this.page = totalPages - 1;
		}
		boolean showPaging = this.entries.size() > PAGE_SIZE;
		if (this.prevPageBtn != null) {
			this.prevPageBtn.visible = showPaging;
			this.prevPageBtn.active = showPaging && this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.visible = showPaging;
			this.nextPageBtn.active = showPaging && (this.page + 1) < totalPages;
		}
	}

	private void handleContinue() {
		if (this.sessionData != null) {
			ModClientNetworking.sendManageConstructionSession(this.sessionData.sessionId(), Action.CONTINUE);
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.playSound(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 0.85F, 1.2F);
		}
		this.close();
	}

	private void handleCancelBuild() {
		if (this.sessionData != null) {
			ModClientNetworking.sendManageConstructionSession(this.sessionData.sessionId(), Action.CANCEL);
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.playSound(SoundEvents.BLOCK_ANVIL_DESTROY, 0.7F, 0.95F);
		}
		this.close();
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0x99000000);
		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		// Outer frame
		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xF2101216);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFFFAA00);

		// Header bar
		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 23, 0x40FFA500);
		context.drawBorder(startX + 1, startY + 1, WINDOW_WIDTH - 2, 22, 0x80FFA500);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§6✦ Unfinished Blueprint ✦"), startX + 12, startY + 8, 0xFFD700);

		// Info & Progress card
		int cardX = startX + 12;
		int cardY = startY + 28;
		int cardW = WINDOW_WIDTH - 24;
		context.fill(cardX, cardY, cardX + cardW, cardY + 42, 0x99161A22);
		context.drawBorder(cardX, cardY, cardW, 42, 0x60444B57);

		String clippedTitle = this.textRenderer.trimToWidth(this.blueprintName, cardW - 16);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§f" + clippedTitle), cardX + 8, cardY + 5, 0xFFFFFF);

		String statusLine;
		if (!this.detailLoaded) {
			statusLine = "§7Checking live progress & nearby chests...";
		} else {
			int pct = this.totalCount > 0 ? Math.min(100, (this.completedCount * 100) / this.totalCount) : 0;
			String stateTag;
			if (this.awaitingResources) {
				stateTag = "§7💤 Roaming (Awaiting blocks)";
			} else if (this.waitRemainingSeconds > 0) {
				stateTag = "§e⏳ Waiting (" + this.waitRemainingSeconds + "s)";
			} else {
				stateTag = "§a▶ Active";
			}
			statusLine = "§7" + this.completedCount + "/" + this.totalCount + " (" + pct + "%)  §8•  " + stateTag;
			if (hasLowerLayerBlockingHint()) {
				statusLine += "  §e(Waiting on missing item)";
			}
		}
		String clippedStatus = this.textRenderer.trimToWidth(statusLine, cardW - 16);
		context.drawTextWithShadow(this.textRenderer, Text.literal(clippedStatus), cardX + 8, cardY + 17, 0xCCCCCC);

		// Progress bar
		int barX = cardX + 8;
		int barY = cardY + 31;
		int barW = cardW - 16;
		context.fill(barX, barY, barX + barW, barY + 5, 0xFF222733);
		if (this.totalCount > 0 && this.completedCount > 0) {
			int fillW = Math.max(2, Math.min(barW, (barW * this.completedCount) / this.totalCount));
			context.fill(barX, barY, barX + fillW, barY + 5, this.awaitingResources ? 0xFFFFAA00 : 0xFF44DD77);
		}

		// Remaining / Missing items list
		int listX = startX + 12;
		int listY = startY + 75;
		int listW = WINDOW_WIDTH - 24;
		int listH = PAGE_SIZE * ROW_HEIGHT;
		context.fill(listX, listY, listX + listW, listY + listH, 0x880B0D11);
		context.drawBorder(listX, listY, listW, listH, 0x60444B57);

		if (this.entries.isEmpty()) {
			String msg = this.detailLoaded
				? "§a✔ All required materials are ready — click Continue!"
				: "§7Loading remaining blocks...";
			net.minecraft.text.OrderedText clippedMsg = net.minecraft.util.Language.getInstance().reorder(
					this.textRenderer.trimToWidth(Text.literal(msg), listW - 16));
			context.drawCenteredTextWithShadow(this.textRenderer, clippedMsg, startX + WINDOW_WIDTH / 2, listY + listH / 2 - 4, 0xCCCCCC);
		} else {
			int startIdx = this.page * PAGE_SIZE;
			for (int slot = 0; slot < PAGE_SIZE; slot++) {
				int idx = startIdx + slot;
				if (idx >= this.entries.size()) break;
				MissingDetailEntry entry = this.entries.get(idx);
				int rowY = listY + slot * ROW_HEIGHT;
				boolean ready = (entry.availableCount() + entry.craftableCount()) >= entry.missingCount();
				context.fill(listX + 1, rowY + 1, listX + listW - 1, rowY + ROW_HEIGHT - 1, ready ? 0x2812291A : 0x282B1416);

				Item item = Registries.ITEM.getOrEmpty(entry.itemId()).orElse(Items.AIR);
				if (item != Items.AIR) {
					context.drawItem(new ItemStack(item), listX + 6, rowY + 4);
				}
				String availText;
				if (entry.availableCount() >= entry.missingCount()) {
					availText = "§a✔ " + entry.availableCount() + " nearby";
				} else if (entry.craftableCount() > 0) {
					availText = (entry.availableCount() > 0 ? "§e" + entry.availableCount() + " + " : "") + "§e⚙ " + entry.craftableCount() + " craft";
				} else if (entry.availableCount() > 0) {
					availText = "§e" + entry.availableCount() + " nearby";
				} else if (!entry.missingHint().isEmpty()) {
					availText = "§7need " + entry.missingHint();
				} else {
					availText = "§70 nearby";
				}
				String rightText = "§c×" + entry.missingCount() + " needed  " + availText;
				int rightW = this.textRenderer.getWidth(Text.literal(rightText));
				int maxNameW = Math.max(40, listW - rightW - 36);
				String itemName = (item != Items.AIR) ? item.getName().getString() : entry.itemId().getPath();
				String clippedName = this.textRenderer.trimToWidth(itemName, maxNameW);
				context.drawTextWithShadow(this.textRenderer, Text.literal("§f" + clippedName), listX + 26, rowY + 8, 0xFFFFFF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(rightText), listX + listW - rightW - 8, rowY + 8, 0xCCCCCC);
			}
		}

		if (this.entries.size() > PAGE_SIZE) {
			int totalPages = Math.max(1, (this.entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
			context.drawCenteredTextWithShadow(
					this.textRenderer,
					Text.literal("§7" + (this.page + 1) + "/" + totalPages),
					startX + 62,
					startY + 183,
					0xCCCCCC);
		} else if (this.detailLoaded && !this.entries.isEmpty()) {
			context.drawTextWithShadow(
					this.textRenderer,
					Text.literal("§8Remaining block types: §7" + this.entries.size()),
					startX + 14,
					startY + 183,
					0x999999);
		}

		super.render(context, mouseX, mouseY, delta);
		int startIdx = this.page * PAGE_SIZE;
		for (int slot = 0; slot < PAGE_SIZE; slot++) {
			int idx = startIdx + slot;
			if (idx >= this.entries.size()) break;
			MissingDetailEntry entry = this.entries.get(idx);
			int rowY = listY + slot * ROW_HEIGHT;
			if (mouseX >= listX && mouseX <= listX + listW && mouseY >= rowY && mouseY <= rowY + ROW_HEIGHT) {
				boolean ready = (entry.availableCount() + entry.craftableCount()) >= entry.missingCount();
				java.util.List<Text> tips = new java.util.ArrayList<>();
				tips.add(Text.literal("§7Direct nearby: §f" + entry.availableCount() + " §8/ §c" + entry.missingCount()));
				if (entry.craftableCount() > 0) {
					tips.add(Text.literal("§e⚙ Craftable from nearby materials: §f+" + entry.craftableCount()));
				}
				if (!ready && !entry.missingHint().isEmpty()) {
					tips.add(Text.literal("§cMissing to craft: §f" + entry.missingHint()));
				}
				if (ready && hasLowerLayerBlockingHint()) {
					tips.add(Text.literal("§eWaiting on missing lower-layer blocks before placing"));
				}
				context.drawTooltip(this.textRenderer, tips, mouseX, mouseY);
				break;
			}
		}
	}

	private boolean hasLowerLayerBlockingHint() {
		if (!this.detailLoaded || this.entries.isEmpty()) return false;
		boolean anyShort = false;
		boolean anyReady = false;
		for (MissingDetailEntry entry : this.entries) {
			if ((entry.availableCount() + entry.craftableCount()) < entry.missingCount()) anyShort = true;
			else anyReady = true;
			if (anyShort && anyReady) return true;
		}
		return false;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int totalPages = Math.max(1, (this.entries.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (verticalAmount < 0 && this.page + 1 < totalPages) {
			this.page++;
			updatePaginationButtons();
			return true;
		}
		if (verticalAmount > 0 && this.page > 0) {
			this.page--;
			updatePaginationButtons();
			return true;
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
