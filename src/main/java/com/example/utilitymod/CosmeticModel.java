package com.example.utilitymod;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;

/**
 * One model class for all hats and wings. The "kind" decides which animation it plays.
 * Everything is built from plain white boxes: the color comes from the tint, so any color works.
 *
 * Model space: +x is the player's left, +y is down, -z is the front, +z is the back.
 */
public class CosmeticModel extends EntityModel<AvatarRenderState> {

    public static final int ANGEL = 0;
    public static final int BAT = 1;
    public static final int HALO = 2;
    public static final int CROWN = 3;
    public static final int ORBIT = 4;

    private final int kind;
    private final ModelPart main;
    private final ModelPart left;
    private final ModelPart right;

    public CosmeticModel(ModelPart root, int kind) {
        super(root);
        this.kind = kind;
        this.main = root.getChild("main");
        boolean wings = kind == ANGEL || kind == BAT;
        this.left = wings ? main.getChild("left") : null;
        this.right = wings ? main.getChild("right") : null;
    }

    @Override
    public void setupAnim(AvatarRenderState state) {
        super.setupAnim(state);
        float t = state.ageInTicks;
        if (left != null) {
            float flap = (float) Math.sin(t * 0.12F) * 0.22F;
            left.yRot = -(0.35F + flap);
            right.yRot = 0.35F + flap;
            main.y = (float) Math.sin(t * 0.1F) * 0.5F;
        } else if (kind == ORBIT) {
            main.yRot = t * 0.09F;
            main.y = (float) Math.sin(t * 0.07F) * 0.8F;
        } else if (kind == HALO) {
            main.yRot = t * 0.03F;
            main.y = (float) Math.sin(t * 0.08F) * 0.6F;
        }
    }

    // ---------------------------------------------------------------------
    // Layer definitions

