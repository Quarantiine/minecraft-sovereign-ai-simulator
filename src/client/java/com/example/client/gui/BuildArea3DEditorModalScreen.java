package com.example.client.gui;

import com.example.blueprint.BlockOrientationHelper;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.item.custom.CommandScepterItem;
import com.example.network.StartCustomAreaEditPayload;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.Registries;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import org.lwjgl.glfw.GLFW;

/**
 * Interactive 3D Area Mode Editor modal launched from {@link BuildAreaConfirmModalScreen}.
 * <p>
 * Displays real world block colors, lets commanders select multiple blocks by clicking & dragging
 * across blocks or checking block types in the area, toggle Fill Air Spaces (previewed in 3D),
 * and selectively Replace, Remove, or Leave Untouched before dispatching minions.
 */
public class BuildArea3DEditorModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 456;
	private static final int WINDOW_HEIGHT = 318;
	private static final int LIST_ROW_HEIGHT = 18;
	private static final int LIST_VISIBLE_ROWS = 4;

	private final BuildAreaConfirmModalScreen parentModal;
	private final BlockPos pos1;
	private final BlockPos pos2;
	private final ItemStack scepterStack;

	private Identifier brushBlockId;
	private Direction facing;
	private boolean invertedHalf;
	private Area3DEditorWidget editor;

	private int winX, winY, vpX, vpY, vpW, vpH;
	private int listX, listY, listW, listH;
	private int typeScrollOffset = 0;
	private boolean typeScrollbarDragging = false;

	private ButtonWidget fillAirBtn;
	private ButtonWidget sliceDownBtn;
	private ButtonWidget sliceAllBtn;
	private ButtonWidget sliceUpBtn;
	private ButtonWidget pickBlockBtn;
	private ButtonWidget replaceSelBtn;
	private ButtonWidget clearSelBtn;
	private ButtonWidget removeSelBtn;
	private ButtonWidget untouchSelBtn;
	private ButtonWidget undoBtn;
	private ButtonWidget redoBtn;
	private ButtonWidget dirBtn;
	private ButtonWidget halfBtn;
	private ButtonWidget confirmBtn;

	public BuildArea3DEditorModalScreen(
		BuildAreaConfirmModalScreen parentModal,
		BlockPos pos1,
		BlockPos pos2,
		Identifier initialBlockId,
		Direction facing,
		boolean invertedHalf,
		ItemStack scepterStack
	) {
		super(Text.literal("3D Area Mode Editor"));
		this.parentModal = parentModal;
		this.pos1 = pos1;
		this.pos2 = pos2;
		this.brushBlockId = initialBlockId != null ? initialBlockId : ClientBuildCaptureTracker.getLastSelectedBlockId();
		this.facing = facing != null ? facing : Direction.NORTH;
		this.invertedHalf = invertedHalf;
		this.scepterStack = scepterStack;
	}

	private BlockState resolveBrushState() {
		Block block = Registries.BLOCK.get(this.brushBlockId);
		return BlockOrientationHelper.applyOrientation(block.getDefaultState(), this.facing, this.invertedHalf);
	}

	@Override
	protected void init() {
		super.init();
		if (this.editor == null) {
			this.editor = new Area3DEditorWidget(
				this.pos1,
				this.pos2,
				this.client != null ? this.client.world : null,
				resolveBrushState()
			);
		} else {
			this.editor.updateFillAirBlockState(resolveBrushState());
		}

		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;
		this.vpX = this.winX + 10;
		this.vpY = this.winY + 26;
		this.vpW = 272;
		this.vpH = 252;

		int sideX = this.winX + 290;
		int sideW = 156;
		this.listX = sideX;
		this.listY = this.winY + 56;
		this.listW = sideW;
		this.listH = LIST_ROW_HEIGHT * LIST_VISIBLE_ROWS + 2;

		// Y-slice + Reset Camera row
		this.sliceDownBtn = ButtonWidget.builder(Text.literal("▼"), b -> {
			this.editor.stepSlice(-1);
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 26, 22, 16).tooltip(Tooltip.of(Text.literal("Lower Y-slice layer"))).build();
		this.addDrawableChild(this.sliceDownBtn);

		this.sliceAllBtn = ButtonWidget.builder(Text.literal("All"), b -> {
			this.editor.resetSlice();
			refreshButtonLabels();
		}).dimensions(sideX + 25, this.winY + 26, 52, 16).tooltip(Tooltip.of(Text.literal("Show all Y layers"))).build();
		this.addDrawableChild(this.sliceAllBtn);

		this.sliceUpBtn = ButtonWidget.builder(Text.literal("▲"), b -> {
			this.editor.stepSlice(1);
			refreshButtonLabels();
		}).dimensions(sideX + 80, this.winY + 26, 22, 16).tooltip(Tooltip.of(Text.literal("Raise Y-slice layer"))).build();
		this.addDrawableChild(this.sliceUpBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("↺ Cam"), b -> this.editor.resetCamera())
			.dimensions(sideX + 105, this.winY + 26, 51, 16)
			.tooltip(Tooltip.of(Text.literal("Reset 3D camera rotation & zoom")))
			.build());

		// Target replacement/fill block picker
		this.pickBlockBtn = ButtonWidget.builder(Text.literal(""), b -> openBrushPicker())
			.dimensions(sideX, this.winY + 144, sideW, 18)
			.tooltip(Tooltip.of(Text.literal("Choose the replacement / Fill Air block")))
			.build();
		this.addDrawableChild(this.pickBlockBtn);

		// Persistent Fill Air Spaces toggle
		this.fillAirBtn = ButtonWidget.builder(Text.literal(""), b -> {
			this.editor.setFillAirEnabled(!this.editor.isFillAirEnabled(), resolveBrushState());
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 165, sideW, 18)
			.tooltip(Tooltip.of(Text.literal("Toggle filling all Air spaces with the chosen block (shown live in 3D)")))
			.build();
		this.addDrawableChild(this.fillAirBtn);

		// Selection actions (applies to dragged blocks and/or checked block types)
		this.replaceSelBtn = ButtonWidget.builder(Text.literal("§b✔ Replace Sel"), b -> {
			if (this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_PLACE, resolveBrushState()) > 0) {
				this.editor.clearSelection();
			}
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 188, 96, 18)
			.tooltip(Tooltip.of(Text.literal("Replace selected blocks with chosen block")))
			.build();
		this.addDrawableChild(this.replaceSelBtn);

		this.clearSelBtn = ButtonWidget.builder(Text.literal("§7Clear"), b -> {
			this.editor.clearSelectionWithUndo();
			refreshButtonLabels();
		}).dimensions(sideX + 99, this.winY + 188, 57, 18)
			.tooltip(Tooltip.of(Text.literal("Clear current block selection & checkboxes")))
			.build();
		this.addDrawableChild(this.clearSelBtn);

		this.removeSelBtn = ButtonWidget.builder(Text.literal("§c🗑 Remove"), b -> {
			if (this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_REMOVE, null) > 0) {
				this.editor.clearSelection();
			}
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 208, 76, 18)
			.tooltip(Tooltip.of(Text.literal("Mark selected blocks to be cleared to Air")))
			.build();
		this.addDrawableChild(this.removeSelBtn);

		this.untouchSelBtn = ButtonWidget.builder(Text.literal("§7Untouch"), b -> {
			if (this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_UNTOUCHED, null) > 0) {
				this.editor.clearSelection();
			}
			refreshButtonLabels();
		}).dimensions(sideX + 79, this.winY + 208, 77, 18)
			.tooltip(Tooltip.of(Text.literal("Leave selected blocks untouched")))
			.build();
		this.addDrawableChild(this.untouchSelBtn);

		String modKey = com.example.client.ClientKeybindLabels.get().modKey();
		// Undo / Redo row
		this.undoBtn = ButtonWidget.builder(Text.literal("↶ Undo"), b -> performUndo())
			.dimensions(sideX, this.winY + 228, 76, 18)
			.tooltip(Tooltip.of(Text.literal("Undo last selection, replacement, or edit (" + modKey + "+Z)")))
			.build();
		this.addDrawableChild(this.undoBtn);

		this.redoBtn = ButtonWidget.builder(Text.literal("↷ Redo"), b -> performRedo())
			.dimensions(sideX + 79, this.winY + 228, 77, 18)
			.tooltip(Tooltip.of(Text.literal("Redo undone selection, replacement, or edit (" + modKey + "+Y)")))
			.build();
		this.addDrawableChild(this.redoBtn);

		// Direction / Half rotation controls for live 3D orientation preview
		this.dirBtn = ButtonWidget.builder(Text.literal(""), b -> rotateBrushDirection())
			.dimensions(sideX, this.winY + 248, 76, 18)
			.tooltip(Tooltip.of(Text.literal("Rotate brush facing 90° clockwise (Hotkey: R)")))
			.build();
		this.addDrawableChild(this.dirBtn);

		this.halfBtn = ButtonWidget.builder(Text.literal(""), b -> toggleBrushHalf())
			.dimensions(sideX + 79, this.winY + 248, 77, 18)
			.tooltip(Tooltip.of(Text.literal("Toggle Top / Bottom half or Vertical / Horizontal axis")))
			.build();
		this.addDrawableChild(this.halfBtn);

		// Bottom action bar
		int botY = this.winY + WINDOW_HEIGHT - 26;
		this.confirmBtn = ButtonWidget.builder(Text.literal("§a✔ Build Custom Area"), b -> confirmAndBuild())
			.dimensions(this.winX + 10, botY, 156, 18)
			.tooltip(Tooltip.of(Text.literal("Dispatch minions to execute custom edits")))
			.build();
		this.addDrawableChild(this.confirmBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Back"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 80, botY, 70, 18)
			.build());

		refreshButtonLabels();
	}

	private void performUndo() {
		if (this.editor != null && this.editor.undo()) {
			if (this.client != null && this.client.player != null) {
				this.client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 0.9F);
			}
			refreshButtonLabels();
		}
	}

	private void performRedo() {
		if (this.editor != null && this.editor.redo()) {
			if (this.client != null && this.client.player != null) {
				this.client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 1.1F);
			}
			refreshButtonLabels();
		}
	}

	private void rotateBrushDirection() {
		this.facing = this.facing.rotateYClockwise();
		ClientBuildCaptureTracker.setFacing(this.facing);
		if (this.parentModal != null) {
			this.parentModal.setFacing(this.facing);
		}
		if (this.editor != null) {
			BlockState oriented = resolveBrushState();
			this.editor.reorientPlacedBlocks(oriented);
			this.editor.updateFillAirBlockState(oriented);
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.playSound(SoundEvents.BLOCK_NOTE_BLOCK_HAT.value(), 0.7F, 1.4F);
		}
		refreshButtonLabels();
	}

	private void toggleBrushHalf() {
		this.invertedHalf = !this.invertedHalf;
		ClientBuildCaptureTracker.setInvertedHalf(this.invertedHalf);
		if (this.parentModal != null) {
			this.parentModal.setInvertedHalf(this.invertedHalf);
		}
		if (this.editor != null) {
			BlockState oriented = resolveBrushState();
			this.editor.reorientPlacedBlocks(oriented);
			this.editor.updateFillAirBlockState(oriented);
		}
		if (this.client != null && this.client.player != null) {
			this.client.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.7F, 1.1F);
		}
		refreshButtonLabels();
	}

	private void openBrushPicker() {
		if (this.client == null) return;
		this.client.setScreen(new BlockPickerModalScreen(this, newId -> {
			if (newId != null) {
				this.brushBlockId = newId;
				ClientBuildCaptureTracker.setLastSelectedBlockId(newId);
				if (this.parentModal != null) {
					this.parentModal.setSelectedBlockId(newId);
				}
				if (this.dirBtn != null && this.halfBtn != null) {
			Block b = Registries.BLOCK.get(this.brushBlockId);
			BlockState bs = b != null ? b.getDefaultState() : null;
			boolean hasF = BlockOrientationHelper.hasFacing(bs);
			boolean hasH = BlockOrientationHelper.hasHalf(bs);
			this.dirBtn.visible = hasF;
			this.halfBtn.visible = hasH;
			if (hasF) {
				Direction playerLook = (this.client != null && this.client.player != null) ? this.client.player.getHorizontalFacing() : null;
				String label = "§e⟳ " + BlockOrientationHelper.formatFacingButtonLabel(bs, this.facing, playerLook);
				this.dirBtn.setMessage(Text.literal(trimText(label, 70)));
			}
			if (hasH) {
				String hLbl = BlockOrientationHelper.isPillar(bs)
					? (this.invertedHalf ? "§b⬍ Horiz" : "§b⬍ Vert")
					: (this.invertedHalf ? "§b⬍ Top" : "§b⬍ Bot");
				this.halfBtn.setMessage(Text.literal(hLbl));
			}
		}
		if (this.editor != null) {
					this.editor.updateFillAirBlockState(resolveBrushState());
				}
				refreshButtonLabels();
			}
		}, true));
	}

	private void refreshButtonLabels() {
		if (this.fillAirBtn != null && this.editor != null) {
			boolean on = this.editor.isFillAirEnabled();
			int airCnt = this.editor.getWorldAirCount();
			String txt = (on ? "§b☑ Fill Air: ON" : "§7☐ Fill Air: OFF") + " §8(+" + airCnt + ")";
			this.fillAirBtn.setMessage(Text.literal(trimText(txt, 148)));
			this.fillAirBtn.active = airCnt > 0;
		}
		if (this.pickBlockBtn != null) {
			Block b = Registries.BLOCK.get(this.brushBlockId);
			String name = b != null ? b.getName().getString() : this.brushBlockId.toString();
			String label = "§b🔍 " + name;
			this.pickBlockBtn.setMessage(Text.literal(trimText(label, 146)));
		}
		if (this.dirBtn != null && this.halfBtn != null) {
			Block b = Registries.BLOCK.get(this.brushBlockId);
			BlockState bs = b != null ? b.getDefaultState() : null;
			boolean hasF = BlockOrientationHelper.hasFacing(bs);
			boolean hasH = BlockOrientationHelper.hasHalf(bs);
			this.dirBtn.visible = hasF;
			this.halfBtn.visible = hasH;
			if (hasF) {
				Direction playerLook = (this.client != null && this.client.player != null) ? this.client.player.getHorizontalFacing() : null;
				String label = "§e⟳ " + BlockOrientationHelper.formatFacingButtonLabel(bs, this.facing, playerLook);
				this.dirBtn.setMessage(Text.literal(trimText(label, 70)));
			}
			if (hasH) {
				String hLbl = BlockOrientationHelper.isPillar(bs)
					? (this.invertedHalf ? "§b⬍ Horiz" : "§b⬍ Vert")
					: (this.invertedHalf ? "§b⬍ Top" : "§b⬍ Bot");
				this.halfBtn.setMessage(Text.literal(hLbl));
			}
		}
		if (this.editor != null) {
			boolean hasSel = this.editor.getSelectedCount() > 0;
			if (this.replaceSelBtn != null) this.replaceSelBtn.active = hasSel;
			if (this.clearSelBtn != null) this.clearSelBtn.active = hasSel;
			if (this.removeSelBtn != null) this.removeSelBtn.active = hasSel;
			if (this.untouchSelBtn != null) this.untouchSelBtn.active = hasSel;
			if (this.undoBtn != null) this.undoBtn.active = this.editor.canUndo();
			if (this.redoBtn != null) this.redoBtn.active = this.editor.canRedo();
			if (this.confirmBtn != null) {
				int placeCount = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
				int removeCount = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
				this.confirmBtn.active = (placeCount + removeCount) > 0;
			}
		}
	}

	private void confirmAndBuild() {
		if (this.editor == null) return;
		int p = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
		int r = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
		if (p == 0 && r == 0) {
			if (this.client != null && this.client.player != null) {
				this.client.player.sendMessage(
					Text.literal("§e⚠ Nothing marked to Place or Remove — select blocks or enable Fill Air first!"),
					true
				);
			}
			return;
		}
		StartCustomAreaEditPayload payload = this.editor.buildPayload();
		ModClientNetworking.sendStartCustomAreaEdit(payload);

		if (this.client != null && this.client.world != null && this.client.player != null) {
			int u = this.editor.countByAction(Area3DEditorWidget.ACTION_UNTOUCHED);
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
				Text.literal("§3✦ Custom 3D Area Dispatched! §bPlace: " + p + " §cRemove: " + r + " §7Untouched: " + u),
				true
			);
		}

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
		if (this.client != null) {
			this.client.setScreen(null);
		}
	}

	private boolean handleTypeListClick(double mouseX, double mouseY, int button) {
		if (button != GLFW.GLFW_MOUSE_BUTTON_1 || this.editor == null) {
			return false;
		}
		if (mouseX < this.listX || mouseX > this.listX + this.listW || mouseY < this.listY || mouseY > this.listY + this.listH) {
			return false;
		}
		List<Area3DEditorWidget.BlockTypeEntry> types = this.editor.getBlockTypes();
		if (types.size() > LIST_VISIBLE_ROWS && mouseX >= this.listX + this.listW - 7) {
			this.typeScrollbarDragging = true;
			updateTypeScrollFromMouseY(mouseY, types.size());
			return true;
		}
		int relY = (int) (mouseY - (this.listY + 1));
		int row = relY / LIST_ROW_HEIGHT;
		int idx = this.typeScrollOffset + row;
		if (idx >= 0 && idx < types.size()) {
			this.editor.toggleBlockTypeSelection(idx);
			refreshButtonLabels();
			return true;
		}
		return true;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			refreshButtonLabels();
			return true;
		}
		if (handleTypeListClick(mouseX, mouseY, button)) {
			return true;
		}
		if (this.editor != null && this.editor.mouseClicked(mouseX, mouseY, button, this.vpX, this.vpY, this.vpW, this.vpH, Screen.hasShiftDown(), resolveBrushState())) {
			refreshButtonLabels();
			return true;
		}
		return false;
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
		if (this.typeScrollbarDragging && this.editor != null) {
			updateTypeScrollFromMouseY(mouseY, this.editor.getBlockTypes().size());
			return true;
		}
		if (this.editor != null && this.editor.mouseDragged(mouseX, mouseY, button, deltaX, deltaY)) {
			refreshButtonLabels();
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (button == GLFW.GLFW_MOUSE_BUTTON_1 && this.typeScrollbarDragging) {
			this.typeScrollbarDragging = false;
			return true;
		}
		if (this.editor != null && this.editor.mouseReleased(button)) {
			refreshButtonLabels();
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	private void updateTypeScrollFromMouseY(double mouseY, int typeCount) {
		int maxScroll = Math.max(0, typeCount - LIST_VISIBLE_ROWS);
		float ratio = MathHelper.clamp((float) (mouseY - (this.listY + 2)) / Math.max(1, this.listH - 4), 0.0F, 1.0F);
		this.typeScrollOffset = Math.round(ratio * maxScroll);
	}

	private String trimText(String s, int maxWidth) {
		return this.textRenderer != null ? this.textRenderer.trimToWidth(s, maxWidth) : s;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		if (this.editor != null && mouseX >= this.listX && mouseX <= this.listX + this.listW
				&& mouseY >= this.listY && mouseY <= this.listY + this.listH) {
			int maxScroll = Math.max(0, this.editor.getBlockTypes().size() - LIST_VISIBLE_ROWS);
			int delta = verticalAmount > 0 ? -1 : (verticalAmount < 0 ? 1 : 0);
			this.typeScrollOffset = MathHelper.clamp(this.typeScrollOffset + delta, 0, maxScroll);
			return true;
		}
		if (this.editor != null && this.editor.mouseScrolled(mouseX, mouseY, verticalAmount, this.vpX, this.vpY, this.vpW, this.vpH)) {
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
		if (keyCode == GLFW.GLFW_KEY_R) {
			rotateBrushDirection();
			return true;
		}
		boolean cmdOrCtrl = Screen.hasControlDown()
			|| (net.minecraft.client.MinecraftClient.IS_SYSTEM_MAC
				? (modifiers & GLFW.GLFW_MOD_SUPER) != 0
				: (modifiers & GLFW.GLFW_MOD_CONTROL) != 0);
		if (cmdOrCtrl) {
			if (keyCode == GLFW.GLFW_KEY_Z) {
				if (Screen.hasShiftDown()) {
					performRedo();
				} else {
					performUndo();
				}
				return true;
			}
			if (keyCode == GLFW.GLFW_KEY_Y) {
				performRedo();
				return true;
			}
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	protected void applyBlur(float delta) {}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		this.renderBackground(context, mouseX, mouseY, delta);
		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + WINDOW_HEIGHT, 0xEE111822);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 22, 0xDD1B2A3A);
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal("§3✦ 3D AREA MODE EDITOR ✦"), this.width / 2, this.winY + 7, 0xFFFFFF);

		int sideX = this.winX + 290;
		int sideW = 156;
		int hoveredCell = this.editor != null ? this.editor.pickHoveredCell(mouseX, mouseY) : -1;

		if (this.dirBtn != null && this.halfBtn != null) {
			Block b = Registries.BLOCK.get(this.brushBlockId);
			BlockState bs = b != null ? b.getDefaultState() : null;
			boolean hasF = BlockOrientationHelper.hasFacing(bs);
			boolean hasH = BlockOrientationHelper.hasHalf(bs);
			this.dirBtn.visible = hasF;
			this.halfBtn.visible = hasH;
			if (hasF) {
				Direction playerLook = (this.client != null && this.client.player != null) ? this.client.player.getHorizontalFacing() : null;
				String label = "§e⟳ " + BlockOrientationHelper.formatFacingButtonLabel(bs, this.facing, playerLook);
				this.dirBtn.setMessage(Text.literal(trimText(label, 70)));
			}
			if (hasH) {
				String hLbl = BlockOrientationHelper.isPillar(bs)
					? (this.invertedHalf ? "§b⬍ Horiz" : "§b⬍ Vert")
					: (this.invertedHalf ? "§b⬍ Top" : "§b⬍ Bot");
				this.halfBtn.setMessage(Text.literal(hLbl));
			}
		}
		if (this.editor != null) {
			this.editor.render(context, this.textRenderer, this.vpX, this.vpY, this.vpW, this.vpH, hoveredCell);

			// Scannable Block Types list
			context.drawTextWithShadow(this.textRenderer, Text.literal("§7Block Types in Area:"), sideX, this.winY + 46, 0xAAAAAA);
			renderBlockTypeList(context, mouseX, mouseY);

			context.drawTextWithShadow(this.textRenderer, Text.literal("§7Replace / Fill With:"), sideX, this.winY + 134, 0xAAAAAA);

			int p = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
			int r = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
			int sel = this.editor.getSelectedCount();
			String summary = this.textRenderer.trimToWidth("§bPlace:" + p + " §cRm:" + r + (sel > 0 ? (" §eSel:" + sel) : ""), sideW);
			context.drawTextWithShadow(this.textRenderer, Text.literal(summary), sideX, this.winY + 271, 0xFFFFFF);
		}

		super.render(context, mouseX, mouseY, delta);

		if (hoveredCell >= 0 && this.editor != null) {
			List<Text> tip = this.editor.buildHoverTooltip(hoveredCell);
			if (!tip.isEmpty()) {
				context.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
			}
		}
	}

	private void renderBlockTypeList(DrawContext context, int mouseX, int mouseY) {
		context.fill(this.listX, this.listY, this.listX + this.listW, this.listY + this.listH, 0xFF0A1018);
		context.drawBorder(this.listX, this.listY, this.listW, this.listH, 0xFF2A3D54);

		List<Area3DEditorWidget.BlockTypeEntry> types = this.editor.getBlockTypes();
		if (types.isEmpty()) {
			String empty = this.textRenderer.trimToWidth("§8Only Air in selection", this.listW - 10);
			context.drawTextWithShadow(this.textRenderer, Text.literal(empty), this.listX + 6, this.listY + 28, 0x888888);
			return;
		}

		int maxScroll = Math.max(0, types.size() - LIST_VISIBLE_ROWS);
		this.typeScrollOffset = MathHelper.clamp(this.typeScrollOffset, 0, maxScroll);

		boolean hasBar = types.size() > LIST_VISIBLE_ROWS;
		int contentW = hasBar ? (this.listW - 7) : (this.listW - 2);

		context.enableScissor(this.listX + 1, this.listY + 1, this.listX + this.listW - 1, this.listY + this.listH - 1);
		for (int i = 0; i < LIST_VISIBLE_ROWS; i++) {
			int idx = this.typeScrollOffset + i;
			if (idx >= types.size()) break;
			Area3DEditorWidget.BlockTypeEntry entry = types.get(idx);
			int rowY = this.listY + 1 + (i * LIST_ROW_HEIGHT);
			boolean hovered = mouseX >= this.listX + 1 && mouseX < this.listX + contentW
				&& mouseY >= rowY && mouseY < rowY + LIST_ROW_HEIGHT;

			if (entry.checked) {
				context.fill(this.listX + 1, rowY, this.listX + 1 + contentW, rowY + LIST_ROW_HEIGHT, hovered ? 0x55FFD54F : 0x33FFD54F);
			} else if (hovered) {
				context.fill(this.listX + 1, rowY, this.listX + 1 + contentW, rowY + LIST_ROW_HEIGHT, 0x33FFFFFF);
			}

			String box = entry.checked ? "§e☑" : "§7☐";
			context.drawTextWithShadow(this.textRenderer, Text.literal(box), this.listX + 4, rowY + 5, 0xFFFFFF);

			Item item = entry.block.asItem();
			if (item == Items.AIR) {
				if (entry.block == Blocks.WATER) item = Items.WATER_BUCKET;
				else if (entry.block == Blocks.LAVA) item = Items.LAVA_BUCKET;
			}
			int textStartX = this.listX + 29;
			if (item != null && item != Items.AIR) {
				context.getMatrices().push();
				context.getMatrices().translate(this.listX + 15, rowY + 3, 0);
				context.getMatrices().scale(0.75F, 0.75F, 1.0F);
				context.drawItem(new ItemStack(item), 0, 0);
				context.getMatrices().pop();
			} else {
				int swatchCol = 0xFF000000 | (this.editor.resolveRealBlockColor(entry.block.getDefaultState(), 0, BlockPos.ORIGIN) & 0xFFFFFF);
				context.fill(this.listX + 16, rowY + 4, this.listX + 26, rowY + 14, swatchCol);
				context.drawBorder(this.listX + 16, rowY + 4, 10, 10, 0xFF475569);
			}

			String countStr = "§7(" + entry.count + ")";
			int countW = this.textRenderer.getWidth(countStr);
			int nameMaxW = Math.max(20, (this.listX + contentW - 4) - textStartX - countW - 3);
			String trimmedName = this.textRenderer.trimToWidth(entry.displayName, nameMaxW);
			context.drawTextWithShadow(this.textRenderer, Text.literal((entry.checked ? "§e" : "§f") + trimmedName), textStartX, rowY + 5, 0xFFFFFF);
			context.drawTextWithShadow(this.textRenderer, Text.literal(countStr), this.listX + contentW - countW - 3, rowY + 5, 0xAAAAAA);
		}
		context.disableScissor();

		if (hasBar) {
			int trackX = this.listX + this.listW - 5;
			int trackY = this.listY + 2;
			int trackH = this.listH - 4;
			context.fill(trackX, trackY, trackX + 3, trackY + trackH, 0xFF1A2636);
			int thumbH = Math.max(10, (trackH * LIST_VISIBLE_ROWS) / types.size());
			int thumbY = trackY + ((trackH - thumbH) * this.typeScrollOffset) / maxScroll;
			context.fill(trackX, thumbY, trackX + 3, thumbY + thumbH, 0xFF38BDF8);
		}
	}

	@Override
	public void close() {
		if (this.client != null) {
			this.client.setScreen(this.parentModal);
		}
	}

	@Override
	public boolean shouldPause() {
		return false;
	}
}
