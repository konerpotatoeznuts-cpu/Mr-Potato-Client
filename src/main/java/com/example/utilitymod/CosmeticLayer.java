package com.example.utilitymod;

import com.mojang.blaze3d.vertex.PoseStack;

import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;

/** Draws the hat and wings models on your own player. */
public class CosmeticLayer extends RenderLayer<AvatarRenderState, PlayerModel> {

    private static final Identifier TEXTURE =
            Identifier.fromNamespaceAndPath(UtilityMod.MOD_ID, "textures/entity/cosmetic.png");
    private static final int FULL_BRIGHT = 0xF000F0;

    private static final ModelLayerLocation ANGEL = location("angel_wings");
    private static final ModelLayerLocation BAT = location("bat_wings");
    private static final ModelLayerLocation HALO = location("halo");
    private static final ModelLayerLocation CROWN = location("crown");
    private static final ModelLayerLocation ORBIT = location("orbit");

    private final CosmeticModel angel;
    private final CosmeticModel bat;
    private final CosmeticModel halo;
    private final CosmeticModel crown;
    private final CosmeticModel orbit;

    private static ModelLayerLocation location(String name) {
        return new ModelLayerLocation(Identifier.fromNamespaceAndPath(UtilityMod.MOD_ID, name), "main");
    }

    /** Call once from the client initializer. */
    public static void register() {
        ModelLayerRegistry.registerModelLayer(ANGEL, CosmeticModel::angelLayer);
        ModelLayerRegistry.registerModelLayer(BAT, CosmeticModel::batLayer);
        ModelLayerRegistry.registerModelLayer(HALO, CosmeticModel::haloLayer);
        ModelLayerRegistry.registerModelLayer(CROWN, CosmeticModel::crownLayer);
        ModelLayerRegistry.registerModelLayer(ORBIT, CosmeticModel::orbitLayer);

        LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, entityRenderer, helper, context) -> {
            if (entityRenderer instanceof AvatarRenderer avatarRenderer) {
                helper.register(new CosmeticLayer(avatarRenderer, context));
            }
        });
    }

    public CosmeticLayer(RenderLayerParent<AvatarRenderState, PlayerModel> parent, EntityRendererProvider.Context context) {
        super(parent);
        this.angel = new CosmeticModel(context.bakeLayer(ANGEL), CosmeticModel.ANGEL);
        this.bat = new CosmeticModel(context.bakeLayer(BAT), CosmeticModel.BAT);
        this.halo = new CosmeticModel(context.bakeLayer(HALO), CosmeticModel.HALO);
        this.crown = new CosmeticModel(context.bakeLayer(CROWN), CosmeticModel.CROWN);
        this.orbit = new CosmeticModel(context.bakeLayer(ORBIT), CosmeticModel.ORBIT);
    }

    @Override
    public void submit(PoseStack poseStack, SubmitNodeCollector collector, int lightCoords,
                       AvatarRenderState state, float yRot, float xRot) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || state.id != mc.player.getId()) {
            return; // cosmetics are only for you
        }
        if (Cosmetics.wingsOn) {
            draw(Cosmetics.wingStyle == 0 ? angel : bat, poseStack, collector, lightCoords, state);
        }
        if (Cosmetics.hatOn) {
            CosmeticModel hat = Cosmetics.hatStyle == 0 ? halo : (Cosmetics.hatStyle == 1 ? crown : orbit);
            draw(hat, poseStack, collector, lightCoords, state);
        }
    }

    private void draw(CosmeticModel model, PoseStack poseStack, SubmitNodeCollector collector,
                      int light, AvatarRenderState state) {
        int rgb = Cosmetics.effectRgb & 0xFFFFFF;
        boolean glow = Cosmetics.glowOn;

        collector.order(0).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(TEXTURE),
                glow ? FULL_BRIGHT : light, OverlayTexture.NO_OVERLAY, 0xFF000000 | rgb, null, 0, null);

        if (glow) {
            float strength = Cosmetics.glowStrength / 100.0F;
            glowPass(model, poseStack, collector, state, 1.10F, (int) (255 * 0.35F * strength), rgb);
            glowPass(model, poseStack, collector, state, 1.22F, (int) (255 * 0.18F * strength), rgb);
        }
    }

    /** A slightly bigger, see-through copy of the model. Stacked copies look like a soft halo. */
    private void glowPass(CosmeticModel model, PoseStack poseStack, SubmitNodeCollector collector,
                          AvatarRenderState state, float scale, int alpha, int rgb) {
        if (alpha < 4) {
            return;
        }
        poseStack.pushPose();
        poseStack.scale(scale, scale, scale);
        collector.order(1).submitModel(model, state, poseStack, RenderTypes.entityTranslucent(TEXTURE),
                FULL_BRIGHT, OverlayTexture.NO_OVERLAY, (alpha << 24) | rgb, null, 0, null);
        poseStack.popPose();
    }
}