    public static LayerDefinition angelLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition main = mesh.getRoot().addOrReplaceChild("main", CubeListBuilder.create(), PartPose.ZERO);
        float[] primLen = { 16, 18, 18, 17, 15, 12 };
        float[] primAng = { 80, 63, 47, 32, 18, 5 };
        float[] secLen = { 10, 11, 11, 10, 8 };
        float[] secAng = { 72, 55, 40, 25, 11 };
        for (int side = -1; side <= 1; side += 2) {
            PartDefinition w = wingRoot(main, side);
            for (int i = 0; i < primLen.length; i++) {
                bar(w, "p" + i, side, primLen[i], 2.4F, primAng[i], 0.0F);
            }
            for (int i = 0; i < secLen.length; i++) {
                bar(w, "s" + i, side, secLen[i], 2.0F, secAng[i], 0.5F);
            }
            bar(w, "bone", side, 9.0F, 1.4F, 52.0F, -0.2F);
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition batLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition main = mesh.getRoot().addOrReplaceChild("main", CubeListBuilder.create(), PartPose.ZERO);
        float[] boneLen = { 22, 20, 16, 11 };
        float[] boneAng = { 55, 35, 18, 2 };
        for (int side = -1; side <= 1; side += 2) {
            PartDefinition w = wingRoot(main, side);
            for (int i = 0; i < boneLen.length; i++) {
                bar(w, "b" + i, side, boneLen[i], 1.5F, boneAng[i], 0.0F);
            }
            for (int i = 0; i < boneLen.length - 1; i++) {
                float mid = (boneAng[i] + boneAng[i + 1]) / 2.0F;
                float arc = (float) Math.toRadians(boneAng[i] - boneAng[i + 1]);
                float minLen = Math.min(boneLen[i], boneLen[i + 1]);
                for (int k = 1; k <= 4; k++) {
                    float r = minLen * k / 4.0F;
                    float width = Math.max(1.0F, r * arc);
                    CubeListBuilder cubes = CubeListBuilder.create().texOffs(0, 0);
                    if (side > 0) {
                        cubes.addBox(r - 2.0F, -width / 2.0F, -0.15F, 4.0F, width, 0.3F);
                    } else {
                        cubes.addBox(-(r + 2.0F), -width / 2.0F, -0.15F, 4.0F, width, 0.3F);
                    }
                    w.addOrReplaceChild("m" + i + "_" + k, cubes,
                            PartPose.offsetAndRotation(0.0F, 0.0F, 0.3F, 0.0F, 0.0F, -side * (float) Math.toRadians(mid)));
                }
            }
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition haloLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition main = mesh.getRoot().addOrReplaceChild("main", CubeListBuilder.create(),
                PartPose.offset(0.0F, -14.0F, 0.0F));
        int n = 14;
        float radius = 6.5F;
        for (int k = 0; k < n; k++) {
            float a = (float) (Math.PI * 2 * k / n);
            main.addOrReplaceChild("seg" + k,
                    CubeListBuilder.create().texOffs(0, 0).addBox(-1.9F, -0.5F, -0.6F, 3.8F, 1.0F, 1.2F),
                    PartPose.offsetAndRotation((float) Math.sin(a) * radius, 0.0F, (float) Math.cos(a) * radius,
                            0.0F, a, 0.0F));
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition crownLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition main = mesh.getRoot().addOrReplaceChild("main", CubeListBuilder.create(),
                PartPose.offset(0.0F, -8.0F, 0.0F));
        int n = 8;
        float radius = 4.8F;
        for (int k = 0; k < n; k++) {
            float a = (float) (Math.PI * 2 * k / n);
            float spike = (k % 2 == 0) ? 5.0F : 3.0F;
            CubeListBuilder cubes = CubeListBuilder.create().texOffs(0, 0)
                    .addBox(-1.95F, -2.0F, -0.5F, 3.9F, 2.0F, 1.0F)
                    .addBox(-0.5F, -2.0F - spike, -0.5F, 1.0F, spike, 1.0F);
            main.addOrReplaceChild("seg" + k, cubes,
                    PartPose.offsetAndRotation((float) Math.sin(a) * radius, 0.0F, (float) Math.cos(a) * radius,
                            0.0F, a, 0.0F));
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    public static LayerDefinition orbitLayer() {
        MeshDefinition mesh = new MeshDefinition();
        PartDefinition main = mesh.getRoot().addOrReplaceChild("main", CubeListBuilder.create(),
                PartPose.offset(0.0F, -4.0F, 0.0F));
        float radius = 9.0F;
        for (int k = 0; k < 3; k++) {
            float base = (float) (Math.PI * 2 * k / 3);
            for (int t = 0; t < 3; t++) {
                float a = base - t * 0.22F;
                float size = t == 0 ? 2.0F : (t == 1 ? 1.4F : 0.9F);
                main.addOrReplaceChild("orb" + k + "_" + t,
                        CubeListBuilder.create().texOffs(0, 0)
                                .addBox(-size / 2.0F, -size / 2.0F, -size / 2.0F, size, size, size),
                        PartPose.offset((float) Math.sin(a) * radius, 0.0F, (float) Math.cos(a) * radius));
            }
        }
        return LayerDefinition.create(mesh, 64, 64);
    }

    // ---------------------------------------------------------------------
    // Helpers

    /** Pivot of one wing, on the upper back. side +1 = left (+x), -1 = right. */
    private static PartDefinition wingRoot(PartDefinition main, int side) {
        return main.addOrReplaceChild(side > 0 ? "left" : "right", CubeListBuilder.create(),
                PartPose.offset(side * 2.5F, 2.0F, 2.5F));
    }

    /** A flat bar sticking out sideways from the pivot, tilted up by angleDeg. */
    private static void bar(PartDefinition parent, String name, int side, float len, float width,
                            float angleDeg, float z) {
        CubeListBuilder cubes = CubeListBuilder.create().texOffs(0, 0);
        if (side > 0) {
            cubes.addBox(0.0F, -width / 2.0F, -0.3F, len, width, 0.6F);
        } else {
            cubes.addBox(-len, -width / 2.0F, -0.3F, len, width, 0.6F);
        }
        parent.addOrReplaceChild(name, cubes,
                PartPose.offsetAndRotation(0.0F, 0.0F, z, 0.0F, 0.0F, -side * (float) Math.toRadians(angleDeg)));
    }
}
