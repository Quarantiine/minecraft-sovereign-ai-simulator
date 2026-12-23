package com.example.client.gui;

import com.example.client.renderer.ClientPatrolRouteTracker;
import com.example.patrol.PatrolRoute;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.tooltip.Tooltip;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.sound.SoundEvents;
import net.minecraft.text.OrderedText;
import net.minecraft.text.Text;
import net.minecraft.util.Language;
import org.lwjgl.glfw.GLFW;

/**
 * Unblurred searchable modal for browsing, filtering, selecting, unselecting,
 * and editing saved {@link PatrolRoute} entries by name, hex color, ID, or mode.
 */
public class PatrolRouteSearchModalScreen extends Screen {

	public static final int WINDOW_WIDTH = 368;
	public static final int WINDOW_HEIGHT = 252;
	public static final int PAGE_SIZE = 5;
	private static final int ROW_HEIGHT = 28;

	private record RowWidgets(ButtonWidget selectBtn, ButtonWidget editBtn) {}

	private final CommandScepterScreen parentScreen;
	private String searchQuery = "";
	private int page = 0;

	private List<PatrolRoute> allRoutes = List.of();
	private List<PatrolRoute> filteredRoutes = List.of();

	private TextFieldWidget searchField;
	private ButtonWidget clearSearchBtn;
	private ButtonWidget prevPageBtn;
	private ButtonWidget nextPageBtn;
	private ButtonWidget unselectActiveBtn;
	private ButtonWidget closeBtn;
	private final List<RowWidgets> rowWidgets = new ArrayList<>();

	private int winX;
	private int winY;

	public PatrolRouteSearchModalScreen(CommandScepterScreen parentScreen) {
		super(Text.literal("Search Patrol Routes"));
		this.parentScreen = parentScreen;
	}

	/**
	 * Filters patrol routes by case-insensitive match against route name,
	 * hex color code (with or without {@code #}), route ID / 1-based label, or patrol mode.
	 */
	public static List<PatrolRoute> filterRoutes(List<PatrolRoute> routes, String query) {
		if (routes == null || routes.isEmpty()) {
			return List.of();
		}
		if (query == null || query.isBlank()) {
			return new ArrayList<>(routes);
		}
		String needle = query.trim().toLowerCase(Locale.ROOT);
		String needleNoHash = needle.startsWith("#") ? needle.substring(1) : needle;
		List<PatrolRoute> matches = new ArrayList<>();
		for (PatrolRoute route : routes) {
			if (route == null) {
				continue;
			}
			String name = route.name() != null ? route.name().toLowerCase(Locale.ROOT) : "";
			String hex = PatrolRoute.toHexCode(route.colorRgb()).toLowerCase(Locale.ROOT);
			String hexNoHash = hex.startsWith("#") ? hex.substring(1) : hex;
			String idStr = String.valueOf(route.routeId());
			String displayNum = String.valueOf(route.routeId() + 1);
			String routeLabel = "route " + displayNum;
			String hashLabel = "#" + displayNum;
			String modeName = route.patrolMode() != null
				? route.patrolMode().getDisplayName().toLowerCase(Locale.ROOT)
				: "";
			String modeEnum = route.patrolMode() != null
				? route.patrolMode().name().toLowerCase(Locale.ROOT)
				: "";

			if (name.contains(needle)
				|| hex.contains(needle)
				|| (!needleNoHash.isEmpty() && hexNoHash.contains(needleNoHash))
				|| idStr.equals(needleNoHash)
				|| displayNum.equals(needleNoHash)
				|| routeLabel.contains(needle)
				|| hashLabel.contains(needle)
				|| modeName.contains(needle)
				|| modeEnum.contains(needle)) {
				matches.add(route);
			}
		}
		return matches;
	}

