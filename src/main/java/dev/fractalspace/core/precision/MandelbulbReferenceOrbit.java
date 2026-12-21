package dev.fractalspace.core.precision;

import java.util.ArrayList;
import java.util.List;

/**
 * High-precision reference orbit Z[n+1] = B_p(Z[n]) + C_ref.
 * Per-step spherical data is cached so nearby pixels can evolve their delta
 * orbit without recomputing the reference path.
 */
public final class MandelbulbReferenceOrbit {
    public record Step(
            DoubleDoubleVec3 point,
            DoubleDouble radius,
            DoubleDouble rho,
            DoubleDoubleVec3 mapped,
            DoubleDouble sinThetaPower,
            DoubleDouble cosThetaPower,
            DoubleDouble sinPhiPower,
            DoubleDouble cosPhiPower,
            Jacobian3 jacobian) {

        /**
         * Correctness-baseline nonlinear perturbation map B(Z + delta) - B(Z).
         *
         * The CPU reference path deliberately evaluates the perturbed point with
         * the full double-double spherical map. A faster angle-delta shortcut was
         * tested, but tiny per-step errors were amplified by long chaotic orbits
         * and could change escape iterations. Keep the CPU oracle conservative;
         * the separate GLSL path uses bounded double-single perturbations and
         * emits a rebase sentinel when it leaves its validated local chart.
         */
        public DoubleDoubleVec3 mapDelta(DoubleDoubleVec3 delta, int power) {
            if (delta == null) throw new IllegalArgumentException("delta is required.");
            DoubleDoubleVec3 q = point.add(delta);
            return MandelbulbMap.map(q, power).subtract(mapped);
        }

    }

    private final DoubleDoubleVec3 centre;
    private final int power;
    private final int requestedIterations;
    private final double bailout;
    private final List<Step> steps;
    private final boolean escaped;

    private MandelbulbReferenceOrbit(DoubleDoubleVec3 centre, int power, int requestedIterations,
                                     double bailout, List<Step> steps, boolean escaped) {
        this.centre = centre;
        this.power = power;
        this.requestedIterations = requestedIterations;
        this.bailout = bailout;
        this.steps = List.copyOf(steps);
        this.escaped = escaped;
    }

    public static MandelbulbReferenceOrbit build(DoubleDoubleVec3 centre, int power,
                                                  int maxIterations, double bailout) {
        if (centre == null) throw new IllegalArgumentException("centre is required.");
        if (power < 2 || maxIterations < 1 || !(bailout > 1.0) || !Double.isFinite(bailout))
            throw new IllegalArgumentException("Invalid reference orbit settings.");
        List<Step> orbit = new ArrayList<>(maxIterations);
        DoubleDoubleVec3 z = DoubleDoubleVec3.ZERO;
        DoubleDouble escape = DoubleDouble.of(bailout);
        boolean didEscape = false;
        for (int i = 0; i < maxIterations; i++) {
            DoubleDouble radius = z.length();
            if (radius.compareTo(escape) > 0) {
                didEscape = true;
                break;
            }
            DoubleDouble rho = z.x().square().add(z.y().square()).sqrt();
            DoubleDoubleVec3 mapped = MandelbulbMap.map(z, power);
            DoubleDouble theta = radius.isZero() ? DoubleDouble.ZERO : DoubleDouble.atan2(rho, z.z());
            DoubleDouble phi = radius.isZero() ? DoubleDouble.ZERO : DoubleDouble.atan2(z.y(), z.x());
            DoubleDouble pTheta = theta.multiply(power), pPhi = phi.multiply(power);
            orbit.add(new Step(z, radius, rho, mapped, pTheta.sin(), pTheta.cos(),
                    pPhi.sin(), pPhi.cos(), MandelbulbMap.jacobian(z, power)));
            z = mapped.add(centre);
        }
        if (!didEscape && orbit.size() == maxIterations && z.length().compareTo(escape) > 0) didEscape = true;
        return new MandelbulbReferenceOrbit(centre, power, maxIterations, bailout, orbit, didEscape);
    }

    static MandelbulbReferenceOrbit restore(DoubleDoubleVec3 centre, int power, int requestedIterations,
                                               double bailout, List<Step> steps, boolean escaped) {
        return new MandelbulbReferenceOrbit(centre, power, requestedIterations, bailout, steps, escaped);
    }

    public DoubleDoubleVec3 centre() { return centre; }
    public int power() { return power; }
    public int requestedIterations() { return requestedIterations; }
    public double bailout() { return bailout; }
    public int size() { return steps.size(); }
    public boolean escaped() { return escaped; }
    public Step step(int index) { return steps.get(index); }
    public List<Step> steps() { return steps; }
    public int escapeIteration() { return escaped ? steps.size() : requestedIterations; }
}
