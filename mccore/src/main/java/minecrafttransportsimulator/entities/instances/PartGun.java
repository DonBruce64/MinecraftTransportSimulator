package minecrafttransportsimulator.entities.instances;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

import minecrafttransportsimulator.baseclasses.BlockHitResult;
import minecrafttransportsimulator.baseclasses.BoundingBox;
import minecrafttransportsimulator.baseclasses.ColorRGB;
import minecrafttransportsimulator.baseclasses.ComputedVariable;
import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.baseclasses.RotationMatrix;
import minecrafttransportsimulator.baseclasses.TransformationMatrix;
import minecrafttransportsimulator.entities.components.AEntityF_Multipart;
import minecrafttransportsimulator.items.components.AItemBase;
import minecrafttransportsimulator.items.instances.ItemBullet;
import minecrafttransportsimulator.items.instances.ItemPartGun;
import minecrafttransportsimulator.jsondefs.JSONAnimationDefinition;
import minecrafttransportsimulator.jsondefs.JSONCameraObject;
import minecrafttransportsimulator.jsondefs.JSONCameraShake;
import minecrafttransportsimulator.jsondefs.JSONAnimationDefinition.AnimationComponentType;
import minecrafttransportsimulator.jsondefs.JSONMuzzle;
import minecrafttransportsimulator.jsondefs.JSONPart.InteractableComponentType;
import minecrafttransportsimulator.jsondefs.JSONPart.LockOnType;
import minecrafttransportsimulator.jsondefs.JSONPart.TargetType;
import minecrafttransportsimulator.jsondefs.JSONPartDefinition;
import minecrafttransportsimulator.jsondefs.JSONText;
import minecrafttransportsimulator.jsondefs.JSONVariableModifier;
import minecrafttransportsimulator.mcinterface.IWrapperEntity;
import minecrafttransportsimulator.mcinterface.IWrapperInventory;
import minecrafttransportsimulator.mcinterface.IWrapperItemStack;
import minecrafttransportsimulator.mcinterface.IWrapperNBT;
import minecrafttransportsimulator.mcinterface.IWrapperPlayer;
import minecrafttransportsimulator.mcinterface.InterfaceManager;
import minecrafttransportsimulator.packets.instances.PacketPartGun;
import minecrafttransportsimulator.packloading.PackParser;
import minecrafttransportsimulator.systems.CameraSystem;
import minecrafttransportsimulator.systems.ConfigSystem;

/**
 * Basic gun class.  This class is responsible for representing a gun in the world.  This gun
 * can be placed on anything and modeled by anything as the code is only for controlling the firing
 * of the gun.  This means this class only stores the internal state of the gun, such as the number
 * of bullets, cooldown time remaining, who is controlling it, etc.  It does NOT set these states, as
 * these are done externally.
 * <br><br>
 * However, since this gun object is responsible for firing bullets, it does need to have spatial awareness.
 * Because of this, the gun contains a position and orientation offset that may be set to "move" the gun in
 * the world.  This should not be confused with the gun's internal orientation, which is set based on commands
 * given to the gun and may change.
 *
 * @author don_bruce
 */
public class PartGun extends APart {
    //Variables based on the specific gun's properties.
    private final double minYaw;
    private final double maxYaw;
    private final double defaultYaw;
    private final double yawSpeed;

    private final double minPitch;
    private final double maxPitch;
    private final double defaultPitch;
    private final double pitchSpeed;

    private final boolean resetPosition;
    private final boolean isHandHeld;
    private final IWrapperPlayer holdingPlayer;

    //Variables that can be modified
    private final ComputedVariable muzzleVelocityVar;
    private final ComputedVariable fireDelayVar;
    private final ComputedVariable bulletSpreadFactorVar;
    private final ComputedVariable knockbackVar;
    private final ComputedVariable pitchRecoilVar;
    private final ComputedVariable pitchRecoveryVar;
    private final ComputedVariable pitchRecoveryTimeVar;
    private final ComputedVariable yawRecoilVar;
    private final ComputedVariable autoReloadVar;
    private final ComputedVariable blockReloadingVar;
    private final ComputedVariable isSemiAutoVar;
    private final ComputedVariable canLockTargetsVar;
    private final ComputedVariable firingRequestedVar;
    private final ComputedVariable ableToFireVar;
    public final ComputedVariable twoHandedVar;

    private final List<PartInteractable> connectedCrates = new ArrayList<>();

    //Stored variables used to determine bullet firing behavior.
    public ItemBullet lastLoadedBullet;
    public final List<ItemBullet> firedBullets = new ArrayList<>();
    private int bulletsFired;
    private int loadedBulletCount;
    private int reloadingBulletCount;
    private int currentMuzzleGroupIndex;
    private final RotationMatrix internalOrientation;
    private final RotationMatrix prevInternalOrientation;
    private final Point3D renderAimAngles = new Point3D();
    private final Point3D renderAimStep = new Point3D();
    private double renderAimStartRate = 1;
    private final RotationMatrix prevRenderMuzzleReference = new RotationMatrix();
    private final RotationMatrix renderMuzzleReference = new RotationMatrix();
    private final RotationMatrix renderMuzzleAim = new RotationMatrix();
    private final Point3D renderMuzzleOrigin = new Point3D();
    private final List<ItemBullet> loadedBullets = new ArrayList<>();
    private final List<Integer> loadedBulletCounts = new ArrayList<>();
    private final List<ItemBullet> reloadingBullets = new ArrayList<>();
    private final List<Integer> reloadingBulletCounts = new ArrayList<>();
    private final Random randomGenerator;

    //These variables are used during firing and will be reset on loading.
    public GunState state;
    public boolean bulletsPresentOnServer;
    public boolean firedThisTick;
    public boolean firedSinceRequested;
    public boolean isReloading;
    public boolean playerHoldingTrigger;
    public boolean playerPressedTrigger;
    public boolean isHandHeldGunAimed;
    public boolean isHandHeldGunEquipped;
    public boolean isHandHeldGunReloadRequested;
    public boolean isRunningInCoaxialMode;
    private boolean isFiringActual;
    private int camOffset;
    private int cooldownTimeRemaining;
    private int reloadDelayRemaining;
    private int reloadStartTimeRemaining;
    private int reloadMainTimeRemaining;
    private int reloadEndTimeRemaining;
    private int pitchRecoveryTimeRemaining;
    private int windupTimeCurrent;
    private int windupRotation;
    private long lastMillisecondFired;
    private IWrapperEntity currentController;
    public IWrapperEntity lastController;
    private PartSeat lastControllerSeat;
    private UUID cameraControllerID;
    private final Point3D cameraControlAngles = new Point3D();
    private UUID cameraControllerSentID;
    private boolean cameraControlActiveThisTick;
    private final Point3D pendingCameraAim = new Point3D();
    private final Point3D playerAimStep = new Point3D();
    private IWrapperEntity playerAimController;
    private PartSeat playerAimSeat;
    private JSONCameraObject playerAimCamera;
    private long lastPlayerAimTick;
    private Point3D controllerRelativeLookVector = new Point3D();
    public IWrapperEntity entityTarget;
    public PartEngine engineTarget;
    public Point3D targetPosition;
    public EntityBullet currentBullet;
    public final Set<EntityBullet> activeManualBullets = new HashSet<>();
    private final Point3D bulletPosition = new Point3D();
    private final Point3D bulletVelocity = new Point3D();
    private final RotationMatrix bulletOrientation = new RotationMatrix();
    private final Point3D bulletPositionRender = new Point3D();
    private final Point3D bulletVelocityRender = new Point3D();
    private final RotationMatrix bulletOrientationRender = new RotationMatrix();
    private final List<PartSeat> seatsControllingGun = new ArrayList<>();
    private final List<PartGun> coaxialGuns = new ArrayList<>();

    //Temp helper variables for calculations
    private final Point3D targetVector = new Point3D();
    private final Point3D targetAngles = new Point3D();
    private final Point3D controllerAngles = new Point3D();
    private final RotationMatrix firingSpreadRotation = new RotationMatrix();
    private final RotationMatrix pitchMuzzleRotation = new RotationMatrix();
    private final RotationMatrix yawMuzzleRotation = new RotationMatrix();
    private final RotationMatrix controllerCameraGunOrientation = new RotationMatrix();
    private final RotationMatrix controllerCameraOrientation = new RotationMatrix();
    private final Point3D normalizedConeVector = new Point3D();
    private final Point3D normalizedEntityVector = new Point3D();
    private final Point3D controllerCameraRelativeAngles = new Point3D();

    //Track previous targets to detect changes for registration
    private PartEngine prevEngineTarget = null;
    private IWrapperEntity prevEntityTarget = null;

    //Global data.
    private static final int PITCH_RECOIL_CLAMPING = 80;
    private static final int PLAYER_AIM_RAMP_TICKS = 4;
    private static final int CAMERA_AIM_LEAD_TICKS = 4;
    private static final double PLAYER_AIM_SETTLE_ANGLE = 0.001;