	@Override
	protected void init() {
		super.init();
		this.rowWidgets.clear();
		this.winX = (this.width - WINDOW_WIDTH) / 2;
		this.winY = (this.height - WINDOW_HEIGHT) / 2;

		int searchY = this.winY + 29;
		this.searchField = new TextFieldWidget(
			this.textRenderer,
			this.winX + 12,
			searchY,
			WINDOW_WIDTH - 46,
			18,
			Text.literal("Search patrol routes")
		);
		this.searchField.setMaxLength(48);
		this.searchField.setPlaceholder(Text.literal("§8Search name, #color, route #, loop or ping..."));
		this.searchField.setText(this.searchQuery);
		this.searchField.setChangedListener(q -> {
			this.searchQuery = q != null ? q : "";
			this.page = 0;
			refreshRoutes();
		});
		this.addSelectableChild(this.searchField);
		this.setFocused(this.searchField);

		this.clearSearchBtn = ButtonWidget.builder(Text.literal("§7✕"), b -> {
			if (this.searchField != null) {
				this.searchField.setText("");
			}
		})
			.dimensions(this.winX + WINDOW_WIDTH - 30, searchY, 18, 18)
			.tooltip(Tooltip.of(Text.literal("Clear Search")))
			.build();
		this.addDrawableChild(this.clearSearchBtn);

		int listStartY = this.winY + 64;
		for (int i = 0; i < PAGE_SIZE; i++) {
			final int slot = i;
			int ry = listStartY + i * ROW_HEIGHT;
			ButtonWidget selectBtn = ButtonWidget.builder(Text.literal("§aSelect"), b -> toggleOrSelectRow(slot))
				.dimensions(this.winX + WINDOW_WIDTH - 106, ry + 5, 68, 18)
				.build();
			ButtonWidget editBtn = ButtonWidget.builder(Text.literal("§e✎"), b -> editRow(slot))
				.dimensions(this.winX + WINDOW_WIDTH - 34, ry + 5, 20, 18)
				.tooltip(Tooltip.of(Text.literal("§e✎ Edit Route\n§7Configure name, hex color, and mode.")))
				.build();
			this.rowWidgets.add(new RowWidgets(selectBtn, editBtn));
			this.addDrawableChild(selectBtn);
			this.addDrawableChild(editBtn);
		}

		int footerY = this.winY + WINDOW_HEIGHT - 28;
		this.prevPageBtn = ButtonWidget.builder(Text.literal("◀"), b -> {
			if (this.page > 0) {
				this.page--;
				updateRowWidgets();
			}
		})
			.dimensions(this.winX + 12, footerY, 22, 18)
			.tooltip(Tooltip.of(Text.literal("Previous Page")))
			.build();
		this.addDrawableChild(this.prevPageBtn);

		this.nextPageBtn = ButtonWidget.builder(Text.literal("▶"), b -> {
			int totalPages = getTotalPages();
			if (this.page + 1 < totalPages) {
				this.page++;
				updateRowWidgets();
			}
		})
			.dimensions(this.winX + 86, footerY, 22, 18)
			.tooltip(Tooltip.of(Text.literal("Next Page")))
			.build();
		this.addDrawableChild(this.nextPageBtn);

		this.unselectActiveBtn = ButtonWidget.builder(Text.literal("§7Unselect Active"), b -> unselectActive())
			.dimensions(this.winX + WINDOW_WIDTH - 174, footerY, 100, 18)
			.tooltip(Tooltip.of(Text.literal("§7Unselect Active Route\n§8Clears the active patrol route so no route is armed.")))
			.build();
		this.addDrawableChild(this.unselectActiveBtn);

		this.closeBtn = ButtonWidget.builder(Text.literal("✕ Close"), b -> this.close())
			.dimensions(this.winX + WINDOW_WIDTH - 70, footerY, 58, 18)
			.build();
		this.addDrawableChild(this.closeBtn);

		refreshRoutes();
	}

	private int getTotalPages() {
		return Math.max(1, (this.filteredRoutes.size() + PAGE_SIZE - 1) / PAGE_SIZE);
	}

	private int getActiveRouteId() {
		return this.parentScreen != null ? this.parentScreen.getActivePatrolRouteId() : -1;
	}

	private void refreshRoutes() {
		if (this.parentScreen != null) {
			this.parentScreen.reconcileActiveRouteAfterExternalChange();
		}
		this.allRoutes = ClientPatrolRouteTracker.getAllRoutesList();
		this.filteredRoutes = filterRoutes(this.allRoutes, this.searchQuery);
		int totalPages = getTotalPages();
		if (this.page >= totalPages) {
			this.page = totalPages - 1;
		}
		if (this.page < 0) {
			this.page = 0;
		}
		updateRowWidgets();
	}

	private PatrolRoute getVisibleRoute(int slot) {
		int idx = this.page * PAGE_SIZE + slot;
		return (idx >= 0 && idx < this.filteredRoutes.size()) ? this.filteredRoutes.get(idx) : null;
	}

