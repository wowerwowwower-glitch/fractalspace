package dev.fractalspace.core.precision;

/**
 * Reference-orbit perturbation evaluator for the 3-D power-p Mandelbulb.
 *
 * The CPU path is the correctness oracle: it uses the nonlinear recurrence
 * deltaZ[n+1] = B(Zref[n] + deltaZ[n]) - B(Zref[n]) + deltaC in double-double
 * arithmetic. If the perturbation budget is exceeded, or the reference orbit
 * ends before this pixel, it returns REBASE_REQUIRED so the caller can evaluate
 * the pixel from its own parameter. It never silently continues an unreliable
 * delta orbit.
 */
public final class MandelbulbPerturbation {
    public enum Status { ESCAPED, BOUNDED, REBASE_REQUIRED }

    public record Sample(Status status, int iterations, double smoothIterations,
                         double orbitTrap, double radius, double maxRelativeDelta,
                         DoubleDoubleVec3 finalOrbit, DoubleDoubleVec3 finalDelta) {
        public boolean escaped() { return status == Status.ESCAPED; }
    }

    private MandelbulbPerturbation() {}

    public static Sample sample(MandelbulbReferenceOrbit reference, DoubleDoubleVec3 deltaC,
                                double bailout, double maxRelativeDelta) {
        if (reference == null || deltaC == null) throw new IllegalArgumentException("reference and deltaC are required.");
        if (!(bailout > 1.0) || !Double.isFinite(bailout)) throw new IllegalArgumentException("bailout must be finite and > 1.");
        if (!(maxRelativeDelta > 0.0) || !Double.isFinite(maxRelativeDelta)) throw new IllegalArgumentException("maxRelativeDelta must be finite and > 0.");

        DoubleDoubleVec3 deltaZ = DoubleDoubleVec3.ZERO;
        double trap = Double.POSITIVE_INFINITY;
        double maxRatio = 0.0;
        DoubleDouble bailoutDd = DoubleDouble.of(bailout);
        int power = reference.power();

        for (int i = 0; i < reference.size(); i++) {
            MandelbulbReferenceOrbit.Step step = reference.step(i);
            DoubleDoubleVec3 absolute = step.point().add(deltaZ);
            DoubleDouble radius = absolute.length();
            double r = radius.value();
            if (!Double.isFinite(r)) {
                return new Sample(Status.REBASE_REQUIRED, i, i,
                        Double.isFinite(trap) ? trap : 0.0, r, maxRatio, absolute, deltaZ);
            }
            if (i > 0) {
                trap = Math.min(trap, Math.min(Math.abs(absolute.x().value()),
                        Math.min(Math.abs(absolute.y().value()), Math.abs(absolute.z().value()))));
            }
            if (radius.compareTo(bailoutDd) > 0) {
                double safeR = Math.max(r, bailout + 1.0e-15);
                double smooth = i + 1.0 - Math.log(Math.log(safeR)) / Math.log(power);
                if (!Double.isFinite(smooth)) smooth = i;
                return new Sample(Status.ESCAPED, i, smooth,
                        Double.isFinite(trap) ? trap : 0.0, r, maxRatio, absolute, deltaZ);
            }

            double denominator = Math.max(1.0, step.radius().value());
            double ratio = deltaZ.lengthValue() / denominator;
            maxRatio = Math.max(maxRatio, ratio);
            if (!Double.isFinite(ratio) || ratio > maxRelativeDelta) {
                return new Sample(Status.REBASE_REQUIRED, i, i,
                        Double.isFinite(trap) ? trap : 0.0, r, maxRatio, absolute, deltaZ);
            }

            DoubleDoubleVec3 deltaMap = step.mapDelta(deltaZ, power);
            deltaZ = deltaMap.add(deltaC);
            DoubleDoubleVec3 nextReference = step.mapped().add(reference.centre());
            double nextRatio = deltaZ.lengthValue() / Math.max(1.0, nextReference.lengthValue());
            maxRatio = Math.max(maxRatio, nextRatio);
            if (!Double.isFinite(nextRatio) || nextRatio > maxRelativeDelta) {
                DoubleDoubleVec3 nextAbsolute = nextReference.add(deltaZ);
                return new Sample(Status.REBASE_REQUIRED, i + 1, i + 1,
                        Double.isFinite(trap) ? trap : 0.0, nextAbsolute.lengthValue(), maxRatio,
                        nextAbsolute, deltaZ);
            }
        }

        if (reference.escaped()) {
            MandelbulbReferenceOrbit.Step lastStep = reference.step(reference.size() - 1);
            DoubleDoubleVec3 nextReference = lastStep.mapped().add(reference.centre());
            DoubleDoubleVec3 last = nextReference.add(deltaZ);
            double r = last.lengthValue();
            if (r > bailout) {
                double smooth = reference.size() + 1.0 - Math.log(Math.log(Math.max(r, bailout + 1.0e-15))) / Math.log(power);
                return new Sample(Status.ESCAPED, reference.size(), smooth,
                        Double.isFinite(trap) ? trap : 0.0, r, maxRatio, last, deltaZ);
            }
            return new Sample(Status.REBASE_REQUIRED, reference.size(), reference.size(),
                    Double.isFinite(trap) ? trap : 0.0, r, maxRatio, last, deltaZ);
        }
        MandelbulbReferenceOrbit.Step lastStep = reference.step(reference.size() - 1);
        DoubleDoubleVec3 finalPoint = lastStep.mapped().add(reference.centre()).add(deltaZ);
        return new Sample(Status.BOUNDED, reference.size(), reference.requestedIterations(),
                Double.isFinite(trap) ? trap : 0.0, finalPoint.lengthValue(), maxRatio, finalPoint, deltaZ);
    }
}