    public PartGun(AEntityF_Multipart<?> entityOn, IWrapperPlayer placingPlayer, JSONPartDefinition placementDefinition, ItemPartGun item, IWrapperNBT data) {
        super(entityOn, placingPlayer, placementDefinition, item, data);

        //Set min/max yaw/pitch angles based on our definition and the entity definition.
        //If the entity definition min/max yaw is -180 to 180, set it to that.  Otherwise, get the max bounds.
        //Yaw/Pitch set to 0 is ignored as it's assumed to be un-defined.
        if (placementDefinition.minYaw == -180 && placementDefinition.maxYaw == 180) {
            this.minYaw = -180;
            this.maxYaw = 180;
        } else {
            if (definition.gun.minYaw != 0) {
                this.minYaw = placementDefinition.minYaw != 0 ? Math.max(definition.gun.minYaw, placementDefinition.minYaw) : definition.gun.minYaw;
            } else {
                this.minYaw = placementDefinition.minYaw;
            }
            if (definition.gun.maxYaw != 0) {
                this.maxYaw = placementDefinition.maxYaw != 0 ? Math.min(definition.gun.maxYaw, placementDefinition.maxYaw) : definition.gun.maxYaw;
            } else {
                this.maxYaw = placementDefinition.maxYaw;
            }
        }
        if (placementDefinition.defaultYaw != 0 && placementDefinition.defaultYaw >= minYaw && placementDefinition.defaultYaw <= maxYaw) {
            this.defaultYaw = placementDefinition.defaultYaw;
        } else {
            this.defaultYaw = definition.gun.defaultYaw;
        }
        if (definition.gun.yawSpeed != 0 && placementDefinition.yawSpeed != 0) {
            this.yawSpeed = definition.gun.yawSpeed < placementDefinition.yawSpeed ? definition.gun.yawSpeed : placementDefinition.yawSpeed;
        } else if (definition.gun.yawSpeed != 0) {
            this.yawSpeed = definition.gun.yawSpeed;
        } else {
            this.yawSpeed = placementDefinition.yawSpeed;
        }

        //Swap min and max pitch.  In JSON, negative values are down and positive up.
        //But for us, positive is down and negative is up.
        if (definition.gun.minPitch != 0) {
            this.minPitch = placementDefinition.maxPitch != 0 ? Math.max(-definition.gun.maxPitch, -placementDefinition.maxPitch) : -definition.gun.maxPitch;
        } else {
            this.minPitch = -placementDefinition.maxPitch;
        }
        if (definition.gun.minPitch != 0) {
            this.maxPitch = placementDefinition.minPitch != 0 ? Math.min(-definition.gun.minPitch, -placementDefinition.minPitch) : -definition.gun.minPitch;
        } else {
            this.maxPitch = -placementDefinition.minPitch;
        }
        if (placementDefinition.defaultPitch != 0 && -placementDefinition.defaultPitch >= minPitch && -placementDefinition.defaultPitch <= maxPitch) {
            this.defaultPitch = -placementDefinition.defaultPitch;
        } else {
            this.defaultPitch = -definition.gun.defaultPitch;
        }
        if (definition.gun.pitchSpeed != 0 && placementDefinition.pitchSpeed != 0) {
            this.pitchSpeed = definition.gun.pitchSpeed < placementDefinition.pitchSpeed ? definition.gun.pitchSpeed : placementDefinition.pitchSpeed;
        } else if (definition.gun.pitchSpeed != 0) {
            this.pitchSpeed = definition.gun.pitchSpeed;
        } else {
            this.pitchSpeed = placementDefinition.pitchSpeed;
        }
        
        this.resetPosition = definition.gun.resetPosition || placementDefinition.resetPosition;
        this.isHandHeld = entityOn instanceof EntityPlayerGun;
        this.holdingPlayer = isHandHeld ? ((EntityPlayerGun) entityOn).player : null;

        //Load saved data.
        if (data != null) {
            this.state = GunState.values()[data.getInteger("state")];
            this.bulletsFired = data.getInteger("bulletsFired");
            this.currentMuzzleGroupIndex = data.getInteger("currentMuzzleGroupIndex");
            this.internalOrientation = new RotationMatrix();
            if (!isHandHeld) {
                internalOrientation.setToAngles(data.getPoint3d("internalAngles"));
            }
            for(int i=0; i<data.getInteger("loadedBulletsSize"); ++i) {
                IWrapperNBT bulletData = data.getData("loadedBullet" + i);
                loadedBullets.add(bulletData.getPackItem());
                int count = bulletData.getInteger("count");
                loadedBulletCounts.add(count);
                loadedBulletCount += count;
            }
            for (int i = 0; i < data.getInteger("reloadingBulletsSize"); ++i) {
                IWrapperNBT bulletData = data.getData("reloadingBullet" + i);
                reloadingBullets.add(bulletData.getPackItem());
                int count = bulletData.getInteger("count");
                reloadingBulletCounts.add(count);
                reloadingBulletCount += count;
            }
            reloadStartTimeRemaining = data.getInteger("reloadStartTimeRemaining");
            reloadMainTimeRemaining = data.getInteger("reloadMainTimeRemaining");
            reloadEndTimeRemaining = data.getInteger("reloadEndTimeRemaining");
            isReloading = reloadStartTimeRemaining != 0 || reloadMainTimeRemaining != 0 || reloadEndTimeRemaining != 0;

            if (!loadedBullets.isEmpty()) {
                lastLoadedBullet = loadedBullets.get(0);
                if (world.isClient()) {
                    bulletsPresentOnServer = true;
                }
            }
            if (data.getBoolean("savedSeed")) {
                long randomSeed = (((long) data.getInteger("randomSeedPart1")) << 32) | (data.getInteger("randomSeedPart2") & 0xffffffffL);
                randomGenerator = new Random(randomSeed);
            } else {
                randomGenerator = new Random();
            }
        } else {
            this.state = GunState.INACTIVE;
            this.internalOrientation = new RotationMatrix();
            randomGenerator = new Random();
            if (definition.gun.preloadedBullet != null) {
                String[] splitName = definition.gun.preloadedBullet.split(":");
                ItemBullet loadedBullet = PackParser.getItem(splitName[0], splitName[1]);
                if (loadedBullet != null) {
                    loadedBullets.add(loadedBullet);
                    this.lastLoadedBullet = loadedBullet;
                    loadedBulletCounts.add(loadedBullet.definition.bullet.quantity);
                    loadedBulletCount = loadedBullet.definition.bullet.quantity;
                } else {
                    InterfaceManager.coreInterface.logError("Tried to load preloaded bullet " + definition.gun.preloadedBullet + " into gun " + definition + " but couldn't because the bullet doesn't exist.  Report this to the pack author!");
                }
            }
        }
        this.prevInternalOrientation = new RotationMatrix().set(internalOrientation);
        renderAimAngles.set(internalOrientation.angles);

        addVariable(this.muzzleVelocityVar = new ComputedVariable(this, "muzzleVelocity"));
        addVariable(this.fireDelayVar = new ComputedVariable(this, "fireDelay"));
        addVariable(this.bulletSpreadFactorVar = new ComputedVariable(this, "bulletSpreadFactor"));
        addVariable(this.knockbackVar = new ComputedVariable(this, "knockback"));
        addVariable(this.pitchRecoilVar = new ComputedVariable(this, "pitchRecoil"));
        addVariable(this.pitchRecoveryVar = new ComputedVariable(this, "pitchRecovery"));
        addVariable(this.pitchRecoveryTimeVar = new ComputedVariable(this, "pitchRecoveryTime"));
        addVariable(this.yawRecoilVar = new ComputedVariable(this, "yawRecoil"));
        addVariable(this.autoReloadVar = new ComputedVariable(this, "autoReload"));
        addVariable(this.blockReloadingVar = new ComputedVariable(this, "blockReloading"));
        addVariable(this.isSemiAutoVar = new ComputedVariable(this, "isSemiAuto"));
        addVariable(this.canLockTargetsVar = new ComputedVariable(this, "canLockTargets"));
        addVariable(this.ableToFireVar = new ComputedVariable(this, "ableToFire"));
        addVariable(this.firingRequestedVar = new ComputedVariable(this, "firingRequested"));
        addVariable(this.twoHandedVar = new ComputedVariable(this, "isTwoHanded"));
    }

    @Override
    public boolean interact(IWrapperPlayer player) {
        //Check to see if we have any bullets in our hands.
        //If so, try to re-load this gun with them.
        if (isActiveVar.isActive && reloadDelayRemaining == 0) {
            IWrapperItemStack heldStack = player.getHeldStack();
            if (tryToReload(heldStack, false) && !player.isCreative()) {
                player.getInventory().removeFromSlot(player.getHotbarIndex(), 1);
            }
        }
        return true;
    }

