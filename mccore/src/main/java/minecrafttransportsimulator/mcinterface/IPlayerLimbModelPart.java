package minecrafttransportsimulator.mcinterface;

/**
 * Implemented on Minecraft limb model parts by the version interfaces that use mixins. The
 * additional scale is applied along the limb's local length axis after its
 * pivot translation and rotation, so the shoulder/hip remains fixed.
 */
public interface IPlayerLimbModelPart {
    void setPlayerLimbLengthScale(float scale);

    float getPlayerLimbLengthScale();

    /** Sets the authored local-axis scale applied around the distal face anchor. */
    void setPlayerLimbScale(float scaleX, float scaleY, float scaleZ);

    float getPlayerLimbScaleX();

    float getPlayerLimbScaleY();

    float getPlayerLimbScaleZ();

    /** Sets the local center of the hand or foot end face used as the scale anchor. */
    void setPlayerLimbScaleAnchor(float anchorX, float anchorY);

    float getPlayerLimbScaleAnchorX();

    float getPlayerLimbScaleAnchorY();

    /**
     * Distance from the model part's rotation pivot to the proximal end of the
     * cuboid, in world/model units.  Arms have two pixels above their pivot;
     * legs begin directly at their pivot.
     */
    void setPlayerLimbProximalOffset(float offset);

    float getPlayerLimbProximalOffset();

    /** Captures the applied pose for model parts whose animation runs during rendering. */
    default void capturePlayerLimbRenderPose(boolean controlled) {
    }

    /** Returns the pose shared by the limb and its clothing or armor copies. */
    default LimbRenderPose getPlayerLimbRenderPose() {
        return null;
    }

    /** Associates a replacement mesh with the limb it renders beneath. */
    default void setPlayerLimbRenderParent(IPlayerLimbModelPart parent) {
    }

    final class LimbRenderPose {
        public final float x;
        public final float y;
        public final float z;
        public final float xRot;
        public final float yRot;
        public final float zRot;

        public LimbRenderPose(float x, float y, float z, float xRot, float yRot, float zRot) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.xRot = xRot;
            this.yRot = yRot;
            this.zRot = zRot;
        }
    }
}
