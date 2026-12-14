package minecrafttransportsimulator.jsondefs;

import java.io.IOException;
import java.util.List;

import com.google.gson.TypeAdapter;
import com.google.gson.annotations.JsonAdapter;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;

import minecrafttransportsimulator.baseclasses.Point3D;
import minecrafttransportsimulator.packloading.JSONParser.JSONDescription;
import minecrafttransportsimulator.packloading.JSONParser.JSONRequired;

/**
 * Defines a model-relative target for one of a player's limbs. Definitions
 * are evaluated in list order, with the first active definition winning.
 * Vehicles and parts support these; entries that fail the checks in
 * {@link minecrafttransportsimulator.packloading.PackParser#validatePlayerAnimations} are dropped at load.
 */
public class JSONPlayerAnimation {
    public static final int DEFAULT_DURATION = 10;
    private static final String PART_SLOT_PREFIX = "partSlot_";

    @JSONRequired
    @JSONDescription("The player limb controlled by this entry. Valid values are armleft, armright, legleft, and legright.")
    public PlayerLimb limb;

    @JSONDescription("Zero-based indices of eligible seat slots. On a vehicle, use slots directly on the vehicle. On a part, use slots directly on the part or any of its mounting parents. Omit this and range to target the rider of the defining seat part itself, or omit this and set range for an exterior animation.")
    public List<Integer> seatSlot;

    @JSONRequired
    @JSONDescription("The objectName of an entry in rendering.animatedObjects, or partSlot_N for the zero-based slot N on the defining vehicle or part. The hand or foot follows the named object's animation or the installed part's movement.")
    public String applyAfter;

    @JSONRequired
    @JSONDescription("The attachment coordinate in the defining model's space, or in the installed part's model space when using partSlot_N. The exact center of the hand or foot end face reaches this point.")
    public Point3D pos;

    @JSONDescription("Optional local X/Y/Z scale applied to the controlled limb. Defaults to [1, 1, 1]. Scaling is anchored at the center of the hand or foot end face, so pos remains exact even when the limb's length is changed.")
    public Point3D limbScale;

    @JSONDescription("Fraction of the length adjustment used to reach the target, from 0 to 1. Defaults to 1 for full stretch. At 0, the limb keeps its resting length. The hand or foot stays at pos.")
    public double stretchingFactor = 1;

    @JSONDescription("For an exterior animation, the maximum distance in blocks between the animated target and the center of the player's torso. Omit seatSlot and set this to a positive value. Only the targeted limb is overridden while the player remains in range.")
    public double range;

    @JSONDescription("Normal MTS active animations controlling whether this target may be selected. Entries in playerAnimations are checked from first to last, so earlier active entries override later entries for the same limb and seat.")
    public List<JSONAnimationDefinition> activeAnimations;

    @JSONDescription("Transition time in ticks when this target is selected or released. If omitted, this defaults to 10. Set to 0 for an immediate transition.")
    @JsonAdapter(ExplicitDurationAdapter.class)
    public int duration = DEFAULT_DURATION;

    @JSONDescription("How many ticks the limb remains attached after this entry stops being active. Defaults to 0. For oneShot entries, this is the time spent resting on the target after the reach transition completes.")
    public int lingerDuration;

    @JSONDescription("If true, this entry triggers once when its activeAnimations change from inactive to active. It reaches the target over duration, remains there for lingerDuration, and then returns even if the controlling variable stays active. The trigger re-arms after activeAnimations become inactive.")
    public boolean oneShot;

    @JSONDescription("Only used with oneShot. If true, the one-shot fires whenever activeAnimations change in either direction, allowing one entry to handle both states of a toggle such as opening and closing a door. Initial loading does not count as a change.")
    public boolean triggerOnChange;

