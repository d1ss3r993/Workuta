package dev.workutadlc.mixin;

import com.mojang.blaze3d.platform.InputConstants;
import dev.workutadlc.module.ModuleManager;
import dev.workutadlc.module.PanicManager;
import dev.workutadlc.module.impl.FuntimeHelperModule;
import dev.workutadlc.module.impl.GuiMoveModule;
import dev.workutadlc.module.impl.ItemScrollerModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Enables smooth LMB + Shift drag-to-quick-move across container slots when ItemScroller is enabled.
 */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
    @Shadow
    @Final
    protected AbstractContainerMenu menu;

    @Shadow
    private Slot getHoveredSlot(double x, double y) {
        return null;
    }

    @Shadow
    protected abstract void slotClicked(Slot slot, int slotId, int mouseButton, ContainerInput input);

    @Inject(method = "mouseDragged", at = @At("HEAD"))
    private void pulse$onItemScrollerDrag(MouseButtonEvent event, double dx, double dy, CallbackInfoReturnable<Boolean> cir) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT
                || (Object) this instanceof CreativeModeInventoryScreen
                || this.menu == null || !this.menu.getCarried().isEmpty()) {
            return;
        }
        ItemScrollerModule scroller = ModuleManager.getInstance().getItemScroller();
        if (scroller == null || !scroller.isEnabled()) {
            return;
        }
        GuiMoveModule guiMove = ModuleManager.getInstance().getGuiMove();
        if (guiMove != null && guiMove.hasPendingClicks()) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc == null || mc.player == null) {
            return;
        }
        Slot hovered = this.getHoveredSlot(event.x(), event.y());
        if (hovered == null || !hovered.hasItem() || !hovered.isActive() || !hovered.mayPickup(mc.player)) {
            return;
        }
        boolean shiftDown = InputConstants.isKeyDown(InputConstants.KEY_LSHIFT)
                || InputConstants.isKeyDown(InputConstants.KEY_RSHIFT);
        long now = System.currentTimeMillis();
        if (scroller.canQuickMove(hovered.index, shiftDown, now)) {
            this.slotClicked(hovered, hovered.index, 0, ContainerInput.QUICK_MOVE);
            scroller.recordMove(hovered.index, now);
        }
    }

    @Inject(method = "mouseReleased", at = @At("HEAD"))
    private void pulse$resetItemScrollerOnRelease(MouseButtonEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return;
        }
        ItemScrollerModule scroller = ModuleManager.getInstance().getItemScroller();
        if (scroller != null) {
            scroller.resetDrag();
        }
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void pulse$resetItemScrollerOnClose(CallbackInfo ci) {
        ItemScrollerModule scroller = ModuleManager.getInstance().getItemScroller();
        if (scroller != null) {
            scroller.resetDrag();
        }
    }

    @Inject(method = "extractContents", at = @At("HEAD"))
    private void pulse$updateAuctionHighlights(GuiGraphicsExtractor extractor, int mouseX, int mouseY, float a, CallbackInfo ci) {
        if (PanicManager.isPanicked()
                || dev.workutadlc.render.VisualStealth.isHudSuppressed()
                || dev.workutadlc.render.VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        FuntimeHelperModule helper = ModuleManager.getInstance().getFuntimeHelper();
        if (helper != null) {
            helper.updateAuctionHighlights(this.menu, ((Screen) (Object) this).getTitle());
        }
    }

    @Inject(method = "extractSlot", at = @At("HEAD"))
    private void pulse$highlightAuctionSlot(GuiGraphicsExtractor extractor, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        if (slot == null || PanicManager.isPanicked()
                || dev.workutadlc.render.VisualStealth.isHudSuppressed()
                || dev.workutadlc.render.VisualStealth.isWorldVisualSuppressed()) {
            return;
        }
        FuntimeHelperModule helper = ModuleManager.getInstance().getFuntimeHelper();
        if (helper == null) {
            return;
        }
        FuntimeHelperModule.AuctionTier tier = helper.getAuctionTier(slot);
        if (tier == null) {
            return;
        }
        int fill = tier == FuntimeHelperModule.AuctionTier.CHEAP ? 0x6822C55E : 0x683B82F6;
        int border = tier == FuntimeHelperModule.AuctionTier.CHEAP ? 0xFF22C55E : 0xFF3B82F6;
        int x = slot.x;
        int y = slot.y;
        extractor.fill(x, y, x + 16, y + 16, fill);
        extractor.fill(x, y, x + 16, y + 1, border);
        extractor.fill(x, y + 15, x + 16, y + 16, border);
        extractor.fill(x, y + 1, x + 1, y + 15, border);
        extractor.fill(x + 15, y + 1, x + 16, y + 15, border);
    }
}
