package com.example.client.gui;

import com.example.client.renderer.ClientPatrolRouteTracker;
import com.example.item.custom.CommandScepterItem;
import com.example.patrol.PatrolRoute;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.text.TextColor;
import org.lwjgl.glfw.GLFW;

/**
 * Client modal GUI for sealing drafted Pathway waypoints with full customization parity
 * with {@link PatrolRouteEditModalScreen} (name, hex RGB color + 8 preset swatches, and
 * Loop / Ping-Pong mode).
 *
 * <p>Safety rule: sealing never overwrites an existing route that already has waypoints.
 * If the active route is empty (e.g., created from the main menu via Add New Route), this
 * populates that empty route; otherwise it always seals as a separate new route.
 */
public class PathwayConfirmModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 340;
	public static final int WINDOW_HEIGHT = 248;

	private final ItemStack scepterStack;
	private final int activeRouteId;
	private final boolean createNewRoute;
	private final String destinationLabel;

	private TextFieldWidget nameField;
	private TextFieldWidget hexField;
	private final List<ButtonWidget> presetButtons = new ArrayList<>();
	private ButtonWidget modeButton;
	private ButtonWidget sealButton;
	private ButtonWidget cancelButton;
	private ButtonWidget removeButton;

	private String initialName;
	private int selectedColorRgb;
	private PatrolRoute.PatrolMode patrolMode = PatrolRoute.PatrolMode.PING_PONG;

	public PathwayConfirmModalScreen(ItemStack scepterStack) {
		super(Text.literal("Confirm Patrol Pathway"));
		this.scepterStack = scepterStack;
		this.activeRouteId = (scepterStack != null && !scepterStack.isEmpty())
			? CommandScepterItem.getActivePatrolRoute(scepterStack)
			: 0;
		PatrolRoute active = ClientPatrolRouteTracker.getRoute(this.activeRouteId);
		// Never overwrite a route that already contains waypoints.
		this.createNewRoute = (active == null || active.waypoints().isEmpty()) ? (active == null) : true;

		int nextNum = ClientPatrolRouteTracker.getAllRoutesList().size() + 1;
		if (this.createNewRoute) {
			this.destinationLabel = "New Route";
			this.initialName = "Patrol Route #" + nextNum;
			this.selectedColorRgb = PatrolRoute.CHANNEL_COLORS[Math.floorMod(nextNum - 1, PatrolRoute.CHANNEL_COLORS.length)];
			this.patrolMode = PatrolRoute.PatrolMode.PING_PONG;
		} else {
			this.destinationLabel = active.name();
			this.initialName = active.name();
			this.selectedColorRgb = active.colorRgb();
			this.patrolMode = active.patrolMode() != null ? active.patrolMode() : PatrolRoute.PatrolMode.PING_PONG;
		}
	}

	public boolean isCreatingNewRoute() {
		return this.createNewRoute;
	}

	public int getSelectedColorRgb() {
		return this.selectedColorRgb;
	}

	public PatrolRoute.PatrolMode getPatrolMode() {
		return this.patrolMode;
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	protected void init() {
		super.init();
		this.presetButtons.clear();

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;
		int fieldX = startX + 16;
		int fieldWidth = WINDOW_WIDTH - 32;

		// 1. Route Name Input
		this.nameField = new TextFieldWidget(
			this.textRenderer,
			fieldX,
			startY + 56,
			fieldWidth,
			18,
			Text.literal("Route Name")
		);
		this.nameField.setMaxLength(24);
		this.nameField.setText(this.initialName);
		this.nameField.setChangedListener(text -> {
			this.initialName = text;
			updateOptionButtons();
		});
		this.addSelectableChild(this.nameField);

		// 2. Hex Color Input + Swatch Box
		int hexFieldWidth = fieldWidth - 40;
		this.hexField = new TextFieldWidget(
			this.textRenderer,
			fieldX,
			startY + 94,
			hexFieldWidth,
			18,
			Text.literal("Hex Code")
		);
		this.hexField.setMaxLength(7);
		this.hexField.setText(PatrolRoute.toHexCode(this.selectedColorRgb));
		this.hexField.setChangedListener(text -> {
			this.selectedColorRgb = PatrolRoute.parseHexColor(text);
			updateOptionButtons();
		});
		this.addSelectableChild(this.hexField);

		// 3. Preset Color Swatches (same 8 presets as PatrolRouteEditModalScreen)
		int presetCount = PatrolRouteEditModalScreen.PRESET_COLORS.length;
		int presetGap = 4;
		int presetWidth = (fieldWidth - (presetCount - 1) * presetGap) / presetCount;
		int presetY = startY + 132;
		for (int i = 0; i < presetCount; i++) {
			final int color = PatrolRouteEditModalScreen.PRESET_COLORS[i];
			final String colorName = PatrolRouteEditModalScreen.PRESET_NAMES[i];
			int bx = fieldX + i * (presetWidth + presetGap);
			ButtonWidget btn = ButtonWidget.builder(
				Text.literal("■").styled(style -> style.withColor(TextColor.fromRgb(color))),
				b -> {
					this.selectedColorRgb = color;
					if (this.hexField != null) {
						this.hexField.setText(PatrolRoute.toHexCode(color));
					}
					updateOptionButtons();
				}
			)
				.dimensions(bx, presetY, presetWidth, 16)
				.tooltip(Tooltip.of(Text.literal("§6Preset: §f" + colorName + "\n§7" + PatrolRoute.toHexCode(color))))
				.build();
			this.presetButtons.add(btn);
			this.addDrawableChild(btn);
		}

		// 4. Patrol Mode Toggle (Loop vs Ping-Pong)
		this.modeButton = ButtonWidget.builder(Text.literal(""), b -> togglePatrolMode())
			.dimensions(fieldX, startY + 158, fieldWidth, 20)
			.build();
		this.addDrawableChild(this.modeButton);

		// 5. Bottom Actions
		int bottomY = startY + WINDOW_HEIGHT - 28;
		int btnWidth = 96;

		this.sealButton = ButtonWidget.builder(
			Text.literal(this.createNewRoute ? "§3✦ Create" : "§3✦ Seal"),
			b -> sealRoute()
		)
			.dimensions(startX + 16, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal(
				this.createNewRoute
					? "§3✦ Create New Route\n§7Seals these waypoints as a separate new patrol route."
					: "§3✦ Seal Patrol Route\n§7Saves waypoints into this empty route and enables assignment."
			)))
			.build();
		this.addDrawableChild(this.sealButton);

		this.cancelButton = ButtonWidget.builder(Text.literal("§7✕ Cancel"), b -> cancelModal())
			.dimensions(startX + 122, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§7✕ Cancel Modal\n§7Keeps drafted waypoints so you can continue adding more.")))
			.build();
		this.addDrawableChild(this.cancelButton);

		this.removeButton = ButtonWidget.builder(Text.literal("§c⌫ Remove"), b -> removeAllPending())
			.dimensions(startX + 228, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§c⌫ Remove All Points\n§7Clears all unsealed draft waypoints.")))
			.build();
		this.addDrawableChild(this.removeButton);

		updateOptionButtons();
	}

	private void togglePatrolMode() {
		this.patrolMode = this.patrolMode.toggle();
		updateOptionButtons();
	}

	private void updateOptionButtons() {
		if (this.modeButton != null) {
			this.modeButton.setMessage(Text.literal("§6Mode: §f" + this.patrolMode.getFormattedLabel()));
			this.modeButton.setTooltip(Tooltip.of(Text.literal("Cycle patrol traversal mode (Loop or Ping-Pong)")));
		}
		if (this.sealButton != null) {
			String name = this.nameField != null ? this.nameField.getText().trim() : this.initialName;
			int validCount = ClientPatrolRouteTracker.countUniqueValidPendingNodes(this.activeRouteId, this.createNewRoute);
			this.sealButton.active = !name.isBlank() && validCount >= 2;
		}
	}

	public void sealRoute() {
		String customName = this.nameField != null ? this.nameField.getText().trim() : this.initialName;
		if (customName.isBlank()) {
			if (this.client != null && this.client.player != null) {
				this.client.player.sendMessage(Text.literal("§c⚠ Please enter a route name first.§r"), true);
				this.client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.7F);
			}
			return;
		}

		int skippedOverlaps = ClientPatrolRouteTracker.countOverlappingPendingNodes(this.activeRouteId, this.createNewRoute);
		PatrolRoute sealed = ClientPatrolRouteTracker.sealDraftAndGetRoute(
			this.activeRouteId,
			customName,
			this.selectedColorRgb,
			this.patrolMode,
			this.createNewRoute
		);
		if (sealed != null) {
			if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(this.scepterStack, sealed.routeId());
			}
			if (this.client != null && this.client.player != null) {
				String use = com.example.client.ClientKeybindLabels.get().useFull();
				String overlapNote = skippedOverlaps > 0
					? " §e(skipped " + skippedOverlaps + " overlapping)"
					: "";
				this.client.player.sendMessage(
					Text.literal("§3✦ Patrol Route '" + sealed.name() + "' sealed!" + overlapNote + " §7" + use + " a minion to assign.§r"),
					true
				);
				this.client.player.playSound(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.1F, 1.45F);
			}
			this.close();
		} else if (this.client != null && this.client.player != null) {
			String msg = skippedOverlaps > 0
				? "§c⚠ Skipped " + skippedOverlaps + " waypoint(s) already used by another route — need at least 2 unique points!§r"
				: "§c⚠ Need at least 2 non-overlapping waypoints to seal route!§r";
			this.client.player.sendMessage(Text.literal(msg), true);
			this.client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.8F, 0.7F);
		}
	}

	public void cancelModal() {
		if (this.client != null && this.client.player != null) {
			String atk = com.example.client.ClientKeybindLabels.get().attackFull();
			this.client.player.sendMessage(
				Text.literal("§7✦ Pathway draft retained. " + atk + " to add more points or close on Point 1 to Seal.§r"),
				true
			);
			this.client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.6F, 1.0F);
		}
		this.close();
	}

	public void removeAllPending() {
		ClientPatrolRouteTracker.clearPendingNodes();
		if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(Text.literal("§c✦ Removed all unsealed pathway points.§r"), true);
			this.client.player.playSound(SoundEvents.BLOCK_BEACON_DEACTIVATE, 0.8F, 1.2F);
		}
		this.close();
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;
		int fieldX = startX + 16;

		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xF0101216);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);

		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 22, 0x4000E5FF);
		context.drawBorder(startX + 1, startY + 1, WINDOW_WIDTH - 2, 21, 0x8000E5FF);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal(this.createNewRoute ? "§3✦ Create New Patrol Route ✦" : "§3✦ Confirm Patrol Pathway ✦"),
			startX + WINDOW_WIDTH / 2,
			startY + 6,
			0x00E5FF
		);

		int nodeCount = ClientPatrolRouteTracker.getPendingNodeCount();
		int skippedOverlaps = ClientPatrolRouteTracker.countOverlappingPendingNodes(this.activeRouteId, this.createNewRoute);
		int validCount = ClientPatrolRouteTracker.countUniqueValidPendingNodes(this.activeRouteId, this.createNewRoute);
		String trimmedDest = this.textRenderer.trimToWidth(this.destinationLabel, 130);
		String targetText = this.createNewRoute
			? "§bSaving as: §fNew Route"
			: "§aFilling empty: §f" + trimmedDest;
		String countLabel = skippedOverlaps > 0
			? "§e" + validCount + "/" + nodeCount + " Valid"
			: "§3" + nodeCount + " Waypoints";
		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal(countLabel + "  §8|  " + targetText),
			fieldX,
			startY + 28,
			0x00E5FF
		);

		context.drawTextWithShadow(this.textRenderer, Text.literal("§eRoute Name:"), fieldX, startY + 45, 0xFFD700);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§eColor (Hex Code):"), fieldX, startY + 83, 0xFFD700);

		int swatchX = startX + WINDOW_WIDTH - 16 - 32;
		int swatchY = startY + 94;
		context.fill(swatchX, swatchY, swatchX + 32, swatchY + 18, 0xFF000000 | (this.selectedColorRgb & 0xFFFFFF));
		context.drawBorder(swatchX, swatchY, 32, 18, 0xFFFFFFFF);

		context.drawTextWithShadow(this.textRenderer, Text.literal("§ePreset Swatches:"), fieldX, startY + 121, 0xFFD700);

		if (this.nameField != null) this.nameField.render(context, mouseX, mouseY, delta);
		if (this.hexField != null) this.hexField.render(context, mouseX, mouseY, delta);

		super.render(context, mouseX, mouseY, delta);

		for (int i = 0; i < PatrolRouteEditModalScreen.PRESET_COLORS.length && i < this.presetButtons.size(); i++) {
			if ((this.selectedColorRgb & 0xFFFFFF) == (PatrolRouteEditModalScreen.PRESET_COLORS[i] & 0xFFFFFF)) {
				ButtonWidget b = this.presetButtons.get(i);
				context.drawBorder(b.getX() - 1, b.getY() - 1, b.getWidth() + 2, b.getHeight() + 2, 0xFFFFFFFF);
			}
		}

		if (skippedOverlaps > 0) {
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§e⚠ " + skippedOverlaps + " overlap(s) skipped (used by another route)"),
				startX + WINDOW_WIDTH / 2,
				startY + 186,
				0xFFD700
			);
		} else {
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal("§8Delete first to replace · Splice in-world to extend"),
				startX + WINDOW_WIDTH / 2,
				startY + 186,
				0x888888
			);
		}
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			cancelModal();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			if (this.sealButton != null && this.sealButton.active) {
				sealRoute();
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
