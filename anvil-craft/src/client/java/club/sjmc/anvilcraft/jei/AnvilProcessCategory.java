package club.sjmc.anvilcraft.jei;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import mezz.jei.api.helpers.IJeiHelpers;
import mezz.jei.api.ingredients.IIngredientRenderer;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Blocks;

final class AnvilProcessCategory implements IRecipeCategory<AnvilJeiRecipe> {
	private static final int WIDTH = 162;
	private static final int HEIGHT = 64;

	// 箭头位置。
	private static final int ARROW_X = 72;
	private static final int ARROW_Y = 30;

	// 图标尺寸：JEI 槽位网格中的物品图标 16px，方块图标 24px（含铁砧）。
	private static final int ITEM_ICON_SIZE = 16;
	private static final int BLOCK_SIZE = 24;

	// 24px 方块图标的最终像素列坐标（在 16px 槽位网格上居中）。
	private static final int INPUT_COLUMN_X = 38;
	private static final int RESULT_COLUMN_X = 104;

	// 24px 方块图标的最终像素行坐标；相邻行重叠 12px 以呈现堆叠效果。
	private static final int ANVIL_ROW_Y = 8;
	private static final int TOP_ROW_Y = 20;
	private static final int BOTTOM_ROW_Y = 32;

	// 铁砧下落距离。
	private static final int STACKED_DROP_DISTANCE = 8;
	private static final int SINGLE_DROP_DISTANCE = 16;

	// 物品输入槽（item_inject）。
	private static final int ITEM_SLOT_X = 14;
	private static final int ITEM_SLOT_Y = 36;

	private final IRecipeType<AnvilJeiRecipe> type;
	private final Component title;
	private final IDrawable icon;
	private final IJeiHelpers helpers;
	private final Layout layout;

	AnvilProcessCategory(IJeiHelpers helpers, IRecipeType<AnvilJeiRecipe> type, String titleKey, Layout layout) {
		this.type = type;
		this.title = Component.translatable(titleKey);
		this.helpers = helpers;
		this.icon = helpers.getGuiHelper().createDrawableItemLike(Blocks.ANVIL);
		this.layout = layout;
	}

	@Override
	public IRecipeType<AnvilJeiRecipe> getRecipeType() {
		return type;
	}

	@Override
	public Component getTitle() {
		return title;
	}

	@Override
	public int getWidth() {
		return WIDTH;
	}

	@Override
	public int getHeight() {
		return HEIGHT;
	}

	@Override
	public IDrawable getIcon() {
		return icon;
	}

	@Override
	public boolean needsRecipeBorder() {
		return true;
	}

	@Override
	public void setRecipe(IRecipeLayoutBuilder builder, AnvilJeiRecipe recipe, IFocusGroup focuses) {
		var icons = layout.icons(recipe);
		for (int i = 0; i < icons.size(); i++) {
			Icon icon = icons.get(i);
			if (icon.role != null && !icon.stacks.isEmpty())
				addBlockSlot(builder, icon, blockSlotName(i));
		}
		if (!recipe.itemInput().isEmpty())
			builder.addInputSlot(ITEM_SLOT_X, ITEM_SLOT_Y)
			    .addItemStacks(recipe.itemInput())
			    .setStandardSlotBackground();
	}

	@Override
	public void createRecipeExtras(IRecipeExtrasBuilder builder, AnvilJeiRecipe recipe, IFocusGroup focuses) {
		builder.addRecipeArrowWidget().setPosition(ARROW_X, ARROW_Y);
		var layers = new ArrayList<StackLayer>();
		var slots = new ArrayList<IRecipeSlotDrawable>();
		var icons = layout.icons(recipe);
		for (int i = 0; i < icons.size(); i++) {
			Icon icon = icons.get(i);
			if (icon.role == null) {
				layers.add(new StackLayer(icon, null));
			} else {
				builder.getRecipeSlots().findSlotByName(blockSlotName(i)).ifPresent(slot -> {
					layers.add(new StackLayer(icon, slot));
					slots.add(slot);
				});
			}
		}
		// 先绘制底层方块，铁砧停在落定位置时也要保证不被遮挡。
		layers.sort(Comparator.comparingInt((StackLayer layer) -> layer.icon.y).reversed());
		builder.addSlottedWidget(new BlockStackWidget(List.copyOf(layers)), slots);
	}

	private static String blockSlotName(int index) { return "block_" + index; }

	private static int fallingOffset(int dropDistance) {
		long phase = System.currentTimeMillis() % 1250L;
		if (phase >= 500L)
			return 0;
		double progress = phase / 500.0;
		return (int)Math.round(-dropDistance * (1.0 - progress) * (1.0 - progress));
	}

	private static Icon block(List<ItemStack> stacks, int x, int y, RecipeIngredientRole role) {
		return new Icon(stacks, x, y, BLOCK_SIZE, false, 0, role);
	}

