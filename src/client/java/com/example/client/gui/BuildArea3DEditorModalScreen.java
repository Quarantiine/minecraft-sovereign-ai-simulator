package com.example.client.gui;

import com.example.blueprint.BlockOrientationHelper;
import com.example.client.network.ModClientNetworking;
import com.example.client.renderer.ClientBuildCaptureTracker;
import com.example.item.custom.CommandScepterItem;
import com.example.network.StartCustomAreaEditPayload;
import java.util.List;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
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
 * Interactive 3D Area Mode Editor modal launched from {@link BuildAreaConfirmModalScreen}.
 * Allows commanders to inspect the live selected volume in 3D, select/multi-select individual
 * voxels or sub-boxes (including air slices), and assign Place / Leave Untouched / Remove (Air)
 * per cell before dispatching construction.
 */
public class BuildArea3DEditorModalScreen extends Screen {

	private static final int WINDOW_WIDTH = 436;
	private static final int WINDOW_HEIGHT = 276;

	private final BuildAreaConfirmModalScreen parentModal;
	private final BlockPos pos1;
	private final BlockPos pos2;
	private final ItemStack scepterStack;

	private Identifier brushBlockId;
	private Direction facing;
	private boolean invertedHalf;
	private Area3DEditorWidget editor;

	private int winX, winY, vpX, vpY, vpW, vpH;

