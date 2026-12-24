package com.cheatbreaker.api;

import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.net.URLConnection;

@RequiredArgsConstructor
class UpdateChecker implements Runnable, Listener {

    private static final String LATEST_RELEASE_URL = "https://github.com/CheatBreakerNet/Bukkit-API/releases/latest";

    private final CheatBreakerAPI plugin;

    private String updateMessage;

    @Override
    public void run() {
        try {
            URLConnection connection = new URL(LATEST_RELEASE_URL).openConnection();
            connection.setConnectTimeout(10000);
            connection.setReadTimeout(10000);

            String releaseUrl;
            try (InputStream ignored = connection.getInputStream()) {
                releaseUrl = connection.getURL().toString();
            }

            String tag = releaseUrl.substring(releaseUrl.lastIndexOf('/') + 1);
            String[] latest = tag.split("\\.");
            String[] current = plugin.getDescription().getVersion().split("\\.");

            int difference = 0;
            for (int i = 0; difference == 0 && i < Math.min(latest.length, current.length); i++) {
                difference = Integer.compare(Integer.parseInt(latest[i]), Integer.parseInt(current[i]));
            }

            if (difference <= 0) {
                return;
            }

            String message = ChatColor.YELLOW + "CheatBreakerAPI " + tag + " is available: " + ChatColor.WHITE + releaseUrl;

            Bukkit.getScheduler().runTask(plugin, () -> {
                updateMessage = message;
                Bukkit.getConsoleSender().sendMessage(message);
                Bukkit.getOnlinePlayers().stream()
                        .filter(player -> player.hasPermission(plugin.getConfig().getString("permissions.update")))
                        .forEach(player -> player.sendMessage(message));
            });
        } catch (NumberFormatException e) {
            plugin.getLogger().warning("Could not check for updates: the installed version or the latest release is not a version number");
        } catch (IOException e) {
            plugin.getLogger().warning("Could not check for updates: " + e.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (updateMessage != null && event.getPlayer().hasPermission(plugin.getConfig().getString("permissions.update"))) {
            event.getPlayer().sendMessage(updateMessage);
        }
    }
}
