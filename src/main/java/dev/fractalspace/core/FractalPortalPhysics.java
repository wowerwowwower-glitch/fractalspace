package dev.fractalspace.core;

import dev.fractalspace.fabric.FractalSpaceMod;
import dev.fractalspace.worldgen.FractalVoxelField;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/** Shared client/server state and face-crossing transitions for the nested Mandelbulb. */
public final class FractalPortalPhysics {
    private static final double SWEEP_STEP = 0.12;
    private static final Vec3 MASTER_CENTER = new Vec3(0.5, 500.0, 0.5);
    private static final double RECURSIVE_CONTRACTION = 1.0 / 3.0;
    private static final Map<Player, State> STATES = Collections.synchronizedMap(new WeakHashMap<>());

    private FractalPortalPhysics() {}

    public record PortalPlane(Vec3 point, Vec3 normal) {}

    public record State(int depth, double scale, PortalPlane lastPortal,
                        int transitionTick, Quaternionf gravityFrame, Vec3 mappedEntry) {
        private State deeper(PortalPlane portal, int tick, Quaternionf frame, Vec3 target) {
            return new State(depth == Integer.MAX_VALUE ? depth : depth + 1, 1.0,
                    portal, tick, new Quaternionf(frame), target);
        }
    }

    public static State state(Entity entity) {
        if (!(entity instanceof Player player))
            return new State(0, 1.0, null, -1, new Quaternionf(), Vec3.ZERO);
        return STATES.computeIfAbsent(player,
                ignored -> new State(0, 1.0, null, -1, new Quaternionf(), Vec3.ZERO));
    }

    public static boolean transitionedThisTick(Player player) {
        State state = state(player);
        return state.lastPortal != null && state.transitionTick == player.tickCount;
    }

    /** Crossing a recursive space cell maps to a contracted copy of the same Mandelbulb. */
    public static boolean crossSpaceFace(Player player, Vec3 movement) {
        if (!isActive(player) || movement.lengthSqr() < 1.0e-10) return false;
        if (transitionedThisTick(player)) return false;

        double width = player.getBbWidth();
        double height = player.getBbHeight();
        Vec3 start = player.position();
        Vec3 up = playerUp(player, start, height);
        Vec3 direction = movement.normalize();
        boolean touching = hullContact(start, width, height, up);
        if (touching) {
            // Handle a player that starts this move exactly on a voxel face. A
            // free capsule behind the requested direction proves this is an
            // inward crossing; grazing or backing away does not open a portal.
            double backstep = Math.max(1.0, width + 0.8);
            Vec3 behind = start.subtract(direction.scale(backstep));
            if (!hullContact(behind, width, height, up)) {
                Vec3 normal = surfaceNormal(start, width, height, up, direction.scale(-1.0));
                enterNextLevel(player, new PortalPlane(start, normal));
                return true;
            }
        }

        int samples = Math.max(1, Math.min(4096, (int) Math.ceil(movement.length() / SWEEP_STEP)));
        for (int i = 1; i <= samples; i++) {
            double fraction = i / (double) samples;
            Vec3 candidate = start.add(movement.scale(fraction));
            boolean contact = hullContact(candidate, width, height, up);
            if (!contact) {
                touching = false;
                continue;
            }
            if (touching) continue;

            Vec3 normal = surfaceNormal(candidate, width, height, up, direction.scale(-1.0));
            PortalPlane plane = new PortalPlane(candidate, normal);
            enterNextLevel(player, plane);
            return true;
        }
        return false;
    }

    private static boolean hullContact(Vec3 feet, double width, double height, Vec3 up) {
        return FractalVoxelField.playerCapsuleHitsHullOriented(
                feet.x, feet.y + height * 0.5, feet.z,
                width, height, up.x, up.y, up.z);
    }

