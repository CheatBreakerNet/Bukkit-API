package net.cheatbreaker.cwaypointsync;

import com.cheatbreaker.api.CheatBreakerAPI;
import com.cheatbreaker.api.net.event.CBPacketReceivedEvent;
import com.cheatbreaker.nethandler.obj.ServerRule;
import com.cheatbreaker.nethandler.server.CBPacketServerRule;
import com.cheatbreaker.nethandler.shared.CBPacketAddWaypoint;
import com.cheatbreaker.nethandler.shared.CBPacketRemoveWaypoint;
import org.bukkit.Location;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class WaypointSync extends JavaPlugin implements Listener {
    private static final String FORCED_WAYPOINT_NAME = "Server Waypoint";
    private final Map<UUID, Map<String, Map<String, CBPacketAddWaypoint>>> snapshots = new HashMap<>();
    private CheatBreakerAPI api;

    @Override
    public void onEnable() {
        api = CheatBreakerAPI.getInstance();
        getServer().getPluginManager().registerEvents(this, this);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!(sender instanceof Player) || args.length != 1) return false;
        Player player = (Player) sender;
        if (!api.isRunningCheatBreaker(player)) {
            player.sendMessage("Wait for CheatBreaker to register before running this test.");
            return true;
        }

        String world = api.getWorldIdentifier(player.getWorld());
        Map<String, CBPacketAddWaypoint> points = snapshots
                .computeIfAbsent(player.getUniqueId(), id -> new HashMap<>())
                .computeIfAbsent(world, id -> new LinkedHashMap<>());
        switch (args[0]) {
            case "on":
                api.sendPacket(player, new CBPacketServerRule(ServerRule.SERVER_HANDLES_WAYPOINTS, true));
                Location pos = player.getLocation();
                CBPacketAddWaypoint locked = new CBPacketAddWaypoint(FORCED_WAYPOINT_NAME, world, 0xFFFF8800,
                        pos.getBlockX() + 12, pos.getBlockY(), pos.getBlockZ(), true, true);
                points.put(FORCED_WAYPOINT_NAME, locked);
                api.sendPacket(player, locked);
                player.sendMessage("Server handling ON. Forced marker 12 blocks east in " + world);
                break;
            case "off":
                api.sendPacket(player, new CBPacketServerRule(ServerRule.SERVER_HANDLES_WAYPOINTS, false));
                player.sendMessage("Server handling OFF. Still watching for unexpected packets.");
                break;
            case "list":
                player.sendMessage("Server snapshot for " + world + " (" + points.size() + ")");
                points.values().forEach(point -> player.sendMessage(describe(point)));
                break;
            case "replay":
                points.values().forEach(point -> api.sendPacket(player, point));
                player.sendMessage("Sent " + points.size() + " waypoints for " + world);
                break;
            case "clear":
                points.keySet().forEach(name -> api.sendPacket(player, new CBPacketRemoveWaypoint(name, world)));
                points.clear();
                player.sendMessage("Removed test waypoints for " + world);
                break;
            default:
                return false;
        }
        return true;
    }

    @EventHandler(ignoreCancelled = true)
    public void receive(CBPacketReceivedEvent event) {
        Player player = event.getPlayer();
        Map<String, Map<String, CBPacketAddWaypoint>> worlds = snapshots.get(player.getUniqueId());
        if (worlds == null) return;

        CBPacketAddWaypoint add = null;
        String name;
        String world;
        if (event.getPacket() instanceof CBPacketAddWaypoint) {
            add = (CBPacketAddWaypoint) event.getPacket();
            name = add.getName();
            world = add.getWorld();
        } else if (event.getPacket() instanceof CBPacketRemoveWaypoint) {
            CBPacketRemoveWaypoint remove = (CBPacketRemoveWaypoint) event.getPacket();
            name = remove.getName();
            world = remove.getWorld();
        } else {
            return;
        }

        String current = api.getWorldIdentifier(player.getWorld());
        String message = (add == null ? "REMOVE " + name : "ADD " + describe(add)) + " world=" + world;
        if (!current.equals(world)) {
            message += " IGNORED expected=" + current;
        } else if (FORCED_WAYPOINT_NAME.equals(name) || (add != null && add.isForced())) {
            message += " IGNORED forced waypoint";
        } else {
            Map<String, CBPacketAddWaypoint> points = worlds.computeIfAbsent(world, id -> new LinkedHashMap<>());
            if (add == null) {
                if (points.remove(name) == null) message += " (unknown name)";
            } else {
                points.put(name, add);
            }
        }
        player.sendMessage(message);
        getLogger().info(player.getName() + " " + message);
    }

    private static String describe(CBPacketAddWaypoint point) {
        return point.getName() + " (" + point.getX() + ", " + point.getY() + ", " + point.getZ()
                + ") color=" + Integer.toHexString(point.getColor()) + " visible=" + point.isVisible()
                + " forced=" + point.isForced();
    }
}
