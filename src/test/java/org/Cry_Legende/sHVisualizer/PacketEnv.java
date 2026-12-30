package org.Cry_Legende.sHVisualizer;

import com.github.retrooper.packetevents.PacketEvents;
import com.github.retrooper.packetevents.PacketEventsAPI;
import com.github.retrooper.packetevents.injector.ChannelInjector;
import com.github.retrooper.packetevents.manager.player.PlayerManager;
import com.github.retrooper.packetevents.manager.protocol.ProtocolManager;
import com.github.retrooper.packetevents.manager.server.ServerManager;
import com.github.retrooper.packetevents.manager.server.ServerVersion;
import com.github.retrooper.packetevents.netty.NettyManager;
import com.github.retrooper.packetevents.protocol.player.ClientVersion;
import com.github.retrooper.packetevents.wrapper.PacketWrapper;
import io.github.retrooper.packetevents.impl.netty.NettyManagerImpl;

import java.lang.reflect.Proxy;

/** Environnement de paquets sans serveur : les paquets s'écrivent dans un tampon netty, version du serveur 26.3. */
final class PacketEnv {


    private static final NettyManager NETTY = new NettyManagerImpl();
    private static boolean installed;

    private PacketEnv() {
    }

    @SuppressWarnings("unchecked")
    private static <T> T proxy(Class<T> type, ServerVersion version) {
        return (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getName().equals("getVersion")) {
                return version;
            }
            return null;
        });
    }

    static synchronized void install() {
        if (installed) {
            return;
        }
        ServerManager server = proxy(ServerManager.class, ServerVersion.V_26_3);
        PacketEvents.setAPI(new PacketEventsAPI<Object>() {
            @Override
            public boolean isLoaded() {
                return true;
            }

            @Override
            public void init() {
            }

            @Override
            public boolean isInitialized() {
                return true;
            }

            @Override
            public boolean isTerminated() {
                return false;
            }

            @Override
            public Object getPlugin() {
                return null;
            }

            @Override
            public ServerManager getServerManager() {
                return server;
            }

            @Override
            public ProtocolManager getProtocolManager() {
                return null;
            }

            @Override
            public PlayerManager getPlayerManager() {
                return null;
            }

            @Override
            public NettyManager getNettyManager() {
                return NETTY;
            }

            @Override
            public ChannelInjector getInjector() {
                return null;
            }
        });
        installed = true;
    }

}