    @Override
    public void update() {
        //Set gun state and do updates.
        cameraControlActiveThisTick = false;
        firedThisTick = false;
        isRunningInCoaxialMode = false;
        prevInternalOrientation.set(internalOrientation);
        if (world.isClient()) {
            prevRenderMuzzleReference.set(zeroReferenceOrientation);
        }
        updateCoaxialReferenceOrientation();
        if (placementDefinition.isCoAxial && partOn instanceof PartGun) {
            synchronizeCoaxialOrientation((PartGun) partOn);
        }
        if (currentBullet != null && !currentBullet.isValid) {
            currentBullet = null;
        }
        if (isActiveVar.isActive && !isSpareVar.isActive) {
            //Check if we have a controller.
            //We aren't making sentry turrets here.... yet.
            currentController = getGunController();
            if (currentController != null) {
                lastController = currentController;
                if (isHandHeld) {
                    state = state.promote(GunState.CONTROLLED);
                } else {
                    //If this gun type can only have one selected at a time, check that this has the selected index.
                    lastControllerSeat = (PartSeat) lastController.getEntityRiding();
                    if (cachedItem == lastControllerSeat.activeGunItem && (!definition.gun.fireSolo || lastControllerSeat.gunGroups.get(cachedItem).get(lastControllerSeat.gunIndex) == this)) {
                        state = state.promote(GunState.CONTROLLED);
                    } else {
                        state = state.demote(GunState.ACTIVE);
                        currentController = null;
                        entityTarget = null;
                        engineTarget = null;
                        updateTargetRegistration();
                    }
                }
            }
            if (currentController == null) {
                //Coaxial guns share aiming control, but only the selected gun may fire.
                for (PartGun gun : coaxialGuns) {
                    if (!gun.isActiveVar.isActive || gun.isSpareVar.isActive) {
                        continue;
                    }
                    IWrapperEntity coaxialController = gun.getGunController();
                    if (coaxialController != null) {
                        PartSeat coaxialSeat = (PartSeat) coaxialController.getEntityRiding();
                        if (gun.cachedItem == coaxialSeat.activeGunItem && (!gun.definition.gun.fireSolo || coaxialSeat.gunGroups.get(gun.cachedItem).get(coaxialSeat.gunIndex) == gun)) {
                            currentController = coaxialController;
                            lastController = coaxialController;
                            lastControllerSeat = coaxialSeat;
                            state = state.promote(GunState.CONTROLLED);
                            isRunningInCoaxialMode = true;
                            break;
                        }
                    }
                }

                if (currentController == null) {
                    state = state.demote(GunState.ACTIVE);
                    //If we are hand-held, we need to die since we aren't a valid gun.
                    if (isHandHeld) {
                        remove();
                        return;
                    }
                }
            }

            //Adjust yaw and pitch to the direction of the controller.
            if (state.isAtLeast(GunState.CONTROLLED)) {
                handleControl(currentController);
                if (isRunningInCoaxialMode) {
                    state = state.demote(GunState.ACTIVE);
                    currentController = null;
                    entityTarget = null;
                    engineTarget = null;
                    updateTargetRegistration();
                }
            }

            //If we can accept bullets, and aren't currently loading any, re-load ourselves from any inventories.
            //While the reload method checks for reload time, we check here to save on code processing.
            //No sense in looking for bullets if we can't load them anyways.
            if (!world.isClient()) {
                //Don't process reload stuff when at the end of the reloading phase if we are clipless, wait for the next phase.
                //Clipped guns we can't reload if we're already reloading.
                if (!blockReloadingVar.isActive && reloadDelayRemaining == 0 && (!isReloading || (definition.gun.isClipless && reloadMainTimeRemaining != 0))) {
                    if (isHandHeld) {
                        if ((loadedBulletCount == 0 && playerPressedTrigger) || isHandHeldGunReloadRequested || autoReloadVar.isActive) {
                            //Check the player's inventory for bullets.
                            IWrapperInventory inventory = ((IWrapperPlayer) lastController).getInventory();
                            for (int i = 0; i < inventory.getSize(); ++i) {
                                if (tryToReload(inventory.getStack(i), isHandHeldGunReloadRequested && !definition.gun.isClipless)) {
                                    //Bullet is right type, and we can fit it.  Remove from player's inventory and add to the gun.
                                    if (!ConfigSystem.settings.general.devMode.value) {
                                        inventory.removeFromSlot(i, 1);
                                    }
                                    break;
                                }
                            }
                        }
                    } else {
                        if (autoReloadVar.isActive) {
                            //Iterate through all the inventory slots in crates to try to find matching ammo.
                            for (PartInteractable crate : connectedCrates) {
                                if (crate.isActiveVar.isActive) {
                                    EntityInventoryContainer inventory = crate.inventory;
                                    for (int i = 0; i < inventory.getSize(); ++i) {
                                        if (tryToReload(inventory.getStack(i), false)) {
                                            //Bullet is right type, and we can fit it.  Remove from crate and add to the gun.
                                            //Return here to ensure we don't set the loadedBullet to blank since we found bullets.
                                            if (!ConfigSystem.settings.general.devMode.value) {
                                                inventory.removeFromSlot(i, 1);
                                            }
                                            break;
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            //Set final gun active state and variables, and fire if those line up with conditions.
            //Note that this code runs concurrently on the client and server.  This prevents the need for packets for bullet
            //spawning and ensures that they spawn every tick on quick-firing guns.  Hits are registered on both sides, but
            //hit processing is only done on the server; clients just de-spawn the bullet and wait for packets.
            //Because of this, there is no linking between client and server bullets, and therefore they do not handle NBT or UUIDs.
            boolean serverIsPrimaryController = lastLoadedBullet != null && (lastLoadedBullet.definition.bullet.isLongRange || !(lastController instanceof IWrapperPlayer));
            boolean hasBulletsToFire = loadedBulletCount > 0 || (world.isClient() && serverIsPrimaryController && bulletsPresentOnServer);
            if (state.isAtLeast(GunState.FIRING_REQUESTED)) {
                if (ableToFireVar.isActive) {
                    //Get current group and use it to determine firing offset.
                    //Don't calculate this if we already did on a prior firing command.
                    if (camOffset <= 0) {
                        if (!definition.gun.fireSolo && lastControllerSeat != null) {
                            List<PartGun> gunGroup = lastControllerSeat.gunGroups.get(cachedItem);
                            int thisGunIndex = gunGroup.indexOf(this);
                            if (lastControllerSeat.gunGroupIndex == thisGunIndex) {
                                if (gunGroup.size() > 1) {
                                    camOffset = ((int) fireDelayVar.currentValue) / gunGroup.size();
                                } else {
                                    camOffset = 0;
                                }
                            } else {
                                //Wait for our turn.
                                camOffset = -1;
                            }
                        }
                    } else {
                        --camOffset;
                    }

                    //If we have bullets, try and fire them.
                    //The only exception is if the server is the controller, in that case fire until we are told to stop.
                    //This can happen if the gun fires quickly and bullet counts get de-synced with on/off states.
                    boolean cycledGun = false;
                    if (hasBulletsToFire) {
                        state = state.promote(GunState.FIRING_CURRENTLY);

                        //If we are in our cam, fire the bullets.
                        if (camOffset == 0) {
                            JSONCameraShake cameraShakeParams = definition.gun.cameraShakeParams;
                            double cameraShakeStrength = 0;
                            for (JSONMuzzle muzzle : definition.gun.muzzleGroups.get(currentMuzzleGroupIndex).muzzles) {
                                //Spawn a bullet for each pellet.
                                for (int i = 0; i < (lastLoadedBullet.definition.bullet.pellets > 0 ? lastLoadedBullet.definition.bullet.pellets : 1); i++) {
                                    //Need to increment the bullet count, even if we're not actually firing the bullet, so we sync state.
                                    //Note that this takes into account pellets too since they are each their own entity.
                                    ++bulletsFired;
                                    if (!lastLoadedBullet.definition.bullet.isBlank && (world.isClient() || serverIsPrimaryController)) {
                                        //Get the bullet's state.
                                        setBulletSpawn(bulletPosition, bulletVelocity, bulletOrientation, muzzle, true);

                                        //Add the bullet to the world.
                                        //If the bullet is a missile, give it a target.
                                        EntityBullet newBullet;
                                        if (lastLoadedBullet.definition.bullet.turnRate > 0) {
                                            if (entityTarget != null) {
                                                newBullet = new EntityBullet(bulletPosition, bulletVelocity, bulletOrientation, this, bulletsFired, entityTarget);
                                            } else if (engineTarget != null) {
                                                newBullet = new EntityBullet(bulletPosition, bulletVelocity, bulletOrientation, this, bulletsFired, engineTarget);
                                            } else if (definition.gun.lockOnType == LockOnType.MANUAL) {
                                                newBullet = new EntityBullet(bulletPosition, bulletVelocity, bulletOrientation, this, bulletsFired, targetPosition);
                                                activeManualBullets.add(newBullet);
                                            } else {
                                                //No entity found, just fire missile off in direction facing.
                                                newBullet = new EntityBullet(bulletPosition, bulletVelocity, bulletOrientation, this, bulletsFired);
                                            }
                                        } else {
                                            newBullet = new EntityBullet(bulletPosition, bulletVelocity, bulletOrientation, this, bulletsFired);
                                        }
                                        world.addEntity(newBullet);
                                    }
                                }

                                //Now do knockback and recoil, if it exists.
                                if (isHandHeld) {
                                    if (!world.isClient()) {
                                        performGunHandheldMovements();
                                        InterfaceManager.packetInterface.sendToAllClients(new PacketPartGun(this, PacketPartGun.Request.HANDHELD_MOVEMENTS));
                                    } else if (InterfaceManager.clientInterface.getClientPlayer().equals(lastController)) {
                                        InterfaceManager.packetInterface.sendToServer(new PacketPartGun(this, PacketPartGun.Request.HANDHELD_MOVEMENTS));
                                    }
                                }

                                //Decrement bullets, but check to make sure we still have some.
                                //We might have a partial volley with only some muzzles firing in this group, so if we did, break out early.
                                //Also add a bullet to the fired list, since the last loaded could be changed if we change ammo.
                                cameraShakeStrength += cameraShakeParams != null && cameraShakeParams.strength != null ? cameraShakeParams.strength : lastLoadedBullet.definition.bullet.diameter;
                                firedBullets.add(lastLoadedBullet);
                                if (loadedBulletCount > 0) {
                                    --loadedBulletCount;
                                    int count = loadedBulletCounts.get(0);
                                    if (--count == 0) {
                                        //Need to set next bullet in the queue, if we have one.
                                        loadedBullets.remove(0);
                                        loadedBulletCounts.remove(0);
                                        if (!loadedBullets.isEmpty()) {
                                            lastLoadedBullet = loadedBullets.get(0);
                                        } else {
                                            if (!world.isClient()) {
                                                InterfaceManager.packetInterface.sendToAllClients(new PacketPartGun(this, PacketPartGun.Request.BULLETS_OUT));
                                            }
                                            break;
                                        }
                                    } else {
                                        loadedBulletCounts.set(0, count);
                                    }
                                }
                            }

                            if (!world.isClient()) {
                                CameraSystem.sendGunshotCameraShake(world, position, cameraShakeStrength, cameraShakeParams != null ? cameraShakeParams.radius : 0, cameraShakeParams != null ? cameraShakeParams.duration : 0, cameraShakeParams != null ? cameraShakeParams.intensity : 1);
                            }

                            //Update states.
                            cooldownTimeRemaining = (int) fireDelayVar.currentValue;
                            firedThisTick = true;
                            firedSinceRequested = true;
                            cycledGun = true;
                            lastMillisecondFired = System.currentTimeMillis();
                            if (definition.gun.muzzleGroups.size() == ++currentMuzzleGroupIndex) {
                                currentMuzzleGroupIndex = 0;
                            }
                        }
                    } else if (camOffset == 0) {
                        //Got to end of cam with no bullets, cycle gun.
                        cycledGun = true;
                    }
                    if (cycledGun) {
                        if (lastControllerSeat != null) {
                            List<PartGun> gunGroup = lastControllerSeat.gunGroups.get(cachedItem);
                            int currentIndex = gunGroup.indexOf(this);
                            if (currentIndex + 1 < gunGroup.size()) {
                                lastControllerSeat.gunGroupIndex = currentIndex + 1;
                            } else {
                                lastControllerSeat.gunGroupIndex = 0;
                            }
                        }
                    }
                } else {
                    state = state.demote(GunState.FIRING_REQUESTED);
                }
            } else {
                firedSinceRequested = false;
            }

            //Keep actual firing active between shots, but only after a shot starts the current burst.
            isFiringActual = firedThisTick || (isFiringActual && state.isAtLeast(GunState.FIRING_REQUESTED)
                && hasBulletsToFire && !isReloading && !isSemiAutoVar.isActive
                && windupTimeCurrent == definition.gun.windupTime
                && (ableToFireVar.isActive || cooldownTimeRemaining > 0));

            //Handle reload delay and recoil.
            if (state.isAtLeast(GunState.FIRING_CURRENTLY) || (cooldownTimeRemaining != 0 && !isSemiAutoVar.isActive)) {
                reloadDelayRemaining = definition.gun.reloadDelay;
            } else {
                if (reloadDelayRemaining > 0) {
                    --reloadDelayRemaining;
                }
                if (pitchRecoveryTimeRemaining != 0) {
                    RotationMatrix playerOrientation = holdingPlayer.getOrientation();
                    double correction = pitchRecoveryVar.currentValue / pitchRecoveryTimeVar.currentValue;
                    if (playerOrientation.angles.x + correction > PITCH_RECOIL_CLAMPING) {
                        correction = PITCH_RECOIL_CLAMPING - playerOrientation.angles.x;
                    }
                    playerOrientation.rotateX(correction);
                    playerOrientation.convertToAngles();
                    holdingPlayer.setOrientation(playerOrientation);
                    --pitchRecoveryTimeRemaining;
                }
            }
        } else {
            //Inactive gun, set as such and set to default position if we have one.
            state = GunState.INACTIVE;
            isFiringActual = false;
            entityTarget = null;
            engineTarget = null;
            updateTargetRegistration();
            if (resetPosition) {
                handleMovement(defaultYaw - internalOrientation.angles.y, defaultPitch - internalOrientation.angles.x);
            }
        }

        //If we are reloading, decrement the reloading timer.
        //If we are done reloading, add the new bullets.
        //This comes after the reloading block as we need a 0/1 state-change for the various animations,
        //so at some point the reload time needs to hit 0.
        //This is something we do regardless of active status, since even inactive guns can have bullets put into them.
        if (isReloading) {
            if (reloadStartTimeRemaining > 0) {
                --reloadStartTimeRemaining;
            } else if (reloadMainTimeRemaining > 0) {
                --reloadMainTimeRemaining;
                if (reloadMainTimeRemaining == 0) {
                    ItemBullet bulletToLoad = reloadingBullets.remove(0);
                    int countToLoad = reloadingBulletCounts.remove(0);
                    loadedBullets.add(bulletToLoad);
                    loadedBulletCounts.add(countToLoad);
                    if (loadedBullets.size() == 1) {
                        //Just got our first bullet, set variable.
                        lastLoadedBullet = bulletToLoad;
                    }
                    loadedBulletCount += countToLoad;
                    reloadingBulletCount -= countToLoad;
                    firedBullets.clear();//Clear fired bullets in case we haven't used them for any animations, don't want an overflow list.
                    if (!world.isClient()) {
                        InterfaceManager.packetInterface.sendToAllClients(new PacketPartGun(this, PacketPartGun.Request.BULLETS_PRESENT));
                    }
                    if (reloadingBullets.isEmpty() && reloadEndTimeRemaining == 0) {
                        //No winddown, and no bullets left to reload, reloading ends here.
                        isReloading = false;
                    }
                }
            } else if (!reloadingBullets.isEmpty()) {
                //Go around again, we just needed to wait 1 tick for systems to see a 0->1 state change.
                reloadMainTimeRemaining = definition.gun.reloadTime;
            } else if (--reloadEndTimeRemaining == 0) {
                isReloading = false;
            }
        }

        //Increment or decrement windup.
        //This is done outside the main active area as windup can wind-down on deactivated guns.
        if (state.isAtLeast(GunState.FIRING_REQUESTED)) {
            if (windupTimeCurrent < definition.gun.windupTime) {
                ++windupTimeCurrent;
            }
        } else if (windupTimeCurrent > 0) {
            if (definition.gun.windsDownInstantly) {
                windupTimeCurrent = 0;
            } else {
                --windupTimeCurrent;
            }
        }
        windupRotation += windupTimeCurrent;

        //Decrement cooldown, if we have it.
        if (cooldownTimeRemaining > 0) {
            --cooldownTimeRemaining;
        }

        //Reset flags.
        isHandHeldGunReloadRequested = false;
        playerPressedTrigger = false;

        if (!cameraControlActiveThisTick) {
            clearCameraControl();
        }

        if (world.isClient()) {
            Point3D angles = internalOrientation.angles;
            double pitchStep = angles.x - renderAimAngles.x;
            double yawStep = wrapYawDelta(angles.y - renderAimAngles.y);
            double movementSquared = pitchStep * pitchStep + yawStep * yawStep;
            //Use the previous rate along the new turn and keep the curve between the tick poses.
            double previousRate = renderAimStep.x * pitchStep + renderAimStep.y * yawStep;
            renderAimStartRate = movementSquared > 0 ? Math.max(0, Math.min(2, previousRate / movementSquared)) : 1;
            renderAimStep.set(pitchStep, yawStep, 0);
            renderAimAngles.set(angles);
        }

        //Now run super.  This needed to wait for the gun states to ensure proper states.
        super.update();
        updateCoaxialReferenceOrientation();

        //If we have a controller seat on us, adjust the player's facing to account for our movement.
        //If we don't, we'll just rotate forever.
        if (lastControllerSeat != null && parts.contains(lastControllerSeat)) {
            orientation.convertToAngles();
            lastControllerSeat.riderRelativeOrientation.angles.y -= (orientation.angles.y - prevOrientation.angles.y);
            lastControllerSeat.riderRelativeOrientation.angles.x -= (orientation.angles.x - prevOrientation.angles.x);
            if (lastControllerSeat.isRiderCameraInputActive) {
                lastControllerSeat.riderCameraInputOrientation.angles.y -= (orientation.angles.y - prevOrientation.angles.y);
                lastControllerSeat.riderCameraInputOrientation.angles.x -= (orientation.angles.x - prevOrientation.angles.x);
            }
        }
    }

    @Override
    public void remove() {
        clearCameraControl();
        super.remove();
    }

    @Override
    public void updatePartList() {
        super.updatePartList();

        seatsControllingGun.clear();
        addLinkedPartsToList(seatsControllingGun, PartSeat.class);
        for (APart part : parts) {
            if (part instanceof PartSeat) {
                seatsControllingGun.add((PartSeat) part);
            }
        }

        coaxialGuns.clear();
        for (APart part : parts) {
            if (part instanceof PartGun && part.placementDefinition.isCoAxial) {
                coaxialGuns.add((PartGun) part);
            }
        }
        if (placementDefinition.isCoAxial && partOn != null) {
            if (partOn instanceof PartGun) {
                coaxialGuns.add((PartGun) partOn);
            } else {
                //A non-gun turret is aimed through its child guns' movement variables.
                for (APart part : partOn.parts) {
                    if (part != this && part instanceof PartGun && part.placementDefinition.isCoAxial) {
                        coaxialGuns.add((PartGun) part);
                    }
                }
            }
        }

        connectedCrates.clear();
        for (APart part : parts) {
            if (part instanceof PartInteractable) {
                connectedCrates.add((PartInteractable) part);
            }
        }
        addLinkedPartsToList(connectedCrates, PartInteractable.class);
        connectedCrates.removeIf(crate -> crate.definition.interactable.interactionType != InteractableComponentType.CRATE || !crate.definition.interactable.feedsVehicles);
    }

    @Override
    public void setVariableDefaults() {
        super.setVariableDefaults();
        muzzleVelocityVar.setTo(definition.gun.muzzleVelocity, false);
        fireDelayVar.setTo(definition.gun.fireDelay, false);
        bulletSpreadFactorVar.setTo(definition.gun.bulletSpreadFactor, false);
        knockbackVar.setTo(definition.gun.knockback, false);
        pitchRecoilVar.setTo(definition.gun.pitchRecoil, false);
        pitchRecoveryVar.setTo(definition.gun.pitchRecovery, false);
        pitchRecoveryTimeVar.setTo(definition.gun.pitchRecoveryTime, false);
        yawRecoilVar.setTo(definition.gun.yawRecoil, false);
        autoReloadVar.setTo(definition.gun.autoReload ? 1 : 0, false);
        blockReloadingVar.setTo(definition.gun.blockReloading ? 1 : 0, false);
        isSemiAutoVar.setTo(definition.gun.isSemiAuto ? 1 : 0, false);
        canLockTargetsVar.setTo(definition.gun.canLockTargets ? 1 : 0, false);
        twoHandedVar.setTo(definition.gun.isTwoHanded ? 1 : 0, false);
        ableToFireVar.setTo(windupTimeCurrent == definition.gun.windupTime && cooldownTimeRemaining == 0 && !isReloading && (!isSemiAutoVar.isActive || !firedSinceRequested) ? 1 : 0, false);
        firingRequestedVar.setTo(playerHoldingTrigger ? 1 : 0, false);
    }

    @Override
    public void updateVariableModifiers() {
        //Yaw and pitch are special-case here since they're part of a struct VS a single variable.
        if (definition.variableModifiers != null) {
            for (JSONVariableModifier modifier : definition.variableModifiers) {
                switch (modifier.variable) {
                    case "gun_yaw":
                        internalOrientation.angles.y = adjustVariable(modifier, internalOrientation.angles.y);
                        break;
                    case "gun_pitch":
                        internalOrientation.angles.x = adjustVariable(modifier, internalOrientation.angles.x);
                        break;
                    default:
                    	ComputedVariable variable = getOrCreateVariable(modifier.variable);
                    	variable.setTo(adjustVariable(modifier, variable.currentValue), false);
                        break;
                }
            }
        }
    }

    /**
     * Guns on a non-gun coaxial mount inherit its animated orientation for aiming and firing.
     * A gun that drives the mount keeps its unanimated reference to avoid rotation feedback.
     */
    private void updateCoaxialReferenceOrientation() {
        if (placementDefinition.isCoAxial && partOn != null && !(partOn instanceof PartGun)) {
            if (partOn.definition.generic.movementAnimations != null) {
                for (JSONAnimationDefinition animation : partOn.definition.generic.movementAnimations) {
                    if (animation.animationType == AnimationComponentType.ROTATION && partOn.getOrCreateVariable(animation.variable).entity == this) {
                        return;
                    }
                }
            }
            zeroReferenceOrientation.set(partOn.orientation);
            if (placementDefinition.rot != null) {
                zeroReferenceOrientation.multiply(placementDefinition.rot);
            }
        }
    }

    /**
     * Coaxial guns on a gun share its physical movement, including while selected or uncontrolled.
     * Applying a second slew rate would let a moving turret leave its coaxial guns behind.
     */
    private void synchronizeCoaxialOrientation(PartGun parentGun) {
        zeroReferenceOrientation.set(parentGun.zeroReferenceOrientation);
        if (placementDefinition.rot != null) {
            zeroReferenceOrientation.multiply(placementDefinition.rot);
        }
        controllerCameraGunOrientation.setToAngles(parentGun.internalOrientation.angles);
        controllerCameraOrientation.set(parentGun.zeroReferenceOrientation).multiply(controllerCameraGunOrientation);
        controllerRelativeLookVector.computeVectorAngles(controllerCameraOrientation, zeroReferenceOrientation);
        internalOrientation.angles.x = Math.max(minPitch, Math.min(maxPitch, controllerRelativeLookVector.x));
        internalOrientation.angles.y = Math.max(minYaw, Math.min(maxYaw, controllerRelativeLookVector.y));
        if (internalOrientation.angles.y - prevInternalOrientation.angles.y > 180) {
            prevInternalOrientation.angles.y += 360;
        } else if (internalOrientation.angles.y - prevInternalOrientation.angles.y < -180) {
            prevInternalOrientation.angles.y -= 360;
        }
    }

    /**
     * Helper method to calculate yaw/pitch movement.  Takes controller
     * look vector into account, as well as gun position.  Does not take
     * gun clamping into account as that's done in {@link #handleMovement(double, double)}
     */
    private void handleControl(IWrapperEntity controller) {
        //If the controller isn't a player, but is a NPC, make them look at the nearest hostile mob.
        //We also get a flag to see if the gun is currently pointed to the hostile mob.
        //If not, then we don't fire the gun, as that'd waste ammo.
        //Need to aim for the middle of the mob, not their base (feet).
        //Also make the gunner account for bullet delay and movement of the hostile.
        //This makes them track better when the target is moving.
        //We only do this
        if (!(controller instanceof IWrapperPlayer)) {
            //Get new target if we don't have one, or if we've gone 1 second and we have a closer target by 5 blocks.
            boolean checkForCloser = entityTarget != null && ticksExisted % 20 == 0;
            if (entityTarget == null || checkForCloser) {
                for (IWrapperEntity entity : world.getEntitiesHostile(controller, 128)) {
                    if (validateTarget(controller, entity)) {
                        if (entityTarget != null) {
                            double distanceToBeat = position.distanceTo(entityTarget.getPosition());
                            if (checkForCloser) {
                                distanceToBeat += 5;
                            }
                            if (position.distanceTo(entity.getPosition()) > distanceToBeat) {
                                continue;
                            }
                        }
                        entityTarget = entity;
                    }
                }
            }

            //If we have a target, validate it and try to hit it.
            if (entityTarget != null) {
                if (validateTarget(controller, entityTarget)) {
                    controllerAngles.set(targetVector).getAngles(true);
                    controller.setYaw(controllerAngles.y);
                    controller.setPitch(controllerAngles.x);

                    //Only fire if we're within 1 movement increment of the target.
                    if (Math.abs(targetAngles.y - internalOrientation.angles.y) < yawSpeed && Math.abs(targetAngles.x - internalOrientation.angles.x) < pitchSpeed) {
                        state = state.promote(GunState.FIRING_REQUESTED);
                    } else {
                        state = state.demote(GunState.CONTROLLED);
                    }
                } else {
                    entityTarget = null;
                    updateTargetRegistration();
                    state = state.demote(GunState.CONTROLLED);
                }
            } else {
                state = state.demote(GunState.CONTROLLED);
            }
        } else {
            //Player-controlled gun.
            //Check for a target for this gun if we have a lock-on missile.
            //Only do this once every 1/2 second.
            //First, check if the loaded bullet is guided
            if (canLockTargetsVar.isActive || (lastLoadedBullet != null && lastLoadedBullet.definition.bullet.turnRate > 0)) {
                //We are the type of bullet to get a target, figure out if we need one, or we don't do auto-targeting.
                //If we do auto-target, we need to create a vector to look though.
                Point3D startPoint = null;
                Point3D searchVector = null;
                double coneAngle = 0;
                switch (definition.gun.lockOnType) {
                    case DEFAULT: {
                        //Default gets target based on controller eyes and where they are looking.
                        //Need to get their eye position though, not their main position, for accurate targeting.
                        //Uses lockRange and lockMaxAngle from JSON like boresight.
                        startPoint = controller.getEyePosition();
                        searchVector = controller.getLineOfSight(definition.gun.lockRange);
                        coneAngle = definition.gun.lockMaxAngle;
                        break;
                    }
                    case BORESIGHT: {
                        //Boresight gets target based on gun position and barrel orientation, rather than player.
                        startPoint = position;
                        searchVector = new Point3D(0, 0, definition.gun.lockRange).rotate(orientation);
                        coneAngle = definition.gun.lockMaxAngle;
                        break;
                    }
                    case RADAR: {
                        //Set target here immediately.
                        break;
                    }
                    case MANUAL: {
                        //Don't do anything, we do this further on down in the code for all manual bullets.
                        //All we really need to do is make sure the target var is ready for operation.
                        if (targetPosition == null) {
                            targetPosition = new Point3D();
                        }
                        break;
                    }
                }

                //If we are the type of gun that needs to lock-on, try to do so now.
                //First set targets to null to clear any existing targets.
                engineTarget = null;
                entityTarget = null;
                updateTargetRegistration();

                //If we have a start point, it means we're a cone-based target system and need to find a target.
                if (startPoint != null) {
                    //First check for hard targets, since those are more dangerous.
                    if (definition.gun.targetType == TargetType.ALL || definition.gun.targetType == TargetType.HARD || definition.gun.targetType == TargetType.AIRCRAFT || definition.gun.targetType == TargetType.GROUND) {
                        normalizedConeVector.set(searchVector).normalize();
                        EntityVehicleF_Physics vehicleTarget = null;
                        double smallestDistance = searchVector.length();
                        for (EntityVehicleF_Physics vehicle : world.getEntitiesOfType(EntityVehicleF_Physics.class)) {
                            //Make sure we don't lock-on to our own vehicle.  Also, ensure if we want aircraft, or ground, we only get those.
                            if (vehicle != vehicleOn && (definition.gun.targetType != TargetType.AIRCRAFT || vehicle.definition.motorized.isAircraft) && (definition.gun.targetType != TargetType.GROUND || !vehicle.definition.motorized.isAircraft)) {
                                //Check range and cone before the raycast.  The raycast loads every chunk it passes through,
                                //so casting it to out-of-range vehicles force-loads chunks across the world every tick.
                                double entityDistance = vehicle.position.distanceTo(startPoint);
                                if (entityDistance < smallestDistance) {
                                    normalizedEntityVector.set(vehicle.position).subtract(startPoint).normalize();
                                    double targetAngle = Math.abs(Math.toDegrees(Math.acos(normalizedConeVector.dotProduct(normalizedEntityVector, false))));
                                    if (targetAngle < coneAngle) {
                                        targetVector.set(vehicle.position).subtract(startPoint);
                                        if (world.getBlockHit(startPoint, targetVector) == null) {
                                            smallestDistance = entityDistance;
                                            vehicleTarget = vehicle;
                                        }
                                    }
                                }
                            }
                        }

                        //If we found a vehicle, get the engine to target.
                        if (vehicleTarget != null && !vehicleTarget.outOfHealth) {
                            for (APart part : vehicleTarget.parts) {
                                if (part instanceof PartEngine) {
                                    engineTarget = (PartEngine) part;
                                    break;
                                }
                            }
                        }
                    }

                    //If we didn't find a hard vehicle target, try and get a soft one.
                    if (engineTarget == null && definition.gun.targetType == TargetType.ALL || definition.gun.targetType == TargetType.SOFT) {
                        normalizedConeVector.set(searchVector).normalize();
                        double smallestDistance = searchVector.length();
                        BoundingBox searchBox = new BoundingBox(position, smallestDistance, smallestDistance, smallestDistance);
                        for (IWrapperEntity entity : world.getEntitiesWithin(searchBox)) {
                            if (entity.isValid() && entity != controller) {
                                //Check range and cone before the raycast, as with vehicles above.
                                double entityDistance = entity.getPosition().distanceTo(startPoint);
                                if (entityDistance < smallestDistance) {
                                    normalizedEntityVector.set(entity.getPosition()).subtract(startPoint).normalize();
                                    double targetAngle = Math.abs(Math.toDegrees(Math.acos(normalizedConeVector.dotProduct(normalizedEntityVector, false))));
                                    if (targetAngle < coneAngle) {
                                        targetVector.set(entity.getPosition()).subtract(startPoint);
                                        if (world.getBlockHit(startPoint, targetVector) == null) {
                                            smallestDistance = entityDistance;
                                            entityTarget = entity;
                                        }
                                    }
                                }
                            }
                        }
                    }
                    updateTargetRegistration();
                }
            }

            //If we have any manual bullets, do tracking for them.
            if (!activeManualBullets.isEmpty()) {
                Point3D laserStart = controller.getEyePosition().copy();
                BlockHitResult laserHit = world.getBlockHit(laserStart, controller.getLineOfSight(2048));
                if (laserHit != null) {
                    targetPosition.set(laserHit.hitPosition);
                } else {
                    targetPosition.set(laserStart).add(controller.getLineOfSight(1024));
                }
            }

            //If we are holding the trigger, request to fire.
            if (firingRequestedVar.isActive) {
                state = state.promote(GunState.FIRING_REQUESTED);
            } else {
                state = state.demote(GunState.CONTROLLED);
            }
        }

        //Get the delta between our orientation and the player's orientation.
        if (lastControllerSeat != null) {
            //The parent aims this shared mount and handles its rider/camera rotation once.
            if (placementDefinition.isCoAxial && partOn instanceof PartGun) {
                return;
            }
            boolean localCameraControl = world.isClient() && lastControllerSeat.riderIsClient && lastControllerSeat.activeCamera != null && isActiveCameraOnGun();
            boolean animatedCameraControl = localCameraControl && lastControllerSeat.activeCameraSwitchbox != null && lastControllerSeat.activeCameraSwitchbox.hasRotationAnimations;
            boolean remoteCameraControl = !lastControllerSeat.riderIsClient && cameraControllerID != null && cameraControllerID.equals(controller.getID());
            boolean smoothPlayerAim = controller instanceof IWrapperPlayer && !lastControllerSeat.hasHeadTracking && !remoteCameraControl;
            boolean cameraMouseAim = smoothPlayerAim && localCameraControl && (!animatedCameraControl || lastControllerSeat.isRiderCameraInputActive);
            if (smoothPlayerAim) {
                beginPlayerAim(controller, cameraMouseAim ? lastControllerSeat.activeCamera : null);
            }
            if (cameraMouseAim) {
                handleCameraMouseAim(controller);
            } else {
                if (remoteCameraControl) {
                    controllerRelativeLookVector.set(cameraControlAngles);
                    cameraControlActiveThisTick = true;
                } else if (animatedCameraControl && lastControllerSeat.isRiderCameraInputActive) {
                    controllerCameraGunOrientation.setToAngles(lastControllerSeat.headTrackingOrientation);
                    controllerCameraOrientation.set(lastControllerSeat.orientation).multiply(controllerCameraGunOrientation);
                    controllerRelativeLookVector.computeVectorAngles(controllerCameraOrientation, zeroReferenceOrientation);
                } else {
                    controllerRelativeLookVector.computeVectorAngles(controller.getOrientation(), zeroReferenceOrientation);
                }
                double deltaPitch = controllerRelativeLookVector.x - internalOrientation.angles.x;
                if (smoothPlayerAim) {
                    handlePlayerAim(controllerRelativeLookVector.getClampedYDelta(internalOrientation.angles.y), deltaPitch);
                } else {
                    handleMovement(controllerRelativeLookVector.y - internalOrientation.angles.y, deltaPitch);
                }
            }
            if (localCameraControl) {
                cameraControlActiveThisTick = true;
                //Refresh even stationary aim so newly tracking clients receive the control state.
                cameraControllerSentID = controller.getID();
                InterfaceManager.packetInterface.sendToServer(new PacketPartGun(this, cameraControllerSentID, internalOrientation.angles));
            } else if (!remoteCameraControl) {
                clearCameraControl();
            }
            //If the seat is a part on us, or the seat has animations linked to us, adjust player rotations.
            //This is required to ensure this gun doesn't rotate forever.
            if (!lastControllerSeat.externalAnglesRotated.isZero() && lastControllerSeat.placementDefinition.animations != null) {
                boolean updateYaw = false;
                boolean updatePitch = false;
                for (JSONAnimationDefinition def : lastControllerSeat.placementDefinition.animations) {
                    if (def.variable.contains("gun_yaw")) {
                        updateYaw = true;
                    } else if (def.variable.contains("gun_pitch")) {
                        updatePitch = true;
                    }
                }
                if (updateYaw) {
                    lastControllerSeat.riderRelativeOrientation.angles.y -= (internalOrientation.angles.y - prevInternalOrientation.angles.y);
                    if (lastControllerSeat.isRiderCameraInputActive) {
                        lastControllerSeat.riderCameraInputOrientation.angles.y -= (internalOrientation.angles.y - prevInternalOrientation.angles.y);
                    }

                }
                if (updatePitch) {
                    lastControllerSeat.riderRelativeOrientation.angles.x -= (internalOrientation.angles.x - prevInternalOrientation.angles.x);
                    if (lastControllerSeat.isRiderCameraInputActive) {
                        lastControllerSeat.riderCameraInputOrientation.angles.x -= (internalOrientation.angles.x - prevInternalOrientation.angles.x);
                    }
                }
            }
            //Animated cameras synchronize the rider after input is updated; retain the legacy lock for static gun cameras.
            if (localCameraControl && !animatedCameraControl) {
                lockControllerToActiveCamera(controller);
            }
        }
    }

    private void beginPlayerAim(IWrapperEntity controller, JSONCameraObject camera) {
        if (playerAimController != controller || playerAimSeat != lastControllerSeat || playerAimCamera != camera || lastPlayerAimTick + 1 != ticksExisted) {
            pendingCameraAim.set(0, 0, 0);
            playerAimStep.set(0, 0, 0);
            playerAimController = controller;
            playerAimSeat = lastControllerSeat;
            playerAimCamera = camera;
        }
        lastPlayerAimTick = ticksExisted;
    }

    private void handleCameraMouseAim(IWrapperEntity controller) {
        //Apply only new input to the gun; camera scale and offset must not steer it on the next tick.
        double yawInput = wrapYawDelta(controller.getYaw() - lastControllerSeat.riderCameraLastAngles.y);
        double pitchInput = controller.getPitch() - lastControllerSeat.riderCameraLastAngles.x;
        if (yawInput == 0 && pitchInput == 0) {
            handlePlayerAim(0, 0);
            return;
        }

        controllerCameraGunOrientation.setToAngles(internalOrientation.angles);
        controllerCameraOrientation.set(zeroReferenceOrientation).multiply(controllerCameraGunOrientation).convertToAngles();
        controllerCameraOrientation.angles.y += yawInput;
        controllerCameraOrientation.angles.x += pitchInput;
        controllerCameraOrientation.updateToAngles();
        controllerRelativeLookVector.computeVectorAngles(controllerCameraOrientation, zeroReferenceOrientation);

        double deltaYaw = controllerRelativeLookVector.getClampedYDelta(internalOrientation.angles.y);
        double deltaPitch = controllerRelativeLookVector.x - internalOrientation.angles.x;
        //Limit amplification of small mouse movements when projecting them onto a tilted mount.
        double mouseMovement = Math.hypot(yawInput, pitchInput);
        double aimMovement = Math.hypot(deltaYaw, deltaPitch);
        if (aimMovement > 0 && Double.isFinite(aimMovement)) {
            double scale = Math.min(1, mouseMovement / aimMovement);
            handlePlayerAim(deltaYaw * scale, deltaPitch * scale);
        } else {
            handlePlayerAim(0, 0);
        }
    }

    /**Receives the physical aim independently of the controller's camera orientation.**/
    public boolean setCameraControlAngles(UUID controllerID, Point3D angles) {
        if (controllerID == null) {
            return false;
        }
        if (angles == null) {
            if (!controllerID.equals(cameraControllerID)) {
                return false;
            }
            cameraControllerID = null;
            return true;
        }
        if (!Double.isFinite(angles.x) || !Double.isFinite(angles.y)) {
            return false;
        }
        IWrapperEntity controller = getGunController();
        if (controller == null || !controllerID.equals(controller.getID())) {
            controller = currentController;
        }
        if (controller == null || !controllerID.equals(controller.getID()) || !(controller.getEntityRiding() instanceof PartSeat)) {
            return false;
        }
        cameraControllerID = controllerID;
        cameraControlAngles.set(Math.max(minPitch, Math.min(maxPitch, angles.x)), Math.max(minYaw, Math.min(maxYaw, angles.y)), 0);
        return true;
    }

    private void clearCameraControl() {
        cameraControllerID = null;
        if (cameraControllerSentID != null) {
            InterfaceManager.packetInterface.sendToServer(new PacketPartGun(this, cameraControllerSentID, null));
            cameraControllerSentID = null;
        }
    }

    private boolean isActiveCameraOnGun() {
        if (lastControllerSeat.activeCameraEntity == this || allParts.contains(lastControllerSeat.activeCameraEntity)) {
            return true;
        }
        //Any rotation sourced from this gun can feed back into its controller, including numbered custom variables.
        if (lastControllerSeat.activeCamera != null && lastControllerSeat.activeCamera.animations != null) {
            for (JSONAnimationDefinition animation : lastControllerSeat.activeCamera.animations) {
                if (animation.animationType == AnimationComponentType.ROTATION) {
                    ComputedVariable variable = lastControllerSeat.activeCameraEntity.getOrCreateVariable(animation.variable);
                    if (variable.entity == this) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private void lockControllerToActiveCamera(IWrapperEntity controller) {
        controllerCameraGunOrientation.setToAngles(internalOrientation.angles);
        controllerCameraOrientation.set(zeroReferenceOrientation).multiply(controllerCameraGunOrientation).convertToAngles();
        controllerCameraRelativeAngles.computeVectorAngles(controllerCameraOrientation, lastControllerSeat.orientation);
        lastControllerSeat.riderRelativeOrientation.angles.set(controllerCameraRelativeAngles);
        lastControllerSeat.riderRelativeOrientation.updateToAngles();
        controller.setOrientation(controllerCameraOrientation);
        lastControllerSeat.riderCameraLastAngles.set(controller.getPitch(), controller.getYaw(), 0);
        //Reset deltas after forcing orientation so the next tick doesn't replay the correction.
        controller.getYawDelta();
        controller.getPitchDelta();
    }

    /**
     * Helper method to validate a target as possible for this gun.
     * Checks entity position relative to the gun, and if the entity
     * is behind any blocks.  Returns true if the target is valid.
     * Also sets {@link #targetVector} and {@link #targetAngles}
     */
    private boolean validateTarget(IWrapperEntity controller, IWrapperEntity target) {
        if (target.isValid()) {
            //Get vector from gun center to target.
            //Target we aim for the middle, as it's more accurate.
            //We also take into account tracking for bullet speed.
            JSONMuzzle muzzleDef = definition.gun.muzzleGroups.get(currentMuzzleGroupIndex).muzzles.get(0);
            if (muzzleDef.center != null) {
                bulletPosition.set(muzzleDef.center);
            } else {
                bulletPosition.set(0, 0, 0);
            }
            bulletPosition.rotate(internalOrientation).add(position);

            targetVector.set(target.getPosition());
            targetVector.y += target.getBounds().heightRadius;
            targetVector.subtract(bulletPosition);

            //Transform vector to gun's coordinate system.
            //Get the angles the gun has to rotate to match the target.
            //If the are outside the gun's clamps, this isn't a valid target.
            targetAngles.set(targetVector).reOrigin(zeroReferenceOrientation).getAngles(true);

            //Check yaw, if we need to.
            if (minYaw != -180 || maxYaw != 180) {
                if (targetAngles.y < minYaw || targetAngles.y > maxYaw) {
                    return false;
                }
            }

            //Check pitch.
            if (targetAngles.x < minPitch || targetAngles.x > maxPitch) {
                return false;
            }

            //Check block raytracing.
            return world.getBlockHit(bulletPosition, targetVector) == null;
        }
        return false;
    }

    private void handlePlayerAim(double deltaYaw, double deltaPitch) {
        if (playerAimCamera != null) {
            //Keep unfinished mouse input for the next tick, with a limit on how far it can lead the gun.
            deltaYaw = limitCameraAimLead(pendingCameraAim.y + deltaYaw, yawSpeed);
            deltaPitch = limitCameraAimLead(pendingCameraAim.x + deltaPitch, pitchSpeed);
        }
        Point3D angles = internalOrientation.angles;
        if (minYaw != -180 || maxYaw != 180) {
            deltaYaw = Math.max(minYaw - angles.y, Math.min(maxYaw - angles.y, deltaYaw));
        }
        deltaPitch = Math.max(minPitch - angles.x, Math.min(maxPitch - angles.x, deltaPitch));

        handleMovement(getPlayerAimStep(deltaYaw, playerAimStep.y, yawSpeed), getPlayerAimStep(deltaPitch, playerAimStep.x, pitchSpeed));
        playerAimStep.set(angles.x - prevInternalOrientation.angles.x, angles.y - prevInternalOrientation.angles.y, 0);
        if (playerAimCamera != null) {
            pendingCameraAim.set(deltaPitch - playerAimStep.x, deltaYaw - playerAimStep.y, 0);
        }
    }

    private static double wrapYawDelta(double delta) {
        delta %= 360;
        if (delta > 180) {
            delta -= 360;
        } else if (delta < -180) {
            delta += 360;
        }
        return delta;
    }

    double getRenderAimStartRate() {
        return renderAimStartRate;
    }

    static double interpolateAimProgress(double partialTicks, double startRate) {
        double remaining = 1 - partialTicks;
        return partialTicks + (startRate - 1) * partialTicks * remaining * remaining;
    }

    private static double limitCameraAimLead(double delta, double speedLimit) {
        double maxLead = Math.min(180, Math.max(0, speedLimit) * CAMERA_AIM_LEAD_TICKS);
        return Math.max(-maxLead, Math.min(maxLead, delta));
    }

    private static double getPlayerAimStep(double delta, double previousStep, double speedLimit) {
        if (!Double.isFinite(delta) || !(speedLimit > 0)) {
            return 0;
        }
        double remaining = Math.abs(delta);
        double speedTowardsTarget = Math.max(0, Math.copySign(1, delta) * previousStep);
        double requestedSpeed;
        if (remaining <= PLAYER_AIM_SETTLE_ANGLE) {
            //Finish the last fraction of a degree without increasing a braking step.
            requestedSpeed = Math.max(remaining * 0.5, speedTowardsTarget);
        } else {
            //Feed back the actual movement to spread small turns across ticks and brake near the target.
            requestedSpeed = 0.25 * (remaining + speedTowardsTarget);
        }
        double accelerationLimit = speedTowardsTarget + speedLimit / PLAYER_AIM_RAMP_TICKS;
        double nextSpeed = Math.min(speedLimit, Math.min(requestedSpeed, accelerationLimit));
        return Math.copySign(Math.min(remaining, nextSpeed), delta);
    }

    /**
     * Applies the requested yaw and pitch changes within the gun's speed and angle limits.
     */
    private void handleMovement(double deltaYaw, double deltaPitch) {
        if (deltaYaw != 0 || deltaPitch != 0) {
            if (deltaYaw != 0) {
                //Adjust yaw.  We need to normalize the delta here as yaw can go past -180 to 180.
                if (deltaYaw < -180)
                    deltaYaw += 360;
                if (deltaYaw > 180)
                    deltaYaw -= 360;
                if (deltaYaw < 0) {
                    if (deltaYaw < -yawSpeed) {
                        deltaYaw = -yawSpeed;
                    }
                    internalOrientation.angles.y += deltaYaw;
                } else if (deltaYaw > 0) {
                    if (deltaYaw > yawSpeed) {
                        deltaYaw = yawSpeed;
                    }
                    internalOrientation.angles.y += deltaYaw;
                }

                //Apply yaw clamps.
                //If yaw is from -180 to 180, we are a gun that can spin around on its mount.
                //We need to do special logic for this type of gun.
                if (minYaw == -180 && maxYaw == 180) {
                    if (internalOrientation.angles.y > 180) {
                        internalOrientation.angles.y -= 360;
                        prevInternalOrientation.angles.y -= 360;
                    } else if (internalOrientation.angles.y < -180) {
                        internalOrientation.angles.y += 360;
                        prevInternalOrientation.angles.y += 360;
                    }
                } else {
                    if (internalOrientation.angles.y > maxYaw) {
                        internalOrientation.angles.y = maxYaw;
                    }
                    if (internalOrientation.angles.y < minYaw) {
                        internalOrientation.angles.y = minYaw;
                    }
                }
            }

            if (deltaPitch != 0) {
                //Adjust pitch.
                if (deltaPitch < 0) {
                    if (deltaPitch < -pitchSpeed) {
                        deltaPitch = -pitchSpeed;
                    }
                    internalOrientation.angles.x += deltaPitch;
                } else if (deltaPitch > 0) {
                    if (deltaPitch > pitchSpeed) {
                        deltaPitch = pitchSpeed;
                    }
                    internalOrientation.angles.x += deltaPitch;
                }

                //Apply pitch clamps.
                if (internalOrientation.angles.x > maxPitch) {
                    internalOrientation.angles.x = maxPitch;
                }
                if (internalOrientation.angles.x < minPitch) {
                    internalOrientation.angles.x = minPitch;
                }
            }
        }
    }

    /**
     * Attempts to reload the gun with the passed-in item.  Returns true if the item is a bullet
     * and was loaded, false if not.  Provider methods are then called for packet callbacks.
     */
    public boolean tryToReload(IWrapperItemStack stack, boolean swapIfFull) {
        //Check to make sure this is a bullet stack.
        AItemBase item = stack.getItem();
        if(item instanceof ItemBullet) {
            ItemBullet bulletItem = (ItemBullet) item;
            //Check to make sure this is a bullet, the gun isn't reloading and can accept reloads.
            if (bulletItem.definition.bullet != null) {
                //Check bullet parameters match.
                if (bulletItem.definition.bullet.diameter == definition.gun.diameter && bulletItem.definition.bullet.caseLength >= definition.gun.minCaseLength && bulletItem.definition.bullet.caseLength <= definition.gun.maxCaseLength) {
                    //If we are hand held with a partial capacity in us, and use clips, swap the clip out.
                    if (isHandHeld && loadedBulletCount > 0 && !definition.gun.isClipless) {
                        //First remove old clip.
                        IWrapperNBT data = InterfaceManager.coreInterface.getNewNBTWrapper();
                        data.setInteger(ItemBullet.BULLET_QTY_KEY, loadedBulletCount);
                        IWrapperItemStack bulletStack = loadedBullets.get(0).getNewStack(data);
                        clearBullets();
                        if (holdingPlayer.getInventory().addStack(bulletStack)) {
                            InterfaceManager.packetInterface.sendToAllClients(new PacketPartGun(this, PacketPartGun.Request.CLEAR_ONCLIENT));
                        } else {
                            //Can't add the clip to the player's inventory.
                            return false;
                        }
                    }

                    //Get quantity, which might be partial if we're using hand-held clips.
                    final int bulletQty;
                    if(isHandHeld) {
                        IWrapperNBT data = stack.getData();
                        if(data != null) {
                            bulletQty = data.getInteger(ItemBullet.BULLET_QTY_KEY);
                        }else {
                            bulletQty = bulletItem.definition.bullet.quantity;
                        }
                    }else {
                        bulletQty = bulletItem.definition.bullet.quantity;
                    }
                    
                    if (bulletQty + loadedBulletCount + reloadingBulletCount <= definition.gun.capacity) {
                        //Able to load, do so now (above check shouldn't matter for hand-helds since those always have capacity, but common code is common).
                        setReloadVars(bulletItem, bulletQty);
                        InterfaceManager.packetInterface.sendToAllClients(new PacketPartGun(this, bulletItem, bulletQty));
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * Sets reloading times and variables for a reload.
     */
    public void setReloadVars(ItemBullet bulletItem, int bulletQty) {
        if (reloadingBullets.isEmpty()) {
            //Set reload windup time to reload time since this is first reload of the type.
            reloadStartTimeRemaining = definition.gun.reloadStartTime;
        }
        reloadingBullets.add(bulletItem);
        reloadingBulletCounts.add(bulletQty);
        reloadingBulletCount += bulletQty;
        reloadMainTimeRemaining = definition.gun.reloadTime;
        reloadEndTimeRemaining = definition.gun.reloadEndTime;
        isReloading = true;
    }

    /**
     * Clears out the bullets in the gun by setting the appropriate variables.
     */
    public void clearBullets() {
        loadedBullets.clear();
        loadedBulletCounts.clear();
        loadedBulletCount = 0;
    }

    /**
     * Returns the text that represents the bullet loaded in this gun.
     */
    public String getBulletText() {
        if (loadedBulletCount > 0) {
            return lastLoadedBullet.getItemName() + "X" + loadedBulletCounts.get(0);
        } else {
            return "EMPTY";
        }
    }

    /**
     * Returns the controller for the gun.
     * The returned value may be a player riding the entity that this gun is on,
     * or perhaps a player in a seat that's on this gun.  May also be the player
     * hodling this gun if the gun is hand-held.
     */
    public IWrapperEntity getGunController() {
        //If the master entity we are on is destroyed, don't allow anything to control us.
        if (masterEntity.outOfHealth) {
            return null;
        }

        //Check if the entity we are on is a player-holding entity.
        if (isHandHeld) {
            return holdingPlayer;
        }

        //Check if our parent entity is a seat and has a rider.
        if (entityOn instanceof PartSeat && entityOn.rider != null) {
            return entityOn.rider;
        }

        //Check any child seats.  These take priority over global seats.
        for (APart part : parts) {
            if (part instanceof PartSeat && part.rider != null) {
                return part.rider;
            }
        }

        //Check any linked seats.
        //This also includes seats on us, and the seat we are on (if we are on one).
        for (PartSeat seat : seatsControllingGun) {
            if (seat.rider != null) {
                return seat.rider;
            }
        }
        return null;
    }

    /**
     * Common method to do knocback for guns.  Is either called directly on the server when the gun is fired, or via packet sent by the master-client.
     */
    public void performGunHandheldMovements() {
        if (knockbackVar.currentValue != 0) {
            holdingPlayer.applyMotion(new Point3D(0, 0, 1).rotate(orientation).scale(-knockbackVar.currentValue));
        }
        RotationMatrix playerOrientation = holdingPlayer.getOrientation();
        double addition = pitchRecoilVar.currentValue;
        if (playerOrientation.angles.x - addition < -PITCH_RECOIL_CLAMPING) {
            addition = PITCH_RECOIL_CLAMPING + playerOrientation.angles.x;
        }
        if (addition > 0 && playerOrientation.angles.x < PITCH_RECOIL_CLAMPING) {
            playerOrientation.rotateY((float) ((yawRecoilVar.currentValue * 2 * randomGenerator.nextDouble()) - yawRecoilVar.currentValue));
            playerOrientation.rotateX(-addition);
            playerOrientation.convertToAngles();
            holdingPlayer.setOrientation(playerOrientation);
            pitchRecoveryTimeRemaining = (int) pitchRecoveryTimeVar.currentValue;
        }
    }

    /**
     * Helper method to set the position and velocity of a bullet's spawn.
     * This is based on the passed-in muzzle, and the parameters of that muzzle.
     * Used in both spawning the bullet, and in rendering where the muzzle position is.
     */
    public void setBulletSpawn(Point3D bulletPosition, Point3D bulletVelocity, RotationMatrix bulletOrientation, JSONMuzzle muzzle, boolean addSpread) {
        setBulletSpawn(bulletPosition, bulletVelocity, bulletOrientation, muzzle, addSpread, position, internalOrientation, zeroReferenceOrientation);
    }

    /**Samples the muzzle for the aiming preview at the same frame time as the model.**/
    public void setBulletPreviewSpawn(Point3D bulletPosition, Point3D bulletVelocity, RotationMatrix bulletOrientation, JSONMuzzle muzzle, float partialTicks) {
        if (ticksExisted < 2 || partialTicks >= 1) {
            setBulletSpawn(bulletPosition, bulletVelocity, bulletOrientation, muzzle, false);
            return;
        }
        double remaining = 1 - interpolateAimProgress(partialTicks, renderAimStartRate);
        renderMuzzleAim.angles.set(renderAimAngles.x - remaining * renderAimStep.x, renderAimAngles.y - remaining * renderAimStep.y, renderAimAngles.z);
        renderMuzzleAim.updateToAngles();
        renderMuzzleReference.interploate(prevRenderMuzzleReference, zeroReferenceOrientation, partialTicks);
        getInterpolatedPosition(renderMuzzleOrigin, partialTicks);
        setBulletSpawn(bulletPosition, bulletVelocity, bulletOrientation, muzzle, false, renderMuzzleOrigin, renderMuzzleAim, renderMuzzleReference);
    }

    private void setBulletSpawn(Point3D bulletPosition, Point3D bulletVelocity, RotationMatrix bulletOrientation, JSONMuzzle muzzle, boolean addSpread,
                                Point3D origin, RotationMatrix aimOrientation, RotationMatrix referenceOrientation) {
        //Set velocity.
        if (muzzleVelocityVar.currentValue != 0) {
            bulletVelocity.set(0, 0, muzzleVelocityVar.currentValue / 20D);
            //Randomize the spread for normal bullet and pellets
            if (addSpread) {
                if (lastLoadedBullet == null) {
                    if (bulletSpreadFactorVar.isActive) {
                        firingSpreadRotation.angles.set((randomGenerator.nextFloat() - 0.5F) * bulletSpreadFactorVar.currentValue, (randomGenerator.nextFloat() - 0.5F) * bulletSpreadFactorVar.currentValue, 0D);
                        bulletVelocity.rotate(firingSpreadRotation);
                    }
                } else {
                    if (bulletSpreadFactorVar.isActive || lastLoadedBullet.definition.bullet.pelletSpreadFactor > 0) {
                        firingSpreadRotation.angles.set((randomGenerator.nextFloat() - 0.5F) * (bulletSpreadFactorVar.currentValue + lastLoadedBullet.definition.bullet.pelletSpreadFactor), (randomGenerator.nextFloat() - 0.5F) * (bulletSpreadFactorVar.currentValue + lastLoadedBullet.definition.bullet.pelletSpreadFactor), 0D);
                        bulletVelocity.rotate(firingSpreadRotation);
                    }
                }
            }

            //Now that velocity is set, rotate it to match the gun's orientation.
            //For this, we get the reference orientation, and our internal orientation.
            if (muzzle.rot != null) {
                bulletVelocity.rotate(muzzle.rot);
            }
            bulletVelocity.rotate(aimOrientation).rotate(referenceOrientation);
        } else {
            bulletVelocity.set(0, 0, 0);
        }

        //Add gun velocity to bullet to ensure we spawn with the offset.
        if (!definition.gun.disableInheritedMotion) {
            if (vehicleOn != null) {
                bulletVelocity.addScaled(motion, vehicleOn.speedFactor);
            } else {
                bulletVelocity.add(motion);
            }
        }

        //Set position.
        bulletPosition.set(muzzle.pos);
        if (muzzle.center != null) {
            pitchMuzzleRotation.setToZero().rotateX(aimOrientation.angles.x);
            yawMuzzleRotation.setToZero().rotateY(aimOrientation.angles.y);
            bulletPosition.subtract(muzzle.center).rotate(pitchMuzzleRotation).add(muzzle.center).rotate(yawMuzzleRotation);
        } else {
            bulletPosition.rotate(aimOrientation);
        }
        bulletPosition.rotate(referenceOrientation).add(origin);

        //Set orientation.
        bulletOrientation.set(referenceOrientation).multiply(aimOrientation);
        if (muzzle.rot != null && !definition.gun.disableMuzzleOrientation) {
            bulletOrientation.multiply(muzzle.rot);
        }
    }

    public double getLockedOnDirection(){
        double direction = 0;
        Point3D referencePos = vehicleOn != null ? vehicleOn.position : position;
        if (engineTarget != null) {
            direction = Math.toDegrees(Math.atan2(-engineTarget.vehicleOn.position.z + referencePos.z, -engineTarget.vehicleOn.position.x + referencePos.x)) + 90 + orientation.angles.y;
        } else if (entityTarget != null) {
            direction = Math.toDegrees(Math.atan2(-entityTarget.getPosition().z + referencePos.z, -entityTarget.getPosition().x + referencePos.x)) + 90 + orientation.angles.y;
        }
        while (direction < -180)
            direction += 360;
        while (direction > 180)
            direction -= 360;
        return direction;
    }

    public double getLockedOnAngle(){
        double angle = 0;
        Point3D referencePos = vehicleOn != null ? vehicleOn.position : position;
        if (engineTarget != null) {
            angle = -Math.toDegrees(Math.atan2(-engineTarget.position.y + referencePos.y,Math.hypot(-engineTarget.position.z + referencePos.z,-engineTarget.position.x + referencePos.x))) + orientation.angles.x;
        } else if (entityTarget != null) {
            angle = -Math.toDegrees(Math.atan2(-entityTarget.getPosition().y + referencePos.y,Math.hypot(-entityTarget.getPosition().z + referencePos.z,-entityTarget.getPosition().x + referencePos.x))) + orientation.angles.x;
        }
        while (angle < -180)
            angle += 360;
        while (angle > 180)
            angle -= 360;
        return angle;
    }

    public Point3D getLockedOnLeadPoint(){
        Point3D leadPoint = new Point3D();
        double ticksToTarget = 0;
        if (engineTarget != null) {
            ticksToTarget = engineTarget.vehicleOn.position.distanceTo(position) / (muzzleVelocityVar.currentValue / 20D);
            leadPoint.set(engineTarget.vehicleOn.position).addScaled(engineTarget.vehicleOn.motion, (engineTarget.vehicleOn.speedFactor) * ticksToTarget);
        } else if (entityTarget != null) {
            ticksToTarget = entityTarget.getPosition().distanceTo(position) / (knockbackVar.currentValue / 20D);
            leadPoint.set(entityTarget.getPosition()).addScaled(entityTarget.getVelocity(), ticksToTarget);
        }
        return leadPoint;
    }

    public double getLeadPointDirection(){
        double direction = 0;
        if (engineTarget != null || entityTarget != null) {
            direction = Math.toDegrees(Math.atan2(-getLockedOnLeadPoint().z + position.z, -getLockedOnLeadPoint().x + position.x)) + 90 + orientation.angles.y;
        }
        while (direction < -180)
            direction += 360;
        while (direction > 180)
            direction -= 360;
        return direction;
    }

    /**
     * Returns the JSONMuzzle definition of the currently active muzzle for this gun.
     * This is the first muzzle in the currently active muzzle group.
     * Used externally (e.g. by the aiming crosshair renderer) to get muzzle position and direction
     * via {@link #setBulletSpawn(Point3D, Point3D, RotationMatrix, JSONMuzzle, boolean)}.
     * Returns null if the gun has no muzzle groups defined.
     */
    public JSONMuzzle getActiveMuzzle() {
        if (definition.gun.muzzleGroups != null && !definition.gun.muzzleGroups.isEmpty()) {
            return definition.gun.muzzleGroups.get(currentMuzzleGroupIndex).muzzles.get(0);
        }
        return null;
    }

    public double getLeadAngleY() {
        double angle = 0;
        Point3D referencePos = vehicleOn != null ? vehicleOn.position : position;
        if(engineTarget != null) {
            angle = (-Math.toDegrees(Math.atan2(-getLockedOnLeadPoint().y + position.y, Math.hypot(-getLockedOnLeadPoint().z + position.z, -getLockedOnLeadPoint().x + position.x))) + orientation.angles.x) - (-Math.toDegrees(Math.atan2(-engineTarget.position.y + referencePos.y, Math.hypot(-engineTarget.position.z + referencePos.z, -engineTarget.position.x + referencePos.x))) + orientation.angles.x);
        } else if (entityTarget != null) {
            angle = (-Math.toDegrees(Math.atan2(-getLockedOnLeadPoint().y + position.y, Math.hypot(-getLockedOnLeadPoint().z + position.z, -getLockedOnLeadPoint().x + position.x))) + orientation.angles.x) - (-Math.toDegrees(Math.atan2(-entityTarget.getPosition().y + referencePos.y, Math.hypot(-entityTarget.getPosition().z + referencePos.z, -entityTarget.getPosition().x + referencePos.x))) + orientation.angles.x);
        }
        return angle;
    }

    /**
     * Updates target registration. Call this whenever entityTarget or engineTarget changes.
     */
    private void updateTargetRegistration() {
        // Check if engine target changed
        if (engineTarget != prevEngineTarget) {
            prevEngineTarget = engineTarget;
            // Registers this gun with the target vehicle's gunsLockedOn list. I hope.
            if (engineTarget != null && engineTarget.vehicleOn != null && engineTarget.vehicleOn != vehicleOn) {
                AEntityVehicleE_Powered targetVehicle = engineTarget.vehicleOn;
                if (!targetVehicle.gunsLockedOn.contains(this)) {
                    targetVehicle.gunsLockedOn.add(this);
                }
            }
        }
        // Note: entityTarget targets are players/mobs, not vehicles, so we don't register for those
        prevEntityTarget = entityTarget;
    }

    @Override
    public ComputedVariable createComputedVariable(String variable, boolean createDefaultIfNotPresent) {
        switch (variable) {
            case ("gun_inhand"):
                return new ComputedVariable(this, variable, partialTicks -> isHandHeld ? 1 : 0, false);
            case ("gun_inhand_sneaking"):
                return new ComputedVariable(this, variable, partialTicks -> isHandHeld && holdingPlayer.isSneaking() ? 1 : 0, false);
            case ("gun_inhand_aiming"):
                return new ComputedVariable(this, variable, partialTicks -> isHandHeldGunAimed ? 1 : 0, false);
            case ("gun_inhand_equipped"):
                return new ComputedVariable(this, variable, partialTicks -> isHandHeldGunEquipped && isValid ? 1 : 0, false);
            case ("gun_controller_firstperson"):
                return new ComputedVariable(this, variable, partialTicks -> world.isClient() && InterfaceManager.clientInterface.getClientPlayer().equals(currentController) && InterfaceManager.clientInterface.getCameraMode() == CameraSystem.CameraMode.FIRST_PERSON ? 1 : 0, false);
            case ("gun_active"):
                return new ComputedVariable(this, variable, partialTicks -> state.isAtLeast(GunState.CONTROLLED) ? 1 : 0, false);
            case ("gun_firing"):
                return new ComputedVariable(this, variable, partialTicks -> state.isAtLeast(GunState.FIRING_REQUESTED) ? 1 : 0, false);
            case ("gun_firing_actual"):
                return new ComputedVariable(this, variable, partialTicks -> isFiringActual ? 1 : 0, false);
            case ("gun_fired"):
                return new ComputedVariable(this, variable, partialTicks -> firedThisTick ? 1 : 0, false);
            case ("gun_muzzleflash"):
                return new ComputedVariable(this, variable, partialTicks -> firedThisTick && lastMillisecondFired + 25 < System.currentTimeMillis() ? 1 : 0, true);
            case ("gun_lockedon"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null || engineTarget != null ? 1 : 0, false);
            case ("gun_lockedon_x"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? entityTarget.getPosition().x : (engineTarget != null ? engineTarget.position.x : 0), false);
            case ("gun_lockedon_y"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? entityTarget.getPosition().y : (engineTarget != null ? engineTarget.position.y : 0), false);
            case ("gun_lockedon_z"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? entityTarget.getPosition().z : (engineTarget != null ? engineTarget.position.z : 0), false);
            case ("gun_lockedon_direction"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? getLockedOnDirection() : (engineTarget != null ? getLockedOnDirection() : 0), false);
            case ("gun_lockedon_angle"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? getLockedOnAngle() : (engineTarget != null ? getLockedOnAngle() : 0), false);
            case ("gun_lockedon_leadpoint_direction"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? getLeadPointDirection() : (engineTarget != null ? getLeadPointDirection() : 0), false);
            case ("gun_lockedon_leadpoint_angle"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? (-Math.toDegrees(Math.atan2(-getLockedOnLeadPoint().y + position.y, Math.hypot(-getLockedOnLeadPoint().z + position.z, -getLockedOnLeadPoint().x + position.x))) + orientation.angles.x) : (engineTarget != null ? (-Math.toDegrees(Math.atan2(-getLockedOnLeadPoint().y + position.y, Math.hypot(-getLockedOnLeadPoint().z + position.z, -getLockedOnLeadPoint().x + position.x))) + orientation.angles.x) : 0), false);
            case ("gun_lockedon_distance"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? entityTarget.getPosition().distanceTo(position) : (engineTarget != null ? engineTarget.position.distanceTo(position) : 0), false);
            case ("gun_lockedon_leadangle_x"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? (getLeadPointDirection() - getLockedOnDirection()) : (engineTarget != null ? (getLeadPointDirection() - getLockedOnDirection()) : 0), false);
            case ("gun_lockedon_leadangle_y"):
                return new ComputedVariable(this, variable, partialTicks -> entityTarget != null ? getLeadAngleY() : (engineTarget != null ? getLeadAngleY() : 0), false);
            case ("gun_pitch"):
                return new ComputedVariable(this, variable, partialTicks -> internalOrientation.angles.x,
                    partialTicks -> partialTicks >= 1 ? internalOrientation.angles.x : renderAimAngles.x - (1 - interpolateAimProgress(partialTicks, renderAimStartRate)) * renderAimStep.x);
            case ("gun_yaw"):
                return new ComputedVariable(this, variable, partialTicks -> internalOrientation.angles.y,
                    partialTicks -> partialTicks >= 1 ? internalOrientation.angles.y : renderAimAngles.y - (1 - interpolateAimProgress(partialTicks, renderAimStartRate)) * renderAimStep.y);
            case ("gun_pitching"):
                return new ComputedVariable(this, variable, partialTicks -> Math.abs(prevInternalOrientation.angles.x - internalOrientation.angles.x) > 0.01 ? 1 : 0, false);
            case ("gun_yawing"):
                return new ComputedVariable(this, variable, partialTicks -> Math.abs(prevInternalOrientation.angles.y - internalOrientation.angles.y) > 0.01 ? 1 : 0, false);
            case ("gun_pitching_speed"):
                return new ComputedVariable(this, variable, partialTicks -> Math.abs(internalOrientation.angles.x - prevInternalOrientation.angles.x), false);
            case ("gun_yawing_speed"):
                return new ComputedVariable(this, variable, partialTicks -> Math.abs(internalOrientation.angles.getClampedYDelta(prevInternalOrientation.angles.y)), false);
            case ("gun_cooldown"):
                return new ComputedVariable(this, variable, partialTicks -> cooldownTimeRemaining > 0 ? 1 : 0, false);
            case ("gun_windup_time"):
                return new ComputedVariable(this, variable, partialTicks -> windupTimeCurrent, false);
            case ("gun_windup_rotation"):
                return new ComputedVariable(this, variable, partialTicks -> windupRotation, false);
            case ("gun_windup_complete"):
                return new ComputedVariable(this, variable, partialTicks -> windupTimeCurrent == definition.gun.windupTime ? 1 : 0, false);
            case ("gun_reload"):
                return new ComputedVariable(this, variable, partialTicks -> isReloading ? 1 : 0, false);
            case ("gun_reload_windup"):
                return new ComputedVariable(this, variable, partialTicks -> isReloading && reloadStartTimeRemaining > 0 ? 1 : 0, false);
            case ("gun_reload_main"):
                return new ComputedVariable(this, variable, partialTicks -> isReloading && reloadStartTimeRemaining == 0 && reloadMainTimeRemaining > 0 ? 1 : 0, false);
            case ("gun_reload_winddown"):
                return new ComputedVariable(this, variable, partialTicks -> isReloading && reloadStartTimeRemaining == 0 && reloadMainTimeRemaining == 0 && reloadEndTimeRemaining > 0 ? 1 : 0, false);
            case ("gun_ammo_count"):
                return new ComputedVariable(this, variable, partialTicks -> loadedBulletCount, false);
            case ("gun_ammo_count_reloading"):
                return new ComputedVariable(this, variable, partialTicks -> reloadingBulletCount, false);
            case ("gun_ammo_percent"):
                return new ComputedVariable(this, variable, partialTicks -> loadedBulletCount / definition.gun.capacity, false);
            case ("gun_active_muzzlegroup"):
                return new ComputedVariable(this, variable, partialTicks -> currentMuzzleGroupIndex + 1, false);
            case ("gun_bullet_present"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? 1 : 0, false);
            case ("gun_bullet_x"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? currentBullet.getRelativePos(1, partialTicks) : 0, true);
            case ("gun_bullet_y"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? currentBullet.getRelativePos(2, partialTicks) : 0, true);
            case ("gun_bullet_z"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? currentBullet.getRelativePos(3, partialTicks) : 0, true);
            case ("gun_bullet_yaw"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? currentBullet.orientation.angles.y - orientation.angles.y : 0, false);
            case ("gun_bullet_pitch"):
                return new ComputedVariable(this, variable, partialTicks -> currentBullet != null ? currentBullet.orientation.angles.x - orientation.angles.x : 0, false);
            default:
                if (variable.startsWith("gun_ammo_") && variable.endsWith("_loaded")) {
                    final int index = Integer.parseInt(variable.substring("gun_ammo_".length(), "gun_ammo_".length() + 1));
                    return new ComputedVariable(this, variable, partialTicks -> loadedBulletCount >= index ? 1 : 0, false);
                } else {
                    return super.createComputedVariable(variable, createDefaultIfNotPresent);
                }
        }
    }

    @Override
    public String getRawTextVariableValue(JSONText textDef, float partialTicks) {
        if (textDef.variableName.equals("gun_lockedon_name")) {
            return entityTarget != null ? entityTarget.getName() : (engineTarget != null ? engineTarget.masterEntity.toString() : "");
        }

        return super.getRawTextVariableValue(textDef, partialTicks);
    }

    @Override
    public void renderBoundingBoxes(TransformationMatrix transform) {
        if (entityOn.isVariableListTrue(placementDefinition.interactableVariables)) {
            super.renderBoundingBoxes(transform);
            //Draw the gun muzzle bounding boxes.
            for (JSONMuzzle muzzle : definition.gun.muzzleGroups.get(currentMuzzleGroupIndex).muzzles) {
                setBulletSpawn(bulletPositionRender, bulletVelocityRender, bulletOrientationRender, muzzle, false);
                new BoundingBox(bulletPositionRender, 0.25, 0.25, 0.25).renderWireframe(this, transform, null, ColorRGB.BLUE);
            }
        }
    }

    @Override
    public IWrapperNBT save(IWrapperNBT data) {
        super.save(data);
        data.setInteger("state", (byte) state.ordinal());
        data.setInteger("bulletsFired", bulletsFired);
        data.setInteger("currentMuzzleGroupIndex", currentMuzzleGroupIndex);
        data.setPoint3d("internalAngles", internalOrientation.angles);
        for (int i = 0; i < loadedBullets.size(); ++i) {
            IWrapperNBT bulletData = InterfaceManager.coreInterface.getNewNBTWrapper();
            bulletData.setPackItem(loadedBullets.get(i).definition, "");
            bulletData.setInteger("count", loadedBulletCounts.get(i));
            data.setData("loadedBullet" + i, bulletData);
        }
        data.setInteger("loadedBulletsSize", loadedBullets.size());
        for (int i = 0; i < reloadingBullets.size(); ++i) {
            IWrapperNBT bulletData = InterfaceManager.coreInterface.getNewNBTWrapper();
            bulletData.setPackItem(reloadingBullets.get(i).definition, "");
            bulletData.setInteger("count", reloadingBulletCounts.get(i));
            data.setData("reloadingBullet" + i, bulletData);
        }
        data.setInteger("reloadingBulletsSize", reloadingBullets.size());
        data.setInteger("reloadStartTimeRemaining", reloadStartTimeRemaining);
        data.setInteger("reloadMainTimeRemaining", reloadMainTimeRemaining);
        data.setInteger("reloadEndTimeRemaining", reloadEndTimeRemaining);
        long randomSeed = randomGenerator.nextLong();
        data.setBoolean("savedSeed", true);
        data.setInteger("randomSeedPart1", (int) (randomSeed >> 32));
        data.setInteger("randomSeedPart2", (int) randomSeed);
        return data;
    }

    public enum GunState {
        INACTIVE,
        ACTIVE,
        CONTROLLED,
        FIRING_REQUESTED,
        FIRING_CURRENTLY;

        public GunState promote(GunState newState) {
            return newState.ordinal() > this.ordinal() ? newState : this;
        }

        public GunState demote(GunState newState) {
            return newState.ordinal() < this.ordinal() ? newState : this;
        }

        public boolean isAtLeast(GunState testState) {
            return this.ordinal() >= testState.ordinal();
        }
    }
}
