package net.cheatbreaker.cteamview;

import com.cheatbreaker.api.CheatBreakerAPI;
import com.cheatbreaker.nethandler.server.CBPacketTeammates;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.entity.Player;

public final class cTeamView extends JavaPlugin implements Listener {

    @Override
    public void onEnable() {
        this.saveDefaultConfig();
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskTimer(this, this::refreshTeamViews, 0L, 20L);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        UUID joiningPlayer = event.getPlayer().getUniqueId();
        List<String> memberUUIDs = getConfig().getStringList("team.members");

        if (!memberUUIDs.contains(joiningPlayer.toString())) {
            return;
        }

        for (String memberUUID : memberUUIDs) {
            Player viewer = Bukkit.getPlayer(UUID.fromString(memberUUID));
            if (viewer != null) {
                sendTeamView(viewer, null);
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        UUID leavingPlayer = event.getPlayer().getUniqueId();
        List<String> memberUUIDs = getConfig().getStringList("team.members");

        for (String memberUUID : memberUUIDs) {
            Player viewer = Bukkit.getPlayer(UUID.fromString(memberUUID));
            if (viewer != null && !viewer.getUniqueId().equals(leavingPlayer)) {
                sendTeamView(viewer, leavingPlayer);
            }
        }
    }

    private void sendTeamView(Player viewer, UUID excludedPlayer) {
        FileConfiguration config = getConfig();
        List<String> memberUUIDs = config.getStringList("team.members");

        List<Player> onlineMembers = memberUUIDs.stream()
                .map(UUID::fromString)
                .map(Bukkit::getPlayer)
                .filter(player -> player != null && !player.getUniqueId().equals(excludedPlayer))
                .collect(Collectors.toList());

        Map<UUID, Map<String, Double>> teamMembers = buildTeamMembers(onlineMembers);
        if (config.getBoolean("team.debug", false)) {
            for (Map.Entry<UUID, Map<String, Double>> entry : teamMembers.entrySet()) {
                Player teammate = Bukkit.getPlayer(entry.getKey());
                getLogger().info("Sending team position to " + viewer.getName() + " in "
                        + viewer.getWorld().getName() + " for " + teammate.getName() + " ("
                        + entry.getKey() + ") in " + teammate.getWorld().getName() + ": " + entry.getValue());
            }
        }

        CheatBreakerAPI.getInstance().sendTeammates(
                viewer,
                new CBPacketTeammates(viewer.getUniqueId(), System.currentTimeMillis(), teamMembers)
        );
    }

    private void refreshTeamViews() {
        List<String> memberUUIDs = getConfig().getStringList("team.members");

        for (String memberUUID : memberUUIDs) {
            Player viewer = Bukkit.getPlayer(UUID.fromString(memberUUID));
            if (viewer != null) {
                sendTeamView(viewer, null);
            }
        }
    }

    private Map<UUID, Map<String, Double>> buildTeamMembers(List<Player> players) {
        Map<UUID, Map<String, Double>> teamMap = new HashMap<>();

        for (Player player : players) {
            Map<String, Double> playerInfo = new HashMap<>();
            playerInfo.put("x", player.getLocation().getX());
            playerInfo.put("y", player.getLocation().getY() + 0.5D);
            playerInfo.put("z", player.getLocation().getZ());

            teamMap.put(player.getUniqueId(), playerInfo);
        }

        return teamMap;
    }
}
