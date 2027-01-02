package dev.ragdoll.forge.client;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.AnimationOptions.TurnStyle;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.BloodOptions.Style;
import dev.ragdoll.forge.CompatOptions;
import dev.ragdoll.forge.CompatOptions.Feature;
import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.CorpseEquipmentOptions.PhysicalDrops;
import dev.ragdoll.forge.CorpseEquipmentOptions.Pickup;
import dev.ragdoll.forge.CorpseEquipmentOptions.ExpiredEquipment;
import dev.ragdoll.forge.DismembermentOptions;
import dev.ragdoll.forge.DismembermentOptions.Trigger;
import dev.ragdoll.forge.RagdollOptions;
import dev.ragdoll.forge.RagdollOptions.SkeletonHitbox;
import dev.ragdoll.forge.body.BodyManager;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.neoforged.fml.ModList;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collection;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

final class RagdollOptionsScreen extends Screen {
    private enum Tab {
        COMMON, PHYSICS, GORE, DROPS, COMPAT
    }

    private enum MistStyle { OFF, NORMAL, SUBTLE }
    private enum Scope { CLIENT, WORLD, LOCKED, INFO }
    // Row labels keep their own hint. A widget's tooltip is nullable and can change with its value.
    private record Row(Component name, Scope scope, AbstractWidget widget, Tooltip hint, Runnable restore) {}

    private record ModLabel(Component title, Component status, boolean loaded) {}
    private record Heading(int y, int height, List<ModLabel> mods, Tooltip hint) {}

    private static final int TOP = 49;
    private static final int ROW = CompatGroup.ROW;
    private static final int ACCENT = 0xFF9EE7C2;
    private static final int GOLD = 0xFFFFD682;
    private static final int MUTED = 0xFFBFC5CC;

    private final Screen parent;
    private final List<Row> rows = new ArrayList<>();
    private final List<Heading> headings = new ArrayList<>();
    private Tab tab = Tab.COMMON;
    private Button currentTab;
    private RagdollPreview preview;
    private boolean rotating;
    private int left, right, divider, bottom, controlWidth, visibleRows, firstRow;
    private int page, pageCount;
    private Boolean pauseShortcut, limbInjuries;
    private Integer opacity;

    // Draft state (preserved across tab switches and window resizes)
    private SkeletonHitbox skeletonHitbox;
    private Integer simulationDistance;
    private Boolean walkThroughCorpses;
    private Boolean animatedLocomotion;
    private Boolean meleeContact;
    private final Map<Feature, Boolean> compat = new EnumMap<>(Feature.class);
    private TurnStyle turnStyle;
    private final Map<Trigger, Boolean> dismemberment = new EnumMap<>(Trigger.class);
    private Boolean hurtRedTint;
    private Style bloodStyle;
    private MistStyle bloodMist;
    private Boolean groundBlood;
    private Boolean waterBlood;
    private Boolean bodyBlood;
    private Boolean armorBlood;
    private Boolean wounds;
    private Boolean continuousBleeding;
    private Boolean skeletonBlood;
    private PhysicalDrops dropsScope;
    private Pickup pickupMode;
    private ExpiredEquipment expiredEquipment;

    private boolean local;
    private boolean ragdollEditable;
    private boolean animationEditable;
    private boolean cutsEditable;
    private boolean bloodClientLoaded;
    private boolean bloodServerEditable;
    private boolean dropsEditable;

