package io.github.hiveko.placementtweaks.config;

public class PlacementTweaksConfig {
    public boolean enabled = true;
    public boolean continuousPlacement = true;
    public boolean cameraAim = true;
    public boolean offhand = true;

    /** Every other block, and the items below, placed as soon as the crosshair reaches a new spot. */
    public boolean fastPlacement = true;
    public boolean fastTools = true;
    public boolean fastBuckets = true;
    public boolean fastArmorStands = true;
    public boolean fastItemFrames = true;
    public boolean fastSpawnEggs = true;
    /** No pause between two blocks while Attack is held. */
    public boolean fastBreaking = false;

    public boolean render2d = false;
    public boolean render3d = true;

    public byte axis = 0;
    public byte indicator2DStyle = 0;
    public byte indicator3DStyle = 0;

    public String indicatorVertical = "|   |";
    public String indicatorHorizontal = "{   }";

    public int indicatorColor2D = 0xffffffff;
    public int indicatorColor2DObstructed = 0xffff5555;

    public int indicatorColor3DOutline = 0xaa000000;
    public int indicatorColor3DSolid = 0x44000000;
    public int indicatorColor3DObstructedOutline = 0xaaff5555;
    public int indicatorColor3DObstructedSolid = 0x44ff5555;

    public int indicatorAnimationDuration = 5;
    public byte indicatorAnimationInterpolation = 2;
    public byte indicatorAnimationFadeInterpolation = 2;

    public float indicatorOffsetX = 0f;
    public float indicatorOffsetY = 0f;
    public float indicator3DThickness = 4f;

    /** A text set to null in the file would fail only when it is drawn. */
    public void fillGaps() {
        PlacementTweaksConfig defaults = new PlacementTweaksConfig();
        if (indicatorVertical == null) indicatorVertical = defaults.indicatorVertical;
        if (indicatorHorizontal == null) indicatorHorizontal = defaults.indicatorHorizontal;
    }
}
