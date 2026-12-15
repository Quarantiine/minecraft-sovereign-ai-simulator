package com.example.client.gui;

import com.example.blueprint.BlockOrientationHelper;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.item.custom.CommandScepterItem;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import org.lwjgl.glfw.GLFW;

/**
 * Client modal GUI screen prompting the commander to inspect, adjust height,
 * select the volumetric fill block, or confirm/reset the 3D spatial build area
 * before initiating minion construction.
 *
 * Designed with perfect symmetry to {@link MiningConfirmModalScreen}.
 */
public class BuildAreaConfirmModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 300;
	public static final int WINDOW_HEIGHT = 238;

	private BlockPos pos1;
	private BlockPos pos2;
	private final ItemStack scepterStack;
	private final Screen parentScreen;

	private Identifier selectedBlockId = ClientBuildCaptureTracker.getLastSelectedBlockId();
	private net.minecraft.util.math.Direction facing = net.minecraft.util.math.Direction.NORTH;
	private boolean invertedHalf = false;

	private ButtonWidget startButton;
	private ButtonWidget changeBlockButton;
	private ButtonWidget facingButton;
	private ButtonWidget halfButton;
	private ButtonWidget open3dEditorButton;
	private ButtonWidget resetButton;
	private ButtonWidget cancelButton;

	private boolean closed = false;

	public BuildAreaConfirmModalScreen(BlockPos pos1, BlockPos pos2, ItemStack scepterStack, Screen parentScreen) {
		super(Text.translatable("gui.modid-mmcli-agent-modding.build_area_confirm_modal.title"));
		this.pos1 = pos1 != null ? pos1.toImmutable() : ClientBuildCaptureTracker.getPos1();
		this.pos2 = pos2 != null ? pos2.toImmutable() : ClientBuildCaptureTracker.getPos2();
		this.scepterStack = scepterStack;
		this.parentScreen = parentScreen;

		MinecraftClient mc = MinecraftClient.getInstance();
		if (ClientBuildCaptureTracker.hasCustomFacing()) {
			this.facing = ClientBuildCaptureTracker.getFacing();
		} else if (mc != null && mc.player != null) {
			this.facing = mc.player.getHorizontalFacing();
			ClientBuildCaptureTracker.setDefaultFacingIfUnset(this.facing);
		} else {
			this.facing = ClientBuildCaptureTracker.getFacing();
		}
		this.invertedHalf = ClientBuildCaptureTracker.isInvertedHalf();
		reSyncCornersForSelectedBlock(mc);
	}

	public BuildAreaConfirmModalScreen(ItemStack scepterStack, Screen parentScreen) {
		this(ClientBuildCaptureTracker.getPos1(), ClientBuildCaptureTracker.getPos2(), scepterStack, parentScreen);
	}

	public BuildAreaConfirmModalScreen() {
		this(null, null, null, null);
	}

	public BlockPos getPos1() {
		return this.pos1;
	}

	public BlockPos getPos2() {
		return this.pos2;
	}

	public Identifier getSelectedBlockId() {
		return this.selectedBlockId;
	}

	public void setSelectedBlockId(Identifier id) {
		if (id != null) {
			this.selectedBlockId = id;
			ClientBuildCaptureTracker.setLastSelectedBlockId(id);
			try {
				reSyncCornersForSelectedBlock(MinecraftClient.getInstance());
			} catch (Throwable ignored) {}
			updateStartButtonState();
		}
	}

	private void reSyncCornersForSelectedBlock(MinecraftClient mc) {
		if (mc == null || mc.world == null || this.selectedBlockId == null) {
			return;
		}
		net.minecraft.block.Block fillBlock = Registries.BLOCK.getOrEmpty(this.selectedBlockId).orElse(null);
		if (fillBlock != null && ClientBuildCaptureTracker.reEvaluateCornersForSelectedBlock(mc.world, fillBlock, this.invertedHalf)) {
			BlockPos updated1 = ClientBuildCaptureTracker.getPos1();
			BlockPos updated2 = ClientBuildCaptureTracker.getPos2();
			if (updated1 != null && updated2 != null) {
				this.pos1 = updated1;
				this.pos2 = updated2;
			}
		}
	}

	public boolean hasValidGeometry() {
		if (this.pos1 == null || this.pos2 == null) {
			return false;
		}
		int sx = Math.abs(this.pos1.getX() - this.pos2.getX()) + 1;
		int sy = Math.abs(this.pos1.getY() - this.pos2.getY()) + 1;
		int sz = Math.abs(this.pos1.getZ() - this.pos2.getZ()) + 1;
		long vol = (long) sx * sy * sz;
		return com.example.client.renderer.AreaSelectionHeightHelper.isWithinConfiguredAreaLimits(sx, sy, sz, vol);
	}

	public int getDimensionX() {
		if (this.pos1 == null || this.pos2 == null) return 0;
		return Math.abs(this.pos1.getX() - this.pos2.getX()) + 1;
	}

	public int getDimensionY() {
		if (this.pos1 == null || this.pos2 == null) return 0;
		return Math.abs(this.pos1.getY() - this.pos2.getY()) + 1;
	}

	public int getDimensionZ() {
		if (this.pos1 == null || this.pos2 == null) return 0;
		return Math.abs(this.pos1.getZ() - this.pos2.getZ()) + 1;
	}

	public long getVolume() {
		if (this.pos1 == null || this.pos2 == null) return 0L;
		return (long) getDimensionX() * getDimensionY() * getDimensionZ();
	}

	@Override
	protected void init() {
		super.init();

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		// 1. Height adjustment buttons in dedicated row below spatial info (right-aligned to prevent label overlap)
		if (this.pos1 != null && this.pos2 != null) {
			int hBtnY = startY + 58;
			ButtonWidget minus5 = ButtonWidget.builder(Text.literal("§c-5"), b -> adjustModalHeight(-5))
				.dimensions(startX + 184, hBtnY, 24, 18)
				.tooltip(Tooltip.of(Text.literal("Decrease height / expand deeper underground by 5 blocks")))
				.build();
			ButtonWidget minus1 = ButtonWidget.builder(Text.literal("§c-1"), b -> adjustModalHeight(-1))
				.dimensions(startX + 212, hBtnY, 20, 18)
				.tooltip(Tooltip.of(Text.literal("Decrease height / expand deeper underground by 1 block")))
				.build();
			ButtonWidget plus1 = ButtonWidget.builder(Text.literal("§a+1"), b -> adjustModalHeight(1))
				.dimensions(startX + 236, hBtnY, 20, 18)
				.tooltip(Tooltip.of(Text.literal("Increase height / shrink underground depth by 1 block")))
				.build();
			ButtonWidget plus5 = ButtonWidget.builder(Text.literal("§a+5"), b -> adjustModalHeight(5))
				.dimensions(startX + 260, hBtnY, 24, 18)
				.tooltip(Tooltip.of(Text.literal("Increase height / shrink underground depth by 5 blocks")))
				.build();

			this.addDrawableChild(minus5);
			this.addDrawableChild(minus1);
			this.addDrawableChild(plus1);
			this.addDrawableChild(plus5);
		}

		// 2. Change Block button
		int blockRowY = startY + 82;
		this.changeBlockButton = ButtonWidget.builder(Text.literal("§b🔍 Change"), b -> openBlockPicker())
			.dimensions(startX + WINDOW_WIDTH - 96, blockRowY, 80, 20)
			.tooltip(Tooltip.of(Text.literal("Pick the placeable block type used to fill this 3D volume")))
			.build();
		this.addDrawableChild(this.changeBlockButton);

		// 3. Orientation buttons
		int orientY = startY + 106;
		this.facingButton = ButtonWidget.builder(Text.literal(""), b -> cycleFacing())
			.dimensions(startX + 80, orientY, 96, 20)
			.build();
		this.addDrawableChild(this.facingButton);

		this.halfButton = ButtonWidget.builder(Text.literal(""), b -> toggleHalf())
			.dimensions(startX + 180, orientY, 104, 20)
			.build();
		this.addDrawableChild(this.halfButton);

		// 3.5 Interactive 3D Area Editor launch button
		this.open3dEditorButton = ButtonWidget.builder(
			Text.literal("§3🎨 Open 3D Area Editor (Preview / Custom)"),
			b -> open3dEditor()
		)
			.dimensions(startX + 16, startY + 182, WINDOW_WIDTH - 32, 18)
			.tooltip(Tooltip.of(Text.literal("§3Inspect the selected volume in 3D with real stair/slab shapes, rotate direction, or paint custom blocks.")))
			.build();
		this.addDrawableChild(this.open3dEditorButton);

		// 4. Action buttons at bottom tray
		int bottomY = startY + WINDOW_HEIGHT - 30;
		int btnWidth = 84;

		this.startButton = ButtonWidget.builder(Text.literal("§a✔ Fill Area"), b -> startBuildArea())
			.dimensions(startX + 16, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§aStart Bottom-to-Top Volumetric Construction")))
			.build();
		this.addDrawableChild(this.startButton);

		this.resetButton = ButtonWidget.builder(Text.literal("§6⌫ Reset"), b -> clearSelection())
			.dimensions(startX + 108, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§6Clear Pos1 and Pos2 corner selections")))
			.build();
		this.addDrawableChild(this.resetButton);

		this.cancelButton = ButtonWidget.builder(Text.literal("§c✖ Cancel"), b -> this.close())
			.dimensions(startX + 200, bottomY, btnWidth, 20)
			.tooltip(Tooltip.of(Text.literal("§cCancel and return")))
			.build();
		this.addDrawableChild(this.cancelButton);

		updateStartButtonState();
	}

	public BlockState getSelectedBlockState() {
		if (this.selectedBlockId == null) return null;
		net.minecraft.block.Block block = Registries.BLOCK.get(this.selectedBlockId);
		return block != null ? block.getDefaultState() : null;
	}

	public void cycleFacing() {
		this.facing = this.facing.rotateYClockwise();
		ClientBuildCaptureTracker.setFacing(this.facing);
		updateOrientationButtons();
	}

	public void toggleHalf() {
		this.invertedHalf = !this.invertedHalf;
		ClientBuildCaptureTracker.setInvertedHalf(this.invertedHalf);
		try {
			reSyncCornersForSelectedBlock(MinecraftClient.getInstance());
		} catch (Throwable ignored) {}
		updateOrientationButtons();
	}

	private void updateOrientationButtons() {
		BlockState state = getSelectedBlockState();
		boolean hasFacing = BlockOrientationHelper.hasFacing(state);
		boolean hasHalf = BlockOrientationHelper.hasHalf(state);

		int startX = (this.width - WINDOW_WIDTH) / 2;

		if (this.facingButton != null) {
			this.facingButton.visible = (this.pos1 != null && this.pos2 != null && hasFacing);
			if (hasFacing) {
				MinecraftClient mc = MinecraftClient.getInstance();
				Direction playerLook = (mc != null && mc.player != null) ? mc.player.getHorizontalFacing() : null;
				String label = BlockOrientationHelper.formatFacingButtonLabel(state, this.facing, playerLook);
				String tip = BlockOrientationHelper.formatOrientationSummaryLine(state, this.facing, this.invertedHalf, playerLook);
				this.facingButton.setMessage(Text.literal("§e⟳ " + this.textRenderer.trimToWidth(label, 90)));
				String rotKey = com.example.client.ClientKeybindLabels.get().retreat();
				this.facingButton.setTooltip(Tooltip.of(Text.literal(tip + "\n§7Click or press [" + rotKey + "] in-world to rotate 90°")));

				if (hasHalf) {
					this.facingButton.setX(startX + 80);
					this.facingButton.setWidth(100);
				} else {
					this.facingButton.setX(startX + 80);
					this.facingButton.setWidth(124);
				}
			}
		}

		if (this.halfButton != null) {
			this.halfButton.visible = (this.pos1 != null && this.pos2 != null && hasHalf);
			if (hasHalf) {
				String halfLabel;
				if (BlockOrientationHelper.isSlab(state)) {
					halfLabel = this.invertedHalf ? "Top Slab" : "Bottom Slab";
				} else if (BlockOrientationHelper.isStairs(state)) {
					halfLabel = this.invertedHalf ? "Top (Roof)" : "Bottom (Step)";
				} else if (BlockOrientationHelper.isPillar(state)) {
					halfLabel = this.invertedHalf ? "Horizontal" : "Vertical";
				} else if (state != null && state.contains(net.minecraft.state.property.Properties.HANGING)) {
					halfLabel = this.invertedHalf ? "Ceiling (Hang)" : "Floor (Stand)";
				} else if (state != null && state.contains(net.minecraft.state.property.Properties.BLOCK_FACE)) {
					halfLabel = this.invertedHalf ? "Ceiling" : "Floor";
				} else if (state != null && state.contains(net.minecraft.state.property.Properties.VERTICAL_DIRECTION)) {
					halfLabel = this.invertedHalf ? "Point Down" : "Point Up";
				} else {
					halfLabel = this.invertedHalf ? "Top" : "Bottom";
				}
				this.halfButton.setMessage(Text.literal("§b⬍ " + halfLabel));
				this.halfButton.setTooltip(Tooltip.of(Text.literal("Toggle vertical half / axis: §f" + halfLabel)));

				if (hasFacing) {
					this.halfButton.setX(startX + 184);
					this.halfButton.setWidth(100);
				} else {
					this.halfButton.setX(startX + 80);
					this.halfButton.setWidth(124);
				}
			}
		}
	}

	private void openBlockPicker() {
		if (this.client != null) {
			this.client.setScreen(new BlockPickerModalScreen(this, newId -> {
				setSelectedBlockId(newId);
			}, true));
		}
	}

	private void open3dEditor() {
		if (this.client != null && hasValidGeometry() && this.pos1 != null && this.pos2 != null) {
			this.client.setScreen(new BuildArea3DEditorModalScreen(
				this,
				this.pos1,
				this.pos2,
				this.selectedBlockId,
				this.facing,
				this.invertedHalf,
				this.scepterStack
			));
		}
	}

	private void adjustModalHeight(int delta) {
		if (this.pos1 == null || this.pos2 == null) return;
		if (!this.pos1.equals(ClientBuildCaptureTracker.getPos1())
				|| !this.pos2.equals(ClientBuildCaptureTracker.getPos2())) {
			ClientBuildCaptureTracker.setCorners(this.pos1, this.pos2);
		}
		ClientBuildCaptureTracker.adjustHeight(delta);
		this.pos1 = ClientBuildCaptureTracker.getPos1();
		this.pos2 = ClientBuildCaptureTracker.getPos2();
		updateStartButtonState();
	}

	private void updateStartButtonState() {
		if (this.startButton != null) {
			this.startButton.active = hasValidGeometry() && this.selectedBlockId != null;
		}
		if (this.changeBlockButton != null) {
			this.changeBlockButton.visible = (this.pos1 != null && this.pos2 != null);
		}
		if (this.open3dEditorButton != null) {
			this.open3dEditorButton.visible = (this.pos1 != null && this.pos2 != null);
			this.open3dEditorButton.active = hasValidGeometry();
		}
		updateOrientationButtons();
	}

	public void clearSelection() {
		ClientBuildCaptureTracker.clear();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.clearBuildCorners(this.scepterStack);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.clearBuildCorners(held);
			}
			this.client.player.sendMessage(Text.literal("§6✦ Cleared BUILD corner selections (Pos1 & Pos2) - Ready for Pos1!§r"), true);
		}
		this.close();
	}

	public void startBuildArea() {
		if (!hasValidGeometry() || this.pos1 == null || this.pos2 == null || this.selectedBlockId == null) {
			return;
		}

		BlockPos p1 = this.pos1;
		BlockPos p2 = this.pos2;
		Identifier blockId = this.selectedBlockId;
		ClientBuildCaptureTracker.setLastSelectedBlockId(blockId);

		// Dispatch C2S StartBuildAreaPayload with facing and invertedHalf
		ModClientNetworking.sendStartBuildArea(p1, p2, blockId, this.facing, this.invertedHalf);

		// Audio and chat feedback
		if (this.client != null && this.client.world != null && this.client.player != null) {
			String blockName = resolveDisplayName(blockId);

			BlockState state = getSelectedBlockState();
			String orientSuffix = "";
			if (BlockOrientationHelper.hasFacing(state)) {
				orientSuffix += " §8[§e" + this.facing.asString().toUpperCase() + " " + BlockOrientationHelper.getDirectionArrow(this.facing) + "§8]";
			}
			if (BlockOrientationHelper.hasHalf(state)) {
				orientSuffix += " §8[§b" + (this.invertedHalf ? "Top" : "Bottom") + "§8]";
			}

			this.client.world.playSound(
				null,
				this.client.player.getX(),
				this.client.player.getY(),
				this.client.player.getZ(),
				SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME,
				SoundCategory.PLAYERS,
				1.0F,
				1.2F
			);
			this.client.player.sendMessage(
				Text.literal("§3✦ Initiating Area Fill with §f" + blockName + orientSuffix + "§3: §e" + getDimensionX() + "x" + getDimensionY() + "x" + getDimensionZ() + " §8(§f" + getVolume() + " blocks§8)§r"),
				true
			);
		}

		// Clear local tracker and scepter corners, then close
		ClientBuildCaptureTracker.clear();
		if (this.scepterStack != null && !this.scepterStack.isEmpty()) {
			CommandScepterItem.clearBuildCorners(this.scepterStack);
		}
		if (this.client != null && this.client.player != null) {
			ItemStack held = CommandScepterItem.getHeldScepter(this.client.player);
			if (!held.isEmpty()) {
				CommandScepterItem.clearBuildCorners(held);
			}
		}
		this.close();
	}

	@Override
	protected void applyBlur(float delta) {
		// Disable background world blur post-processing shader while keeping screen darkening and UI elements crisp
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);

		int startX = (this.width - WINDOW_WIDTH) / 2;
		int startY = (this.height - WINDOW_HEIGHT) / 2;

		// Modal background plate & cyan/aqua border
		context.fill(startX, startY, startX + WINDOW_WIDTH, startY + WINDOW_HEIGHT, 0xEE111822);
		context.drawBorder(startX, startY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00B4D8);

		// Framed Header
		context.fill(startX + 1, startY + 1, startX + WINDOW_WIDTH - 1, startY + 24, 0xDD102A38);
		Text escText = Text.literal("§e[Esc]");
		int escW = this.textRenderer.getWidth(escText);
		context.drawTextWithShadow(this.textRenderer, escText, startX + WINDOW_WIDTH - escW - 10, startY + 7, 0xE0E0E0);
		context.drawTextWithShadow(this.textRenderer, Text.literal("§3✦ CONFIRM AREA FILL ✦"), startX + 12, startY + 7, 0xFFFFFF);

		int maxContentW = WINDOW_WIDTH - 32;

		// Spatial Dimension & Volume info bar
		if (this.pos1 != null && this.pos2 != null) {
			String coordsStr = "§7P1: " + this.pos1.getX() + "," + this.pos1.getY() + "," + this.pos1.getZ()
				+ "  P2: " + this.pos2.getX() + "," + this.pos2.getY() + "," + this.pos2.getZ();
			context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(coordsStr, maxContentW)), startX + 16, startY + 30, 0xAAAAAA);

			boolean valid = hasValidGeometry();
			long volume = getVolume();
			String geomText = !valid
				? "§c⚠ Exceeds area size/volume limit"
				: "§3Size: §f" + getDimensionX() + "x" + getDimensionY() + "x" + getDimensionZ() + " §8| §e" + volume + " blocks";
			context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(geomText, maxContentW)), startX + 16, startY + 43, valid ? 0x00D4FF : 0xFF5555);

			// Height adjustment label in dedicated row (clamped before -5 button at startX + 184)
			boolean underground = ClientBuildCaptureTracker.isUnderground();
			String hLabel = underground ? "§eDepth: §c[↓ " + ClientBuildCaptureTracker.getUndergroundDepth() + "b deep]" : "§eAdjust Height:";
			context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(hLabel, 162)), startX + 16, startY + 62, 0xFFD700);

			// Fill Material Section
			int matY = startY + 84;
			context.drawTextWithShadow(this.textRenderer, Text.literal("§eFill Block:"), startX + 16, matY + 4, 0xFFD700);

			// Draw block icon slot
			int slotX = startX + 80;
			int slotY = matY - 2;
			context.fill(slotX - 1, slotY - 1, slotX + 19, slotY + 19, 0xFF222B38);
			context.drawBorder(slotX - 1, slotY - 1, 20, 20, 0xFF00B4D8);

			ItemStack iconStack = resolveDisplayStack(this.selectedBlockId);
			if (!iconStack.isEmpty()) {
				context.drawItem(iconStack, slotX + 1, slotY + 1);
				String blockName = this.textRenderer.trimToWidth(resolveDisplayName(this.selectedBlockId), (startX + WINDOW_WIDTH - 100) - (slotX + 24));
				context.drawTextWithShadow(this.textRenderer, Text.literal("§f" + blockName), slotX + 24, matY + 4, 0xFFFFFF);
			}

			// Orientation Section + live player-relative preview
			BlockState state = getSelectedBlockState();
			boolean hasOrient = BlockOrientationHelper.hasOrientation(state);
			if (hasOrient) {
				context.drawTextWithShadow(this.textRenderer, Text.literal("§eOrientation:"), startX + 16, startY + 112, 0xFFD700);
				Direction playerLook = (this.client != null && this.client.player != null) ? this.client.player.getHorizontalFacing() : null;
				String orientSummary = BlockOrientationHelper.formatOrientationSummaryLine(state, this.facing, this.invertedHalf, playerLook);
				if (!orientSummary.isEmpty()) {
					renderMiniOrientationDiagram(context, startX + 16, startY + 130, state, this.facing, this.invertedHalf, playerLook);
					String clipped = this.textRenderer.trimToWidth(orientSummary, maxContentW - 22);
					context.drawTextWithShadow(this.textRenderer, Text.literal(clipped), startX + 38, startY + 134, 0xFFFFFF);
				}
			}

			// Instruction / Description lines (stay strictly above open3dEditorButton at startY + 182)
			String surfaceReq = state != null
				? com.example.blueprint.BlueprintBlock.describeSurfaceRequirement(state.getBlock())
				: null;
			if (hasOrient) {
				String line1 = surfaceReq != null
					? ("§a🌱 Req: §f" + surfaceReq + " §8(auto-filtered)")
					: "§eMethod: §fBottom-to-Top Layers";
				String line2 = surfaceReq != null
					? "§eMethod: §fBottom-to-Top §8| §7Customize in 3D Editor"
					: "§7Open 3D Area Editor to rotate & see true 3D stair shapes.";
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(line1, maxContentW)), startX + 16, startY + 151, 0x00E5FF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth(line2, maxContentW)), startX + 16, startY + 165, 0xAAAAAA);
			} else if (surfaceReq != null) {
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§a🌱 Requires: §f" + surfaceReq, maxContentW)), startX + 16, startY + 114, 0x55FF55);
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§7Invalid surfaces inside selection are automatically skipped.", maxContentW)), startX + 16, startY + 128, 0xAAAAAA);
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§eMethod: §fBottom-to-Top Layers", maxContentW)), startX + 16, startY + 146, 0x00E5FF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§7Open 3D Area Editor to customize cells individually.", maxContentW)), startX + 16, startY + 160, 0xAAAAAA);
			} else {
				String methodLine = this.textRenderer.trimToWidth("§eMethod: §fBottom-to-Top Layers", maxContentW);
				String editorHintLine = this.textRenderer.trimToWidth("§7Open 3D Area Editor to rotate & see true 3D stair shapes.", maxContentW);
				context.drawTextWithShadow(this.textRenderer, Text.literal(methodLine), startX + 16, startY + 134, 0x00E5FF);
				context.drawTextWithShadow(this.textRenderer, Text.literal(editorHintLine), startX + 16, startY + 148, 0xAAAAAA);
			}
		} else {
			context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§c⚠ Incomplete corner selection (Set Pos1 & Pos2)", maxContentW)), startX + 16, startY + 34, 0xFF5555);
			String atk = com.example.client.ClientKeybindLabels.get().attackFull();
			context.drawTextWithShadow(this.textRenderer, Text.literal(this.textRenderer.trimToWidth("§7" + atk + " blocks in AREA mode for Pos1 & Pos2.", maxContentW)), startX + 16, startY + 54, 0xAAAAAA);
		}

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
			if (this.startButton != null && this.startButton.active) {
				startBuildArea();
				return true;
			}
		}

		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}

		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		this.closed = true;
		if (this.client != null) {
			if (this.parentScreen != null) {
				this.client.setScreen(this.parentScreen);
			} else {
				super.close();
			}
		}
	}

	public boolean isClosed() {
		return this.closed;
	}

	public Direction getFacing() {
		return this.facing;
	}

	public void setFacing(Direction dir) {
		if (dir != null && dir.getAxis().isHorizontal()) {
			this.facing = dir;
			ClientBuildCaptureTracker.setFacing(dir);
			updateOrientationButtons();
		}
	}

	public boolean isInvertedHalf() {
		return this.invertedHalf;
	}

	public void setInvertedHalf(boolean inverted) {
		this.invertedHalf = inverted;
		ClientBuildCaptureTracker.setInvertedHalf(inverted);
		updateOrientationButtons();
	}

	public ButtonWidget getFacingButton() {
		return this.facingButton;
	}

	public ButtonWidget getHalfButton() {
		return this.halfButton;
	}

	public ButtonWidget getStartButton() {
		return this.startButton;
	}

	public ButtonWidget getChangeBlockButton() {
		return this.changeBlockButton;
	}

	public ButtonWidget getResetButton() {
		return this.resetButton;
	}

	public ButtonWidget getCancelButton() {
		return this.cancelButton;
	}

	@Override
	public boolean shouldPause() {
		return false;
	}

	/**
	 * Draws a crisp 16x16 top-down / profile miniature showing how the selected block faces relative to the player.
	 */
	private void renderMiniOrientationDiagram(
		DrawContext context,
		int x,
		int y,
		BlockState state,
		Direction blockFacing,
		boolean invertedHalf,
		Direction playerLook
	) {
		int w = 16;
		int h = 16;
		context.fill(x, y, x + w, y + h, 0xFF0A141E);
		context.drawBorder(x, y, w, h, 0xFF00B4D8);

		if (BlockOrientationHelper.isSlab(state)) {
			if (invertedHalf) {
				context.fill(x + 2, y + 2, x + w - 2, y + 8, 0xFF00D4FF);
			} else {
				context.fill(x + 2, y + 8, x + w - 2, y + h - 2, 0xFF00D4FF);
			}
			return;
		}
		if (BlockOrientationHelper.isPillar(state)) {
			if (!invertedHalf) {
				context.fill(x + 5, y + 2, x + 11, y + h - 2, 0xFFFFD54F);
			} else {
				context.fill(x + 2, y + 5, x + w - 2, y + 11, 0xFFFFD54F);
			}
			return;
		}

		// Relative front direction on the 2D mini-compass (top = Away, bottom = Toward You, left = Left, right = Right)
		Direction front = BlockOrientationHelper.getEffectiveFrontDirection(state, blockFacing);
		String rel = BlockOrientationHelper.getRelativeDirectionLabel(front, playerLook);
		int col = BlockOrientationHelper.isStairs(state) ? 0xFFFFD54F : 0xFF2DD4BF;
		if ("Toward You".equals(rel)) {
			context.fill(x + 2, y + 2, x + w - 2, y + 8, col);
			context.fill(x + 3, y + 8, x + w - 3, y + h - 2, 0x55FFFFFF);
		} else if ("Away".equals(rel)) {
			context.fill(x + 2, y + 8, x + w - 2, y + h - 2, col);
			context.fill(x + 3, y + 2, x + w - 3, y + 8, 0x55FFFFFF);
		} else if ("Left".equals(rel)) {
			context.fill(x + 8, y + 2, x + w - 2, y + h - 2, col);
			context.fill(x + 2, y + 3, x + 8, y + h - 3, 0x55FFFFFF);
		} else {
			context.fill(x + 2, y + 2, x + 8, y + h - 2, col);
			context.fill(x + 8, y + 3, x + w - 2, y + h - 3, 0x55FFFFFF);
		}
	}

	private static ItemStack resolveDisplayStack(Identifier blockId) {
		if (blockId == null) return ItemStack.EMPTY;
		net.minecraft.block.Block block = Registries.BLOCK.get(blockId);
		if (block == net.minecraft.block.Blocks.WATER) {
			return new ItemStack(net.minecraft.item.Items.WATER_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.LAVA) {
			return new ItemStack(net.minecraft.item.Items.LAVA_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.POWDER_SNOW) {
			return new ItemStack(net.minecraft.item.Items.POWDER_SNOW_BUCKET);
		}
		if (block == net.minecraft.block.Blocks.TRIPWIRE) {
			return new ItemStack(net.minecraft.item.Items.STRING);
		}
		if (block == net.minecraft.block.Blocks.FARMLAND || block == net.minecraft.block.Blocks.DIRT_PATH) {
			return new ItemStack(net.minecraft.item.Items.DIRT);
		}
		if (block instanceof net.minecraft.block.FluidBlock) {
			Item bucket = block.getDefaultState().getFluidState().getFluid().getBucketItem();
			if (bucket != null && bucket != net.minecraft.item.Items.AIR) {
				return new ItemStack(bucket);
			}
		}
		Item item = block != null ? com.example.blueprint.BlueprintBlock.of(block.getDefaultState()).getRequiredItem() : Registries.ITEM.get(blockId);
		return item != null && item != net.minecraft.item.Items.AIR ? new ItemStack(item) : ItemStack.EMPTY;
	}

	private static String resolveDisplayName(Identifier blockId) {
		if (blockId == null) return "None";
		net.minecraft.block.Block block = Registries.BLOCK.get(blockId);
		if (block == net.minecraft.block.Blocks.WATER) {
			return "Water (Water Bucket)";
		}
		if (block == net.minecraft.block.Blocks.LAVA) {
			return "Lava (Lava Bucket)";
		}
		if (block == net.minecraft.block.Blocks.POWDER_SNOW) {
			return "Powder Snow (Powder Snow Bucket)";
		}
		if (block == net.minecraft.block.Blocks.TRIPWIRE) {
			return "Tripwire (String)";
		}
		if (block == net.minecraft.block.Blocks.FARMLAND) {
			return "Farmland (Tilled Dirt)";
		}
		if (block == net.minecraft.block.Blocks.DIRT_PATH) {
			return "Dirt Path (Flattened Dirt)";
		}
		if (block instanceof net.minecraft.block.FluidBlock) {
			Item bucket = block.getDefaultState().getFluidState().getFluid().getBucketItem();
			if (bucket != null && bucket != net.minecraft.item.Items.AIR) {
				return block.getName().getString() + " (" + bucket.getName().getString() + ")";
			}
		}
		if (block != null) {
			Item req = com.example.blueprint.BlueprintBlock.of(block.getDefaultState()).getRequiredItem();
			if (req != null && req != net.minecraft.item.Items.AIR) {
				String bName = block.getName().getString();
				String iName = req.getName().getString();
				return bName.equalsIgnoreCase(iName) ? iName : (bName + " (" + iName + ")");
			}
		}
		ItemStack stack = resolveDisplayStack(blockId);
		return !stack.isEmpty() ? stack.getName().getString() : blockId.toString();
	}
}
