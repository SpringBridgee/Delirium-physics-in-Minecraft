package dev.ragdoll.forge.client;

import dev.ragdoll.forge.CorpseEquipmentOptions;
import dev.ragdoll.forge.CorpseEquipmentOptions.PhysicalDrops;
import dev.ragdoll.forge.CorpseEquipmentOptions.Pickup;
import dev.ragdoll.forge.CorpseEquipmentOptions.ExpiredEquipment;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;

final class DroppedItemOptionsScreen extends Screen {
    private final Screen parent;
    private PhysicalDrops drops;
    private Pickup pickup;
    private ExpiredEquipment expiry;

    DroppedItemOptionsScreen(Screen parent) {
        super(label("dropped_items"));
        this.parent = parent;
    }

    @Override
    protected void init() {
        boolean local = minecraft.getConnection() == null || minecraft.getSingleplayerServer() != null;
        boolean editable = CorpseEquipmentOptions.SERVER.isLoaded() && local;
        if (drops == null) drops = CorpseEquipmentOptions.physicalDrops();
        if (pickup == null) pickup = CorpseEquipmentOptions.rightClickPickup() ? Pickup.RIGHT_CLICK : Pickup.AUTOMATIC;
        if (expiry == null) expiry = CorpseEquipmentOptions.SERVER.isLoaded()
                ? CorpseEquipmentOptions.EXPIRED_EQUIPMENT.get() : ExpiredEquipment.CLEAR;
        int x = width / 2 - 122;
        int y = height / 2 - 35;
        var scope = CycleButton.<PhysicalDrops>builder(value -> label(value == PhysicalDrops.ALL ? "drops_all" : "drops_ragdoll"))
                .withValues(PhysicalDrops.values()).withInitialValue(drops)
                .create(x, y, 244, 20, label("drops_scope"), (button, value) -> drops = value);
        var collect = CycleButton.<Pickup>builder(value -> label(value == Pickup.RIGHT_CLICK ? "pickup_right_click" : "pickup_auto"))
                .withValues(Pickup.values()).withInitialValue(pickup)
                .create(x, y + 24, 244, 20, label("pickup_mode"), (button, value) -> pickup = value);
        var cleanup = CycleButton.<ExpiredEquipment>builder(value -> label(value == ExpiredEquipment.CLEAR ? "expiry_clear" : "expiry_drop"))
                .withValues(ExpiredEquipment.values()).withInitialValue(expiry)
                .create(x, y + 48, 244, 20, label("expiry_mode"), (button, value) -> expiry = value);
        cleanup.active = editable;
        cleanup.setTooltip(Tooltip.create(label(editable ? "expiry_hint" : local ? "open_world" : "server_controlled")));
        addRenderableWidget(cleanup);
        scope.active = editable;
        collect.active = editable;
        scope.setTooltip(Tooltip.create(label(editable ? "drops_scope_hint" : local ? "open_world" : "server_controlled")));
        collect.setTooltip(Tooltip.create(label(editable ? "pickup_hint" : local ? "open_world" : "server_controlled")));
        addRenderableWidget(scope);
        addRenderableWidget(collect);
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, button -> {
            if (editable) {
                CorpseEquipmentOptions.PHYSICAL_DROPS.set(drops);
                CorpseEquipmentOptions.PICKUP.set(pickup);
                CorpseEquipmentOptions.EXPIRED_EQUIPMENT.set(expiry);
                CorpseEquipmentOptions.SERVER.save();
            }
            onClose();
        }).bounds(width / 2 - 75, y + 78, 150, 20).build());
    }

    private static Component label(String key) { return Component.translatable("activeragdoll.options." + key); }

    @Override
    public void onClose() { minecraft.setScreen(parent); }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderBackground(graphics);
        graphics.drawCenteredString(font, title, width / 2, height / 2 - 61, 0xffffff);
        super.render(graphics, mouseX, mouseY, partialTick);
    }
}
