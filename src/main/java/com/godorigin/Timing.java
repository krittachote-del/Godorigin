package com.godorigin;

/** Timeline shared by server and client, in ticks (20 = 1 second). */
public final class Timing {
    public static final int BEAM_FIRE = 8, BEAM_STOP = 28, BEAM_END = 38;
    public static final int CIRCLE = 28, WINGS = 68, EYE = 108, ERASE = 150, END = 200;
    public static final double BEAM_RANGE = 96, BEAM_RADIUS = 0.8, ULT_RADIUS = 128;
    public static final int TERRAIN_RADIUS = 32;

    public static float ease(float x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * (3 - 2 * x);
    }

    /** How high the caster floats during the ultimate (visual only). */
    public static double lift(float age) {
        float k = ease((age - 10) / 50f) * (1 - ease((age - 178) / 22f));
        return 3.0 * k + Math.sin(age * 0.12) * 0.08 * k;
    }
}
