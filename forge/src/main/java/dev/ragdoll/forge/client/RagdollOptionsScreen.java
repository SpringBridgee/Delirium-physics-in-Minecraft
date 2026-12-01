package dev.ragdoll.forge.client;

import dev.ragdoll.forge.FeatureOptions;

import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Mode;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.RagdollOptions.SkeletonHitbox;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.ForgeConfigSpec;

import java.util.LinkedHashMap;
import java.util.Map;

final class RagdollOptionsScreen extends Screen {
    private final Screen parent;
    private SkeletonHitbox skeletonHitbox = RagdollOptions.skeletonHitbox();
    private final Map<ForgeConfigSpec.BooleanValue, Boolean> bloodSettings = new LinkedHashMap<>();
    private Boolean animatedLocomotion;
    private Mode dismemberment;
    private boolean editable;

    RagdollOptionsScreen(Screen parent) {
        super(Component.translatable("activeragdoll.options.title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boolean local = minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null;
        editable = RagdollOptions.SPEC.isLoaded() && local;
        CycleButton<SkeletonHitbox> hitbox = CycleButton.<SkeletonHitbox>builder(mode -> Component.translatable(
                        mode == SkeletonHitbox.HUMANOID ? "activeragdoll.options.humanoid" : "activeragdoll.options.slim"))
                .withValues(SkeletonHitbox.values())
                .withInitialValue(skeletonHitbox)
                .create(width / 2 - 122, height / 2 - 69, 244, 20,
                        Component.translatable("activeragdoll.options.skeleton_hitbox"),
                        (button, mode) -> skeletonHitbox = mode);
        hitbox.active = editable;
        hitbox.setTooltip(Tooltip.create(Component.translatable(editable
                ? "activeragdoll.options.hitbox_hint" : "activeragdoll.options.server_controlled")));
        addRenderableWidget(hitbox);

        boolean animationLoaded = FeatureOptions.SERVER.isLoaded();
        if (animatedLocomotion == null && animationLoaded) animatedLocomotion = FeatureOptions.ANIMATED_LOCOMOTION.get();
        CycleButton<Boolean> animation = CycleButton.onOffBuilder(Boolean.TRUE.equals(animatedLocomotion))
                .create(width / 2 - 122, height / 2 - 45, 244, 20,
                        Component.translatable("activeragdoll.options.animated_locomotion"),
                        (button, value) -> animatedLocomotion = value);
        animation.active = local && animationLoaded;
        String animationHint = animation.active ? "animated_locomotion_hint"
                : local ? "open_world" : "server_controlled";
        animation.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + animationHint)));
        addRenderableWidget(animation);

        boolean dismembermentLoaded = DismembermentOptions.SERVER.isLoaded();
        if (dismemberment == null && dismembermentLoaded) dismemberment = DismembermentOptions.mode();
        CycleButton<Mode> cuts = CycleButton.<Mode>builder(mode -> Component.translatable(switch (mode) {
                    case OFF -> "activeragdoll.options.cuts_off";
                    case EXPLOSION_ONLY -> "activeragdoll.options.cuts_explosions";
                    case ON -> "activeragdoll.options.cuts_on";
                }))
                .withValues(Mode.values()).withInitialValue(dismemberment == null ? Mode.OFF : dismemberment)
                .create(width / 2 - 122, height / 2 - 21, 244, 20,
                        Component.translatable("activeragdoll.options.dismemberment"),
                        (button, value) -> dismemberment = value);
        cuts.active = local && dismembermentLoaded && BodyManager.detachedContactsSupported();
        String cutsHint = !local ? "server_controlled" : !dismembermentLoaded ? "open_world"
                : cuts.active ? "dismemberment_hint" : "dismemberment_sdk";
        cuts.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + cutsHint)));
        addRenderableWidget(cuts);

        if (FeatureOptions.CLIENT.isLoaded()) {
            int x = width / 2 - 122, y = height / 2 + 5;
            addBloodToggle("ground_blood", FeatureOptions.GROUND_BLOOD, x, y);
            addBloodToggle("body_blood", FeatureOptions.BODY_BLOOD, x + 124, y);
            addBloodToggle("armor_blood", FeatureOptions.ARMOR_BLOOD, x, y + 23);
            addBloodToggle("wounds", FeatureOptions.WOUNDS, x + 124, y + 23);
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            if (animation.active && animatedLocomotion != null
                    && FeatureOptions.SERVER.isLoaded() && FeatureOptions.ANIMATED_LOCOMOTION.get() != animatedLocomotion) {
                FeatureOptions.ANIMATED_LOCOMOTION.set(animatedLocomotion);
                FeatureOptions.SERVER.save();
            }
            if (cuts.active && DismembermentOptions.SERVER.isLoaded() && dismemberment != DismembermentOptions.mode()) {
                FeatureOptions.DISMEMBERMENT.set(false); // migrate the legacy boolean when explicitly choosing a mode
                DismembermentOptions.MODE.set(dismemberment);
                DismembermentOptions.SERVER.save();
            }
            if (!bloodSettings.isEmpty() && FeatureOptions.CLIENT.isLoaded()) {
                bloodSettings.forEach(ForgeConfigSpec.BooleanValue::set);
                FeatureOptions.CLIENT.save();
                if (!FeatureOptions.GROUND_BLOOD.get()) ClientBlood.clear();
            }
            onClose();
        }).bounds(width / 2 - 75, height / 2 + 56, 150, 20).build());
    }

    private void addBloodToggle(String key, ForgeConfigSpec.BooleanValue setting, int x, int y) {
        boolean selected = bloodSettings.computeIfAbsent(setting, value -> value.get());
        addRenderableWidget(CycleButton.onOffBuilder(selected).create(x, y, 120, 20,
                Component.translatable("activeragdoll.options." + key),
                (button, value) -> bloodSettings.put(setting, value)));
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 86, 0xffffff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
