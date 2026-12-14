package minecrafttransportsimulator.packets.instances;

import java.util.UUID;

import io.netty.buffer.ByteBuf;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.blocks.components.ABlockBase.Axis;
import minecrafttransportsimulator.entities.instances.EntityBullet;
import minecrafttransportsimulator.entities.instances.EntityBullet.HitType;
import minecrafttransportsimulator.entities.instances.PartGun;
import minecrafttransportsimulator.mcinterface.AWrapperWorld;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.components.APacketBase;

/**
 * Packet sent when a bullet hits something.
 *
 * @author don_bruce
 */
public class PacketEntityBulletHitGeneric extends APacketBase {
    private final UUID gunID;
    private final int bulletNumber;
    private final Point3D position;
    private final Point3D orientationAngles;
    private final Axis hitSide;
    private final HitType hitType;

    public PacketEntityBulletHitGeneric(PartGun gun, int bulletNumber, Point3D position, RotationMatrix orientation, Axis hitSide, HitType hitType) {
        super(null);
        this.gunID = gun.uniqueUUID;
        this.bulletNumber = bulletNumber;
        this.position = position.copy();
        this.orientationAngles = orientation.convertToAngles().copy();
        this.hitSide = hitSide;
        this.hitType = hitType;
    }

    public PacketEntityBulletHitGeneric(ByteBuf buf) {
        super(buf);
        this.gunID = readUUIDFromBuffer(buf);
        this.bulletNumber = buf.readInt();
        this.position = readPoint3dFromBuffer(buf);
        this.hitType = HitType.values()[buf.readByte()];
        this.hitSide = Axis.values()[buf.readByte()];
        this.orientationAngles = readPoint3dFromBuffer(buf);
    }

    @Override
    public void writeToBuffer(ByteBuf buf) {
        super.writeToBuffer(buf);
        writeUUIDToBuffer(gunID, buf);
        buf.writeInt(bulletNumber);
        writePoint3dToBuffer(position, buf);
        buf.writeByte(hitType.ordinal());
        buf.writeByte(hitSide.ordinal());
        writePoint3dToBuffer(orientationAngles, buf);
    }

    @Override
    public void handle(AWrapperWorld world) {
        RotationMatrix orientation = new RotationMatrix().setToAngles(orientationAngles);
        PartGun gun = world.getBulletGun(gunID);
        if (hitType == HitType.ARMOR_PENETRATION) {
            if (world.isClient() && gun != null) {
                EntityBullet bullet = world.getBullet(gunID, bulletNumber);
                if (bullet != null && world.chunkLoaded(position)) {
                    bullet.playArmorPenetrationEffects(position, orientation, hitSide);
                }
            }
        } else {
            EntityBullet.performGenericHitLogic(gun, bulletNumber, position, orientation, hitSide, hitType);
        }
    }

    @Override
    public void handleFromClient(AWrapperWorld world, IWrapperPlayer sendingPlayer) {
        if (hitType != HitType.ARMOR_PENETRATION) {
            super.handleFromClient(world, sendingPlayer);
            return;
        }

        //The server reports hits for its own bullets.  Accept client reports from the gun's player controller.
        PartGun gun = world.getBulletGun(gunID);
        if (sendingPlayer != null && gun != null && gun.lastController instanceof IWrapperPlayer
                && sendingPlayer.getID().equals(gun.lastController.getID()) && bulletNumber > 0
                && world.getBullet(gunID, bulletNumber) == null && isFinite(position) && isFinite(orientationAngles)
                && world.chunkLoaded(position)) {
            InterfaceManager.packetInterface.sendToAllClients(this);
        }
    }

    private static boolean isFinite(Point3D point) {
        return Double.isFinite(point.x) && Double.isFinite(point.y) && Double.isFinite(point.z);
    }
}
