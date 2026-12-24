/*
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package com.cheatbreaker.api;

import com.cheatbreaker.api.event.PlayerRegisterCBEvent;
import com.cheatbreaker.api.event.PlayerUnregisterCBEvent;
import com.cheatbreaker.api.net.CBNetHandler;
import com.cheatbreaker.api.net.CBNetHandlerImpl;
import com.cheatbreaker.api.net.event.CBPacketReceivedEvent;
import com.cheatbreaker.api.net.event.CBPacketSentEvent;
import com.cheatbreaker.api.object.*;
import com.cheatbreaker.api.voice.VoiceChannel;
import com.cheatbreaker.nethandler.CBPacket;
import com.cheatbreaker.nethandler.obj.ServerRule;
import com.cheatbreaker.nethandler.server.*;
import com.cheatbreaker.nethandler.shared.CBPacketAddWaypoint;
import com.cheatbreaker.nethandler.shared.CBPacketRemoveWaypoint;
import com.cheatbreaker.api.commands.*;

import com.google.common.collect.ImmutableList;
import com.google.common.collect.ImmutableSet;

import lombok.Getter;
import lombok.Setter;

import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.Messenger;
import org.bukkit.util.Vector;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.stream.Collectors;


public final class CheatBreakerAPI extends JavaPlugin implements Listener {

    private static final String MESSAGE_CHANNEL = "cheatbreaker:pm";
    private static final String VERSION_CHANNEL = "cheatbreaker:ver";

    @Getter private static CheatBreakerAPI instance;
    private final Set<UUID> playersRunningCheatBreaker = new HashSet<>();

    private final Set<UUID> playersNotRegistered = new HashSet<>();

    @Setter private CBNetHandler netHandlerServer = new CBNetHandlerImpl();

    private boolean voiceEnabled;

    @Getter private List<VoiceChannel> voiceChannels = new ArrayList<>();

    @Getter private final Map<UUID, VoiceChannel> playerActiveChannels = new HashMap<>();

    private final Map<UUID, List<CBPacket>> packetQueue = new HashMap<>();

    private final Map<UUID, UUID> teammateLeaders = new HashMap<>();

    private final Map<UUID, List<UUID>> muteMap = new HashMap<>();

    private final Map<UUID, Function<World, String>> worldIdentifiers = new HashMap<>();


    @Override
    public void onEnable() {
        instance = this;

        saveDefaultConfig();
        Path configPath = getDataFolder().toPath().resolve("config.yml");
        try {
            String config = new String(Files.readAllBytes(configPath), StandardCharsets.UTF_8);
            if (!config.contains("update-checker:")) {
                String updateChecker = (config.endsWith("\n") ? "\n" : "\n\n")
                        + "# Toggle if the server should check for updates every 24 hours and message staff when there is one\n"
                        + "update-checker:\n"
                        + "  enabled: true\n";
                Files.write(configPath, updateChecker.getBytes(StandardCharsets.UTF_8), StandardOpenOption.APPEND);
            }
        } catch (IOException e) {
            getLogger().warning("Could not add the update-checker option to config.yml: " + e.getMessage());
        }

        Messenger messenger = getServer().getMessenger();

        this.getCommand("cb").setExecutor(new CBCheck());
        this.getCommand("cbm").setExecutor(new CBMessage());
        this.getCommand("cbt").setExecutor(new CBTitle());

        if (getConfig().getBoolean("update-checker.enabled")) {
            UpdateChecker updateChecker = new UpdateChecker(this);
            getServer().getPluginManager().registerEvents(updateChecker, this);
            getServer().getScheduler().runTaskTimerAsynchronously(this, updateChecker, 0L, TimeUnit.HOURS.toSeconds(24) * 20L);
        }

        messenger.registerOutgoingPluginChannel(this, MESSAGE_CHANNEL);
        messenger.registerOutgoingPluginChannel(this, VERSION_CHANNEL);
        messenger.registerIncomingPluginChannel(this, MESSAGE_CHANNEL, (channel, player, bytes) -> {
            CBPacket packet = CBPacket.handle(netHandlerServer, bytes, player);
            CBPacketReceivedEvent event;
            Bukkit.getPluginManager().callEvent(event = new CBPacketReceivedEvent(player, packet));
            if (!event.isCancelled()) {
                packet.process(netHandlerServer);
            }
        });

        getServer().getPluginManager().registerEvents(
                new Listener() {

                    @EventHandler
                    public void onRegister(PlayerRegisterChannelEvent event) {
                        if (event.getChannel().equals(VERSION_CHANNEL)) {
                            event.getPlayer().sendPluginMessage(instance, VERSION_CHANNEL, getDescription().getVersion().getBytes(StandardCharsets.UTF_8));
                        }

                        if (!event.getChannel().equals(MESSAGE_CHANNEL)) {
                            return;
                        }

                        registerPlayer(event.getPlayer());

                        if (CheatBreakerAPI.this.getConfig().getBoolean("auth-message.enabled")) {
                            event.getPlayer().sendMessage(ChatColor.translateAlternateColorCodes('&', CheatBreakerAPI.this.getConfig().getString("auth-message.message")));
                        }
                    }

                    @EventHandler
                    public void onUnregister(PlayerUnregisterChannelEvent event) {
                        if (event.getChannel().equals(MESSAGE_CHANNEL)) {
                            playersRunningCheatBreaker.remove(event.getPlayer().getUniqueId());
                            teammateLeaders.remove(event.getPlayer().getUniqueId());
                            playerActiveChannels.remove(event.getPlayer().getUniqueId());
                            muteMap.remove(event.getPlayer().getUniqueId());

                            getServer().getPluginManager().callEvent(new PlayerUnregisterCBEvent(event.getPlayer()));
                        }
                    }

                    @EventHandler
                    public void onUnregister(PlayerQuitEvent event) {
                        getPlayerChannels(event.getPlayer()).forEach(channel -> channel.removePlayer(event.getPlayer()));

                        playersRunningCheatBreaker.remove(event.getPlayer().getUniqueId());
                        teammateLeaders.remove(event.getPlayer().getUniqueId());
                        playersNotRegistered.remove(event.getPlayer().getUniqueId());
                        playerActiveChannels.remove(event.getPlayer().getUniqueId());
                        muteMap.remove(event.getPlayer().getUniqueId());
                        packetQueue.remove(event.getPlayer().getUniqueId());
                    }

                    @EventHandler(priority = EventPriority.LOWEST)
                    public void onJoin(PlayerJoinEvent event) {
                        Bukkit.getScheduler().runTaskLater(instance, () -> {
                            if (Bukkit.getPlayer(event.getPlayer().getUniqueId()) != event.getPlayer()) {
                                return;
                            }

                            if (!isRunningCheatBreaker(event.getPlayer())) {
                                playersNotRegistered.add(event.getPlayer().getUniqueId());
                                teammateLeaders.remove(event.getPlayer().getUniqueId());
                                packetQueue.remove(event.getPlayer().getUniqueId());
                                if (CheatBreakerAPI.this.getConfig().getBoolean("kick.enabled")) {
                                    event.getPlayer().kickPlayer(ChatColor.translateAlternateColorCodes('&', CheatBreakerAPI.this.getConfig().getString("kick.message")));
                                }
                            }
                        }, 10 * 20L);
                    }

                    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
                    public void onWorldChange(PlayerChangedWorldEvent event) {
                        updateWorld(event.getPlayer());
                    }

                }
        , this);

        Bukkit.getScheduler().runTask(this, () -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                if (isRunningCheatBreaker(player)) {
                    continue;
                }

                if (player.getListeningPluginChannels().contains(MESSAGE_CHANNEL)) {
                    registerPlayer(player);
                } else {
                    playersNotRegistered.add(player.getUniqueId());
                    teammateLeaders.remove(player.getUniqueId());
                    packetQueue.remove(player.getUniqueId());
                }
            }
        });
    }

    private void registerPlayer(Player player) {
        playersNotRegistered.remove(player.getUniqueId());
        playersRunningCheatBreaker.add(player.getUniqueId());

        muteMap.put(player.getUniqueId(), new ArrayList<>());

        if (voiceEnabled) {
            sendPacket(player, new CBPacketServerRule(ServerRule.VOICE_ENABLED, true));
        }

        if (packetQueue.containsKey(player.getUniqueId())) {
            packetQueue.get(player.getUniqueId()).forEach(p -> {
                sendOrQueuePacket(player, p);
            });

            packetQueue.remove(player.getUniqueId());
        }

        getServer().getPluginManager().callEvent(new PlayerRegisterCBEvent(player));
        updateWorld(player);
    }

    private void updateWorld(Player player) {
        String worldIdentifier = getWorldIdentifier(player.getWorld());

        sendPacket(player, new CBPacketUpdateWorld(worldIdentifier));
    }

    public String getWorldIdentifier(World world) {
        String worldIdentifier = world.getUID().toString();

        if (worldIdentifiers.containsKey(world.getUID())) {
            worldIdentifier = worldIdentifiers.get(world.getUID()).apply(world);
        }

        return worldIdentifier;
    }

    public void registerWorldIdentifier(World world, Function<World, String> identifier) {
        worldIdentifiers.put(world.getUID(), identifier);
    }

    public boolean isRunningCheatBreaker(Player player) {
        return isRunningCheatBreaker(player.getUniqueId());
    }

    public boolean isRunningCheatBreaker(UUID playerUuid) {
        return playersRunningCheatBreaker.contains(playerUuid);
    }

    public Set<Player> getPlayersRunningCheatBreaker() {
        return ImmutableSet.copyOf(playersRunningCheatBreaker.stream().map(Bukkit::getPlayer).collect(Collectors.toSet()));
    }

    public void sendNotification(Player player, CBNotification notification) {
        sendPacket(player, new CBPacketNotification(
                notification.getMessage(),
                notification.getDurationMs(),
                notification.getLevel().name()
        ));
    }

    public void sendNotificationOrFallback(Player player, CBNotification notification, Runnable fallback) {
        if (isRunningCheatBreaker(player)) {
            sendNotification(player, notification);
        } else {
            fallback.run();
        }
    }

    public void setStaffModuleState(Player player, StaffModule module, boolean state) {
        sendPacket(player, new CBPacketStaffModState(module.name(), state));
    }

    public void setMinimapStatus(Player player, MinimapStatus status) {
        sendPacket(player, new CBPacketServerRule(ServerRule.MINIMAP_STATUS, status.name()));
    }

    public void setCompetitiveGame(Player player, boolean isCompetitive) {
        sendPacket(player, new CBPacketServerRule(ServerRule.COMPETITIVE_GAMEMODE, isCompetitive));
    }

    public void setLegacyCombat(Player player, boolean isLegacy) {
        sendPacket(player, new CBPacketServerRule(ServerRule.LEGACY_COMBAT, isLegacy));
    }

    public void setFastMath(Player player, boolean state) {
        sendPacket(player, new CBPacketServerRule(ServerRule.FORCE_DISABLE_FAST_MATH, state));
    }

    public void setSwingInhibitor(Player player, int frequencyMs, double decayRate, int cpsCap) {
        setSwingInhibitor(player, 0, frequencyMs, decayRate, cpsCap);
    }

    public void setSwingInhibitor(Player player, int type, int frequencyMs, double decayRate, int cpsCap) {
        sendPacket(player, new CBPacketSwingInhibitorUpdate(type, frequencyMs, decayRate, cpsCap));
    }

    public void giveAllStaffModules(Player player) {
        for (StaffModule module : StaffModule.values()) {
            CheatBreakerAPI.getInstance().setStaffModuleState(player, module, true);
        }

        sendNotification(player, new CBNotification("Staff modules enabled", 3, TimeUnit.SECONDS));
    }

    public void disableAllStaffModules(Player player) {
        for (StaffModule module : StaffModule.values()) {
            CheatBreakerAPI.getInstance().setStaffModuleState(player, module, false);
        }

        sendNotification(player, new CBNotification("Staff modules disabled", 3, TimeUnit.SECONDS));
    }

    public void sendTeammates(Player player, CBPacketTeammates packet) {
        validatePlayers(player, packet);
        sendPacket(player, packet);
    }

    public void validatePlayers(Player sendingTo, CBPacketTeammates packet) {
        packet.getPlayers().entrySet().removeIf(entry -> Bukkit.getPlayer(entry.getKey()) != null && !Bukkit.getPlayer(entry.getKey()).getWorld().equals(sendingTo.getWorld()));
    }

    public void addHologram(Player player, UUID id, Vector position, List<String> lines) {
        sendPacket(player, new CBPacketAddHologram(id, position.getX(), position.getY(), position.getZ(), lines));
    }

    public void updateHologram(Player player, UUID id, String[] lines) {
        sendPacket(player, new CBPacketUpdateHologram(id, Arrays.asList(lines)));
    }

    public void removeHologram(Player player, UUID id) {
        sendPacket(player, new CBPacketRemoveHologram(id));
    }

    public void overrideNametag(Player target, List<String> nametag, Player viewer) {
        sendPacket(viewer, new CBPacketOverrideNametags(target.getUniqueId(), nametag));
    }

    public void resetNametag(Player target, Player viewer) {
        sendPacket(viewer, new CBPacketOverrideNametags(target.getUniqueId(), null));
    }

    public void hideNametag(Player target, Player viewer) {
        sendPacket(viewer, new CBPacketOverrideNametags(target.getUniqueId(), ImmutableList.of()));
    }

    public void sendTitle(Player player, TitleType type, String message, Duration displayTime) {
        sendTitle(player, type, message, Duration.ofMillis(500), displayTime, Duration.ofMillis(500));
    }

    public void sendTitle(Player player, TitleType type, String message, Duration displayTime, float scale) {
        sendTitle(player, type, message, Duration.ofMillis(500), displayTime, Duration.ofMillis(500), scale);
    }

    public void sendTitle(Player player, TitleType type, String message, Duration fadeInTime, Duration displayTime, Duration fadeOutTime) {
        sendTitle(player, type, message, fadeInTime, displayTime, fadeOutTime, 1F);
    }

    public void sendTitle(Player player, TitleType type, String message, Duration fadeInTime, Duration displayTime, Duration fadeOutTime, float scale) {
        sendPacket(player, new CBPacketTitle(type.name().toLowerCase(), message, scale, displayTime.toMillis(), fadeInTime.toMillis(), fadeOutTime.toMillis()));
    }

    public void sendWaypoint(Player player, CBWaypoint waypoint) {
        sendPacket(player, new CBPacketAddWaypoint(
                waypoint.getName(),
                waypoint.getWorld(),
                waypoint.getColor(),
                waypoint.getX(),
                waypoint.getY(),
                waypoint.getZ(),
                waypoint.isForced(),
                waypoint.isVisible()
        ));
    }

    public void removeWaypoint(Player player, CBWaypoint waypoint) {
        sendPacket(player, new CBPacketRemoveWaypoint(
                waypoint.getName(),
                waypoint.getWorld()
        ));
    }

    public void sendCooldown(Player player, CBCooldown cooldown) {
        sendPacket(player, new CBPacketCooldown(cooldown.getMessage(), cooldown.getDurationMs(), cooldown.getIcon().getId()));
    }

    public void clearCooldown(Player player, CBCooldown cooldown) {
        sendPacket(player, new CBPacketCooldown(cooldown.getMessage(), 0L, cooldown.getIcon().getId()));
    }

    public void sendWorldBorder(Player player, CBWorldBorder border) {
        sendPacket(player, new CBPacketWorldBorder(
                border.getId(),
                border.getWorld(),
                border.isCancelsExit(),
                border.isCanShrinkExpand(),
                border.getColor(),
                border.getMin_x(),
                border.getMin_z(),
                border.getMax_x(),
                border.getMax_z()
        ));
    }

    public void updateWorldBorder(Player player, CBPacketWorldBorderUpdate border) {
        sendPacket(player, new CBPacketWorldBorderUpdate(
                border.getId(),
                border.getMinX(),
                border.getMinZ(),
                border.getMaxX(),
                border.getMaxZ(),
                border.getDurationTicks()
        ));
    }

    public void removeWorldBorder(Player player, CBWorldBorder border) {
        sendPacket(player, new CBPacketWorldBorderRemove(border.getId()));
    }

    public void voiceEnabled(boolean enabled) {
        voiceEnabled = enabled;
    }

    public void createVoiceChannels(VoiceChannel... voiceChannels) {
        this.voiceChannels.addAll(Arrays.asList(voiceChannels));
        for (VoiceChannel channel : voiceChannels) {
            for (Player player : channel.getPlayersInChannel()) {
                sendVoiceChannel(player, channel);
            }
        }
    }

    public void deleteVoiceChannel(VoiceChannel channel) {
        this.voiceChannels.removeIf(c -> {
            boolean remove = c == channel;
            if (remove) {
                channel.validatePlayers();
                for (Player player : channel.getPlayersInChannel()) {
                    sendPacket(player, new CBPacketDeleteVoiceChannel(channel.getUuid()));
                    if (getPlayerActiveChannels().get(player.getUniqueId()) == channel) {
                        getPlayerActiveChannels().remove(player);
                    }
                }
            }
            return remove;
        });
    }

    public void deleteVoiceChannel(UUID channelUUID) {
        getChannel(channelUUID).ifPresent(c -> deleteVoiceChannel(c));
    }

    public List<VoiceChannel> getPlayerChannels(Player player) {
        return this.voiceChannels.stream().filter(channel -> channel.hasPlayer(player)).collect(Collectors.toList());
    }

    public void sendVoiceChannel(Player player, VoiceChannel channel) {
        channel.validatePlayers();
        sendPacket(player, new CBPacketVoiceChannel(channel.getUuid(), channel.getName(), channel.toPlayersMap(), channel.toListeningMap()));
    }

    public void setActiveChannel(Player player, UUID uuid) {
        getChannel(uuid).ifPresent(channel -> setActiveChannel(player, channel));
    }

    public Optional<VoiceChannel> getChannel(UUID uuid) {
        return voiceChannels.stream().filter(channel -> channel.getUuid().equals(uuid)).findFirst();
    }

    public void setActiveChannel(Player player, VoiceChannel channel) {
        channel.setActive(player);
    }

    public void toggleVoiceMute(Player player, UUID other) {
        if (!muteMap.get(player.getUniqueId()).removeIf(uuid -> uuid.equals(other))) {
            muteMap.get(player.getUniqueId()).add(other);
        }
    }

    public boolean playerHasPlayerMuted(Player player, Player other) {
        return muteMap.get(other.getUniqueId()).contains(player.getUniqueId());
    }

    /*
    *  This is a boolean to indicate whether or not a CB message was sent.
    *  An example use-case is when you want to send a CheatBreaker
    *  notification if a player is running CheatBreaker, and a chat
    *  message if not.
    */
    public boolean sendPacket(Player player, CBPacket packet) {
        if (!(packet instanceof CBPacketTeammates) || playersNotRegistered.contains(player.getUniqueId())) {
            return sendOrQueuePacket(player, packet);
        }

        CBPacketTeammates team = (CBPacketTeammates) packet;
        UUID id = player.getUniqueId();
        if (!team.getPlayers().containsKey(id)) {
            teammateLeaders.remove(id);
            return sendOrQueuePacket(player, packet);
        }

        boolean firstUpdate = !teammateLeaders.containsKey(id);
        teammateLeaders.put(id, team.getLeader());
        if (!firstUpdate) {
            return sendOrQueuePacket(player, packet);
        }

        for (UUID member : team.getPlayers().keySet()) {
            if (member.equals(id) || !teammateLeaders.containsKey(member)) {
                continue;
            }

            UUID leader = teammateLeaders.get(member);
            if (!Objects.equals(leader, team.getLeader()) && !(member.equals(leader) && id.equals(team.getLeader()))) {
                continue;
            }

            Player viewer = Bukkit.getPlayer(member);
            if (viewer == null || !viewer.getWorld().equals(player.getWorld())) {
                continue;
            }

            CBPacketTeammates update = new CBPacketTeammates(leader, team.getLastMs(), new HashMap<>(team.getPlayers()));
            validatePlayers(viewer, update);
            sendOrQueuePacket(viewer, update);
        }
        return sendOrQueuePacket(player, packet);
    }

    private boolean sendOrQueuePacket(Player player, CBPacket packet) {
        if (isRunningCheatBreaker(player)) {
            player.sendPluginMessage(this, MESSAGE_CHANNEL, CBPacket.getPacketData(packet));
            Bukkit.getPluginManager().callEvent(new CBPacketSentEvent(player, packet));
            return true;
        } else if (!playersNotRegistered.contains(player.getUniqueId())) {
            packetQueue.putIfAbsent(player.getUniqueId(), new ArrayList<>());
            packetQueue.get(player.getUniqueId()).add(packet);
            return false;
        }
        return false;
    }

}