    RagdollOptionsScreen(Screen parent) {
        super(label("title"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        local = minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null;
        ragdollEditable = RagdollOptions.SPEC.isLoaded() && local;
        animationEditable = AnimationOptions.SERVER.isLoaded() && local;
        cutsEditable = DismembermentOptions.SERVER.isLoaded() && local && BodyManager.detachedContactsSupported();
        bloodClientLoaded = BloodOptions.CLIENT.isLoaded();
        bloodServerEditable = BloodOptions.SERVER.isLoaded() && local;
        dropsEditable = CorpseEquipmentOptions.SERVER.isLoaded() && local;

        initDrafts();

        if (preview == null) preview = new RagdollPreview();
        rotating = false;
        int span = Math.min(548, width - 16);
        left = (width - span) / 2;
        right = left + span;
        bottom = height - 33;
        divider = right - span / 3;
        controlWidth = Math.min(136, (divider - left) * 41 / 100);
        int tabWidth = (span + 3) / Tab.values().length;
        for (Tab item : Tab.values()) {
            int x = left + tabWidth * item.ordinal();
            Button button = addRenderableWidget(Button.builder(label("tab." + item.name().toLowerCase(Locale.ROOT)), b -> {
                tab = item;
                page = 0;
                rebuildWidgets();
            }).bounds(x, 23, item == Tab.COMPAT ? right - x : tabWidth - 3, 20).build());
            if (item == tab) {
                currentTab = button;
                button.active = false;
            }
        }

        rows.clear();
        headings.clear();
        buildRows();
        int available = bottom - TOP - 23;
        if (tab == Tab.COMPAT) {
            layoutCompat(available);
        } else {
            int capacity = Math.max(1, (available - (rows.size() * ROW > available ? ROW : 0)) / ROW);
            pageCount = (rows.size() + capacity - 1) / capacity;
            page = Mth.clamp(page, 0, pageCount - 1);
            firstRow = page * capacity;
            visibleRows = Math.min(capacity, rows.size() - firstRow);
            for (int i = 0; i < visibleRows; i++) rows.get(firstRow + i).widget.setY(TOP + 21 + i * ROW);
        }
        for (int i = firstRow; i < firstRow + visibleRows; i++) addRenderableWidget(rows.get(i).widget);
        if (pageCount > 1) {
            int mid = (left + divider) / 2;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> changePage(-1))
                    .bounds(mid - 52, bottom - 23, 22, 18).build()).active = page > 0;
            addRenderableWidget(Button.builder(Component.literal(">"), b -> changePage(1))
                    .bounds(mid + 30, bottom - 23, 22, 18).build()).active = page + 1 < pageCount;
        }

        int groupWidth = right - divider - 12;
        int third = (groupWidth + 2) / 3;
        for (var hit : RagdollPreview.Hit.values()) {
            addRenderableWidget(Button.builder(label("preview." + hit.key), b -> preview.strike(hit))
                    .bounds(divider + 7 + third * hit.ordinal(), bottom - 26, third - 2, 20).build());
        }

        int w = Math.min(117, (span - 12) / 3);
        Button defaults = addRenderableWidget(Button.builder(label("reset"), b -> {
            for (Row row : rows) {
                if (row.widget.active) row.restore.run();
            }
            rebuildWidgets();
        }).bounds(left, height - 27, w, 20).build());
        defaults.active = rows.stream().anyMatch(row -> row.widget.active);
        defaults.setTooltip(Tooltip.create(label("reset_hint")));
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(right - 2 * w - 6, height - 27, w, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> saveAndClose())
                .bounds(right - w, height - 27, w, 20).build());
    }

    private void initDrafts() {
        for (Feature feature : Feature.values()) {
            if (feature.spec().isLoaded()) compat.putIfAbsent(feature, feature.enabled());
        }
        if (skeletonHitbox == null) skeletonHitbox = RagdollOptions.skeletonHitbox();
        if (simulationDistance == null) simulationDistance = RagdollOptions.simulationDistance();
        if (walkThroughCorpses == null) walkThroughCorpses = RagdollOptions.walkThroughCorpses();
        if (animatedLocomotion == null && AnimationOptions.SERVER.isLoaded()) {
            animatedLocomotion = AnimationOptions.ENABLED.get();
        }
        if (meleeContact == null && AnimationOptions.SERVER.isLoaded()) {
            meleeContact = AnimationOptions.meleeContact();
        }
        if (turnStyle == null && AnimationOptions.SERVER.isLoaded()) {
            turnStyle = AnimationOptions.TURN_STYLE.get();
        }
        for (Trigger trigger : Trigger.values()) {
            dismemberment.computeIfAbsent(trigger, DismembermentOptions::enabled);
        }
        if (limbInjuries == null && AnimationOptions.SERVER.isLoaded()) limbInjuries = AnimationOptions.LIMB_INJURIES.get();
        if (pauseShortcut == null) pauseShortcut = !bloodClientLoaded || BloodOptions.PAUSE_SHORTCUT.get();
        if (opacity == null) opacity = bloodClientLoaded ? BloodOptions.SKIN_OPACITY.get() : 100;
        if (bloodClientLoaded) {
            if (hurtRedTint == null) hurtRedTint = BloodOptions.HURT_RED_TINT.get();
            if (bloodStyle == null) bloodStyle = BloodOptions.STYLE.get();
            if (bloodMist == null) {
                bloodMist = !BloodOptions.BLOOD_MIST.get() ? MistStyle.OFF
                        : BloodOptions.SUBTLE_BLOOD_MIST.get() ? MistStyle.SUBTLE : MistStyle.NORMAL;
            }
            if (groundBlood == null) groundBlood = BloodOptions.GROUND_BLOOD.get();
            if (waterBlood == null) waterBlood = BloodOptions.WATER_BLOOD.get();
            if (bodyBlood == null) bodyBlood = BloodOptions.BODY_BLOOD.get();
            if (armorBlood == null) armorBlood = BloodOptions.ARMOR_BLOOD.get();
            if (wounds == null) wounds = BloodOptions.WOUNDS.get();
        }
        if (BloodOptions.SERVER.isLoaded()) {
            if (continuousBleeding == null) continuousBleeding = BloodOptions.CONTINUOUS_BLEEDING.get();
            if (skeletonBlood == null) skeletonBlood = BloodOptions.SKELETON_BLOOD.get();
        }
        if (expiredEquipment == null) expiredEquipment = CorpseEquipmentOptions.SERVER.isLoaded()
                ? CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get() : ExpiredEquipment.CLEAR;
        if (dropsScope == null) dropsScope = CorpseEquipmentOptions.physicalDrops();
        if (pickupMode == null) {
            pickupMode = CorpseEquipmentOptions.rightClickPickup() ? Pickup.RIGHT_CLICK : Pickup.AUTOMATIC;
        }
    }

    private void buildRows() {
        Scope physics = ragdollEditable ? Scope.WORLD : Scope.LOCKED;
        Scope motion = animationEditable ? Scope.WORLD : Scope.LOCKED;
        Scope drops = dropsEditable ? Scope.WORLD : Scope.LOCKED;
        Scope blood = bloodServerEditable ? Scope.WORLD : Scope.LOCKED;
        if (tab == Tab.COMMON || tab == Tab.GORE) {
            toggle("hurt_red_tint", Scope.CLIENT, hurtRedTint, true, v -> hurtRedTint = v);
            toggle("body_blood", Scope.CLIENT, bodyBlood, true, v -> bodyBlood = v);
        }
        if (tab == Tab.COMMON || tab == Tab.PHYSICS) {
            var distances = new TreeSet<>(List.of(0, 16, 24, 32, 48, 64, 96, 128, 192, RagdollOptions.MAX_SIMULATION_DISTANCE));
            distances.add(simulationDistance);
            cycle("simulation_distance", physics, simulationDistance, RagdollOptions.DEFAULT_SIMULATION_DISTANCE,
                    distances, v -> v == 0 ? label("simulation_unlimited")
                            : Component.translatable("activeragdoll.options.simulation_blocks", v), v -> simulationDistance = v);
        }
        if (tab == Tab.COMMON || tab == Tab.DROPS) {
            cycle("pickup_mode", drops, pickupMode, CorpseEquipmentOptions.PICKUP.getDefault(), List.of(Pickup.values()),
                    v -> label(v == Pickup.RIGHT_CLICK ? "pickup_right_click" : "pickup_auto"), v -> pickupMode = v);
        }
        switch (tab) {
            case COMMON -> {
                toggle("pause_shortcut", Scope.CLIENT, pauseShortcut, true, v -> pauseShortcut = v);
                info(label("key"), RagdollMenu.OPEN.getTranslatedKeyMessage(), label("key_hint"));
            }
            case PHYSICS -> {
                toggle("animated_locomotion", motion, animatedLocomotion, false, v -> animatedLocomotion = v);
                cycle("turn_style", motion, turnStyle, TurnStyle.COORDINATED, List.of(TurnStyle.values()),
                        v -> label(v == TurnStyle.PHYSICAL ? "turn_physical" : "turn_coordinated"), v -> turnStyle = v);
                toggle("limb_injuries", motion, limbInjuries, true, v -> limbInjuries = v);
                toggle("melee_contact", motion, meleeContact, AnimationOptions.MELEE_CONTACT.getDefault(), v -> meleeContact = v);
                toggle("walk_through_corpses", physics, walkThroughCorpses, false, v -> walkThroughCorpses = v);
                cycle("skeleton_hitbox", physics, skeletonHitbox, SkeletonHitbox.SLIM, List.of(SkeletonHitbox.values()),
                        v -> label(v == SkeletonHitbox.HUMANOID ? "humanoid" : "slim"), v -> skeletonHitbox = v);
            }
            case GORE -> {
                add("opacity", Scope.CLIENT, new OpacitySlider(), hintFor("opacity", Scope.CLIENT), () -> opacity = 100);
                cycle("blood_style", Scope.CLIENT, bloodStyle, Style.PIXEL, List.of(Style.values()),
                        v -> label(v == Style.PIXEL ? "blood_style_pixel" : "blood_style_detailed"), v -> bloodStyle = v);
                toggle("wounds", Scope.CLIENT, wounds, true, v -> wounds = v);
                toggle("armor_blood", Scope.CLIENT, armorBlood, true, v -> armorBlood = v);
                cycle("blood_mist", Scope.CLIENT, bloodMist, MistStyle.NORMAL, List.of(MistStyle.values()), v -> switch (v) {
                    case OFF -> CommonComponents.OPTION_OFF;
                    case NORMAL -> label("blood_mist_normal");
                    case SUBTLE -> label("blood_mist_subtle");
                }, v -> bloodMist = v);
                toggle("ground_blood", Scope.CLIENT, groundBlood, true, v -> groundBlood = v);
                toggle("water_blood", Scope.CLIENT, waterBlood, true, v -> waterBlood = v);
                toggle("continuous_bleeding", blood, continuousBleeding, true, v -> continuousBleeding = v);
                toggle("skeleton_blood", blood, skeletonBlood, false, v -> skeletonBlood = v);
                for (Trigger trigger : Trigger.values()) {
                    toggle("cuts_" + trigger.name().toLowerCase(Locale.ROOT), cutsEditable ? Scope.WORLD : Scope.LOCKED,
                            dismemberment.get(trigger), trigger != Trigger.BLADE, v -> dismemberment.put(trigger, v));
                }
            }
            case DROPS -> {
                cycle("drops_scope", drops, dropsScope, PhysicalDrops.RAGDOLL, List.of(PhysicalDrops.values()),
                        v -> label(v == PhysicalDrops.ALL ? "drops_all" : "drops_ragdoll"), v -> dropsScope = v);
                cycle("expiry_mode", drops, expiredEquipment, ExpiredEquipment.CLEAR, List.of(ExpiredEquipment.values()),
                        v -> label(v == ExpiredEquipment.CLEAR ? "expiry_clear" : "expiry_drop"), v -> expiredEquipment = v);
            }
            case COMPAT -> {
                for (var group : CompatGroup.values()) {
                    for (Feature feature : group.features) {
                        Scope scope = feature.client ? Scope.CLIENT
                                : local && CompatOptions.SERVER.isLoaded() ? Scope.WORLD : Scope.LOCKED;
                        toggle(feature.name().toLowerCase(Locale.ROOT), scope, compat.get(feature),
                                feature.value().getDefault(), v -> compat.put(feature, v));
                    }
                }
            }
        }
    }

    private ModLabel modLabel(String id) {
        boolean loaded = ModList.get().isLoaded(id);
        Component title = label("mod." + id);
        Component status = label(loaded ? "present" : "absent");
        if (id.equals("tacz") && font.width(title) + font.width(status) + 28 > divider - left) {
            title = Component.literal("TaCZ");
        }
        return new ModLabel(title, status, loaded);
    }

    private void layoutCompat(int available) {
        var labels = new EnumMap<CompatGroup, List<ModLabel>>(CompatGroup.class);
        boolean stacked = false;
        for (var group : CompatGroup.values()) {
            var mods = group.mods.stream().map(this::modLabel).toList();
            labels.put(group, mods);
            if (mods.size() < 2) continue;
            int namesWidth = 0;
            for (var mod : mods) namesWidth += font.width(mod.title) + font.width(mod.status);
            if (namesWidth + 60 > divider - left) stacked = true;
        }
        var pages = CompatGroup.pages(available, stacked);
        pageCount = pages.size();
        page = Mth.clamp(page, 0, pageCount - 1);
        firstRow = 0;
        for (int p = 0; p < page; p++) {
            for (var group : pages.get(p)) firstRow += group.features.size();
        }
        int y = TOP + 21;
        visibleRows = 0;
        for (var group : pages.get(page)) {
            Tooltip hint = switch (group) {
                case COMBAT -> Tooltip.create(label("combat_mods_hint"));
                case GUNS -> Tooltip.create(label("gun_mods_hint"));
                case SOLDIERS -> Tooltip.create(label("detected_hint"));
                case GENERAL -> null;
            };
            int height = group.headerHeight(stacked);
            headings.add(new Heading(y, height, labels.get(group), hint));
            y += height;
            for (int i = 0; i < group.features.size(); i++) {
                rows.get(firstRow + visibleRows++).widget.setY(y);
                y += ROW;
            }
        }
    }

    private void info(Component name, Component value, Component tip) {
        Button status = Button.builder(value, b -> {}).bounds(controlX(), 0, controlWidth, 20).build();
        status.active = false;
        Tooltip hint = Tooltip.create(tip);
        status.setTooltip(hint);
        rows.add(new Row(name, Scope.INFO, status, hint, () -> {}));
    }

    private int controlX() { return divider - controlWidth - 9; }

    private void toggle(String key, Scope scope, Boolean value, boolean initial, Consumer<Boolean> setter) {
        cycle(key, scope, value, initial, List.of(false, true),
                v -> v ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF, setter);
    }

    private <T> void cycle(String key, Scope scope, T value, T initial, Collection<T> values,
                           Function<T, Component> text, Consumer<T> setter) {
        Tooltip hint = hintFor(key, scope);
        // CycleButton refreshes its tooltip from the supplier on every value change.
        var widget = CycleButton.<T>builder(text).withValues(values).withInitialValue(value == null ? initial : value)
                .withTooltip(v -> hint).displayOnlyValue()
                .create(controlX(), 0, controlWidth, 20, label(key), (button, v) -> setter.accept(v));
        add(key, scope, widget, hint, () -> setter.accept(initial));
    }

    private void add(String key, Scope scope, AbstractWidget widget, Tooltip hint, Runnable restore) {
        boolean clientLoaded = tab == Tab.COMPAT ? CompatOptions.CLIENT.isLoaded() : bloodClientLoaded;
        widget.active = scope == Scope.CLIENT ? clientLoaded : scope == Scope.WORLD;
        if (scope == Scope.LOCKED) widget.setMessage(label(local ? "unavailable" : "server_lock"));
        widget.setTooltip(hint);
        rows.add(new Row(label(key), scope, widget, hint, restore));
    }

    private Tooltip hintFor(String key, Scope scope) {
        String hint = switch (key) {
            case "pickup_mode" -> "pickup_hint";
            case "expiry_mode" -> "expiry_hint";
            case "skeleton_hitbox" -> "hitbox_hint";
            default -> key + "_hint";
        };
        if (scope == Scope.LOCKED) {
            hint = !local ? "server_controlled" : key.startsWith("cuts_") && DismembermentOptions.SERVER.isLoaded()
                    ? "dismemberment_sdk" : "open_world";
        }
        return Tooltip.create(Component.empty().append(label(key)).append("\n").append(label(hint)));
    }

    private final class OpacitySlider extends AbstractSliderButton {
        OpacitySlider() {
            super(controlX(), 0, controlWidth, 20, Component.empty(), opacity / 100.0);
            updateMessage();
        }
        @Override protected void updateMessage() {
            setMessage(Component.literal(Math.round(value * 100) + "%"));
        }
        @Override protected void applyValue() {
            opacity = (int) Math.round(value * 100);
        }
    }

    private void saveAndClose() {
        boolean clientChanged = false, serverChanged = false;
        for (var draft : compat.entrySet()) {
            Feature feature = draft.getKey();
            if (!feature.spec().isLoaded() || !feature.client && !local || feature.enabled() == draft.getValue()) continue;
            feature.value().set(draft.getValue());
            if (feature.client) clientChanged = true;
            else serverChanged = true;
        }
        if (clientChanged) CompatOptions.CLIENT.save();
        if (serverChanged) CompatOptions.SERVER.save();
        if (ragdollEditable) {
            RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            RagdollOptions.saveSimulationDistance(simulationDistance);
            RagdollOptions.saveWalkThroughCorpses(Boolean.TRUE.equals(walkThroughCorpses));
        }
        if (animationEditable && AnimationOptions.SERVER.isLoaded()) {
            boolean animationChanged = animatedLocomotion != null && AnimationOptions.ENABLED.get() != animatedLocomotion;
            boolean turnsChanged = turnStyle != null && AnimationOptions.TURN_STYLE.get() != turnStyle;
            boolean contactChanged = meleeContact != null && meleeContact != AnimationOptions.meleeContact();
            if (animationChanged) AnimationOptions.ENABLED.set(animatedLocomotion);
            if (turnsChanged) AnimationOptions.TURN_STYLE.set(turnStyle);
            if (contactChanged) AnimationOptions.MELEE_CONTACT.set(meleeContact);
            boolean injuriesChanged = limbInjuries != null && !AnimationOptions.LIMB_INJURIES.get().equals(limbInjuries);
            if (injuriesChanged) AnimationOptions.LIMB_INJURIES.set(limbInjuries);
            if (animationChanged || turnsChanged || contactChanged || injuriesChanged) AnimationOptions.SERVER.save();
        }
        if (cutsEditable && DismembermentOptions.SERVER.isLoaded()) {
            boolean changed = false;
            for (var entry : dismemberment.entrySet()) {
                if (entry.getValue() == DismembermentOptions.enabled(entry.getKey())) continue;
                DismembermentOptions.setting(entry.getKey()).set(entry.getValue()
                        ? DismembermentOptions.Override.ON : DismembermentOptions.Override.OFF);
                changed = true;
            }
            if (changed) DismembermentOptions.SERVER.save();
        }
        if (bloodClientLoaded && BloodOptions.CLIENT.isLoaded()) {
            BloodOptions.PAUSE_SHORTCUT.set(pauseShortcut);
            BloodOptions.SKIN_OPACITY.set(opacity);
            if (hurtRedTint != null) BloodOptions.HURT_RED_TINT.set(hurtRedTint);
            if (groundBlood != null) BloodOptions.GROUND_BLOOD.set(groundBlood);
            if (waterBlood != null) BloodOptions.WATER_BLOOD.set(waterBlood);
            if (bodyBlood != null) BloodOptions.BODY_BLOOD.set(bodyBlood);
            if (armorBlood != null) BloodOptions.ARMOR_BLOOD.set(armorBlood);
            if (wounds != null) BloodOptions.WOUNDS.set(wounds);
            if (bloodStyle != null) BloodOptions.STYLE.set(bloodStyle);
            if (bloodMist != null) {
                BloodOptions.BLOOD_MIST.set(bloodMist != MistStyle.OFF);
                if (bloodMist != MistStyle.OFF) {
                    BloodOptions.SUBTLE_BLOOD_MIST.set(bloodMist == MistStyle.SUBTLE);
                }
            }
            BloodOptions.CLIENT.save();
            if (!BloodOptions.GROUND_BLOOD.get()) ClientBlood.clear();
        }
        if (bloodServerEditable && BloodOptions.SERVER.isLoaded()) {
            boolean runoffChanged = continuousBleeding != null && !continuousBleeding.equals(BloodOptions.CONTINUOUS_BLEEDING.get());
            boolean bonesChanged = skeletonBlood != null && !skeletonBlood.equals(BloodOptions.SKELETON_BLOOD.get());
            if (runoffChanged) BloodOptions.CONTINUOUS_BLEEDING.set(continuousBleeding);
            if (bonesChanged) BloodOptions.SKELETON_BLOOD.set(skeletonBlood);
            if (runoffChanged || bonesChanged) BloodOptions.SERVER.save();
        }
        if (dropsEditable && CorpseEquipmentOptions.SERVER.isLoaded()) {
            boolean scopeChanged = dropsScope != null && CorpseEquipmentOptions.PHYSICAL_DROPS.get() != dropsScope;
            boolean pickupChanged = pickupMode != null && CorpseEquipmentOptions.PICKUP.get() != pickupMode;
            if (scopeChanged) CorpseEquipmentOptions.PHYSICAL_DROPS.set(dropsScope);
            if (pickupChanged) CorpseEquipmentOptions.PICKUP.set(pickupMode);
            boolean expiryChanged = expiredEquipment != null && CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get() != expiredEquipment;
            if (expiryChanged) CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(expiredEquipment);
            if (scopeChanged || pickupChanged || expiryChanged) CorpseEquipmentOptions.SERVER.save();
        }
        onClose();
    }

    private void changePage(int by) {
        page = Mth.clamp(page + by, 0, pageCount - 1);
        rebuildWidgets();
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double delta) {
        if (mouseX >= left && mouseX < divider && mouseY >= TOP && mouseY < bottom && delta != 0) {
            if (pageCount > 1) changePage(delta > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, delta);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && mouseX >= divider && mouseX < right && mouseY >= TOP && mouseY < bottom - 28) {
            rotating = true;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && rotating) {
            preview.rotate(-dx * 1.8);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && rotating) {
            rotating = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        if (mouseX >= left && mouseX < divider - 3) {
            for (Heading heading : headings) {
                if (heading.hint != null && mouseY >= heading.y && mouseY < heading.y + heading.height) {
                    setTooltipForNextRenderPass(heading.hint.toCharSequence(minecraft));
                }
            }
            if (mouseX < controlX()) {
                for (int i = firstRow; i < firstRow + visibleRows; i++) {
                    Row row = rows.get(i);
                    if (mouseY >= row.widget.getY() && mouseY < row.widget.getY() + row.widget.getHeight()) {
                        setTooltipForNextRenderPass(row.hint.toCharSequence(minecraft));
                        break;
                    }
                }
            }
        }
        graphics.fill(currentTab.getX(), currentTab.getY() + 18,
                currentTab.getX() + currentTab.getWidth(), currentTab.getY() + 20, ACCENT);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        drawPanels(graphics);
    }

    private void drawPanels(GuiGraphics graphics) {
        graphics.drawCenteredString(font, title, width / 2, 8, 0xFFFFFF);
        graphics.fill(left, TOP, divider - 3, bottom, 0xCB11161B);
        graphics.fillGradient(divider + 2, TOP, right, bottom, 0xEE1E302F, 0xE510151A);
        graphics.fill(left, TOP + 16, divider - 3, TOP + 17, 0x36FFFFFF);
        int x = left + 8;
        for (Scope scope : List.of(Scope.CLIENT, Scope.WORLD, Scope.LOCKED)) {
            Component name = label("scope." + scope.name().toLowerCase(Locale.ROOT));
            graphics.fill(x, TOP + 6, x + 3, TOP + 12, color(scope));
            graphics.drawString(font, name, x + 6, TOP + 5, color(scope));
            x += font.width(name) + 16;
        }
        for (Heading heading : headings) drawHeading(graphics, heading);
        int indent = tab == Tab.COMPAT ? 7 : 0;
        for (int i = firstRow; i < firstRow + visibleRows; i++) {
            Row row = rows.get(i);
            int y = row.widget.getY();
            int ink = color(row.scope);
            if (tab == Tab.COMPAT || i % 2 == 0) graphics.fill(left + 3, y, controlX(), y + 20, 0x0BFFFFFF);
            graphics.fill(left + 7 + indent, y + 5, left + 10 + indent, y + 15, ink);
            int room = controlX() - left - 18 - indent;
            String name = row.name.getString();
            if (font.width(name) > room) name = font.plainSubstrByWidth(name, room - font.width("...")) + "...";
            graphics.drawString(font, name, left + 14 + indent, y + 6, row.scope == Scope.LOCKED ? MUTED : 0xFFFFFF);
        }
        if (pageCount > 1) {
            graphics.drawCenteredString(font, (page + 1) + " / " + pageCount, (left + divider) / 2, bottom - 18, MUTED);
        }
        graphics.drawCenteredString(font, label("preview"), (divider + right) / 2, TOP + 6, ACCENT);
        preview.render(graphics, divider + 4, TOP + 17, right - divider - 6, bottom - TOP - 45,
                Boolean.TRUE.equals(hurtRedTint), bloodStyle == Style.PIXEL, Boolean.TRUE.equals(wounds),
                Boolean.TRUE.equals(bodyBlood) ? opacity / 100f : 0);
    }

    private void drawHeading(GuiGraphics graphics, Heading heading) {
        int x = left + 7, end = divider - 10, y = heading.y;
        graphics.fill(left + 3, y, divider - 6, y + heading.height - 2, 0x30299276);
        if (heading.mods.isEmpty()) {
            graphics.drawString(font, label("mod.general"), x, y + 4, ACCENT);
        } else if (heading.mods.size() == 1) {
            drawModLabel(graphics, heading.mods.get(0), x, end, y + 4);
        } else if (heading.height > CompatGroup.HEADER) {
            drawModLabel(graphics, heading.mods.get(0), x, end, y + 1);
            drawModLabel(graphics, heading.mods.get(1), x, end, y + 12);
        } else {
            ModLabel second = heading.mods.get(1);
            int split = end - font.width(second.title) - font.width(second.status) - 10;
            drawModLabel(graphics, heading.mods.get(0), x, split - 22, y + 4);
            drawModLabel(graphics, second, split, end, y + 4);
        }
    }

    private void drawModLabel(GuiGraphics graphics, ModLabel mod, int x, int end, int y) {
        graphics.drawString(font, mod.title, x, y, ACCENT);
        graphics.drawString(font, mod.status, end - font.width(mod.status), y, mod.loaded ? 0xFF9FE986 : MUTED);
    }

    private static int color(Scope scope) {
        return switch (scope) {
            case CLIENT, INFO -> ACCENT;
            case WORLD -> GOLD;
            case LOCKED -> MUTED;
        };
    }

    private static Component label(String key) {
        return Component.translatable("activeragdoll.options." + key);
    }
}
