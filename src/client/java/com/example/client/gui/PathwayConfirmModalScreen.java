package com.example.client.gui;

import com.example.client.renderer.ClientPatrolRouteTracker;
import com.example.item.custom.CommandScepterItem;
import com.example.patrol.PatrolRoute;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.item.ItemStack;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import org.lwjgl.glfw.GLFW;

/**
 * Client modal GUI prompting the commander to name, choose LOOP/PING-PONG mode,
 * update the active route or create a new route, or discard drafted Pathway waypoints.
 * Mirrors {@link BarrierConfirmModalScreen} for full Option A Barrier workflow parity.
 */
public class PathwayConfirmModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 340;
	public static final int WINDOW_HEIGHT = 178;

	private final ItemStack scepterStack;
	private final int activeRouteId;
	private TextFieldWidget nameField;
	private ButtonWidget targetButton;
	private ButtonWidget modeButton;
	private ButtonWidget sealButton;
	private ButtonWidget cancelButton;
	private ButtonWidget removeButton;

	private boolean createNewRoute;
	private PatrolRoute.PatrolMode patrolMode = PatrolRoute.PatrolMode.LOOP;

	public PathwayConfirmModalScreen(ItemStack scepterStack) {
		super(Text.literal("Confirm Patrol Pathway"));
		this.scepterStack = scepterStack;
		this.activeRouteId = (scepterStack != null && !scepterStack.isEmpty())
			? CommandScepterItem.getActivePatrolRoute(scepterStack)
			: 0;
		PatrolRoute active = ClientPatrolRouteTracker.getRoute(this.activeRouteId);
		this.createNewRoute = (active != null && !active.waypoints().isEmpty());
		if (active != null && active.patrolMode() != null) {
			this.patrolMode = active.patrolMode();
		}
	}

	@Override
	protected void applyBlur(float delta) {
	}

	@Override
	protected void init() {
		super.init();

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		int nextNum = ClientPatrolRouteTracker.getAllRoutesList().size() + 1;
		PatrolRoute active = ClientPatrolRouteTracker.getRoute(this.activeRouteId);
		String defaultName = this.createNewRoute
			? ("Patrol Route #" + nextNum)
			: (active != null ? active.name() : ("Route " + (this.activeRouteId + 1)));

		this.nameField = new TextFieldWidget(
			this.textRenderer,
			startX + 60,
			startY + 42,
			264,
			18,
			Text.literal("Route Name")
		);
		this.nameField.setMaxLength(32);
		this.nameField.setText(defaultName);
		this.addSelectableChild(this.nameField);

		int rowY = startY + 68;
		this.targetButton = ButtonWidget.builder(Text.literal(""), b -> toggleTargetRoute())
			.dimensions(startX + 16, rowY, 180, 20)
			.build();
		this.addDrawableChild(this.targetButton);

		this.modeButton = ButtonWidget.builder(Text.literal(""), b -> togglePatrolMode())
			.dimensions(startX + 202, rowY, 122, 20)
			.build();
		this.addDrawableChild(this.modeButton);

		int bottomY = startY + WINDOW_HEIGHT - 28;
		int btnWidth = 96;

		this.sealButton = ButtonWidget.builder(Text.literal("§3✦ Seal"), b -> sealRoute())
			.dimensions(startX + 16, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§3✦ Confirm Patrol Route\n§7Locks waypoints and enables minion patrol assignment.")))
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

	private void toggleTargetRoute() {
		this.createNewRoute = !this.createNewRoute;
		if (this.nameField != null) {
			int nextNum = ClientPatrolRouteTracker.getAllRoutesList().size() + 1;
			PatrolRoute active = ClientPatrolRouteTracker.getRoute(this.activeRouteId);
			this.nameField.setText(this.createNewRoute
				? ("Patrol Route #" + nextNum)
				: (active != null ? active.name() : ("Route " + (this.activeRouteId + 1))));
		}
		updateOptionButtons();
	}

	private void togglePatrolMode() {
		this.patrolMode = this.patrolMode.toggle();
		updateOptionButtons();
	}

	private void updateOptionButtons() {
		if (this.targetButton != null) {
			PatrolRoute active = ClientPatrolRouteTracker.getRoute(this.activeRouteId);
			String activeLabel = active != null ? active.name() : ("Route " + (this.activeRouteId + 1));
			String text = this.createNewRoute ? "§bTarget: New Route" : "§6Target: " + this.textRenderer.trimToWidth(activeLabel, 110);
			this.targetButton.setMessage(Text.literal(text));
			this.targetButton.setTooltip(Tooltip.of(Text.literal(
				this.createNewRoute
					? "Creates a new Patrol Route channel with these waypoints"
					: "Replaces/sets waypoints on " + activeLabel
			)));
		}
		if (this.modeButton != null) {
			this.modeButton.setMessage(Text.literal("§a" + this.patrolMode.getFormattedLabel()));
			this.modeButton.setTooltip(Tooltip.of(Text.literal("Cycle patrol traversal mode (Loop or Ping-Pong)")));
		}
		if (this.sealButton != null) {
			this.sealButton.active = ClientPatrolRouteTracker.getPendingNodeCount() >= 2;
		}
	}

	public void sealRoute() {
		String customName = this.nameField != null ? this.nameField.getText().trim() : "";
		PatrolRoute sealed = ClientPatrolRouteTracker.sealDraftAndGetRoute(this.activeRouteId, customName, this.patrolMode, this.createNewRoute);
		if (sealed != null) {
			if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
				CommandScepterItem.setActivePatrolRoute(this.scepterStack, sealed.routeId());
			}
			if (this.client != null && this.client.player != null) {
				String use = com.example.client.ClientKeybindLabels.get().useFull();
				this.client.player.sendMessage(
					Text.literal("§3✦ Patrol Route '" + sealed.name() + "' sealed! " + use + " a minion to assign them.§r"),
					true
				);
				this.client.player.playSound(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.1F, 1.45F);
			}
			this.close();
		} else if (this.client != null && this.client.player != null) {
			this.client.player.sendMessage(
				Text.literal("§c⚠ Need at least 2 non-overlapping waypoints to seal route!§r"),
				true
			);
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

		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xF0101216);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);

		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 22, 0x4000E5FF);
		context.drawBorder(startX + 1, startY + 1, WINDOW_WIDTH - 2, 21, 0x8000E5FF);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§3✦ Confirm Patrol Pathway ✦"),
			startX + WINDOW_WIDTH / 2,
			startY + 6,
			0x00E5FF
		);

		int nodeCount = ClientPatrolRouteTracker.getPendingNodeCount();
		String use = com.example.client.ClientKeybindLabels.get().useFull();
		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§3Pathway: §f" + nodeCount + " Waypoints   §8|   §7" + use + " minion to assign"),
			startX + 16,
			startY + 28,
			0x00E5FF
		);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Name:"), startX + 16, startY + 47, 0xAAAAAA);

		if (this.nameField != null) {
			this.nameField.render(context, mouseX, mouseY, delta);
		}

		super.render(context, mouseX, mouseY, delta);

		context.drawCenteredTextWithShadow(
			this.textRenderer,
			Text.literal("§8Tip: Drag new points & click 2 anchors on an existing route to Splice/Extend"),
			startX + WINDOW_WIDTH / 2,
			startY + 98,
			0x888888
		);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			cancelModal();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			if (ClientPatrolRouteTracker.getPendingNodeCount() >= 2) {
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
