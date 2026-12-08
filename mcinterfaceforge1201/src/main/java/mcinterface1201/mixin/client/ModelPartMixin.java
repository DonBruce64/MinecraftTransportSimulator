package mcinterface1201.mixin.client;

import java.util.Map;

import org.joml.Quaternionf;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.mojang.blaze3d.vertex.PoseStack;

import minecrafttransportsimulator.mcinterface.IPlayerLimbModelPart;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;

@Mixin(ModelPart.class)
public abstract class ModelPartMixin implements IPlayerLimbModelPart {
    @Shadow
    @Final
    private Map<String, ModelPart> children;

    @Unique
    private LimbRenderPose mtsPlayerLimbRenderPose;
    @Unique
    private IPlayerLimbModelPart mtsPlayerLimbRenderParent;

    @Unique
    private float mtsPlayerLimbLengthScale = 1;
    @Unique
    private float mtsPlayerLimbProximalOffset;
    @Unique
    private float mtsPlayerLimbScaleX = 1;
    @Unique
    private float mtsPlayerLimbScaleY = 1;
    @Unique
    private float mtsPlayerLimbScaleZ = 1;
    @Unique
    private float mtsPlayerLimbScaleAnchorX;
    @Unique
    private float mtsPlayerLimbScaleAnchorY;

    @Override
    public void setPlayerLimbLengthScale(float scale) {
        mtsPlayerLimbLengthScale = scale;
    }

    @Override
    public float getPlayerLimbLengthScale() {
        return mtsPlayerLimbLengthScale;
    }

    @Override
    public void setPlayerLimbScale(float scaleX, float scaleY, float scaleZ) {
        mtsPlayerLimbScaleX = scaleX;
        mtsPlayerLimbScaleY = scaleY;
        mtsPlayerLimbScaleZ = scaleZ;
    }

    @Override
    public float getPlayerLimbScaleX() {
        return mtsPlayerLimbScaleX;
    }

    @Override
    public float getPlayerLimbScaleY() {
        return mtsPlayerLimbScaleY;
    }

    @Override
    public float getPlayerLimbScaleZ() {
        return mtsPlayerLimbScaleZ;
    }

    @Override
    public void setPlayerLimbScaleAnchor(float anchorX, float anchorY) {
        mtsPlayerLimbScaleAnchorX = anchorX;
        mtsPlayerLimbScaleAnchorY = anchorY;
    }

    @Override
    public float getPlayerLimbScaleAnchorX() {
        return mtsPlayerLimbScaleAnchorX;
    }

    @Override
    public float getPlayerLimbScaleAnchorY() {
        return mtsPlayerLimbScaleAnchorY;
    }

    @Override
    public void setPlayerLimbProximalOffset(float offset) {
        mtsPlayerLimbProximalOffset = offset;
    }

    @Override
    public float getPlayerLimbProximalOffset() {
        return mtsPlayerLimbProximalOffset;
    }

    @Override
    public void capturePlayerLimbRenderPose(boolean controlled) {
        ModelPart part = (ModelPart) (Object) this;
        if (controlled && part.getClass().getName().startsWith("traben.entity_model_features.models.parts.")) {
            mtsSetPlayerLimbRenderPose(new LimbRenderPose(part.x, part.y, part.z, part.xRot, part.yRot, part.zRot));
        } else {
            mtsPlayerLimbRenderPose = null;
        }
    }

    @Override
    public LimbRenderPose getPlayerLimbRenderPose() {
        return mtsPlayerLimbRenderPose;
    }

    @Override
    public void setPlayerLimbRenderParent(IPlayerLimbModelPart parent) {
        mtsPlayerLimbRenderParent = parent;
        mtsBindPlayerLimbChildren(parent);
    }

    @Unique
    private void mtsSetPlayerLimbRenderPose(LimbRenderPose pose) {
        mtsPlayerLimbRenderPose = pose;
        if (pose != null) {
            mtsBindPlayerLimbChildren(this);
        }
    }

