package dev.ragdoll.forge.client;

import dev.ragdoll.forge.AnimationOptions;
import dev.ragdoll.forge.AnimationOptions.TurnStyle;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.BloodOptions.Style;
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
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

final class RagdollOptionsScreen extends Screen {
    private enum Tab {
        PHYSICS("physics"),
        GORE("gore"),
        DROPS("drops");

        final String key;

        Tab(String key) {
            this.key = key;
        }
    }

    private enum MistStyle { OFF, NORMAL, SUBTLE }

    private record SectionHeader(Component title, int relY) {}
    private record WidgetEntry(AbstractWidget widget, int relY) {}
    private record NoteLine(FormattedCharSequence text, int relY) {}

    private static final int HEADER_HEIGHT = 54;
    private static final int FOOTER_HEIGHT = 38;
    private static final int PADDING = 12;
    private static final int COL_GAP = 8;
    private static final int ROW_HEIGHT = 24;
    private static final int SECTION_GAP = 10;

    private final Screen parent;
    private Tab activeTab = Tab.PHYSICS;
    private int scrollOffset;
    private int maxScroll;
    private boolean draggingScrollbar;

    private int panelLeft, panelTop, panelRight, panelBottom, panelWidth, panelHeight, contentHeight;
    private final Map<Tab, Button> tabButtons = new EnumMap<>(Tab.class);
    private final List<SectionHeader> sections = new ArrayList<>();
    private final List<WidgetEntry> widgets = new ArrayList<>();
    private final List<NoteLine> notes = new ArrayList<>();

    // Draft state (preserved across tab switches and window resizes)
    private SkeletonHitbox skeletonHitbox;
    private Integer simulationDistance;
    private Boolean walkThroughCorpses;
    private Boolean animatedLocomotion;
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

        panelWidth = Math.min(Math.max(240, width - 28), 360);
        panelLeft = (width - panelWidth) / 2;
        panelRight = panelLeft + panelWidth;
        panelTop = HEADER_HEIGHT;
        panelBottom = Math.max(panelTop + 44, height - FOOTER_HEIGHT);
        panelHeight = panelBottom - panelTop;

        tabButtons.clear();
        int tabGap = 6;
        int tabWidth = Math.min(108, (panelWidth - tabGap * 2) / 3);
        int totalTabsWidth = tabWidth * 3 + tabGap * 2;
        int tabX = (width - totalTabsWidth) / 2;
        for (Tab tab : Tab.values()) {
            Button btn = Button.builder(label("tab." + tab.key), b -> {
                if (activeTab != tab) {
                    activeTab = tab;
                    scrollOffset = 0;
                    rebuildWidgets();
                }
            }).bounds(tabX, 26, tabWidth, 20).build();
            btn.active = tab != activeTab;
            tabButtons.put(tab, btn);
            addRenderableWidget(btn);
            tabX += tabWidth + tabGap;
        }

        buildTabContent();

