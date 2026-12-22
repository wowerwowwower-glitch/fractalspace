import dev.fractalspace.core.FractalVolume;
import dev.fractalspace.core.Vec3d;
import dev.fractalspace.core.WorldFractalCollider;

public final class WorldFractalColliderSelfTest {
    public static void main(String[] args) {
        FractalVolume volume = new FractalVolume(
                new Vec3d(0.5, 0.5, -8.5),
                new Vec3d(1, 0, 0), new Vec3d(0, 1, 0), new Vec3d(0, 0, 1),
                4.2, 1.9);
        WorldFractalCollider collider = new WorldFractalCollider(volume, 1.0, 0.028, 0.08);
        Vec3d feet = new Vec3d(2.9, 0.0, 0.5);
        double radius = 0.276;
        double height = 1.8;

        WorldFractalCollider.MoveResult free = collider.moveCapsule(feet, new Vec3d(0, 0, -0.25), radius, height);
        assertVectorNear(free.displacement(), new Vec3d(0, 0, -0.25), 1e-8,
                "player can approach the anchor's world-space fractal");
        if (free.collided() || free.iterationLimited()) throw new AssertionError("clear approach was blocked");

        Vec3d entranceFeet = new Vec3d(0.5, 0.0, 0.5);
        WorldFractalCollider.MoveResult enter = collider.moveCapsule(
                entranceFeet, new Vec3d(0, 0, -8.8), radius, height);
        if (enter.collided() || enter.iterationLimited()) {
            throw new AssertionError("the carved +local-Z entrance is not continuously traversable: " + enter);
        }
        WorldFractalCollider.MoveResult returnThroughEntrance = collider.moveCapsule(
                entranceFeet.add(enter.displacement()), new Vec3d(0, 0, 8.8), radius, height);
        if (returnThroughEntrance.collided() || returnThroughEntrance.iterationLimited()) {
            throw new AssertionError("the same carved entrance is not traversable in reverse: " + returnThroughEntrance);
        }
        System.out.println("CARVED_ENTRANCE_FORWARD_AND_REVERSE=PASS");

        WorldFractalCollider.MoveResult far = collider.moveCapsule(feet, new Vec3d(0, 0, -6.0), radius, height);
        if (!far.collided()) throw new AssertionError("player capsule passed through the implicit Mandelbulb surface");
        if (far.iterationLimited()) throw new AssertionError("ordinary 6-block sweep exhausted the collision budget");
        if (!(far.displacement().length() < 6.0)) {
            throw new AssertionError("collision solver did not clip the attempted movement: " + far.displacement());
        }
        if (far.normal().length() < 0.9 || far.normal().length() > 1.1) {
            throw new AssertionError("contact normal was not produced: " + far.normal());
        }
        if (new Vec3d(0, 0, -6.0).dot(far.normal()) >= 0.0) {
            throw new AssertionError("contact normal does not point toward the free side: " + far.normal());
        }

        Vec3d contactPosition = feet.add(far.displacement());
        WorldFractalCollider.MoveResult intoSurface = collider.moveCapsule(
                contactPosition, new Vec3d(0, 0, -0.25), radius, height);
        if (!intoSurface.collided() || intoSurface.displacement().length() >= 0.25) {
            throw new AssertionError("small movement into a wall was not stopped/slid: " + intoSurface);
        }

        WorldFractalCollider.MoveResult tangentSlide = collider.moveCapsule(
                contactPosition, new Vec3d(0.25, 0, 0), radius, height);
        if (!tangentSlide.collided() || tangentSlide.displacement().x() < 0.05
                || tangentSlide.displacement().length() > 0.25) {
            throw new AssertionError("movement tangent to the implicit wall was not preserved: " + tangentSlide);
        }

        WorldFractalCollider.MoveResult escape = collider.moveCapsule(
                contactPosition, new Vec3d(0, 0, 0.25), radius, height);
        assertVectorNear(escape.displacement(), new Vec3d(0, 0, 0.25), 1e-6,
                "the player can move back out through the same side");
        if (escape.collided() || escape.iterationLimited()) {
            throw new AssertionError("outward movement was incorrectly blocked: " + escape);
        }

        // A real tick-sized move must stay cheap enough for a local-player hook.
        long start = System.nanoTime();
        int samples = 0;
        Vec3d nearFeet = feet.add(new Vec3d(0, 0, -4.2));
        for (int i = 0; i < 40; i++) {
            WorldFractalCollider.MoveResult step = collider.moveCapsule(
                    nearFeet, new Vec3d(0, 0, -0.1), radius, height);
            samples += step.fieldSamples();
            if (step.iterationLimited()) throw new AssertionError("tick-sized collision query hit the safety limit");
        }
        long elapsed = System.nanoTime() - start;
        if (samples <= 0) throw new AssertionError("tick-size benchmark never entered the field broadphase");

        System.out.println("CAPSULE_FREE_APPROACH=PASS");
        System.out.println("CAPSULE_SWEEP_HITS_MANDELBULB=PASS");
        System.out.println("NO_TUNNELLING_ON_NORMAL_SWEEP=PASS");
        System.out.println("CONTACT_NORMAL_POINTS_TO_FREE_SIDE=PASS");
        System.out.println("TANGENTIAL_SLIDE=PASS");
        System.out.println("REVERSE_EXIT=PASS");
        System.out.println("TICK_SAMPLE_COUNT=" + samples);
        System.out.println("TICK_SWEEP_40X_MS=" + String.format(java.util.Locale.ROOT, "%.3f", elapsed / 1_000_000.0));
    }

    private static void assertVectorNear(Vec3d actual, Vec3d expected, double epsilon, String label) {
        if (actual.subtract(expected).length() > epsilon) {
            throw new AssertionError(label + ": expected=" + expected + " actual=" + actual);
        }
    }
}
