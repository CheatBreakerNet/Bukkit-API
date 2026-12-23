package com.cheatbreaker.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import lombok.RequiredArgsConstructor;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.net.URL;
import java.net.URLConnection;
import java.nio.charset.StandardCharsets;

@RequiredArgsConstructor
class UpdateChecker implements Runnable, Listener {

    private static final String REPO_URL = "https://api.github.com/repos/CheatBreakerNet/Bukkit-API";

    private final CheatBreakerAPI plugin;

    private String updateMessage;

    @Override
    public void run() {
        try {
            JsonObject release = fetch("/releases/latest");
            String tag = release.get("tag_name").getAsString();
            String buildCommit = plugin.getDescription().getVersion();

            if (fetch("/compare/" + tag + "..." + buildCommit).get("behind_by").getAsInt() == 0) {
                return;
            }

            String message = ChatColor.YELLOW + "CheatBreakerAPI " + tag + " is available: " + ChatColor.WHITE + release.get("html_url").getAsString();

            Bukkit.getScheduler().runTask(plugin, () -> {
                updateMessage = message;
                Bukkit.getConsoleSender().sendMessage(message);
                Bukkit.getOnlinePlayers().stream()
                        .filter(player -> player.hasPermission(plugin.getConfig().getString("permissions.update")))
                        .forEach(player -> player.sendMessage(message));
            });
        } catch (FileNotFoundException e) {
            plugin.getLogger().warning("Could not check for updates: this build is not from an official CheatBreakerAPI commit");
        } catch (IOException | JsonParseException e) {
            plugin.getLogger().warning("Could not check for updates: " + e.getMessage());
        }
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        if (updateMessage != null && event.getPlayer().hasPermission(plugin.getConfig().getString("permissions.update"))) {
            event.getPlayer().sendMessage(updateMessage);
        }
    }

    private JsonObject fetch(String path) throws IOException {
        URLConnection connection = new URL(REPO_URL + path).openConnection();
        connection.setConnectTimeout(10000);
        connection.setReadTimeout(10000);

        try (Reader reader = new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8)) {
            return new JsonParser().parse(reader).getAsJsonObject();
        }
    }
}
