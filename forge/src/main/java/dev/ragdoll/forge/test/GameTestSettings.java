package dev.ragdoll.forge.test;

import com.electronwill.nightconfig.core.CommentedConfig;
import dev.ragdoll.forge.RagdollForge;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.config.ConfigTracker;
import net.minecraftforge.fml.config.ModConfig;

/** Isolate temporary option changes from NightConfig's asynchronous file reloads. */
@Mod.EventBusSubscriber(modid = RagdollForge.MOD_ID)
public final class GameTestSettings {
    private GameTestSettings() {}

    @SubscribeEvent
    public static void isolate(ServerStartedEvent event) {
        if (!(event.getServer() instanceof GameTestServer)) return;
        int count = 0;
        for (ModConfig.Type type : new ModConfig.Type[]{ModConfig.Type.COMMON, ModConfig.Type.SERVER}) {
            for (ModConfig config : ConfigTracker.INSTANCE.configSets().get(type)) {
                if (!RagdollForge.MOD_ID.equals(config.getModId()) || config.getConfigData() == null) continue;
                if (!(config.getSpec() instanceof ForgeConfigSpec spec)) continue;
                spec.acceptConfig(CommentedConfig.copy(config.getConfigData()));
                ++count;
            }
        }
        RagdollForge.LOG.info("[test] Using {} in-memory option sets for GameTests", count);
    }
}