    /** Estimates the exposed voxel-face normal from free/occupied capsule probes. */
    private static Vec3 surfaceNormal(Vec3 feet, double width, double height, Vec3 up, Vec3 fallback) {
        double probe = Math.max(0.6, width + 0.65);
        double nx = axisNormal(feet, width, height, up, probe, 1, 0, 0);
        double ny = axisNormal(feet, width, height, up, probe, 0, 1, 0);
        double nz = axisNormal(feet, width, height, up, probe, 0, 0, 1);
        Vec3 normal = new Vec3(nx, ny, nz);
        return normal.lengthSqr() > 1.0e-8 ? normal.normalize() : fallback.normalize();
    }

    private static double axisNormal(Vec3 feet, double width, double height, Vec3 up,
                                     double probe, double x, double y, double z) {
        boolean positive = hullContact(feet.add(x * probe, y * probe, z * probe), width, height, up);
        boolean negative = hullContact(feet.add(-x * probe, -y * probe, -z * probe), width, height, up);
        if (positive && !negative) return -1.0;
        if (negative && !positive) return 1.0;
        return 0.0;
    }

    private static Vec3 playerUp(Player player, Vec3 feet, double height) {
        Vec3 center = feet.add(0.0, height * 0.5, 0.0);
        double[] gravity = FractalVoxelField.gravityDirection(center.x, center.y, center.z);
        Quaternionf frame = state(player).gravityFrame();
        Vector3f up = new Vector3f((float) -gravity[0], (float) -gravity[1],
                (float) -gravity[2]).rotate(frame).normalize();
        return new Vec3(up.x, up.y, up.z);
    }

    private static void enterNextLevel(Player player, PortalPlane portal) {
        State previous = state(player);
        Vector3f normal = new Vector3f((float) portal.normal.x, (float) portal.normal.y,
                (float) portal.normal.z).normalize();
        Quaternionf crossing = new Quaternionf().rotationTo(normal, new Vector3f(0, 0, 1));
        Quaternionf frame = new Quaternionf(crossing).mul(previous.gravityFrame).normalize();
        Vec3 velocity = player.getDeltaMovement();
        Vector3f mappedVelocity = new Vector3f((float) velocity.x, (float) velocity.y, (float) velocity.z)
                .rotate(crossing);
        Vec3 source = portal.point;
        Vec3 target = MASTER_CENTER.add(source.subtract(MASTER_CENTER).scale(RECURSIVE_CONTRACTION));
        double width = player.getBbWidth();
        double height = player.getBbHeight();
        for (int attempt = 0; attempt < 16; attempt++) {
            Vec3 targetCenter = target.add(0.0, height * 0.5, 0.0);
            double[] down = FractalVoxelField.gravityDirection(targetCenter.x, targetCenter.y, targetCenter.z);
            Vector3f targetUp = new Vector3f((float) -down[0], (float) -down[1], (float) -down[2])
                    .rotate(frame).normalize();
            if (!FractalVoxelField.playerCapsuleHitsHullOriented(targetCenter.x, targetCenter.y, targetCenter.z,
                    width, height, targetUp.x, targetUp.y, targetUp.z)) break;
            target = MASTER_CENTER.add(target.subtract(MASTER_CENTER).scale(0.75));
        }
        STATES.put(player, previous.deeper(portal, player.tickCount, frame, target));
        player.setDeltaMovement(mappedVelocity.x, mappedVelocity.y, mappedVelocity.z);
        player.setPos(target.x, target.y, target.z);
        player.resetFallDistance();
        int depth = previous.depth == Integer.MAX_VALUE ? previous.depth : previous.depth + 1;
        if (depth == 1 || (depth & 15) == 0) {
            FractalSpaceMod.LOGGER.info("Mandelbulb nested crossing reached depth {} (portal normal {}).",
                    depth, portal.normal);
        }
    }

    private static boolean isActive(Player player) {
        return player != null && player.level().dimensionTypeRegistration()
                .is(FractalSpaceMod.FRACTAL_DIMENSION_TYPE)
                && !player.isSpectator() && !player.isPassenger() && !player.noPhysics && !player.isNoGravity();
    }
}
