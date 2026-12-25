package net.cheatbreaker.cperframepackets;

import com.cheatbreaker.api.CheatBreakerAPI;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class cPerFramePackets extends JavaPlugin implements Listener {

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        boolean enabled = getConfig().getBoolean("perFramePacketsEnabled");
        CheatBreakerAPI.getInstance().setPerFramePackets(event.getPlayer(), enabled);
    }
}
