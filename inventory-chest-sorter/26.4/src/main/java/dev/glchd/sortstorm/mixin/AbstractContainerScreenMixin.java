package dev.glchd.sortstorm.mixin;

import dev.glchd.sortstorm.ContainerScreenAccess;
import dev.glchd.sortstorm.SortButtons;
import dev.glchd.sortstorm.search.SearchHooks;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.world.inventory.Slot;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin extends Screen implements ContainerScreenAccess {
	@Shadow
	protected int leftPos;
	@Shadow
	protected int topPos;
	@Shadow
	protected int imageWidth;
	@Shadow
	protected int imageHeight;
	@Shadow
	protected int titleLabelX;
	@Shadow
	protected int titleLabelY;
	@Shadow
	protected int inventoryLabelX;
	@Shadow
	protected int inventoryLabelY;

	// 26.4: slots are SlotWidgets; the hovered one comes from getHoveredSlot()
	@Shadow
	protected abstract @Nullable SlotWidget getHoveredSlot();

	private @Nullable Slot sortStorm$hovered() {
		SlotWidget w = this.getHoveredSlot();
		return w == null ? null : w.slot();
	}

	protected AbstractContainerScreenMixin(Component title) {
		super(title);
	}

	@Override
	public int sortStorm$leftPos() {
		return this.leftPos;
	}

	@Override
	public int sortStorm$topPos() {
		return this.topPos;
	}

	@Override
	public int sortStorm$imageWidth() {
		return this.imageWidth;
	}

	@Override
	public int sortStorm$imageHeight() {
		return this.imageHeight;
	}

	@Override
	public int sortStorm$titleLabelX() {
		return this.titleLabelX;
	}

	@Override
	public int sortStorm$titleLabelY() {
		return this.titleLabelY;
	}

	@Override
	public int sortStorm$inventoryLabelX() {
		return this.inventoryLabelX;
	}

	@Override
	public int sortStorm$inventoryLabelY() {
		return this.inventoryLabelY;
	}

	@Inject(method = "init", at = @At("TAIL"))
	private void sortStorm$init(CallbackInfo ci) {
		AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
		SortButtons.onInit(screen, this::addRenderableWidget);
	}

	@Inject(method = "extractContents", at = @At("HEAD"))
	private void sortStorm$searchFrameStart(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		SearchHooks.frameStart((AbstractContainerScreen<?>) (Object) this);
	}

	@Inject(method = "extractContents", at = @At("RETURN"))
	private void sortStorm$searchBar(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		SearchHooks.drawBar((AbstractContainerScreen<?>) (Object) this, graphics, this.leftPos, this.topPos, this.imageWidth, this.imageHeight);
	}

	// 26.4: slot widgets are drawn in extractSlots (absolute coordinates); overlays use container-relative slot coordinates
	@Inject(method = "extractSlots", at = @At("RETURN"))
	private void sortStorm$searchOverlays(GuiGraphicsExtractor graphics, CallbackInfo ci) {
		graphics.pose().pushMatrix();
		graphics.pose().translate((float) this.leftPos, (float) this.topPos);
		SearchHooks.drawSlotOverlays((AbstractContainerScreen<?>) (Object) this, graphics);
		graphics.pose().popMatrix();
	}

	/** Search first (typing wins over the sorter's keys), then the sorter's hotkeys. */
	@Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
	private void sortStorm$keyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
		boolean carriedEmpty = screen.getMenu().getCarried().isEmpty();
		if (SearchHooks.onKey(screen, event, sortStorm$hovered(), carriedEmpty)) {
			cir.setReturnValue(true);
			return;
		}
		if (SortButtons.onKey(screen, event)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "keyPressed", at = @At("RETURN"))
	private void sortStorm$keyPressedAfter(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
		SearchHooks.afterKey(cir.getReturnValueZ());
	}

	@Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
	private void sortStorm$mouseClicked(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
		AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) (Object) this;
		if (SearchHooks.onMouse(screen, event)) {
			cir.setReturnValue(true);
			return;
		}
		if (SortButtons.onMouse(screen, event)) {
			cir.setReturnValue(true);
		}
	}

	@Inject(method = "removed", at = @At("TAIL"))
	private void sortStorm$removed(CallbackInfo ci) {
		SearchHooks.onRemoved((AbstractContainerScreen<?>) (Object) this);
	}
}
