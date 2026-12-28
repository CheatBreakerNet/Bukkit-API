package net.cheatbreaker.ctransfer;

import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

public final class cTransfer extends JavaPlugin {
    private static final String CHANNEL = "transfer:channel";

    @Override
    public void onEnable() {
        getServer().getMessenger().registerOutgoingPluginChannel(this, CHANNEL);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.isOp()) {
            sender.sendMessage("Only operators can transfer players.");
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
}