    @JSONDescription("If true, this entry is selected only for the player whose client-issued variable change, clickable action, GUI interaction, or custom keypress caused its activeAnimations to change. Direct variable references are matched exactly, while short-lived derived variables such as variable-modifier outputs, player_interacting, and clutch-shift pulses can inherit the recent authenticated interaction on the same source. Use this for shared controls such as a parking brake that either controller may operate but only the actual operator should reach for. An activation without a matching or recent interaction has no initiating player. Defaults to false, which preserves the normal behavior where every applicable occupied seat may animate.")
    public boolean initiatingPlayerOnly;

    @JSONDescription("Optional ordered attachment overrides. The first active override replaces pos (and applyAfter when supplied), allowing a hand or foot to change grip based on additional variables.")
    public List<JSONPlayerGripOverride> gripOverrides;

    /** Returns true if this definition applies to the supplied seat slot. */
    public boolean appliesToSeat(int slot) {
        return seatSlot != null && seatSlot.contains(slot);
    }

    /** Returns the zero-based index of a partSlot_N target, or -1 for any other name. */
    public static int getPartSlotIndex(String targetName) {
        if (targetName != null && targetName.startsWith(PART_SLOT_PREFIX)) {
            String suffix = targetName.substring(PART_SLOT_PREFIX.length());
            try {
                int slot = Integer.parseInt(suffix);
                if (slot >= 0 && suffix.equals(Integer.toString(slot))) {
                    return slot;
                }
            } catch (NumberFormatException ignored) {
                //The suffix is not a valid slot index.
            }
        }
        return -1;
    }

    public static class JSONPlayerGripOverride {
        public static final int INHERIT_DURATION = -1;

        @JSONDescription("An optional replacement animated-object name or partSlot_N target. If omitted, the parent player-animation applyAfter is used.")
        public String applyAfter;

        @JSONRequired
        @JSONDescription("The replacement attachment coordinate in the defining model's space, or in the installed part's model space when using partSlot_N.")
        public Point3D pos;

        @JSONDescription("Optional replacement local X/Y/Z limb scale. If omitted, the parent entry's limbScale is used. Scaling remains anchored at the hand or foot end-face center.")
        public Point3D limbScale;

        @JSONDescription("Optional replacement stretch fraction from 0 to 1. If omitted, the parent entry's stretchingFactor is used.")
        public Double stretchingFactor;

        @JSONDescription("Normal MTS active animations controlling whether this grip override is selected. Overrides are checked from first to last.")
        public List<JSONAnimationDefinition> activeAnimations;

        @JSONDescription("Optional transition time for this grip change. If omitted, the parent entry's duration is used.")
        @JsonAdapter(ExplicitDurationAdapter.class)
        public int duration = INHERIT_DURATION;

        @JSONDescription("Optional linger time for this grip. If omitted, the parent entry's lingerDuration is used.")
        @JsonAdapter(ExplicitDurationAdapter.class)
        public int lingerDuration = INHERIT_DURATION;

        @JSONDescription("Optional one-shot setting for this grip. If omitted, the parent entry's oneShot setting is used.")
        @JsonAdapter(GripBooleanAdapter.class)
        public Boolean oneShot;

        @JSONDescription("Optional trigger-on-change setting for this grip. If omitted, the parent entry's triggerOnChange setting is used.")
        @JsonAdapter(GripBooleanAdapter.class)
        public Boolean triggerOnChange;
    }

    /** Retains zero when exported, since a missing field can have a nonzero default. */
    private static class ExplicitDurationAdapter extends TypeAdapter<Integer> {
        @Override
        public Integer read(JsonReader reader) throws IOException {
            return reader.nextInt();
        }

        @Override
        public void write(JsonWriter writer, Integer value) throws IOException {
            writer.value(value);
        }
    }

    /** Retains explicit false values when exported, since null inherits the parent setting. */
    private static class GripBooleanAdapter extends TypeAdapter<Boolean> {
        @Override
        public Boolean read(JsonReader reader) throws IOException {
            return reader.nextBoolean();
        }

        @Override
        public void write(JsonWriter writer, Boolean value) throws IOException {
            writer.value(value);
        }
    }

    public enum PlayerLimb {
        armLeft,
        armRight,
        legLeft,
        legRight
    }
}
