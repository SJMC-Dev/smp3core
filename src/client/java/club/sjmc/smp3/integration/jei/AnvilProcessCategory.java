package club.sjmc.smp3.integration.jei;

import java.util.ArrayList;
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
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.recipe.types.IRecipeType;

import club.sjmc.smp3.anvil.AnvilRecipe;
import club.sjmc.smp3.anvil.AnvilRecipe.Kind;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.core.HolderSet;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.crafting.display.SlotDisplayContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

final class AnvilProcessCategory implements IRecipeCategory<AnvilRecipe> {
	private static final int LEFT = 38, RIGHT = 104, BASE = 32, STEP = 12, SIZE = 24;
	final Kind kind;
	private final IRecipeType<AnvilRecipe> type;
	private final Component title;
	private final IDrawable icon;
	private final IJeiHelpers helpers;

	AnvilProcessCategory(IJeiHelpers helpers, Kind kind) {
		this.kind = kind;
		this.helpers = helpers;
		type = IRecipeType.create(kind.id, AnvilRecipe.class);
		title = Component.translatable(kind.id.toLanguageKey("category"));
		icon = helpers.getGuiHelper().createDrawableItemLike(Blocks.ANVIL);
	}

	@Override
	public IRecipeType<AnvilRecipe> getRecipeType() {
		return type;
	}
	@Override
	public Component getTitle() {
		return title;
	}
	@Override
	public int getWidth() {
		return 162;
	}
	@Override
	public int getHeight() {
		return 64;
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
	public void setRecipe(IRecipeLayoutBuilder builder, AnvilRecipe recipe, IFocusGroup focuses) {
		var renderer = new BlockRenderer(helpers.getIngredientManager().getIngredientRenderer(VanillaTypes.ITEM_STACK));
		builder.addInputSlot(LEFT, BASE)
		    .setSlotName("target")
		    .addItemStacks(stacks(recipe.target()))
		    .setCustomRenderer(VanillaTypes.ITEM_STACK, renderer);
		if (kind.stacked())
			builder.addInputSlot(LEFT, BASE - STEP)
			    .setSlotName("upper")
			    .addItemStacks(stacks(recipe.upper()))
			    .setCustomRenderer(VanillaTypes.ITEM_STACK, renderer);
		recipe.ingredient().ifPresent(ingredient -> {
			var context = SlotDisplayContext.fromLevel(Minecraft.getInstance().level);
			var stacks = ingredient.display()
			                 .resolveForStacks(context)
			                 .stream()
			                 .map(stack -> stack.copyWithCount(recipe.count()))
			                 .toList();
			builder.addInputSlot(14, 36).addItemStacks(stacks).setStandardSlotBackground();
		});
		builder.addOutputSlot(RIGHT, BASE)
		    .setSlotName("result")
		    .add(recipe.result())
		    .setCustomRenderer(VanillaTypes.ITEM_STACK, renderer);
	}

	private static List<ItemStack> stacks(HolderSet<Block> blocks) {
		return blocks.stream()
		    .map(block -> block.value().asItem())
		    .filter(item -> item != Items.AIR)
		    .map(ItemStack::new)
		    .toList();
	}

	@Override
	public void createRecipeExtras(IRecipeExtrasBuilder builder, AnvilRecipe recipe, IFocusGroup focuses) {
		builder.addRecipeArrowWidget().setPosition(72, 30);
		var slots = new ArrayList<IRecipeSlotDrawable>();
		for (String name : List.of("target", "result", "upper"))
			builder.getRecipeSlots().findSlotByName(name).ifPresent(slots::add);
		builder.addSlottedWidget(new BlockStackWidget(slots, kind), slots);
	}

	private record BlockStackWidget(List<IRecipeSlotDrawable> slots, Kind kind) implements ISlottedRecipeWidget {
		private static final ItemStack ANVIL = new ItemStack(Blocks.ANVIL);

		@Override
		public ScreenPosition getPosition() {
			return new ScreenPosition(0, 0);
		}

		@Override
		public void drawWidget(GuiGraphicsExtractor graphics, double mouseX, double mouseY) {
			// Draw from bottom to top so the overlapping icons and their hit tests agree.
			for (var slot : slots) {
				graphics.nextStratum();
				slot.draw(graphics, false);
				if (kind == Kind.DAUB && slot.getSlotName().orElse("").equals("upper"))
					slot.getDisplayedItemStack().ifPresent(item -> draw(graphics, item, RIGHT, BASE - STEP));
			}
			double remaining = Math.max(0, 1 - System.currentTimeMillis() % 1250L / 500.0);
			int drop = (int)Math.round((kind.stacked() ? 8 : 16) * remaining * remaining);
			draw(graphics, ANVIL, LEFT, BASE - (kind.stacked() ? 2 : 1) * STEP - drop);
			draw(graphics, ANVIL, RIGHT, BASE - (kind == Kind.DAUB ? 2 : 1) * STEP);
		}

		private static void draw(GuiGraphicsExtractor graphics, ItemStack item, int x, int y) {
			graphics.nextStratum();
			graphics.pose().pushMatrix();
			graphics.pose().translate(x, y);
			graphics.pose().scale(SIZE / 16f, SIZE / 16f);
			graphics.item(item, 0, 0);
			graphics.pose().popMatrix();
		}

		@Override
		public Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double mouseX, double mouseY) {
			for (var slot : slots.reversed())
				if (slot.isMouseOver(mouseX, mouseY))
					return Optional.of(new RecipeSlotUnderMouse(slot, getPosition()));
			return Optional.empty();
		}
	}

	private record BlockRenderer(IIngredientRenderer<ItemStack> base) implements IIngredientRenderer<ItemStack> {
		@Override
		public int getWidth() {
			return SIZE;
		}
		@Override
		public int getHeight() {
			return SIZE;
		}
		@Override
		public void render(GuiGraphicsExtractor graphics, ItemStack stack) {
			graphics.pose().pushMatrix();
			graphics.pose().scale((float)SIZE / base.getWidth(), (float)SIZE / base.getHeight());
			base.render(graphics, stack);
			graphics.pose().popMatrix();
		}
		@Override
		@SuppressWarnings("removal")
		public List<Component> getTooltip(ItemStack stack, TooltipFlag flag) {
			return base.getTooltip(stack, flag);
		}
	}
}
