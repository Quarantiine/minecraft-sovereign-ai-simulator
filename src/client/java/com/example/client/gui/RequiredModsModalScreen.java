package com.example.client.gui;

import com.example.marketplace.BlueprintJsonCodec;
import com.example.marketplace.MarketplaceModCompat;
import com.example.marketplace.MarketplaceModels;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Modal screen listing all mods/blocks required to import a modded SBM blueprint,
 * showing live client compatibility status ({@code Installed}, {@code Missing}, or {@code Update Needed})
 * and safe Modrinth / CurseForge download links via {@link ConfirmLinkScreen}.
 */
public class RequiredModsModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 348;
	public static final int WINDOW_HEIGHT = 242;
	private static final int PAGE_SIZE = 5;

	private enum CompatStatus {
		INSTALLED,
		OUTDATED,
		MISSING,
		MINECRAFT_VERSION_MISMATCH
	}

	private record ModRequirementRow(
		MarketplaceModels.RequiredMod mod,
		CompatStatus status,
		int missingBlockCount,
		boolean nonDownloadableScript,
		String detailNote
	) {}

	private final Screen parentScreen;
	private final MarketplaceModels.BlueprintSummary summary;
	private final BlueprintJsonCodec.DecodedBlueprintResult decodeResult;
	private final List<ModRequirementRow> rows;

	private int page = 0;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;

	public RequiredModsModalScreen(
		Screen parentScreen,
		MarketplaceModels.BlueprintSummary summary,
		BlueprintJsonCodec.DecodedBlueprintResult decodeResult
	) {
		super(Text.literal("Required Mods"));
		this.parentScreen = parentScreen;
		this.summary = summary;
		this.decodeResult = decodeResult;
		this.rows = buildRows(summary, decodeResult);
	}

	private static List<ModRequirementRow> buildRows(
		MarketplaceModels.BlueprintSummary summary,
		BlueprintJsonCodec.DecodedBlueprintResult decodeResult
	) {
		Map<String, MarketplaceModels.RequiredMod> merged = new LinkedHashMap<>();
		if (summary != null && summary.requiredMods() != null) {
			for (MarketplaceModels.RequiredMod rm : summary.requiredMods()) {
				if (rm != null && !MarketplaceModCompat.isOwnOrVanillaNamespace(rm.modId())) {
					merged.putIfAbsent(rm.modId(), rm);
				}
			}
		}
		if (decodeResult != null && decodeResult.missingNamespaces() != null) {
			for (String ns : decodeResult.missingNamespaces()) {
				if (!MarketplaceModCompat.isOwnOrVanillaNamespace(ns)) {
					merged.putIfAbsent(ns, new MarketplaceModels.RequiredMod(
						ns,
						MarketplaceModCompat.resolveInstalledModDisplayName(ns),
						""
					));
				}
			}
		}

		Map<String, Integer> missingCounts = decodeResult != null ? decodeResult.missingNamespaceCounts() : Map.of();
		List<ModRequirementRow> out = new ArrayList<>();
		for (MarketplaceModels.RequiredMod rm : merged.values()) {
			boolean loaded = MarketplaceModCompat.isModLoaded(rm.modId());
			int missingBlocks = missingCounts.getOrDefault(rm.modId(), 0);
			boolean scriptOnly = MarketplaceModCompat.isKnownNonDownloadableNamespace(rm.modId());
			CompatStatus status;
			if (!loaded) {
				status = CompatStatus.MISSING;
			} else if (missingBlocks > 0) {
				status = CompatStatus.OUTDATED;
			} else {
				status = CompatStatus.INSTALLED;
			}
			String note = switch (status) {
				case INSTALLED -> "§a✔ Installed";
				case OUTDATED -> "§e⚠ Update Needed (" + missingBlocks + " missing block" + (missingBlocks == 1 ? "" : "s") + ")";
				case MISSING -> missingBlocks > 0
					? "§c✕ Missing (" + missingBlocks + " block" + (missingBlocks == 1 ? "" : "s") + ")"
					: "§c✕ Not installed";
				case MINECRAFT_VERSION_MISMATCH -> "§e⚠ Newer Minecraft block(s)";
			};
			out.add(new ModRequirementRow(rm, status, missingBlocks, scriptOnly, note));
		}

		// Edge case: blueprint uses blocks from a newer Minecraft version (e.g. 1.21.4) with no external mod namespace
		if (out.isEmpty() && decodeResult != null && decodeResult.hasMissingBlocks()) {
			String mcVer = summary != null && !summary.mcVersion().isBlank() ? summary.mcVersion() : "newer";
			String sample = decodeResult.missingBlockIds().isEmpty()
				? (decodeResult.missingBlockCount() + " missing vanilla block(s)")
				: String.join(", ", decodeResult.missingBlockIds().subList(0, Math.min(2, decodeResult.missingBlockIds().size())));
			out.add(new ModRequirementRow(
				new MarketplaceModels.RequiredMod("minecraft", "Minecraft " + mcVer, ""),
				CompatStatus.MINECRAFT_VERSION_MISMATCH,
				decodeResult.missingBlockCount(),
				true,
				"§e⚠ Missing: " + sample
			));
		}

		// Sort missing/outdated rows before already-installed rows
		out.sort((a, b) -> Integer.compare(statusPriority(a.status()), statusPriority(b.status())));
		return List.copyOf(out);
	}

	private static int statusPriority(CompatStatus s) {
		return switch (s) {
			case MISSING -> 0;
			case OUTDATED -> 1;
			case MINECRAFT_VERSION_MISMATCH -> 2;
			case INSTALLED -> 3;
		};
	}

	@Override
	protected void init() {
		super.init();
		rebuildWidgets();
	}

	private void rebuildWidgets() {
		this.clearChildren();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		int totalPages = Math.max(1, (this.rows.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		if (this.page >= totalPages) {
			this.page = totalPages - 1;
		}
		if (this.page < 0) {
			this.page = 0;
		}

		int start = this.page * PAGE_SIZE;
		for (int i = 0; i < PAGE_SIZE && (start + i) < this.rows.size(); i++) {
			ModRequirementRow row = this.rows.get(start + i);
			int rowY = winY + 62 + i * 28;
			if (row.status() != CompatStatus.INSTALLED && !row.nonDownloadableScript()) {
				String modrinthUrl = MarketplaceModCompat.buildModrinthUrl(row.mod());
				String cfUrl = MarketplaceModCompat.buildCurseForgeUrl(row.mod());

				ButtonWidget mrBtn = ButtonWidget.builder(Text.literal("§a↗ Modrinth"), b -> {
					ConfirmLinkScreen.open(this, modrinthUrl, true);
				})
				.dimensions(winX + WINDOW_WIDTH - 122, rowY + 4, 66, 16)
				.tooltip(Tooltip.of(Text.literal("§7Search/open §f" + row.mod().displayName() + " §7on Modrinth\n§8" + modrinthUrl)))
				.build();
				this.addDrawableChild(mrBtn);

				ButtonWidget cfBtn = ButtonWidget.builder(Text.literal("§6↗ CF"), b -> {
					ConfirmLinkScreen.open(this, cfUrl, true);
				})
				.dimensions(winX + WINDOW_WIDTH - 52, rowY + 4, 40, 16)
				.tooltip(Tooltip.of(Text.literal("§7Search/open §f" + row.mod().displayName() + " §7on CurseForge\n§8" + cfUrl)))
				.build();
				this.addDrawableChild(cfBtn);
			}
		}

		int botY = winY + WINDOW_HEIGHT - 26;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				rebuildWidgets();
			}
		}).dimensions(winX + 12, botY, 22, 18).build();
		this.prevPageBtn.active = this.page > 0;
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			if (this.page + 1 < totalPages) {
				this.page++;
				rebuildWidgets();
			}
		}).dimensions(winX + 104, botY, 22, 18).build();
		this.nextPageBtn.active = (this.page + 1) < totalPages;
		this.addDrawableChild(this.nextPageBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Close"), b -> closeScreen())
			.dimensions(winX + WINDOW_WIDTH - 76, botY, 64, 18)
			.build());
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentScreen);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF5111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 24, 0xDD1B2A3A);

		context.drawTextWithShadow(this.textRenderer, Text.literal("§d⚙ REQUIRED MODS & COMPATIBILITY"), winX + 10, winY + 8, 0xFFFFFF);
		Text escText = Text.literal("§7[Esc]");
		context.drawTextWithShadow(this.textRenderer, escText, winX + WINDOW_WIDTH - this.textRenderer.getWidth(escText) - 10, winY + 8, 0xAAAAAA);

		// Summary Banner
		int banX = winX + 12;
		int banY = winY + 28;
		int banW = WINDOW_WIDTH - 24;
		int banH = 28;
		int missingCount = 0;
		for (ModRequirementRow r : this.rows) {
			if (r.status() != CompatStatus.INSTALLED) {
				missingCount++;
			}
		}
		boolean allReady = missingCount == 0 && (this.decodeResult == null || !this.decodeResult.hasMissingBlocks());
		context.fill(banX, banY, banX + banW, banY + banH, allReady ? 0x33163022 : 0x33381E1E);
		context.drawBorder(banX, banY, banW, banH, allReady ? 0xFF2ECC71 : 0xFFE74C3C);

		String titleLine = "§7Blueprint: §f" + (this.summary != null ? this.summary.title() : "Selected Blueprint");
		if (this.textRenderer.getWidth(titleLine) > banW - 12) {
			titleLine = this.textRenderer.trimToWidth(titleLine, Math.max(16, banW - 18)) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(titleLine), banX + 6, banY + 4, 0xFFFFFF);

		String statusLine = allReady
			? "§a✔ All required mods & blocks are installed — ready to import!"
			: "§c🔒 Install missing mod(s) & relaunch Minecraft to unlock import.";
		if (this.textRenderer.getWidth(statusLine) > banW - 12) {
			statusLine = this.textRenderer.trimToWidth(statusLine, Math.max(16, banW - 18)) + "…";
		}
		context.drawTextWithShadow(this.textRenderer, Text.literal(statusLine), banX + 6, banY + 16, 0xDDDDDD);

		// Mod rows
		if (this.rows.isEmpty()) {
			int emptyX = winX + 12;
			int emptyY = winY + 62;
			int emptyW = WINDOW_WIDTH - 24;
			int emptyH = 140;
			context.fill(emptyX, emptyY, emptyX + emptyW, emptyY + emptyH, 0x550D141F);
			context.drawBorder(emptyX, emptyY, emptyW, emptyH, 0xFF1E2D3E);
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§a✔ Pure Vanilla — No external mods required"),
				emptyX + emptyW / 2,
				emptyY + emptyH / 2 - 4,
				0x55FF55
			);
		} else {
			int start = this.page * PAGE_SIZE;
			for (int i = 0; i < PAGE_SIZE && (start + i) < this.rows.size(); i++) {
				ModRequirementRow row = this.rows.get(start + i);
				int rowX = winX + 12;
				int rowY = winY + 62 + i * 28;
				int rowW = WINDOW_WIDTH - 24;
				int rowH = 24;

				int borderCol = switch (row.status()) {
					case INSTALLED -> 0xFF265C3B;
					case OUTDATED, MINECRAFT_VERSION_MISMATCH -> 0xFF8A6D1B;
					case MISSING -> 0xFF7A2A2A;
				};
				context.fill(rowX, rowY, rowX + rowW, rowY + rowH, 0x66121C28);
				context.drawBorder(rowX, rowY, rowW, rowH, borderCol);

				boolean hasButtons = row.status() != CompatStatus.INSTALLED && !row.nonDownloadableScript();
				int rightReserve = hasButtons ? 118 : (row.nonDownloadableScript() ? 104 : 10);
				int maxLeftW = Math.max(60, rowW - rightReserve - 12);

				String nameStr = "§f" + row.mod().displayName() + " §8(" + row.mod().modId() + ")";
				if (this.textRenderer.getWidth(nameStr) > maxLeftW) {
					nameStr = this.textRenderer.trimToWidth(nameStr, Math.max(16, maxLeftW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(nameStr), rowX + 6, rowY + 3, 0xFFFFFF);

				String detailStr = row.detailNote();
				if (this.textRenderer.getWidth(detailStr) > maxLeftW) {
					detailStr = this.textRenderer.trimToWidth(detailStr, Math.max(16, maxLeftW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(detailStr), rowX + 6, rowY + 13, 0xCCCCCC);

				if (row.status() != CompatStatus.INSTALLED && row.nonDownloadableScript()) {
					String scriptBadge = "§8Custom modpack script";
					context.drawTextWithShadow(
						this.textRenderer,
						Text.literal(scriptBadge),
						rowX + rowW - this.textRenderer.getWidth(scriptBadge) - 6,
						rowY + 8,
						0x888888
					);
				}
			}
		}

		int totalPages = Math.max(1, (this.rows.size() + PAGE_SIZE - 1) / PAGE_SIZE);
		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§7Page " + (this.page + 1) + "/" + totalPages),
			winX + 69,
			winY + WINDOW_HEIGHT - 21,
			0xAAAAAA
		);

		super.render(context, mouseX, mouseY, delta);
	}
}
