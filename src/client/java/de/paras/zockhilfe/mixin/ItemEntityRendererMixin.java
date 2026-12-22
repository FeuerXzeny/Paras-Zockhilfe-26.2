package de.paras.zockhilfe.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import de.paras.zockhilfe.Config;
import de.paras.zockhilfe.DropGuard;
import de.paras.zockhilfe.ParasScaled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.client.renderer.entity.state.ItemEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.world.entity.item.ItemEntity;
import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Items am Boden: Größe, Darstellung (3D / papierdünn 2D), Ausrichtung, Drehtempo und Schweben.
 *
 * Funktionsweise (seit Version 1.1):
 * Vanilla macht in submit(): Pose sichern -> nach oben schieben (inkl. Schweben) -> getSpin() -> drehen -> zeichnen.
 * Wir hängen uns NUR an getSpin(), weil dessen Signatur seit Jahren gleich ist. Dort korrigieren wir das
 * Schweben, drehen selbst und drücken das Item flach. Vanilla dreht danach um 0 Grad (also gar nicht).
 * Die alten Hooks auf Mth.sin(F) und PoseStack.mulPose(Quaternionf) passten nicht mehr zur 26.2-Signatur
 * und wurden deshalb still übersprungen - darum gingen 2D und Schweben-AUS nicht.
 */
@Mixin(ItemEntityRenderer.class)
public class ItemEntityRendererMixin {
	/** Wie dünn "2D" ist (Anteil der normalen Dicke). */
	@Unique private static final float PARAS_THIN = 0.02f;

	@Unique private static PoseStack paras$ps;
	@Unique private static boolean paras$pushed;
	@Unique private static boolean paras$spinSeen;
	@Unique private static boolean paras$warned;
	@Unique private static int paras$submits;

	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/item/ItemEntity;Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;F)V",
			at = @At("TAIL"), require = 0)
	private void paras$extract(ItemEntity entity, ItemEntityRenderState state, float partial, CallbackInfo ci) {
		if ((Object) state instanceof ParasScaled sc) {
			sc.paras$setScale(Config.get().groundScaleFor(DropGuard.id(entity.getItem().getItem())));
		}
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("HEAD"), require = 0)
	private void paras$head(ItemEntityRenderState state, PoseStack ps, SubmitNodeCollector queue, CameraRenderState cam, CallbackInfo ci) {
		paras$ps = ps;
		paras$pushed = false;
		Config c = Config.get();
		if (!c.groundEnabled) return;
		float s = 1f;
		if ((Object) state instanceof ParasScaled sc) s = sc.paras$getScale();
		if (Math.abs(s - 1f) > 0.001f && s > 0.05f) {
			ps.pushPose();
			ps.scale(s, s, s);
			paras$pushed = true;
		}
	}

	@Inject(method = "submit(Lnet/minecraft/client/renderer/entity/state/ItemEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At("RETURN"), require = 0)
	private void paras$tail(ItemEntityRenderState state, PoseStack ps, SubmitNodeCollector queue, CameraRenderState cam, CallbackInfo ci) {
		if (paras$pushed) {
			ps.popPose();
			paras$pushed = false;
		}
		paras$ps = null;
		// Diagnose: Wenn der getSpin-Hook nie greift, steht das einmal im Log (latest.log).
		if (!paras$warned && Config.get().groundEnabled && ++paras$submits > 200) {
			if (!paras$spinSeen) {
				System.err.println("[Paras Zockhilfe] Boden-Items: getSpin-Hook greift nicht - 2D/Schweben/Ausrichtung inaktiv.");
			} else {
				System.out.println("[Paras Zockhilfe] Boden-Items: Hook aktiv.");
			}
			paras$warned = true;
		}
	}

	@Redirect(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/item/ItemEntity;getSpin(FF)F"), require = 0)
	private float paras$spin(float ageInTicks, float bobOffset) {
		paras$spinSeen = true;
		float vanilla = ageInTicks / 20.0f + bobOffset;
		Config c = Config.get();
		PoseStack ps = paras$ps;
		if (!c.groundEnabled || ps == null) return vanilla;

		// Schweben AUS: Vanilla hat schon sin(...)*0.1 nach oben geschoben -> genau das wieder abziehen.
		if (!c.groundBob) {
			ps.translate(0f, -(float) Math.sin(ageInTicks / 10.0f + bobOffset) * 0.1f, 0f);
		}

		int m = c.groundMode;
		float angle;
		if (m == 1 || m == 4) {
			Minecraft mc = Minecraft.getInstance();
			float yaw = mc.player != null ? mc.player.getYRot() : 0f;
			angle = (float) (Math.PI - Math.toRadians(yaw));   // Gesicht zur Kamera
		} else if (m == 2 || m == 5) {
			angle = bobOffset;                                  // feste Richtung, kein Drehen
		} else {
			angle = ageInTicks / 20.0f * c.groundSpin + bobOffset;
		}
		ps.mulPose(new Quaternionf().rotationY(angle));
		// 2D: in der eigenen Tiefe auf fast null drücken -> papierdünn
		if (m >= 3) ps.scale(1f, 1f, PARAS_THIN);
		return 0f; // Vanilla dreht danach um 0 -> unsere Drehung bleibt
	}
}
