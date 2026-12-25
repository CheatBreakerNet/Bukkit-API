package net.cheatbreaker.cpackettiming;

import com.cheatbreaker.api.CheatBreakerAPI;
import com.cheatbreaker.api.object.PacketTiming;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.plugin.java.JavaPlugin;

public final class cPacketTiming extends JavaPlugin implements Listener {

    @Override
    public void onEnable() {
        saveDefaultConfig();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        PacketTiming timing = PacketTiming.valueOf(getConfig().getString("packetTiming"));
        CheatBreakerAPI.getInstance().setPacketTiming(event.getPlayer(), timing);
    }
}
