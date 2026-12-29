package me.VanadeysHaven.Skuddbot.Commands.SuperAdmin;

import me.VanadeysHaven.Skuddbot.Commands.Managers.Command;
import me.VanadeysHaven.Skuddbot.Commands.Managers.CommandManager;
import me.VanadeysHaven.Skuddbot.Commands.Managers.MessageRequests.CommandRequest;
import me.VanadeysHaven.Skuddbot.Enums.PermissionLevel;
import net.dv8tion.jda.api.exceptions.ErrorResponseException;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;

import java.util.List;

/**
 * Command for registering all slash commands in the server it is used in, or clearing them with -clear.
 *
 * @author Tim (Vanadey's Haven)
 * @version 2.4
 * @since 2.4
 */
public class SyncSlashCommand extends Command {

    private final CommandManager commandManager;

    public SyncSlashCommand(CommandManager commandManager){
        super(new String[]{"syncslash"}, "Registers all slash commands in this server. Use -clear to remove them again.", null, PermissionLevel.BOT_ADMIN, Location.SERVER);
        this.commandManager = commandManager;
    }

    @Override
    public void run(CommandRequest request) {
        String[] args = request.getArgs();
        boolean clear = args.length > 1 && args[1].equalsIgnoreCase("-clear");
        List<SlashCommandData> commandData = clear ? List.of() : commandManager.getSlashCommandData();

        // reply() blocks, which JDA forbids inside queue() callbacks, so this has to block as well.
        try {
            // This overwrites every slash command in the server, so always pass the complete list. An empty list removes them all.
            request.getGuild().updateCommands().addCommands(commandData).complete();
        } catch (ErrorResponseException e) {
            request.replyError("Failed to " + (clear ? "clear" : "register") + " slash commands: " + e.getMessage());
            return;
        }

        if(clear)
            request.reply("Cleared this server's slash commands. Global slash commands are not affected.");
        else
            request.reply("Registered " + commandData.size() + " slash commands.");
    }

}
