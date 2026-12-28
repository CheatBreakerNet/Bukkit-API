package net.cheatbreaker.ctransfer;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.nio.charset.StandardCharsets;

public final class cTransfer extends JavaPlugin {
    private static final String CHANNEL = "transfer:channel";

    private final Map<UUID, PendingPing> pending = new HashMap<>();

    @Override
    public void onEnable() {
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
        getServer().getMessenger().registerIncomingPluginChannel(this, CHANNEL, this::onReply);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage("Only operators can use this command.");
            return true;
        }
        if (args.length != 2 || args[1].isEmpty()) {
            return false;
        }

        Player player = getServer().getPlayerExact(args[0]);
        if (player == null) {
            sender.sendMessage("That player is offline.");
            return true;
        }
        if (!player.getListeningPluginChannels().contains(CHANNEL)) {
            sender.sendMessage(player.getName() + " has not registered the transfer channel.");
            return true;
        }

        byte[] address = args[1].getBytes(StandardCharsets.UTF_8);
        if (address.length > 1024) {
            sender.sendMessage("The server address exceeds 1024 UTF-8 bytes.");
            return true;
        }

        if (command.getName().equalsIgnoreCase("cping")) {
            UUID id = player.getUniqueId();
            PendingPing request = new PendingPing(sender, address);
            if (pending.putIfAbsent(id, request) != null) {
                sender.sendMessage("A ping request is already pending for " + player.getName() + ".");
                return true;
            }
            String name = player.getName();
            getServer().getScheduler().runTaskLater(this, () -> {
                if (pending.remove(id, request)) {
                    sender.sendMessage("No ping reply from " + name + " for " + args[1] + ".");
                }
            }, 200L);

            byte[] packet = ByteBuffer.allocate(9 + address.length)
                    .put((byte) 2)
                    .putInt(1)
                    .putInt(address.length)
                    .put(address)
                    .array();
            player.sendPluginMessage(this, CHANNEL, packet);
            sender.sendMessage("Requested " + name + "'s ping to " + args[1] + ".");
            return true;
        }

        // TransferManager reads type 0, a big-endian byte count, then the UTF-8 address.
        byte[] packet = ByteBuffer.allocate(5 + address.length)
                .put((byte) 0)
                .putInt(address.length)
                .put(address)
                .array();
        player.sendPluginMessage(this, CHANNEL, packet);
        sender.sendMessage("Sent transfer request to " + player.getName() + " for " + args[1] + ".");
        return true;
    }

    private void onReply(String channel, Player player, byte[] message) {
        UUID id = player.getUniqueId();
        PendingPing request = pending.get(id);
        if (request == null || message.length < 5) {
            return;
        }
        ByteBuffer reply = ByteBuffer.wrap(message);
        if (reply.get() != 3) {
            return;
        }
        int count = reply.getInt();
        String result;
        if (count == 0 && !reply.hasRemaining()) {
            result = "no measurement available";
        } else if (count == 1 && reply.remaining() == 12 + request.address.length
                && reply.getInt() == request.address.length) {
            byte[] address = new byte[request.address.length];
            reply.get(address);
            long ms = reply.getLong();
            if (!Arrays.equals(address, request.address) || ms < 0) {
                return;
            }
            result = ms + " ms";
        } else {
            return;
        }

        pending.remove(id);
        request.sender.sendMessage(player.getName() + "'s ping to "
                + new String(request.address, StandardCharsets.UTF_8) + ": " + result);
    }

    private static final class PendingPing {
        final CommandSender sender;
        final byte[] address;

        PendingPing(CommandSender sender, byte[] address) {
            this.sender = sender;
            this.address = address;
        }
    }
}
