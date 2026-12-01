package dev.ragdoll.forge.client;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.AnimationOptions.TurnStyle;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.BloodOptions.Style;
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
    private Style bloodStyle;
    private Boolean animatedLocomotion;
    private TurnStyle turnStyle;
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
        int left = width / 2 - 122, first = titleY() + 15, row = rowSpacing();
        CycleButton<SkeletonHitbox> hitbox = CycleButton.<SkeletonHitbox>builder(mode -> Component.translatable(
                        mode == SkeletonHitbox.HUMANOID ? "activeragdoll.options.humanoid" : "activeragdoll.options.slim"))
                .withValues(SkeletonHitbox.values())
                .withInitialValue(skeletonHitbox)
                .create(left, first, 244, 20,
                        Component.translatable("activeragdoll.options.skeleton_hitbox"),
                        (button, mode) -> skeletonHitbox = mode);
        hitbox.active = editable;
        hitbox.setTooltip(Tooltip.create(Component.translatable(editable
                ? "activeragdoll.options.hitbox_hint" : "activeragdoll.options.server_controlled")));
        addRenderableWidget(hitbox);

        boolean animationLoaded = AnimationOptions.SERVER.isLoaded();
        if (animatedLocomotion == null && animationLoaded) animatedLocomotion = AnimationOptions.ENABLED.get();
        CycleButton<Boolean> animation = CycleButton.onOffBuilder(Boolean.TRUE.equals(animatedLocomotion))
                .create(left, first + row, 244, 20,
                        Component.translatable("activeragdoll.options.animated_locomotion"),
                        (button, value) -> animatedLocomotion = value);
        animation.active = local && animationLoaded;
        String animationHint = animation.active ? "animated_locomotion_hint"
                : local ? "open_world" : "server_controlled";
        animation.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + animationHint)));
        addRenderableWidget(animation);

        if (turnStyle == null && animationLoaded) turnStyle = AnimationOptions.TURN_STYLE.get();
        var turns = CycleButton.<TurnStyle>builder(value -> Component.translatable(value == TurnStyle.PHYSICAL
                        ? "activeragdoll.options.turn_physical" : "activeragdoll.options.turn_coordinated"))
                .withValues(TurnStyle.values()).withInitialValue(turnStyle == null ? TurnStyle.COORDINATED : turnStyle)
                .create(left, first + 2 * row, 244, 20, Component.translatable("activeragdoll.options.turn_style"),
                        (button, value) -> turnStyle = value);
        turns.active = local && animationLoaded;
        turns.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + (turns.active
                ? "turn_style_hint" : local ? "open_world" : "server_controlled"))));
        addRenderableWidget(turns);

        boolean dismembermentLoaded = DismembermentOptions.SERVER.isLoaded();
        if (dismemberment == null && dismembermentLoaded) dismemberment = DismembermentOptions.mode();
        CycleButton<Mode> cuts = CycleButton.<Mode>builder(mode -> Component.translatable(switch (mode) {
                    case OFF -> "activeragdoll.options.cuts_off";
                    case EXPLOSION_ONLY -> "activeragdoll.options.cuts_explosions";
                    case ON -> "activeragdoll.options.cuts_on";
                }))
                .withValues(Mode.values()).withInitialValue(dismemberment == null ? Mode.OFF : dismemberment)
                .create(left, first + 3 * row, 244, 20,
                        Component.translatable("activeragdoll.options.dismemberment"),
                        (button, value) -> dismemberment = value);
        cuts.active = local && dismembermentLoaded && BodyManager.detachedContactsSupported();
        String cutsHint = !local ? "server_controlled" : !dismembermentLoaded ? "open_world"
                : cuts.active ? "dismemberment_hint" : "dismemberment_sdk";
        cuts.setTooltip(Tooltip.create(Component.translatable("activeragdoll.options." + cutsHint)));
        addRenderableWidget(cuts);

        if (BloodOptions.CLIENT.isLoaded()) {
            int y = first + 5 * row;
            if (bloodStyle == null) bloodStyle = BloodOptions.STYLE.get();
            var style = CycleButton.<Style>builder(value -> Component.translatable(value == Style.PIXEL
                            ? "activeragdoll.options.blood_style_pixel" : "activeragdoll.options.blood_style_detailed"))
                    .withValues(Style.values()).withInitialValue(bloodStyle)
                    .create(left, y - row, 244, 20, Component.translatable("activeragdoll.options.blood_style"),
                            (button, value) -> bloodStyle = value);
            addRenderableWidget(style);
            addBloodToggle("ground_blood", BloodOptions.GROUND_BLOOD, left, y);
            addBloodToggle("body_blood", BloodOptions.BODY_BLOOD, left + 124, y);
            addBloodToggle("armor_blood", BloodOptions.ARMOR_BLOOD, left, y + row);
            addBloodToggle("wounds", BloodOptions.WOUNDS, left + 124, y + row);
        }
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            if (AnimationOptions.SERVER.isLoaded() && local) {
                boolean animationChanged = animatedLocomotion != null && AnimationOptions.ENABLED.get() != animatedLocomotion;
                boolean turnsChanged = turnStyle != null && AnimationOptions.TURN_STYLE.get() != turnStyle;
                if (animationChanged) AnimationOptions.ENABLED.set(animatedLocomotion);
                if (turnsChanged) AnimationOptions.TURN_STYLE.set(turnStyle);
                if (animationChanged || turnsChanged) AnimationOptions.SERVER.save();
            }
            if (cuts.active && DismembermentOptions.SERVER.isLoaded() && dismemberment != DismembermentOptions.mode()) {
                DismembermentOptions.MODE.set(dismemberment);
                DismembermentOptions.SERVER.save();
            }
            if (!bloodSettings.isEmpty() && BloodOptions.CLIENT.isLoaded()) {
                bloodSettings.forEach(ForgeConfigSpec.BooleanValue::set);
                BloodOptions.STYLE.set(bloodStyle);
                BloodOptions.CLIENT.save();
                if (!BloodOptions.GROUND_BLOOD.get()) ClientBlood.clear();
            }
            onClose();
        }).bounds(width / 2 - 75, first + 7 * row, 150, 20).build());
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
        graphics.drawCenteredString(font, title, width / 2, titleY(), 0xffffff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }

    private int rowSpacing() { return height < 194 ? 20 : 22; }

    private int titleY() { return Math.max(0, (height - (35 + 7 * rowSpacing())) / 2); }
}