	private ButtonWidget toolBtn;
	private ButtonWidget showAirBtn;
	private ButtonWidget sliceDownBtn;
	private ButtonWidget sliceAllBtn;
	private ButtonWidget sliceUpBtn;
	private ButtonWidget pickBlockBtn;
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
		}

		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;
		this.vpX = this.winX + 10;
		this.vpY = this.winY + 26;
		this.vpW = 266;
		this.vpH = 212;

		int sideX = this.winX + 284;
		int sideW = 142;

		// Tool cycle + Show Air
		this.toolBtn = ButtonWidget.builder(Text.literal(""), b -> {
			Area3DEditorWidget.Tool[] tools = Area3DEditorWidget.Tool.values();
			this.editor.setActiveTool(tools[(this.editor.getActiveTool().ordinal() + 1) % tools.length]);
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 26, sideW, 18)
			.tooltip(Tooltip.of(Text.literal("Cycle interaction tool:\nSelect / Box 2-Pt / 1-Click Untouched / 1-Click Place / 1-Click Remove")))
			.build();
		this.addDrawableChild(this.toolBtn);

		// Y-slice + Air toggle row
		this.sliceDownBtn = ButtonWidget.builder(Text.literal("▼"), b -> {
			this.editor.stepSlice(-1);
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 48, 22, 16).tooltip(Tooltip.of(Text.literal("Lower Y-slice"))).build();
		this.addDrawableChild(this.sliceDownBtn);

		this.sliceAllBtn = ButtonWidget.builder(Text.literal("All"), b -> {
			this.editor.resetSlice();
			refreshButtonLabels();
		}).dimensions(sideX + 24, this.winY + 48, 30, 16).tooltip(Tooltip.of(Text.literal("Show all Y layers"))).build();
		this.addDrawableChild(this.sliceAllBtn);

		this.sliceUpBtn = ButtonWidget.builder(Text.literal("▲"), b -> {
			this.editor.stepSlice(1);
			refreshButtonLabels();
		}).dimensions(sideX + 56, this.winY + 48, 22, 16).tooltip(Tooltip.of(Text.literal("Raise Y-slice"))).build();
		this.addDrawableChild(this.sliceUpBtn);

		this.showAirBtn = ButtonWidget.builder(Text.literal(""), b -> {
			this.editor.toggleShowAirCells();
			refreshButtonLabels();
		}).dimensions(sideX + 82, this.winY + 48, 60, 16)
			.tooltip(Tooltip.of(Text.literal("Toggle air voxel outlines on active layer")))
			.build();
		this.addDrawableChild(this.showAirBtn);

		// Selection presets
		this.addDrawableChild(ButtonWidget.builder(Text.literal("All"), b -> this.editor.selectAll())
			.dimensions(sideX, this.winY + 78, 34, 16).tooltip(Tooltip.of(Text.literal("Select all cells"))).build());
		this.addDrawableChild(ButtonWidget.builder(Text.literal("Solid"), b -> this.editor.selectSolidWorld())
			.dimensions(sideX + 36, this.winY + 78, 36, 16).tooltip(Tooltip.of(Text.literal("Select existing solid blocks"))).build());
		this.addDrawableChild(ButtonWidget.builder(Text.literal("Air"), b -> this.editor.selectAirWorld())
			.dimensions(sideX + 74, this.winY + 78, 30, 16).tooltip(Tooltip.of(Text.literal("Select air cells"))).build());
		this.addDrawableChild(ButtonWidget.builder(Text.literal("Clear"), b -> this.editor.clearSelection())
			.dimensions(sideX + 106, this.winY + 78, 36, 16).tooltip(Tooltip.of(Text.literal("Clear selection"))).build());

		// Apply actions to selection
		this.addDrawableChild(ButtonWidget.builder(Text.literal("§b✔ Place on Sel"), b -> {
			this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_PLACE, resolveBrushState());
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 100, sideW, 17).tooltip(Tooltip.of(Text.literal("Set selected cells to Place chosen block"))).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7✖ Leave Untouched"), b -> {
			this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_UNTOUCHED, null);
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 119, sideW, 17).tooltip(Tooltip.of(Text.literal("Protect selected cells so minions skip them"))).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§c🗑 Remove (Air)"), b -> {
			this.editor.applyActionToSelection(Area3DEditorWidget.ACTION_REMOVE, null);
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 138, sideW, 17).tooltip(Tooltip.of(Text.literal("Mark selected cells to be cleared to Air"))).build());

		// Bulk volume presets
		this.addDrawableChild(ButtonWidget.builder(Text.literal("Fill Air"), b -> {
			this.editor.fillAirOnly(resolveBrushState());
			refreshButtonLabels();
		}).dimensions(sideX, this.winY + 162, 69, 16).tooltip(Tooltip.of(Text.literal("Place only in Air; leave existing solid blocks untouched"))).build());

		this.addDrawableChild(ButtonWidget.builder(Text.literal("Reset Fill"), b -> {
			this.editor.applyActionToAll(Area3DEditorWidget.ACTION_PLACE, resolveBrushState());
			refreshButtonLabels();
		}).dimensions(sideX + 73, this.winY + 162, 69, 16).tooltip(Tooltip.of(Text.literal("Reset entire volume to Place"))).build());

		// Brush block selector
		this.pickBlockBtn = ButtonWidget.builder(Text.literal(""), b -> openBrushPicker())
			.dimensions(sideX, this.winY + 184, sideW, 18)
			.tooltip(Tooltip.of(Text.literal("Pick block for Place tool & selection")))
			.build();
		this.addDrawableChild(this.pickBlockBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("↺ Reset Camera"), b -> this.editor.resetCamera())
			.dimensions(sideX, this.winY + 206, sideW, 16).build());

		// Bottom action bar
		int botY = this.winY + WINDOW_HEIGHT - 26;
		this.confirmBtn = ButtonWidget.builder(Text.literal("§a✔ Build Custom Area"), b -> confirmAndBuild())
			.dimensions(this.winX + 10, botY, 150, 18)
			.tooltip(Tooltip.of(Text.literal("Dispatch minions to execute custom Place & Remove edits")))
			.build();
		this.addDrawableChild(this.confirmBtn);

		this.addDrawableChild(ButtonWidget.builder(Text.literal("§7Back"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 80, botY, 70, 18)
			.build());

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
				refreshButtonLabels();
			}
		}, true));
	}

	private void refreshButtonLabels() {
		if (this.toolBtn != null && this.editor != null) {
			this.toolBtn.setMessage(Text.literal("§eTool: §f" + this.editor.getActiveTool().getLabel()));
		}
		if (this.showAirBtn != null && this.editor != null) {
			this.showAirBtn.setMessage(Text.literal(this.editor.isShowAirCells() ? "§bAir:ON" : "§7Air:OFF"));
		}
		if (this.pickBlockBtn != null) {
			Block b = Registries.BLOCK.get(this.brushBlockId);
			String name = b != null ? b.getName().getString() : this.brushBlockId.toString();
			if (name.length() > 16) name = name.substring(0, 14) + "…";
			this.pickBlockBtn.setMessage(Text.literal("§b🔍 " + name));
		}
		if (this.confirmBtn != null && this.editor != null) {
			int placeCount = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
			int removeCount = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
			this.confirmBtn.active = (placeCount + removeCount) > 0;
		}
	}

	private void confirmAndBuild() {
		if (this.editor == null) return;
		int p = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
		int r = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
		if (p == 0 && r == 0) {
			if (this.client != null && this.client.player != null) {
				this.client.player.sendMessage(
					Text.literal("§e⚠ Nothing selected to Place or Remove — mark blocks before confirming!"),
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

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (super.mouseClicked(mouseX, mouseY, button)) {
			refreshButtonLabels();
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
		if (this.editor != null && this.editor.mouseDragged(deltaX, deltaY)) {
			return true;
		}
		return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (this.editor != null && this.editor.mouseReleased(button)) {
			return true;
		}
		return super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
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

		int hoveredCell = this.editor != null ? this.editor.pickHoveredCell(mouseX, mouseY) : -1;
		if (this.editor != null) {
			this.editor.render(context, this.textRenderer, this.vpX, this.vpY, this.vpW, this.vpH, hoveredCell);
			int p = this.editor.countByAction(Area3DEditorWidget.ACTION_PLACE);
			int r = this.editor.countByAction(Area3DEditorWidget.ACTION_REMOVE);
			int u = this.editor.countByAction(Area3DEditorWidget.ACTION_UNTOUCHED);
			int sel = this.editor.getSelectedCount();
			String summary = "§bP:" + p + " §cR:" + r + " §7U:" + u + (sel > 0 ? (" §eSel:" + sel) : "");
			context.drawTextWithShadow(this.textRenderer, Text.literal(summary), this.winX + 284, this.winY + 228, 0xFFFFFF);
		}

		context.drawTextWithShadow(this.textRenderer, Text.literal("§7Select Voxels:"), this.winX + 284, this.winY + 68, 0xAAAAAA);

		super.render(context, mouseX, mouseY, delta);

		if (hoveredCell >= 0 && this.editor != null) {
			List<Text> tip = this.editor.buildHoverTooltip(hoveredCell);
			if (!tip.isEmpty()) {
				context.drawTooltip(this.textRenderer, tip, mouseX, mouseY);
			}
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
