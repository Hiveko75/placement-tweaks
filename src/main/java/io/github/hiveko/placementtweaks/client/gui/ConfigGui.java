package io.github.hiveko.placementtweaks.client.gui;

import io.github.hiveko.placementtweaks.PlacementTweaks;
import io.github.hiveko.placementtweaks.config.PlacementTweaksConfig;
import me.shedaniel.clothconfig2.api.ConfigBuilder;
import me.shedaniel.clothconfig2.api.ConfigCategory;
import me.shedaniel.clothconfig2.api.ConfigEntryBuilder;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

public class ConfigGui {
    PlacementTweaksConfig config = PlacementTweaks.getInstance().config;

    public Screen getConfigScreen(Screen parent, boolean isTransparent) {
        ConfigBuilder builder = ConfigBuilder.create().setParentScreen(parent).setTitle(Component.translatable("placement-tweaks.config"));
        builder.setSavingRunnable(() -> PlacementTweaks.getInstance().saveConfig());
        ConfigCategory options = builder.getOrCreateCategory(Component.translatable("placement-tweaks.config.options"));
        ConfigCategory fast = builder.getOrCreateCategory(Component.translatable("placement-tweaks.config.fast"));
        ConfigCategory indicator2d = builder.getOrCreateCategory(Component.translatable("placement-tweaks.config.indicator2d"));
        ConfigCategory indicator3d = builder.getOrCreateCategory(Component.translatable("placement-tweaks.config.indicator3d"));
        ConfigCategory animation = builder.getOrCreateCategory(Component.translatable("placement-tweaks.config.animation"));
        ConfigEntryBuilder entryBuilder = builder.entryBuilder();

        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.indicator.enabled"), config.enabled).setDefaultValue(true).setSaveConsumer(newValue -> config.enabled = newValue).build());
        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.continuous"), config.continuousPlacement).setDefaultValue(true).setSaveConsumer(v -> config.continuousPlacement = v).build());
        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.camera"), config.cameraAim).setDefaultValue(true).setSaveConsumer(v -> config.cameraAim = v).build());
        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.indicator.offhand"), config.offhand).setDefaultValue(true).setSaveConsumer(newValue -> config.offhand = newValue).build());

        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.indicator.render2d"), config.render2d).setDefaultValue(false).setSaveConsumer(newValue -> config.render2d = newValue).build());
        options.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.indicator.render3d"), config.render3d).setDefaultValue(true).setSaveConsumer(newValue -> config.render3d = newValue).build());

        options.addEntry(entryBuilder.startSelector(Component.translatable("placement-tweaks.config.indicator.axis"), new Byte[]{0, 1, 2}, config.axis).setDefaultValue((byte) 0).setNameProvider((value) -> switch (value) {
            case 1 -> Component.translatable("placement-tweaks.config.indicator.axis.horizontal");
            case 2 -> Component.translatable("placement-tweaks.config.indicator.axis.vertical");
            default -> Component.translatable("placement-tweaks.config.indicator.axis.both");
        }).setSaveConsumer((newValue) -> config.axis = newValue).build());

        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.enabled"), config.fastPlacement).setDefaultValue(true).setTooltip(Component.translatable("placement-tweaks.config.fast.enabled.tooltip")).setSaveConsumer(v -> config.fastPlacement = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.tools"), config.fastTools).setDefaultValue(true).setSaveConsumer(v -> config.fastTools = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.buckets"), config.fastBuckets).setDefaultValue(true).setSaveConsumer(v -> config.fastBuckets = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.armorStands"), config.fastArmorStands).setDefaultValue(true).setSaveConsumer(v -> config.fastArmorStands = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.itemFrames"), config.fastItemFrames).setDefaultValue(true).setSaveConsumer(v -> config.fastItemFrames = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.spawnEggs"), config.fastSpawnEggs).setDefaultValue(true).setSaveConsumer(v -> config.fastSpawnEggs = v).build());
        fast.addEntry(entryBuilder.startBooleanToggle(Component.translatable("placement-tweaks.config.fast.breaking"), config.fastBreaking).setDefaultValue(false).setTooltip(Component.translatable("placement-tweaks.config.fast.breaking.tooltip")).setSaveConsumer(v -> config.fastBreaking = v).build());

        indicator2d.addEntry(entryBuilder.startSelector(Component.translatable("placement-tweaks.config.indicator.style2d"), new Byte[]{0, 1, 2}, config.indicator2DStyle).setDefaultValue((byte) 0).setNameProvider((value) -> switch (value) {
            case 1 -> Component.translatable("placement-tweaks.config.indicator.style2d.quark");
            case 2 -> Component.translatable("placement-tweaks.config.indicator.style2d.custom");
            default -> Component.translatable("placement-tweaks.config.indicator.style2d.default");
        }).setSaveConsumer((newValue) -> config.indicator2DStyle = newValue).build());
        indicator2d.addEntry(entryBuilder.startStrField(Component.translatable("placement-tweaks.config.indicator.vertical"), config.indicatorVertical).setDefaultValue("|   |").setSaveConsumer((newValue) -> config.indicatorVertical = newValue).build());
        indicator2d.addEntry(entryBuilder.startStrField(Component.translatable("placement-tweaks.config.indicator.horizontal"), config.indicatorHorizontal).setDefaultValue("{   }").setSaveConsumer((newValue) -> config.indicatorHorizontal = newValue).build());
        indicator2d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.color"), config.indicatorColor2D).setDefaultValue(0xffffffff).setSaveConsumer((newValue) -> config.indicatorColor2D = newValue).build());
        indicator2d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.colorObstructed"), config.indicatorColor2DObstructed).setDefaultValue(0xffff5555).setSaveConsumer((newValue) -> config.indicatorColor2DObstructed = newValue).build());
        indicator2d.addEntry(entryBuilder.startFloatField(Component.translatable("placement-tweaks.config.indicator.offsetX"), config.indicatorOffsetX).setDefaultValue(0f).setSaveConsumer((newValue) -> config.indicatorOffsetX = newValue).build());
        indicator2d.addEntry(entryBuilder.startFloatField(Component.translatable("placement-tweaks.config.indicator.offsetY"), config.indicatorOffsetY).setDefaultValue(0f).setSaveConsumer((newValue) -> config.indicatorOffsetY = newValue).build());

        indicator3d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.colorOutline"), config.indicatorColor3DOutline).setDefaultValue(0xaa000000).setSaveConsumer((newValue) -> config.indicatorColor3DOutline = newValue).build());
        indicator3d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.colorSolid"), config.indicatorColor3DSolid).setDefaultValue(0x44000000).setSaveConsumer((newValue) -> config.indicatorColor3DSolid = newValue).build());
        indicator3d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.colorOutlineObstructed"), config.indicatorColor3DObstructedOutline).setDefaultValue(0xaaff5555).setSaveConsumer((newValue) -> config.indicatorColor3DObstructedOutline = newValue).build());
        indicator3d.addEntry(entryBuilder.startAlphaColorField(Component.translatable("placement-tweaks.config.indicator.colorSolidObstructed"), config.indicatorColor3DObstructedSolid).setDefaultValue(0x44ff5555).setSaveConsumer((newValue) -> config.indicatorColor3DObstructedSolid = newValue).build());
        indicator3d.addEntry(entryBuilder.startSelector(Component.translatable("placement-tweaks.config.indicator.style3d"), new Byte[]{0, 1, 2}, config.indicator3DStyle).setDefaultValue((byte) 0).setNameProvider((value) -> switch (value) {
            case 1 -> Component.translatable("placement-tweaks.config.indicator.style3d.outline");
            case 2 -> Component.translatable("placement-tweaks.config.indicator.style3d.solid");
            default -> Component.translatable("placement-tweaks.config.indicator.style3d.both");
        }).setSaveConsumer((newValue) -> config.indicator3DStyle = newValue).build());
        indicator3d.addEntry(entryBuilder.startFloatField(Component.translatable("placement-tweaks.config.indicator.thickness3d"), config.indicator3DThickness).setMin(0f).setMax(8.0f).setDefaultValue(4f).setSaveConsumer((newValue) -> config.indicator3DThickness = newValue).build());

        animation.addEntry(entryBuilder.startIntField(Component.translatable("placement-tweaks.config.animation.duration"), config.indicatorAnimationDuration).setDefaultValue(5).setSaveConsumer((newValue) -> config.indicatorAnimationDuration = newValue).build());
        animation.addEntry(entryBuilder.startSelector(Component.translatable("placement-tweaks.config.animation.interpolation"), new Byte[]{0, 1, 2, 3}, config.indicatorAnimationInterpolation).setDefaultValue((byte) 2).setNameProvider((value) -> switch (value) {
            case 1 -> Component.translatable("placement-tweaks.config.animation.interpolation.linear");
            case 2 -> Component.translatable("placement-tweaks.config.animation.interpolation.quadratic");
            case 3 -> Component.translatable("placement-tweaks.config.animation.interpolation.cubic");
            default -> Component.translatable("placement-tweaks.config.animation.interpolation.none");
        }).setSaveConsumer((newValue) -> config.indicatorAnimationInterpolation = newValue).build());
        animation.addEntry(entryBuilder.startSelector(Component.translatable("placement-tweaks.config.animation.fadeInterpolation"), new Byte[]{0, 1, 2, 3}, config.indicatorAnimationFadeInterpolation).setDefaultValue((byte) 2).setNameProvider((value) -> switch (value) {
            case 1 -> Component.translatable("placement-tweaks.config.animation.interpolation.linear");
            case 2 -> Component.translatable("placement-tweaks.config.animation.interpolation.quadratic");
            case 3 -> Component.translatable("placement-tweaks.config.animation.interpolation.cubic");
            default -> Component.translatable("placement-tweaks.config.animation.interpolation.none");
        }).setSaveConsumer((newValue) -> config.indicatorAnimationFadeInterpolation = newValue).build());

        return builder.setTransparentBackground(isTransparent).build();
    }
}