	private void updateRowWidgets() {
		if (this.clearSearchBtn != null) {
			this.clearSearchBtn.active = !this.searchQuery.isEmpty();
		}
		int totalPages = getTotalPages();
		if (this.prevPageBtn != null) {
			this.prevPageBtn.active = this.page > 0;
		}
		if (this.nextPageBtn != null) {
			this.nextPageBtn.active = (this.page + 1) < totalPages;
		}
		int activeId = getActiveRouteId();
		if (this.unselectActiveBtn != null) {
			this.unselectActiveBtn.active = activeId >= 0;
		}

		for (int i = 0; i < this.rowWidgets.size(); i++) {
			RowWidgets rw = this.rowWidgets.get(i);
			PatrolRoute route = getVisibleRoute(i);
			if (route == null) {
				rw.selectBtn.visible = false;
				rw.editBtn.visible = false;
			} else {
				boolean isActive = (activeId >= 0 && route.routeId() == activeId);
				rw.selectBtn.visible = true;
				rw.selectBtn.active = true;
				rw.selectBtn.setMessage(Text.literal(isActive ? "§eUnselect" : "§aSelect"));
				rw.selectBtn.setTooltip(Tooltip.of(Text.literal(
					isActive
						? ("§eUnselect \"" + route.name() + "\"\n§7Clears this route from the active patrol channel.")
						: ("§aSelect \"" + route.name() + "\"\n§7Arms this route for waypoints and minion patrol assignment.")
				)));
				rw.editBtn.visible = true;
				rw.editBtn.active = true;
			}
		}
	}