	private void addBlockSlot(IRecipeLayoutBuilder builder, Icon icon, String name) {
		var slot = builder.addSlot(icon.role, icon.x, icon.y).setSlotName(name).addItemStacks(icon.stacks);
		if (icon.size != ITEM_ICON_SIZE) {
			var renderer = helpers.getIngredientManager().getIngredientRenderer(VanillaTypes.ITEM_STACK);
			slot.setCustomRenderer(VanillaTypes.ITEM_STACK, new ScaledItemRenderer(renderer, icon.size));
		}
	}

	private static Icon anvil(int x, int y, boolean falling, int dropDistance) {
		return new Icon(List.of(new ItemStack(Blocks.ANVIL)), x, y, BLOCK_SIZE, falling, dropDistance, null);
	}

	private record Icon(List<ItemStack> stacks, int x, int y, int size, boolean fallingAnvil, int dropDistance,
	                    RecipeIngredientRole role) {}

	private record StackLayer(Icon icon, IRecipeSlotDrawable slot) {}

	private record BlockStackWidget(List<StackLayer> layers) implements ISlottedRecipeWidget {
		@Override
		public ScreenPosition getPosition() {
			return new ScreenPosition(0, 0);
		}

		@Override
		public void drawWidget(GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
			for (StackLayer layer : layers) {
				graphics.nextStratum();
				if (layer.slot != null) {
					layer.slot.draw(graphics, false);
				} else {
					Icon icon = layer.icon;
					int y = icon.y + (icon.fallingAnvil ? fallingOffset(icon.dropDistance) : 0);
					graphics.pose().pushMatrix();
					graphics.pose().translate(icon.x, y);
					float scale = (float)icon.size / ITEM_ICON_SIZE;
					graphics.pose().scale(scale, scale);
					graphics.item(icon.stacks.getFirst(), 0, 0);
					graphics.pose().popMatrix();
				}
			}
		}

		@Override
		public Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double mouseX, double mouseY) {
			for (StackLayer layer : layers.reversed()) {
				if (layer.slot != null && layer.slot.isMouseOver(mouseX, mouseY))
					return Optional.of(new RecipeSlotUnderMouse(layer.slot, getPosition()));
			}
			return Optional.empty();
		}
	}

	private record ScaledItemRenderer(IIngredientRenderer<ItemStack> base, int size)
	    implements IIngredientRenderer<ItemStack> {
		@Override
		public int getWidth() {
			return size;
		}

		@Override
		public int getHeight() {
			return size;
		}

		@Override
		public void render(GuiGraphicsExtractor graphics, ItemStack stack) {
			graphics.pose().pushMatrix();
			graphics.pose().scale((float)size / base.getWidth(), (float)size / base.getHeight());
			base.render(graphics, stack);
			graphics.pose().popMatrix();
		}

		@Override
		@SuppressWarnings("removal")
		public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
			return base.getTooltip(stack, flag);
		}
	}

	enum Layout {
		BLOCK_SMASH {
			@Override
			List<Icon> icons(AnvilJeiRecipe recipe) {
				return singleBlockIcons(recipe.topInput(), recipe.result());
			}
		},
		COMPACTION {
			@Override
			List<Icon> icons(AnvilJeiRecipe recipe) {
				return stackedBlockIcons(recipe);
			}
		},
		DAUB {
			@Override
			List<Icon> icons(AnvilJeiRecipe recipe) {
				return stackedBlockIcons(recipe);
			}
		},
		ITEM_INJECT {
			@Override
			List<Icon> icons(AnvilJeiRecipe recipe) {
				return singleBlockIcons(recipe.bottomInput(), recipe.result());
			}
		};

		abstract List<Icon> icons(AnvilJeiRecipe recipe);

		private static List<Icon> singleBlockIcons(List<ItemStack> input, List<ItemStack> result) {
			return List.of(block(input, INPUT_COLUMN_X, BOTTOM_ROW_Y, RecipeIngredientRole.INPUT),
			               block(result, RESULT_COLUMN_X, BOTTOM_ROW_Y, RecipeIngredientRole.OUTPUT),
			               anvil(INPUT_COLUMN_X, TOP_ROW_Y, true, SINGLE_DROP_DISTANCE),
			               anvil(RESULT_COLUMN_X, TOP_ROW_Y, false, 0));
		}

		private static List<Icon> stackedBlockIcons(AnvilJeiRecipe recipe) {
			return List.of(block(recipe.topInput(), INPUT_COLUMN_X, TOP_ROW_Y, RecipeIngredientRole.INPUT),
			               block(recipe.bottomInput(), INPUT_COLUMN_X, BOTTOM_ROW_Y, RecipeIngredientRole.INPUT),
			               block(recipe.result(), RESULT_COLUMN_X, BOTTOM_ROW_Y, RecipeIngredientRole.OUTPUT),
			               anvil(INPUT_COLUMN_X, ANVIL_ROW_Y, true, STACKED_DROP_DISTANCE),
			               anvil(RESULT_COLUMN_X, TOP_ROW_Y, false, 0));
		}
	}
}
