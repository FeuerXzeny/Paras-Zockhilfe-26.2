package de.paras.zockhilfe.mixin;

import de.paras.zockhilfe.DropGuard;
import de.paras.zockhilfe.OffhandGuard;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Drop Guard im Inventar. (Die Inventar-Box läuft jetzt über Fabric-Events, siehe InvBox.) */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
	@Shadow protected int leftPos;
	@Shadow protected int topPos;

	/** Blockiert Droppen per Q / Strg+Q und Klick ausserhalb des Fensters. */
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true, require = 0)
	private void paras$guard(Slot slot, int slotId, int button, ContainerInput type, CallbackInfo ci) {
		AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
		if (type == ContainerInput.THROW && slot != null && slot.hasItem() && DropGuard.blocks(slot.getItem())) {
			DropGuard.notifyBlocked(slot.getItem());
			ci.cancel();
		} else if (slotId == -999 && DropGuard.blocks(self.getMenu().getCarried())) {
			DropGuard.notifyBlocked(self.getMenu().getCarried());
			ci.cancel();
		}
	}

	/** Offhand Protection: alles blocken, was ein nicht erlaubtes Item in die Offhand bringen würde. */
	@Inject(method = "slotClicked", at = @At("HEAD"), cancellable = true, require = 0)
	private void paras$offhand(Slot slot, int slotId, int button, ContainerInput type, CallbackInfo ci) {
		if (!OffhandGuard.active()) return;
		AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null) return;
		ItemStack bad = ItemStack.EMPTY;
		if (OffhandGuard.isOffhandSlot(slot)) {
			if (type == ContainerInput.PICKUP || type == ContainerInput.PICKUP_ALL) {
				ItemStack carried = self.getMenu().getCarried();
				if (!OffhandGuard.allowed(carried)) bad = carried;
			} else if (type == ContainerInput.SWAP && button >= 0 && button < 9) {
				// Zahlentaste über dem Offhand-Slot: Hotbar-Item wandert rein
				ItemStack hot = mc.player.getInventory().getItem(button);
				if (!OffhandGuard.allowed(hot)) bad = hot;
			}
		} else if (slot != null && type == ContainerInput.SWAP && button == OffhandGuard.OFFHAND) {
			// F über einem Slot: dieses Item wandert in die Offhand
			if (!OffhandGuard.allowed(slot.getItem())) bad = slot.getItem();
		} else if (slot != null && type == ContainerInput.QUICK_MOVE && slot.hasItem()
				&& mc.player.getOffhandItem().isEmpty() && DropGuard.id(slot.getItem().getItem()).endsWith("shield")) {
			// Shift-Klick auf ein Schild schiebt es in eine leere Offhand
			if (!OffhandGuard.allowed(slot.getItem())) bad = slot.getItem();
		}
		if (!bad.isEmpty()) {
			OffhandGuard.notifyBlocked(bad);
			ci.cancel();
		}
	}

	/** Zeichnet Schloss / Farbe auf geschuetzte Items im Inventar. */
	@Inject(method = "extractRenderState", at = @At("TAIL"), require = 0)
	private void paras$overlay(GuiGraphicsExtractor g, int mx, int my, float delta, CallbackInfo ci) {
		AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
		for (Slot s : self.getMenu().slots) {
			if (s.hasItem() && DropGuard.isProtected(s.getItem())) {
				DropGuard.drawIndicator(g, this.leftPos + s.x, this.topPos + s.y);
			}
		}
	}
}