	private void toggleOrSelectRow(int slot) {
		PatrolRoute route = getVisibleRoute(slot);
		if (route == null || this.parentScreen == null) {
			return;
		}
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 1.0F));
		}
		if (getActiveRouteId() == route.routeId()) {
			this.parentScreen.unselectActiveRoute();
			updateRowWidgets();
		} else {
			this.parentScreen.selectActiveRoute(route.routeId());
			this.close();
		}
	}

	private void editRow(int slot) {
		PatrolRoute route = getVisibleRoute(slot);
		if (route == null || this.client == null) {
			return;
		}
		this.client.setScreen(new PatrolRouteEditModalScreen(route, false, this));
	}

	private void unselectActive() {
		if (this.parentScreen == null || getActiveRouteId() < 0) {
			return;
		}
		if (this.client != null) {
			this.client.getSoundManager().play(PositionedSoundInstance.master(SoundEvents.UI_BUTTON_CLICK, 0.9F));
		}
		this.parentScreen.unselectActiveRoute();
		updateRowWidgets();
	}

	private OrderedText trimStyled(String legacyText, int maxWidth) {
		return Language.getInstance().reorder(this.textRenderer.trimToWidth(Text.literal(legacyText), maxWidth));
	}

	@Override
	protected void applyBlur(float delta) {
		// Keep modal crisp with no blur post-processing
	}

	@Override
	public void renderBackground(DrawContext context, int mouseX, int mouseY, float delta) {
	}

	@Override
	public void render(DrawContext context, int mouseX, int mouseY, float delta) {
		context.fill(0, 0, this.width, this.height, 0xA0000000);

		context.fill(this.winX, this.winY, this.winX + WINDOW_WIDTH, this.winY + WINDOW_HEIGHT, 0xF510141E);
		context.drawBorder(this.winX, this.winY, WINDOW_WIDTH, WINDOW_HEIGHT, 0xFF00E5FF);
		context.fill(this.winX + 1, this.winY + 1, this.winX + WINDOW_WIDTH - 1, this.winY + 24, 0xFF172130);

		context.drawTextWithShadow(
			this.textRenderer,
			Text.literal("§b🔍 Search Patrol Routes"),
			this.winX + 10,
			this.winY + 7,
			0xFFFFFF
		);

		String countText = "§e" + this.allRoutes.size() + "§7 route" + (this.allRoutes.size() == 1 ? "" : "s");
		int countW = this.textRenderer.getWidth(countText);
		context.drawTextWithShadow(this.textRenderer, countText, this.winX + WINDOW_WIDTH - countW - 10, this.winY + 7, 0xFFD700);

		if (this.searchField != null) {
			this.searchField.render(context, mouseX, mouseY, delta);
		}

		int activeId = getActiveRouteId();
		PatrolRoute activeRoute = activeId >= 0 ? ClientPatrolRouteTracker.getRoute(activeId) : null;
		String activeText = activeRoute != null
			? ("§aActive: §f" + activeRoute.name())
			: "§8Active: None (Unselected)";
		String summary = this.searchQuery.isBlank()
			? ("§7Showing §f" + this.filteredRoutes.size() + "§7  •  " + activeText)
			: ("§7Matches: §f" + this.filteredRoutes.size() + "§7/" + this.allRoutes.size() + "  •  " + activeText);
		context.drawTextWithShadow(this.textRenderer, trimStyled(summary, WINDOW_WIDTH - 24), this.winX + 12, this.winY + 52, 0xCCCCCC);

		int listX = this.winX + 12;
		int listY = this.winY + 64;
		int listW = WINDOW_WIDTH - 24;
		int listH = PAGE_SIZE * ROW_HEIGHT;
		context.fill(listX, listY, listX + listW, listY + listH, 0x880B0E15);
		context.drawBorder(listX, listY, listW, listH, 0x60444B57);

		if (this.filteredRoutes.isEmpty()) {
			String emptyMsg = this.allRoutes.isEmpty()
				? "§7No patrol routes created yet."
				: ("§eNo routes matching \"" + this.textRenderer.trimToWidth(this.searchQuery, 120) + "\".");
			context.drawCenteredTextWithShadow(
				this.textRenderer,
				Text.literal(emptyMsg),
				this.winX + WINDOW_WIDTH / 2,
				listY + listH / 2 - 4,
				0xAAAAAA
			);
		} else {
			for (int i = 0; i < PAGE_SIZE; i++) {
				PatrolRoute route = getVisibleRoute(i);
				if (route == null) {
					continue;
				}
				int ry = listY + i * ROW_HEIGHT;
				boolean isActive = (activeId >= 0 && route.routeId() == activeId);
				boolean hovered = mouseX >= listX && mouseX < listX + listW && mouseY >= ry && mouseY < ry + ROW_HEIGHT;

				if (isActive) {
					context.fill(listX + 1, ry + 1, listX + listW - 1, ry + ROW_HEIGHT - 1, 0x33104F5B);
				} else if (hovered) {
					context.fill(listX + 1, ry + 1, listX + listW - 1, ry + ROW_HEIGHT - 1, 0x22FFFFFF);
				}
				if (i < PAGE_SIZE - 1) {
					context.fill(listX + 4, ry + ROW_HEIGHT - 1, listX + listW - 4, ry + ROW_HEIGHT, 0x44334155);
				}

				int swatchX = listX + 6;
				int swatchY = ry + 9;
				int swatchColor = 0xFF000000 | (route.colorRgb() & 0xFFFFFF);
				context.fill(swatchX, swatchY, swatchX + 10, swatchY + 10, swatchColor);
				context.drawBorder(swatchX, swatchY, 10, 10, isActive ? 0xFFFFFFFF : 0xAA000000);

				int textX = swatchX + 16;
				int maxTextW = listW - 122;
				String hex = PatrolRoute.toHexCode(route.colorRgb());
				String titleLine = (isActive ? "§b▶ §f" : "§f") + route.name() + " §8" + hex + " (#" + (route.routeId() + 1) + ")";
				context.drawTextWithShadow(this.textRenderer, trimStyled(titleLine, maxTextW), textX, ry + 4, 0xFFFFFF);

				int wpCount = route.waypoints().size();
				String wpLabel = wpCount == 0 ? "§8Empty" : ("§e" + wpCount + "§7 pt" + (wpCount == 1 ? "" : "s"));
				String modeLabel = route.patrolMode() == PatrolRoute.PatrolMode.LOOP ? "§bLoop" : "§6Ping-Pong";
				String statusSuffix = isActive ? " §8• §aActive" : "";
				String subtitle = wpLabel + " §8• " + modeLabel + statusSuffix;
				context.drawTextWithShadow(this.textRenderer, trimStyled(subtitle, maxTextW), textX, ry + 15, 0xAAAAAA);
			}
		}

		int footerY = this.winY + WINDOW_HEIGHT - 28;
		String pageLabel = "§7P." + (this.page + 1) + "/" + getTotalPages();
		context.drawCenteredTextWithShadow(this.textRenderer, Text.literal(pageLabel), this.winX + 60, footerY + 5, 0xAAAAAA);

		super.render(context, mouseX, mouseY, delta);
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double horizontalAmount, double verticalAmount) {
		int totalPages = getTotalPages();
		if (totalPages > 1) {
			if (verticalAmount < 0 && this.page + 1 < totalPages) {
				this.page++;
				updateRowWidgets();
				return true;
			}
			if (verticalAmount > 0 && this.page > 0) {
				this.page--;
				updateRowWidgets();
				return true;
			}
		}
		return super.mouseScrolled(mouseX, mouseY, horizontalAmount, verticalAmount);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			this.close();
			return true;
		}
		if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) && !this.filteredRoutes.isEmpty()) {
			toggleOrSelectRow(0);
			return true;
		}
		return super.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public void close() {
		if (this.client != null) {
			if (this.parentScreen != null) {
				this.parentScreen.reconcileActiveRouteAfterExternalChange();
				this.parentScreen.refreshButtonLabels();
				this.client.setScreen(this.parentScreen);
			} else {
				this.client.setScreen(null);
			}
		}
	}
}