    @Unique
    private void mtsBindPlayerLimbChildren(IPlayerLimbModelPart parent) {
        for (ModelPart child : children.values()) {
            ((IPlayerLimbModelPart) (Object) child).setPlayerLimbRenderParent(parent);
        }
    }

    @Inject(method = "translateAndRotate", at = @At("HEAD"), cancellable = true)
    private void inject_playerLimbRenderPose(PoseStack poseStack, CallbackInfo ci) {
        LimbRenderPose override = mtsPlayerLimbRenderPose;
        if (override != null) {
            mtsApplyPartPose(poseStack, override.x, override.y, override.z, override.xRot, override.yRot, override.zRot);
            mtsApplyPlayerLimbScale(poseStack);
            ci.cancel();
        } else if (mtsPlayerLimbRenderParent != null && mtsPlayerLimbRenderParent.getPlayerLimbRenderPose() != null) {
            //EMF animates replacement meshes below the vanilla limb when it draws the model.
            //Use their original local transform so they follow the posed limb as a unit.
            PartPose pose = ((ModelPart) (Object) this).getInitialPose();
            mtsApplyPartPose(poseStack, pose.x, pose.y, pose.z, pose.xRot, pose.yRot, pose.zRot);
            ci.cancel();
        }
    }

    @Unique
    private static void mtsApplyPartPose(PoseStack poseStack, float x, float y, float z, float xRot, float yRot, float zRot) {
        poseStack.translate(x / 16F, y / 16F, z / 16F);
        if (xRot != 0 || yRot != 0 || zRot != 0) {
            poseStack.mulPose(new Quaternionf().rotationZYX(zRot, yRot, xRot));
        }
    }

    @Inject(method = "translateAndRotate", at = @At("TAIL"))
    private void inject_translateAndRotate(PoseStack poseStack, CallbackInfo ci) {
        mtsApplyPlayerLimbScale(poseStack);
    }

    @Unique
    private void mtsApplyPlayerLimbScale(PoseStack poseStack) {
        if (mtsPlayerLimbLengthScale != 1) {
            poseStack.translate(0, mtsPlayerLimbProximalOffset * (mtsPlayerLimbLengthScale - 1), 0);
            poseStack.scale(1, mtsPlayerLimbLengthScale, 1);
        }
        if (mtsPlayerLimbScaleX != 1 || mtsPlayerLimbScaleY != 1 || mtsPlayerLimbScaleZ != 1) {
            poseStack.translate(mtsPlayerLimbScaleAnchorX, mtsPlayerLimbScaleAnchorY, 0);
            poseStack.scale(mtsPlayerLimbScaleX, mtsPlayerLimbScaleY, mtsPlayerLimbScaleZ);
            poseStack.translate(-mtsPlayerLimbScaleAnchorX, -mtsPlayerLimbScaleAnchorY, 0);
        }
    }

    @Inject(method = "copyFrom", at = @At("TAIL"))
    private void inject_copyFrom(ModelPart source, CallbackInfo ci) {
        IPlayerLimbModelPart sourcePart = (IPlayerLimbModelPart) (Object) source;
        mtsSetPlayerLimbRenderPose(sourcePart.getPlayerLimbRenderPose());
        mtsPlayerLimbLengthScale = sourcePart.getPlayerLimbLengthScale();
        mtsPlayerLimbProximalOffset = sourcePart.getPlayerLimbProximalOffset();
        mtsPlayerLimbScaleX = sourcePart.getPlayerLimbScaleX();
        mtsPlayerLimbScaleY = sourcePart.getPlayerLimbScaleY();
        mtsPlayerLimbScaleZ = sourcePart.getPlayerLimbScaleZ();
        mtsPlayerLimbScaleAnchorX = sourcePart.getPlayerLimbScaleAnchorX();
        mtsPlayerLimbScaleAnchorY = sourcePart.getPlayerLimbScaleAnchorY();
    }
}