        int footerY = height - 29;
        int btnWidth = Math.min(116, (panelWidth - 10) / 2);
        int footerLeft = (width - (btnWidth * 2 + 10)) / 2;
        addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose())
                .bounds(footerLeft, footerY, btnWidth, 20).build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> saveAndClose())
                .bounds(footerLeft + btnWidth + 10, footerY, btnWidth, 20).build());
    }

    private void initDrafts() {
        if (skeletonHitbox == null) skeletonHitbox = RagdollOptions.skeletonHitbox();
        if (simulationDistance == null) simulationDistance = RagdollOptions.simulationDistance();
        if (walkThroughCorpses == null) walkThroughCorpses = RagdollOptions.walkThroughCorpses();
        if (animatedLocomotion == null && AnimationOptions.SERVER.isLoaded()) {
            animatedLocomotion = AnimationOptions.ENABLED.get();
        }
        if (turnStyle == null && AnimationOptions.SERVER.isLoaded()) {
            turnStyle = AnimationOptions.TURN_STYLE.get();
        }
        for (Trigger trigger : Trigger.values()) {
            dismemberment.computeIfAbsent(trigger, DismembermentOptions::enabled);
        }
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

    private void buildTabContent() {
        sections.clear();
        widgets.clear();
        notes.clear();

        int innerWidth = panelWidth - PADDING * 2 - 6;
        int halfWidth = (innerWidth - COL_GAP) / 2;
        int thirdWidth = (innerWidth - COL_GAP * 2) / 3;
        int left = panelLeft + PADDING;
        int right = left + halfWidth + COL_GAP;
        int y = 10;

        switch (activeTab) {
            case PHYSICS -> {
                y = addSection("section.core", y);
                var distances = new TreeSet<>(List.of(0, 16, 24, 32, 48, 64, 96, 128, 192, RagdollOptions.MAX_SIMULATION_DISTANCE));
                distances.add(simulationDistance);
                var simulation = CycleButton.<Integer>builder(distance -> distance == 0
                                ? label("simulation_unlimited")
                                : Component.translatable("activeragdoll.options.simulation_blocks", distance))
                        .withValues(distances).withInitialValue(simulationDistance)
                        .create(left, 0, halfWidth, 20, label("simulation_distance"),
                                (button, value) -> simulationDistance = value);
                configureServerWidget(simulation, ragdollEditable, RagdollOptions.SPEC.isLoaded(), "simulation_distance_hint");
                addContentWidget(simulation, y);

                var passthrough = CycleButton.onOffBuilder(Boolean.TRUE.equals(walkThroughCorpses))
                        .create(right, 0, halfWidth, 20, label("walk_through_corpses"),
                                (button, value) -> walkThroughCorpses = value);
                configureServerWidget(passthrough, ragdollEditable, RagdollOptions.SPEC.isLoaded(), "walk_through_corpses_hint");
                addContentWidget(passthrough, y);
                y += ROW_HEIGHT;

                var hitbox = CycleButton.<SkeletonHitbox>builder(mode -> label(
                                mode == SkeletonHitbox.HUMANOID ? "humanoid" : "slim"))
                        .withValues(SkeletonHitbox.values()).withInitialValue(skeletonHitbox)
                        .create(left, 0, innerWidth, 20, label("skeleton_hitbox"),
                                (button, mode) -> skeletonHitbox = mode);
                configureServerWidget(hitbox, ragdollEditable, RagdollOptions.SPEC.isLoaded(), "hitbox_hint");
                addContentWidget(hitbox, y);
                y += ROW_HEIGHT + SECTION_GAP;

                y = addSection("section.locomotion", y);
                var animation = CycleButton.onOffBuilder(Boolean.TRUE.equals(animatedLocomotion))
                        .create(left, 0, halfWidth, 20, label("animated_locomotion"),
                                (button, value) -> animatedLocomotion = value);
                configureServerWidget(animation, animationEditable, AnimationOptions.SERVER.isLoaded(), "animated_locomotion_hint");
                addContentWidget(animation, y);

                var turns = CycleButton.<TurnStyle>builder(value -> label(
                                value == TurnStyle.PHYSICAL ? "turn_physical" : "turn_coordinated"))
                        .withValues(TurnStyle.values())
                        .withInitialValue(turnStyle == null ? TurnStyle.COORDINATED : turnStyle)
                        .create(right, 0, halfWidth, 20, label("turn_style"),
                                (button, value) -> turnStyle = value);
                configureServerWidget(turns, animationEditable, AnimationOptions.SERVER.isLoaded(), "turn_style_hint");
                addContentWidget(turns, y);
                y += ROW_HEIGHT;
            }
            case GORE -> {
                y = addSection("section.dismemberment", y);
                boolean dismembermentLoaded = DismembermentOptions.SERVER.isLoaded();
                for (Trigger trigger : Trigger.values()) {
                    String name = "cuts_" + trigger.name().toLowerCase(Locale.ROOT);
                    boolean selected = dismemberment.getOrDefault(trigger, false);
                    int colX = left + trigger.ordinal() * (thirdWidth + COL_GAP);
                    int colW = trigger.ordinal() == 2 ? (innerWidth - (thirdWidth + COL_GAP) * 2) : thirdWidth;
                    var cuts = CycleButton.onOffBuilder(selected).create(colX, 0, colW, 20, label(name),
                            (button, value) -> dismemberment.put(trigger, value));
                    cuts.active = cutsEditable;
                    String hint = !local ? "server_controlled"
                            : !dismembermentLoaded ? "open_world"
                            : cutsEditable ? name + "_hint" : "dismemberment_sdk";
                    cuts.setTooltip(Tooltip.create(label(hint)));
                    addContentWidget(cuts, y);
                }
                y += ROW_HEIGHT + SECTION_GAP;

                y = addSection("section.visuals", y);
                var redTint = CycleButton.onOffBuilder(!Boolean.FALSE.equals(hurtRedTint))
                        .create(left, 0, halfWidth, 20, label("hurt_red_tint"),
                                (button, value) -> hurtRedTint = value);
                redTint.active = bloodClientLoaded;
                redTint.setTooltip(Tooltip.create(label("hurt_red_tint_hint")));
                addContentWidget(redTint, y);

                var style = CycleButton.<Style>builder(value -> label(
                                value == Style.PIXEL ? "blood_style_pixel" : "blood_style_detailed"))
                        .withValues(Style.values())
                        .withInitialValue(bloodStyle == null ? Style.DETAILED : bloodStyle)
                        .create(right, 0, halfWidth, 20, label("blood_style"),
                                (button, value) -> bloodStyle = value);
                style.active = bloodClientLoaded;
                addContentWidget(style, y);
                y += ROW_HEIGHT;

                var mist = CycleButton.<MistStyle>builder(value -> switch (value) {
                            case OFF -> Component.translatable("options.off");
                            case NORMAL -> label("blood_mist_normal");
                            case SUBTLE -> label("blood_mist_subtle");
                        })
                        .withValues(MistStyle.values())
                        .withInitialValue(bloodMist == null ? MistStyle.NORMAL : bloodMist)
                        .create(left, 0, halfWidth, 20, label("blood_mist"),
                                (button, value) -> bloodMist = value);
                mist.active = bloodClientLoaded;
                mist.setTooltip(Tooltip.create(label("blood_mist_hint")));
                addContentWidget(mist, y);

                var ground = CycleButton.onOffBuilder(!Boolean.FALSE.equals(groundBlood))
                        .create(right, 0, halfWidth, 20, label("ground_blood"),
                                (button, value) -> groundBlood = value);
                ground.active = bloodClientLoaded;
                addContentWidget(ground, y);
                y += ROW_HEIGHT;

                var water = CycleButton.onOffBuilder(!Boolean.FALSE.equals(waterBlood))
                        .create(left, 0, innerWidth, 20, label("water_blood"),
                                (button, value) -> waterBlood = value);
                water.active = bloodClientLoaded;
                water.setTooltip(Tooltip.create(label("water_blood_hint")));
                addContentWidget(water, y);
                y += ROW_HEIGHT;

                var body = CycleButton.onOffBuilder(!Boolean.FALSE.equals(bodyBlood))
                        .create(left, 0, halfWidth, 20, label("body_blood"),
                                (button, value) -> bodyBlood = value);
                body.active = bloodClientLoaded;
                addContentWidget(body, y);

                var armor = CycleButton.onOffBuilder(!Boolean.FALSE.equals(armorBlood))
                        .create(right, 0, halfWidth, 20, label("armor_blood"),
                                (button, value) -> armorBlood = value);
                armor.active = bloodClientLoaded;
                addContentWidget(armor, y);
                y += ROW_HEIGHT;

                var woundToggle = CycleButton.onOffBuilder(!Boolean.FALSE.equals(wounds))
                        .create(left, 0, innerWidth, 20, label("wounds"),
                                (button, value) -> wounds = value);
                woundToggle.active = bloodClientLoaded;
                addContentWidget(woundToggle, y);
                y += ROW_HEIGHT + SECTION_GAP;

                y = addSection("section.bleeding", y);
                var runoff = CycleButton.onOffBuilder(Boolean.TRUE.equals(continuousBleeding))
                        .create(left, 0, halfWidth, 20, label("continuous_bleeding"),
                                (button, value) -> continuousBleeding = value);
                configureServerWidget(runoff, bloodServerEditable, BloodOptions.SERVER.isLoaded(), "continuous_bleeding_hint");
                addContentWidget(runoff, y);

                var bones = CycleButton.onOffBuilder(Boolean.TRUE.equals(skeletonBlood))
                        .create(right, 0, halfWidth, 20, label("skeleton_blood"),
                                (button, value) -> skeletonBlood = value);
                configureServerWidget(bones, bloodServerEditable, BloodOptions.SERVER.isLoaded(), "skeleton_blood_hint");
                addContentWidget(bones, y);
                y += ROW_HEIGHT;
            }
            case DROPS -> {
                y = addSection("section.drops", y);
                var scope = CycleButton.<PhysicalDrops>builder(value -> label(
                                value == PhysicalDrops.ALL ? "drops_all" : "drops_ragdoll"))
                        .withValues(PhysicalDrops.values()).withInitialValue(dropsScope)
                        .create(left, 0, innerWidth, 20, label("drops_scope"),
                                (button, value) -> dropsScope = value);
                configureServerWidget(scope, dropsEditable, CorpseEquipmentOptions.SERVER.isLoaded(), "drops_scope_hint");
                addContentWidget(scope, y);
                y += ROW_HEIGHT;

                var collect = CycleButton.<Pickup>builder(value -> label(
                                value == Pickup.RIGHT_CLICK ? "pickup_right_click" : "pickup_auto"))
                        .withValues(Pickup.values()).withInitialValue(pickupMode)
                        .create(left, 0, innerWidth, 20, label("pickup_mode"),
                                (button, value) -> pickupMode = value);
                configureServerWidget(collect, dropsEditable, CorpseEquipmentOptions.SERVER.isLoaded(), "pickup_hint");
                addContentWidget(collect, y);
                y += ROW_HEIGHT + 6;

                var expiry = CycleButton.<ExpiredEquipment>builder(value -> label(
                                value == ExpiredEquipment.CLEAR ? "expiry_clear" : "expiry_drop"))
                        .withValues(ExpiredEquipment.values()).withInitialValue(expiredEquipment)
                        .create(left, 0, innerWidth, 20, label("expiry_mode"),
                                (button, value) -> expiredEquipment = value);
                configureServerWidget(expiry, dropsEditable, CorpseEquipmentOptions.SERVER.isLoaded(), "expiry_hint");
                addContentWidget(expiry, y);
                y += ROW_HEIGHT + 6;

                for (FormattedCharSequence line : font.split(label("drops_merge_note"), innerWidth)) {
                    notes.add(new NoteLine(line, y));
                    y += font.lineHeight + 3;
                }
            }
        }

        contentHeight = y + 8;
        maxScroll = Math.max(0, contentHeight - panelHeight);
        scrollOffset = Mth.clamp(scrollOffset, 0, maxScroll);
    }

    private int addSection(String key, int y) {
        sections.add(new SectionHeader(label(key), y));
        return y + 14;
    }

    private void addContentWidget(AbstractWidget widget, int relY) {
        widgets.add(new WidgetEntry(widget, relY));
    }

    private void configureServerWidget(AbstractWidget widget, boolean active, boolean loaded, String hintKey) {
        widget.active = active;
        String resolvedHint = active ? hintKey : local ? (loaded ? hintKey : "open_world") : "server_controlled";
        widget.setTooltip(Tooltip.create(label(resolvedHint)));
    }

    private void saveAndClose() {
        if (ragdollEditable) {
            RagdollOptions.saveSkeletonHitbox(skeletonHitbox);
            RagdollOptions.saveSimulationDistance(simulationDistance);
            RagdollOptions.saveWalkThroughCorpses(Boolean.TRUE.equals(walkThroughCorpses));
        }
        if (animationEditable && AnimationOptions.SERVER.isLoaded()) {
            boolean animationChanged = animatedLocomotion != null && AnimationOptions.ENABLED.get() != animatedLocomotion;
            boolean turnsChanged = turnStyle != null && AnimationOptions.TURN_STYLE.get() != turnStyle;
            if (animationChanged) AnimationOptions.ENABLED.set(animatedLocomotion);
            if (turnsChanged) AnimationOptions.TURN_STYLE.set(turnStyle);
            if (animationChanged || turnsChanged) AnimationOptions.SERVER.save();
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

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && maxScroll > 0 && isOverScrollbar(mouseX, mouseY)) {
            draggingScrollbar = true;
            updateScrollFromMouse(mouseY);
            return true;
        }
        if (isInsidePanel(mouseX, mouseY)) {
            for (WidgetEntry entry : widgets) {
                if (entry.widget.mouseClicked(mouseX, mouseY, button)) {
                    setFocused(entry.widget);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (draggingScrollbar && button == 0 && maxScroll > 0) {
            updateScrollFromMouse(mouseY);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && draggingScrollbar) {
            draggingScrollbar = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double delta) {
        if (maxScroll > 0) {
            scrollOffset = Mth.clamp(scrollOffset - (int) Math.round(delta * 18.0), 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, delta);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, 10, 0xFFFFFF);

        graphics.fill(panelLeft, panelTop, panelRight, panelBottom, 0x7A0F1117);
        drawBorder(graphics, panelLeft, panelTop, panelRight, panelBottom, 0x38FFFFFF);

        boolean inPanel = isInsidePanel(mouseX, mouseY);
        graphics.enableScissor(panelLeft + 1, panelTop + 1, panelRight - 1, panelBottom - 1);
        for (SectionHeader header : sections) {
            int y = panelTop + header.relY - scrollOffset;
            if (y + font.lineHeight < panelTop || y > panelBottom) continue;
            graphics.drawString(font, header.title, panelLeft + PADDING, y, 0xFF9AC8FF);
            int lineStart = panelLeft + PADDING + font.width(header.title) + 6;
            int lineEnd = panelRight - PADDING - 6;
            if (lineStart < lineEnd) {
                graphics.fill(lineStart, y + font.lineHeight / 2, lineEnd, y + font.lineHeight / 2 + 1, 0x28FFFFFF);
            }
        }
        for (WidgetEntry entry : widgets) {
            int y = panelTop + entry.relY - scrollOffset;
            entry.widget.setY(y);
            if (y + entry.widget.getHeight() < panelTop + 1 || y > panelBottom - 1) continue;
            entry.widget.render(graphics, inPanel ? mouseX : -1, inPanel ? mouseY : -1, partialTick);
        }
        for (NoteLine line : notes) {
            int y = panelTop + line.relY - scrollOffset;
            if (y + font.lineHeight < panelTop || y > panelBottom) continue;
            graphics.drawString(font, line.text, panelLeft + PADDING, y, 0xFFA8B0BC);
        }
        graphics.disableScissor();

        if (maxScroll > 0) {
            int trackX = scrollbarX();
            int trackTop = panelTop + 4;
            int trackBottom = panelBottom - 4;
            int trackHeight = Math.max(16, trackBottom - trackTop);
            int thumbHeight = Math.max(18, (int) ((panelHeight / (float) contentHeight) * trackHeight));
            int thumbY = trackTop + (int) ((scrollOffset / (float) maxScroll) * (trackHeight - thumbHeight));
            graphics.fill(trackX, trackTop, trackX + 4, trackBottom, 0x30FFFFFF);
            graphics.fill(trackX, thumbY, trackX + 4, thumbY + thumbHeight, 0xAAFFFFFF);
        }

        super.render(graphics, mouseX, mouseY, partialTick);

        Button activeBtn = tabButtons.get(activeTab);
        if (activeBtn != null) {
            graphics.fill(activeBtn.getX(), activeBtn.getY() + activeBtn.getHeight() - 2,
                    activeBtn.getX() + activeBtn.getWidth(), activeBtn.getY() + activeBtn.getHeight(), 0xFF66B2FF);
        }
    }

    private boolean isInsidePanel(double mouseX, double mouseY) {
        return mouseX >= panelLeft + 1 && mouseX < panelRight - 1
                && mouseY >= panelTop + 1 && mouseY < panelBottom - 1;
    }

    private int scrollbarX() {
        return panelRight - 7;
    }

    private boolean isOverScrollbar(double mouseX, double mouseY) {
        int x = scrollbarX();
        return mouseX >= x - 2 && mouseX <= x + 6 && mouseY >= panelTop && mouseY <= panelBottom;
    }

    private void updateScrollFromMouse(double mouseY) {
        int trackTop = panelTop + 4;
        int trackHeight = Math.max(16, panelBottom - 4 - trackTop);
        double ratio = Mth.clamp((mouseY - trackTop) / trackHeight, 0.0, 1.0);
        scrollOffset = Mth.clamp((int) Math.round(ratio * maxScroll), 0, maxScroll);
    }

    private static void drawBorder(GuiGraphics graphics, int left, int top, int right, int bottom, int color) {
        graphics.fill(left, top, right, top + 1, color);
        graphics.fill(left, bottom - 1, right, bottom, color);
        graphics.fill(left, top + 1, left + 1, bottom - 1, color);
        graphics.fill(right - 1, top + 1, right, bottom - 1, color);
    }

    private static Component label(String key) {
        return Component.translatable("activeragdoll.options." + key);
    }
}
