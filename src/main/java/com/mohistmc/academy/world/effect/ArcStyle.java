package com.mohistmc.academy.world.effect;

/**
 * The electric arc looks of 1.0.7: its {@code ArcPatterns} beams with the wiggle each skill set on
 * its {@code EntityArc}, and the three {@code EntitySurroundArc} types.  The wiggle values are
 * per-tick chances of changing template, hiding while shown and showing while hidden.
 */
public enum ArcStyle {
    WEAK(false, false, .7F, .1F, .4F),
    STRONG(false, false, .5F, .2F, .2F),
    AOE(false, false, .5F, .2F, .2F),
    CHARGING(false, true, .8F, .2F, .8F),
    CONTINUOUS(false, true, 1F, .1F, .6F),
    SURROUND_THIN(true, true, 0, 0, 0),
    SURROUND_NORMAL(true, true, 0, 0, 0),
    SURROUND_BOLD(true, true, 0, 0, 0),
    /** {@code EntityIntensifyEffect}: thin sparks laid down in rings from head to feet. */
    INTENSIFY(true, false, 0, 0, 0);

    public static final int INTENSIFY_LIFE = 15;

    private final boolean surround, sustained;
    private final float textureWiggle, showWiggle, hideWiggle;

    ArcStyle(boolean surround, boolean sustained, float textureWiggle, float showWiggle, float hideWiggle) {
        this.surround = surround;
        this.sustained = sustained;
        this.textureWiggle = textureWiggle;
        this.showWiggle = showWiggle;
        this.hideWiggle = hideWiggle;
    }

    /** Sparks scattered over a box rather than a beam between two points. */
    public boolean surround() { return surround; }
    /** Re-sent while a skill is held: a newer one with the same owner updates the running effect. */
    public boolean sustained() { return sustained; }
    public float textureWiggle() { return textureWiggle; }
    public float showWiggle() { return showWiggle; }
    public float hideWiggle() { return hideWiggle; }
}
