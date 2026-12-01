package com.example.client.gui;

import com.example.client.marketplace.MarketplaceApiClient;
import com.example.client.marketplace.MarketplaceAuthManager;
import com.example.marketplace.MarketplaceConfig;
import com.example.marketplace.MarketplaceModels;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ConfirmLinkScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Full-message viewer for an SBM Notification.
 * Displays complete metadata (type, sender badge, timestamp), scrollable wrapped message body,
 * and a safe clickable link action supporting both external {@code https://} URLs (via Minecraft's
 * {@link ConfirmLinkScreen}) and in-game SBM deep links ({@code sbm://blueprint/<id>} and {@code sbm://creator/<uuid>}).
 */
public class NotificationDetailScreen extends Screen {

	private static final int WINDOW_WIDTH = 368;
	private static final int WINDOW_HEIGHT = 236;
	private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("MMM d, yyyy • h:mm a", Locale.US)
			.withZone(ZoneId.systemDefault());

	private final MarketplaceScreen parentMarketplace;
	private final ItemStack scepterStack;
	private final MarketplaceModels.NotificationItem notification;

	private ButtonWidget openLinkBtn;
	private ButtonWidget copyProfileIdBtn;
	private ButtonWidget deleteBtn;
	private int bodyScrollOffset = 0;
	private int maxBodyScroll = 0;
	private boolean resolvingLink = false;
	private boolean deleting = false;
	private long copiedProfileIdUntilMs = 0L;
	private String linkStatus = "";

	public NotificationDetailScreen(
			MarketplaceScreen parentMarketplace,
			ItemStack scepterStack,
			MarketplaceModels.NotificationItem notification) {
		super(Text.literal(notification != null ? notification.title() : "Notification"));
		this.parentMarketplace = parentMarketplace;
		this.scepterStack = scepterStack;
		this.notification = notification;
	}

	@Override
	protected void init() {
		super.init();
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7◀ Back"), b -> closeScreen())
				.dimensions(winX + 10, winY + 5, 56, 17).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7✕"), b -> closeScreen())
				.dimensions(winX + WINDOW_WIDTH - 24, winY + 5, 18, 17)
				.tooltip(Tooltip.of(Text.literal("Close (Esc)")))
				.build());

		this.deleteBtn = null;
		if (this.notification != null && this.notification.canDelete() && !MarketplaceConfig.isPlaceholderUrl()) {
			this.deleteBtn = ButtonWidget.builder(Text.literal("§c🗑 Delete"), b -> handleDeleteNotification())
					.dimensions(winX + WINDOW_WIDTH - 86, winY + 5, 58, 17)
					.tooltip(Tooltip.of(Text.literal("§cDelete this personal message\n§8Announcements & moderation notices cannot be deleted.")))
					.build();
			this.deleteBtn.active = !this.deleting;
			this.addDrawableChild(this.deleteBtn);
		}

		this.openLinkBtn = null;
		this.copyProfileIdBtn = null;
		if (this.notification != null && this.notification.hasLink()) {
			String ownId = resolveViewerProfileId();
			if (isAppealNotification() && !ownId.isBlank()) {
				int cardX = winX + 12;
				int cardW = WINDOW_WIDTH - 24;
				boolean showingCopied = System.currentTimeMillis() <= this.copiedProfileIdUntilMs;
				this.copyProfileIdBtn = ButtonWidget.builder(
								Text.literal(showingCopied ? "§a✔ Copied Profile ID!" : "§e📋 Copy Profile ID"),
								b -> {
									if (this.client != null) {
										this.client.keyboard.setClipboard(ownId);
										this.copiedProfileIdUntilMs = System.currentTimeMillis() + 2200L;
										b.setMessage(Text.literal("§a✔ Copied Profile ID!"));
									}
								})
						.dimensions(cardX + 8, winY + WINDOW_HEIGHT - 33, 160, 20)
						.tooltip(Tooltip.of(Text.literal("§7Copy your Profile ID:\n§f" + ownId)))
						.build();
				this.addDrawableChild(this.copyProfileIdBtn);

				this.openLinkBtn = ButtonWidget.builder(Text.literal("§b🔗 Open Appeal"), b -> handleOpenLink())
						.dimensions(cardX + cardW - 168, winY + WINDOW_HEIGHT - 33, 160, 20)
						.tooltip(Tooltip.of(Text.literal(resolveLinkTooltip())))
						.build();
				this.openLinkBtn.active = !this.resolvingLink;
				this.addDrawableChild(this.openLinkBtn);
			} else {
				String btnLabel = resolveLinkButtonText();
				this.openLinkBtn = ButtonWidget.builder(Text.literal(btnLabel), b -> handleOpenLink())
						.dimensions(winX + WINDOW_WIDTH - 134, winY + WINDOW_HEIGHT - 34, 120, 20)
						.tooltip(Tooltip.of(Text.literal(resolveLinkTooltip())))
						.build();
				this.openLinkBtn.active = !this.resolvingLink;
				this.addDrawableChild(this.openLinkBtn);
			}
		}
	}

	public static boolean isAppealNotificationUrl(String url) {
		if (url == null || url.isBlank()) {
			return false;
		}
		String upper = url.toUpperCase(Locale.ROOT);
		return upper.startsWith("HTTPS://")
				&& upper.contains("/FEEDBACK")
				&& upper.contains("TYPE=APPEAL");
	}

	private boolean isAppealNotification() {
		if (this.notification == null || !this.notification.hasLink()) {
			return false;
		}
		if (isAppealNotificationUrl(this.notification.linkUrl())) {
			return true;
		}
		String lbl = this.notification.linkLabel();
		return lbl != null && lbl.toLowerCase(Locale.ROOT).contains("appeal");
	}

	private String resolveViewerProfileId() {
		UUID viewer = MarketplaceAuthManager.getInstance().getCurrentSessionUuidOrNull();
		return viewer != null ? viewer.toString().toLowerCase(Locale.ROOT) : "";
	}

	private String resolveLinkButtonText() {
		if (this.resolvingLink) {
			return "§7⏳ Opening...";
		}
		if (this.notification.isBlueprintDeepLink()) {
			return "§a🔗 View Blueprint";
		}
		if (this.notification.isCreatorDeepLink()) {
			return "§b🔗 View Profile";
		}
		return "§b🔗 Open Link";
	}

	private String resolveLinkTooltip() {
		if (this.notification.isBlueprintDeepLink()) {
			return "Open this blueprint directly inside Blueprint Marketplace";
		}
		if (this.notification.isCreatorDeepLink()) {
			return "Open this creator's SBM profile";
		}
		return "Open external link: " + this.notification.linkUrl();
	}

	private void handleOpenLink() {
		if (this.notification == null || !this.notification.hasLink() || this.resolvingLink) {
			return;
		}
		if (this.notification.isExternalLink()) {
			ConfirmLinkScreen.open(this, this.notification.linkUrl(), true);
			return;
		}
		if (this.notification.isCreatorDeepLink()) {
			String uuid = this.notification.extractDeepLinkTarget();
			if (!uuid.isBlank() && this.client != null) {
				this.client.setScreen(new CreatorProfileScreen(this, this.scepterStack, uuid));
			}
			return;
		}
		if (this.notification.isBlueprintDeepLink()) {
			String bpId = this.notification.extractDeepLinkTarget();
			if (bpId.isBlank() || this.client == null) {
				this.linkStatus = "§cInvalid blueprint link.";
				return;
			}
			this.resolvingLink = true;
			this.linkStatus = "§7Loading blueprint...";
			if (this.openLinkBtn != null) {
				this.openLinkBtn.active = false;
				this.openLinkBtn.setMessage(Text.literal("§7⏳ Opening..."));
			}
			MarketplaceApiClient.getInstance().fetchBlueprintSummaryById(bpId).whenComplete((summary, err) -> {
				if (this.client == null) return;
				this.client.execute(() -> {
					this.resolvingLink = false;
					if (err != null || summary == null) {
						this.linkStatus = "§cThis blueprint is no longer available.";
						if (this.openLinkBtn != null) {
							this.openLinkBtn.active = true;
							this.openLinkBtn.setMessage(Text.literal(resolveLinkButtonText()));
						}
					} else {
						this.parentMarketplace.focusExternalBlueprint(summary);
						this.client.setScreen(this.parentMarketplace);
					}
				});
			});
		}
	}

	private void handleDeleteNotification() {
		if (this.deleting || this.notification == null || !this.notification.canDelete()) {
			return;
		}
		this.deleting = true;
		this.linkStatus = "§7Deleting notification...";
		if (this.deleteBtn != null) {
			this.deleteBtn.active = false;
			this.deleteBtn.setMessage(Text.literal("§7..."));
		}
		final long targetId = this.notification.id();
		MarketplaceApiClient.getInstance().deleteNotification(targetId).whenComplete((ignored, err) -> {
			if (this.client == null) return;
			this.client.execute(() -> {
				this.deleting = false;
				if (err != null) {
					this.linkStatus = "§c" + MarketplaceApiClient.formatFetchErrorMessage(err);
					if (this.deleteBtn != null) {
						this.deleteBtn.active = true;
						this.deleteBtn.setMessage(Text.literal("§c🗑 Delete"));
					}
				} else {
					if (this.parentMarketplace != null) {
						this.parentMarketplace.onNotificationDeletedFromChild(targetId);
					}
					closeScreen();
				}
			});
		});
	}

	private void closeScreen() {
		if (this.client != null) {
			this.client.setScreen(this.parentMarketplace);
		}
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.maxBodyScroll > 0) {
			int step = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
			if (step != 0) {
				this.bodyScrollOffset = Math.max(0, Math.min(this.maxBodyScroll, this.bodyScrollOffset + step));
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			closeScreen();
			return true;
		}
		if (this.maxBodyScroll > 0) {
			if (keyCode == GLFW.GLFW_KEY_UP) {
				this.bodyScrollOffset = Math.max(0, this.bodyScrollOffset - 1);
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_DOWN) {
				this.bodyScrollOffset = Math.min(this.maxBodyScroll, this.bodyScrollOffset + 1);
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int winX = (this.width - WINDOW_WIDTH) / 2;
		int winY = (this.height - WINDOW_HEIGHT) / 2;

		context.fill(winX, winY, winX + WINDOW_WIDTH, winY + WINDOW_HEIGHT, 0xF2111822);
		context.drawBorder(winX, winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFFE2B007);
		context.fill(winX + 1, winY + 1, winX + WINDOW_WIDTH - 1, winY + 25, 0xDD1B2A3A);

		String kindBadge = formatKindTag(this.notification != null ? this.notification.kind() : "ANNOUNCEMENT");
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(kindBadge + " §fNOTIFICATION"),
				winX + WINDOW_WIDTH / 2, winY + 9, 0xFFFFFF);

		if (this.copyProfileIdBtn != null && System.currentTimeMillis() > this.copiedProfileIdUntilMs) {
			if (!"§e📋 Copy Profile ID".equals(this.copyProfileIdBtn.getMessage().getString())) {
				this.copyProfileIdBtn.setMessage(Text.literal("§e📋 Copy Profile ID"));
			}
		}

		if (this.notification != null) {
			// Title
			String pinPrefix = this.notification.pinned() ? "§e📌 " : "";
			String titleText = pinPrefix + "§f" + this.notification.title();
			int maxTitleW = WINDOW_WIDTH - 28;
			if (this.textRenderer.getWidth(titleText) > maxTitleW) {
				titleText = this.textRenderer.trimToWidth(titleText, maxTitleW - 6) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(titleText), winX + 14, winY + 33, 0xFFFFFF);

			// Metadata bar: Sender + Badge + Timestamp
			String senderBadge = formatSenderBadge(this.notification.senderBadge());
			String senderLine = "§7From: §f" + this.notification.senderLabel() + " " + senderBadge;
			context.drawTextWithShadow(this.textRenderer, Text.literal(senderLine), winX + 14, winY + 47, 0xCCCCCC);

			String timeStr = formatTimestamp(this.notification.createdAt());
			if (!timeStr.isEmpty()) {
				int tw = this.textRenderer.getWidth(timeStr);
				context.drawTextWithShadow(this.textRenderer, Text.literal("§8" + timeStr),
						winX + WINDOW_WIDTH - tw - 14, winY + 47, 0x888888);
			}

			// Body box (shrinks cleanly to leave room for standard link card or Appeal + Copy Profile ID card)
			boolean hasLink = this.notification.hasLink();
			String ownId = resolveViewerProfileId();
			boolean showAppealFooter = hasLink && isAppealNotification() && !ownId.isBlank();
			int bodyX = winX + 12;
			int bodyY = winY + 62;
			int bodyW = WINDOW_WIDTH - 24;
			int bodyH = showAppealFooter ? 104 : (hasLink ? 124 : 162);

			context.fill(bodyX, bodyY, bodyX + bodyW, bodyY + bodyH, 0x880B111A);
			context.drawBorder(bodyX, bodyY, bodyW, bodyH, 0xFF253548);

			int textMaxW = bodyW - 18;
			List<OrderedText> lines = this.textRenderer.wrapLines(Text.literal(this.notification.body()), textMaxW);
			int lineStep = this.textRenderer.fontHeight + 3;
			int visibleLines = Math.max(1, (bodyH - 12) / lineStep);
			this.maxBodyScroll = Math.max(0, lines.size() - visibleLines);
			if (this.bodyScrollOffset > this.maxBodyScroll) {
				this.bodyScrollOffset = this.maxBodyScroll;
			}

			context.enableScissor(bodyX + 2, bodyY + 2, bodyX + bodyW - 2, bodyY + bodyH - 2);
			int end = Math.min(lines.size(), this.bodyScrollOffset + visibleLines);
			for (int i = this.bodyScrollOffset; i < end; i++) {
				int drawY = bodyY + 6 + (i - this.bodyScrollOffset) * lineStep;
				context.drawTextWithShadow(this.textRenderer, lines.get(i), bodyX + 7, drawY, 0xE6EEF8);
			}
			context.disableScissor();

			if (this.maxBodyScroll > 0) {
				int trackX = bodyX + bodyW - 7;
				int trackY = bodyY + 4;
				int trackH = bodyH - 8;
				context.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF172230);
				int thumbH = Math.max(14, (int) Math.round(trackH * ((double) visibleLines / lines.size())));
				int thumbY = trackY + (int) Math.round(((double) this.bodyScrollOffset / this.maxBodyScroll) * (trackH - thumbH));
				context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF00C4E0);
			}

			// Attached Link Card or Moderation Appeal Footer Card
			if (showAppealFooter) {
				int cardX = winX + 12;
				int cardY = winY + WINDOW_HEIGHT - 64;
				int cardW = WINDOW_WIDTH - 24;
				int cardH = 56;
				context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xAA132030);
				context.drawBorder(cardX, cardY, cardW, cardH, 0xFF2D557A);

				String idLine = "§7Your Profile ID: §f" + ownId;
				int maxIdW = cardW - 16;
				if (this.textRenderer.getWidth(idLine) > maxIdW) {
					idLine = this.textRenderer.trimToWidth(idLine, Math.max(20, maxIdW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(idLine), cardX + 8, cardY + 6, 0xEEEEEE);

				boolean copiedNow = System.currentTimeMillis() <= this.copiedProfileIdUntilMs;
				String hintLine = copiedNow
						? "§a✔ Copied Profile ID to clipboard!"
						: "§8Auto-filled on Open Appeal (or copy to paste manually)";
				context.drawTextWithShadow(this.textRenderer, Text.literal(hintLine), cardX + 8, cardY + 18,
						copiedNow ? 0x55FF55 : 0x99AABB);
			} else if (hasLink) {
				int cardX = winX + 12;
				int cardY = winY + WINDOW_HEIGHT - 44;
				int cardW = WINDOW_WIDTH - 24;
				int cardH = 36;
				context.fill(cardX, cardY, cardX + cardW, cardY + cardH, 0xAA132030);
				context.drawBorder(cardX, cardY, cardW, cardH, 0xFF2D557A);

				String labelText = (this.notification.linkLabel() != null && !this.notification.linkLabel().isBlank())
						? this.notification.linkLabel()
						: (this.notification.isBlueprintDeepLink() ? "Attached Blueprint"
								: (this.notification.isCreatorDeepLink() ? "Attached Creator Profile" : "Attached External Link"));
				int infoMaxW = cardW - 140;
				String displayLabel = "§b🔗 " + labelText;
				if (this.textRenderer.getWidth(displayLabel) > infoMaxW) {
					displayLabel = this.textRenderer.trimToWidth(displayLabel, Math.max(20, infoMaxW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(displayLabel), cardX + 8, cardY + 6, 0x55FFFF);

				String subInfo = !this.linkStatus.isEmpty() ? this.linkStatus : describeLinkDestination();
				if (this.textRenderer.getWidth(subInfo) > infoMaxW) {
					subInfo = this.textRenderer.trimToWidth(subInfo, Math.max(20, infoMaxW - 6)) + "…";
				}
				context.drawTextWithShadow(this.textRenderer, Text.literal(subInfo), cardX + 8, cardY + 19, 0xAAAAAA);
			}
		}

		super.render(context, mouseX, mouseY, delta);
		if (!this.linkStatus.isEmpty() && (this.notification == null || !this.notification.hasLink() || isAppealNotification())) {
			int maxStatW = WINDOW_WIDTH - 28;
			String msg = this.linkStatus;
			if (this.textRenderer.getWidth(msg) > maxStatW) {
				msg = this.textRenderer.trimToWidth(msg, Math.max(16, maxStatW - 6)) + "…";
			}
			context.drawTextWithShadow(this.textRenderer, Text.literal(msg), winX + 14, winY + WINDOW_HEIGHT - 12, 0xFFAAAA);
		}
	}

	private String describeLinkDestination() {
		if (this.notification.isBlueprintDeepLink()) {
			return "§7In-Game Marketplace Blueprint";
		}
		if (this.notification.isCreatorDeepLink()) {
			return "§7In-Game Creator Profile";
		}
		String host = this.notification.extractHostDomain();
		return host.isEmpty() ? "§7External HTTPS Link" : "§7" + host + " §8(External)";
	}

	public static String formatKindTag(String kind) {
		if (kind == null) return "§6[Announcement]";
		return switch (kind.toUpperCase(Locale.ROOT)) {
			case "FEATURED" -> "§e[★ Featured]";
			case "OFFICIAL" -> "§a[✔ Official]";
			case "MILESTONE" -> "§b[Milestone]";
			case "ADMIN_MESSAGE" -> "§d[Admin]";
			default -> "§6[Announcement]";
		};
	}

	public static String formatSenderBadge(String badge) {
		if (badge == null) return "§b[System]";
		return switch (badge.toUpperCase(Locale.ROOT)) {
			case "FOUNDER" -> "§6[♛ Mod Founder]";
			case "ADMIN" -> "§d[Admin]";
			default -> "§b[System]";
		};
	}

	private static String formatTimestamp(String iso) {
		if (iso == null || iso.isBlank()) return "";
		try {
			return DATE_FMT.format(Instant.parse(iso));
		} catch (Exception ignored) {
			return iso.length() > 16 ? iso.substring(0, 16) : iso;
		}
	}
}
