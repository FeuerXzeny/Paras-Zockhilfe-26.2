package de.paras.zockhilfe;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Offhand Protection: nur ausgewählte Items dürfen in die Offhand. */
public final class OffhandGuard {
	private OffhandGuard() {}

	/** Slot-Nummer der Offhand im Spieler-Inventar. */
	public static final int OFFHAND = 40;

	public static boolean active() {
		Config c = Config.get();
		return c.offEnabled && !c.offAllowed.isEmpty() && !(c.offAltBypass && DropGuard.altDown());
	}

	/** true = darf in die Offhand. Leere Hand ist immer erlaubt. */
	public static boolean allowed(ItemStack stack) {
		if (!active() || stack == null || stack.isEmpty()) return true;
		return Config.get().offAllowed.contains(DropGuard.id(stack.getItem()));
	}

	public static boolean isOffhandSlot(Slot slot) {
		return slot != null && slot.container instanceof Inventory && slot.getContainerSlot() == OFFHAND;
	}

	public static void notifyBlocked(ItemStack stack) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.player == null || !Config.get().offMessage) return;
		mc.player.sendOverlayMessage(Component.literal("§bOffhand Protection§7: §f"
				+ stack.getHoverName().getString() + "§7 darf nicht in die Offhand"
				+ (Config.get().offAltBypass ? " (ALT halten = trotzdem)" : "")));
	}

	/** F-Taste im Spiel: Hand-Item würde in die Offhand wandern -> blockieren. */
	public static void startTick(Minecraft mc) {
		if (mc.player == null || mc.gui.screen() != null) return;
		ItemStack main = mc.player.getMainHandItem();
		if (allowed(main)) return;
		boolean any = false;
		while (mc.options.keySwapOffhand.consumeClick()) any = true;
		if (any) notifyBlocked(main);
	}
}
