package dev.ragdoll.forge.client;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ragdoll.forge.BloodOptions;
import dev.ragdoll.forge.RagdollForge;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import org.lwjgl.glfw.GLFW;

import java.util.List;

/** Optional entry points. The standard mod-list config factory remains available. */
public final class RagdollMenu {
    static final KeyMapping OPEN = new KeyMapping("key.activeragdoll.settings", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_UNKNOWN, "key.categories.misc");
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("activeragdoll", "textures/gui/ragdoll.png");
    private static final Component TITLE = Component.translatable("activeragdoll.options.title");

    private RagdollMenu() {}

    @EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT)
    public static final class Keys {
        @SubscribeEvent
        public static void register(RegisterKeyMappingsEvent event) {
            event.register(OPEN);
        }
    }

    @EventBusSubscriber(modid = RagdollForge.MOD_ID, value = Dist.CLIENT)
    public static final class Events {
        @SubscribeEvent
        public static void tick(ClientTickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            while (OPEN.consumeClick()) {
                if (mc.level != null && mc.screen == null) mc.setScreen(new RagdollOptionsScreen(null));
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void init(ScreenEvent.Init.Post event) {
            Screen screen = event.getScreen();
            boolean pause = screen instanceof PauseScreen;
            if (!pause && !(screen instanceof OptionsScreen)) return;
            if (pause && BloodOptions.CLIENT.isLoaded() && !BloodOptions.PAUSE_SHORTCUT.get()) return;

            var shortcut = new Shortcut(screen);
            shortcut.place();
            event.addListener(shortcut);
        }

        // OptionsScreen may rearrange its own layout on resize without firing Init again.
        @SubscribeEvent
        public static void resize(ScreenEvent.Render.Pre event) {
            Screen screen = event.getScreen();
            if (!(screen instanceof OptionsScreen || screen instanceof PauseScreen)) return;
            for (var child : screen.children()) {
                if (child instanceof Shortcut button
                        && (screen.width != button.lastWidth || screen.height != button.lastHeight)) button.place();
            }
        }
    }

    private static final class Shortcut extends Button {
        private final Screen parent;
        private int lastWidth, lastHeight;

        Shortcut(Screen parent) {
            super(Button.builder(TITLE, b -> Minecraft.getInstance().setScreen(new RagdollOptionsScreen(parent)))
                    .bounds(0, 0, 20, 20));
            this.parent = parent;
        }

        void place() {
            visible = false;
            lastWidth = parent.width;
            lastHeight = parent.height;
            boolean pause = parent instanceof PauseScreen;
            List<AbstractWidget> controls = parent.children().stream()
                    .filter(AbstractWidget.class::isInstance).map(AbstractWidget.class::cast)
                    .filter(widget -> widget.visible).toList();
            Component target = pause ? Component.translatable("menu.options") : CommonComponents.GUI_DONE;
            for (AbstractWidget anchor : controls) {
                if (!anchor.getMessage().getString().equals(target.getString())) continue;
                int y = anchor.getY() + (anchor.getHeight() - 20) / 2;
                int textWidth = Minecraft.getInstance().font.width(TITLE) + 18;
                // Try both sides. Never shift vanilla controls or cover another mod's button.
                for (int w : pause ? new int[]{20} : new int[]{textWidth, 20}) {
                    int left = anchor.getX() - w - 4;
                    int right = anchor.getX() + anchor.getWidth() + 4;
                    for (int x : new int[]{left, right}) {
                        if (x < 2 || x + w > lastWidth - 2 || y < 0 || y + 20 > lastHeight) continue;
                        if (controls.stream().anyMatch(a -> a.getX() < x + w + 1 && a.getX() + a.getWidth() > x - 1
                                && a.getY() < y + 21 && a.getY() + a.getHeight() > y - 1)) continue;
                        setX(x);
                        setY(y);
                        setWidth(w);
                        setTooltip(w == 20 ? Tooltip.create(TITLE) : null);
                        visible = true;
                        return;
                    }
                }
                return;
            }
        }

        @Override
        public void renderString(GuiGraphics graphics, net.minecraft.client.gui.Font font, int color) {
            if (getWidth() != 20) {
                super.renderString(graphics, font, color);
                return;
            }
            RenderSystem.enableBlend();
            graphics.blit(ICON, getX() + 2, getY() + 2, 16, 16, 0, 0, 16, 16, 16, 16);
            RenderSystem.disableBlend();
        }
    }
}
