package dev.vrcavatars;

import com.mojang.logging.LogUtils;
import dev.vrcavatars.client.VrcClient;
import net.minecraftforge.api.distmarker.Dist;
import dev.vrcavatars.mirror.Mirrors;
import dev.vrcavatars.net.Network;
import dev.vrcavatars.net.ServerAvatars;
import dev.vrcavatars.net.ServerConfig;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.config.ModConfig;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod(VrcAvatars.ID)
public class VrcAvatars {
    public static final String ID = "vrcavatars";
    public static final Logger LOG = LogUtils.getLogger();

    public VrcAvatars() {
        Mirrors.register(FMLJavaModLoadingContext.get().getModEventBus());
        Network.register();
        ModLoadingContext.get().registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        MinecraftForge.EVENT_BUS.register(ServerAvatars.class);
        MinecraftForge.EVENT_BUS.register(dev.vrcavatars.net.ServerVoice.class);
        MinecraftForge.EVENT_BUS.register(dev.vrcavatars.net.ServerVr.class);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> VrcClient::init);
    }
}
