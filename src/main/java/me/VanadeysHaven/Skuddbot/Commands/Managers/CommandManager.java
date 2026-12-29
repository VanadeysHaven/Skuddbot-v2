package me.VanadeysHaven.Skuddbot.Commands.Managers;

import me.VanadeysHaven.Skuddbot.Commands.HelpCommand.HelpGenerator;
import me.VanadeysHaven.Skuddbot.Commands.Managers.MessageRequests.MessageCommandRequest;
import me.VanadeysHaven.Skuddbot.Commands.Managers.MessageRequests.SlashCommandRequest;
import me.VanadeysHaven.Skuddbot.Enums.Emoji;
import me.VanadeysHaven.Skuddbot.Enums.PermissionLevel;
import me.VanadeysHaven.Skuddbot.Profiles.ProfileManager;
import me.VanadeysHaven.Skuddbot.Profiles.Server.ServerSetting;
import me.VanadeysHaven.Skuddbot.Profiles.ServerManager;
import me.VanadeysHaven.Skuddbot.Profiles.Users.Identifier;
import me.VanadeysHaven.Skuddbot.Profiles.Users.PermissionManager;
import me.VanadeysHaven.Skuddbot.Profiles.Users.SkuddUser;
import me.VanadeysHaven.Skuddbot.Utilities.MessagesUtils;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.channel.ChannelType;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * This class is responsible for registering commands and process incoming requests for commands.
 *
 * @author Tim (Vanadey's Haven)
 * @since 2.3.23
 * @version 2.4
 */
public class CommandManager implements HelpGenerator {

    private static final Logger logger = LoggerFactory.getLogger(CommandManager.class);
    private static final ServerManager sm = ServerManager.getInstance();
    private static final ProfileManager pm = ProfileManager.getInstance();

    private static final long RECENT_RESTART_MILLIS = 90 * 60 * 1000;
    private static final String RECENT_RESTART_NOTICE = Emoji.WARNING.getUnicode() + " The bot has restarted in the last 90 minutes. " +
            "Any slash command changes need 60 minutes to propagate through Discord. " +
            "If the command doesn't show or work in Discord, please try again later.";

    private ArrayList<Command> commands;
    private ArrayList<NoPrefixCommand> noPrefixCommands;

    public CommandManager(){
        commands = new ArrayList<>();
        noPrefixCommands = new ArrayList<>();
    }

    public void registerCommand(Command... commands){
        for(Command command : commands)
            if(command instanceof NoPrefixCommand) {
                registerNoPrefixCommand((NoPrefixCommand) command);
            } else {
                registerCommand(command);
            }
    }

    public void registerCommand(Command command){
        logger.info("Registering Command " + command.toString() + " with invokers " + String.join(",", command.getInvokers()) + " and required permission " + command.getRequiredPermission());
        if(command instanceof NoPrefixCommand) throw new IllegalStateException("NoPrefixCommands must be registered with CommandManager#registerNoPrefixCommand().");
        commands.add(command);
    }

    public void registerNoPrefixCommand(NoPrefixCommand command){
        logger.info("Registering NoPrefixCommand " + command.toString() + " with invokers " + String.join(",", command.getInvokers()) + " and required permission " + command.getRequiredPermission());
        noPrefixCommands.add(command);
    }

    /**
     * Collects the slash command data of every registered slash capable command. Commands without valid data are left out.
     *
     * @return The slash command data of all slash capable commands.
     */
    public List<SlashCommandData> getSlashCommandData(){
        List<SlashCommandData> data = new ArrayList<>();
        for(Command command : commands)
            if(command instanceof SlashCapable)
                ((SlashCapable) command).getCommandData().ifPresent(data::add);

        return data;
    }

    public String getHelp(Identifier id, int amount, int offset){
        return getHelp(id.getDiscordId(), id.getServerId(), amount, offset);
    }

    public String getHelp(long userId, long serverId, int amount, int offset){
        PermissionManager permissions;
        Command.Location location;
        String commandPrefix = "!";
        if(serverId == -1){
            permissions = new PermissionManager(userId);
            location = Command.Location.DM;
        } else {
            permissions = pm.getUser(serverId, userId).getPermissions();
            location = Command.Location.SERVER;
            commandPrefix = sm.getServer(serverId).getSettings().getString(ServerSetting.COMMAND_PREFIX).replace("_", " ");
        }

        StringBuilder sb = new StringBuilder();

        int position = 0;
        ArrayList<Command> allCommands = new ArrayList<>();
        allCommands.addAll(commands);
        allCommands.addAll(noPrefixCommands);
        for(int i = 0; i < allCommands.size() && position < amount + offset; i++){
            Command command = allCommands.get(i);
            if(permissions.hasPermission(command.getRequiredPermission())) {
                if(command.getAllowedLocation() == Command.Location.BOTH || command.getAllowedLocation() == location) {
                    if(position >= offset)
                        sb.append(command.formatHelp(commandPrefix)).append("\n");
                    position++;
                }
            }
        }

        return sb.toString();
    }

    public int getCommandAmount(Identifier id){
        return getCommandAmount(id.getDiscordId(), id.getServerId());
    }

    public int getCommandAmount(long userId, long serverId){
        PermissionManager permissions;
        Command.Location location;
        int amount = 0;
        if(serverId == -1) {
            permissions = new PermissionManager(userId);
            location = Command.Location.DM;
        } else {
            permissions = pm.getUser(serverId, userId).getPermissions();
            location = Command.Location.SERVER;
        }

        for(Command command : commands){
            if(permissions.hasPermission(command.getRequiredPermission())){
                if(command.getAllowedLocation() == Command.Location.BOTH || command.getAllowedLocation() == location){
                    amount++;
                }
            }
        }

        return amount;
    }

    public void processSlash(SlashCommandInteractionEvent event){
        if(!event.isFromGuild()) {
            event.reply("Slash commands are currently only available inside servers.").setEphemeral(true).queue();
            return;
        }

        SkuddUser su = pm.getUser(event.getGuild().getIdLong(), event.getUser().getIdLong());
        for(Command command : commands) {
            if(!(command instanceof SlashCapable))
                continue;
            if(!command.getInvokers()[0].toLowerCase().equals(event.getName()))
                continue;
            if(!isAllowedIn(command, Command.Location.SERVER)){
                event.reply("This command is not available in servers.").setEphemeral(true).queue();
                return;
            }
            if(!hasPermission(su, command.getRequiredPermission())){
                event.reply("You do not have permission to use this command: " + command.getRequiredPermission()).setEphemeral(true).queue();
                return;
            }

            command.run(new SlashCommandRequest(event));
            return;
        }

        event.reply("Unknown command: " + event.getName()).setEphemeral(true).queue();
    }

    public void process(Message message){
        if(message.getAuthor().isBot()) return;
        if(message.getChannel().getType() == ChannelType.PRIVATE){
            processPrivate(message);
            return;
        }
        Guild server = message.isFromGuild() ? message.getGuild() : null;
        assert server != null;
        String commandPrefix = sm.getServer(server.getIdLong()).getSettings().getString(ServerSetting.COMMAND_PREFIX).replace("_", " ");
        if(!message.getContentRaw().startsWith(commandPrefix)) {
            processNoPrefix(message, server);
            return;
        }
        String messageContent = message.getContentRaw().substring(commandPrefix.length());
        String requestedInvoker = messageContent.split(" ")[0];
        SkuddUser su = pm.getUser(server.getIdLong(), message.getAuthor().getIdLong());

        for(Command command : commands){
            if(!matchesInvoker(command, requestedInvoker))
                continue;
            if(!isAllowedIn(command, Command.Location.SERVER))
                continue;
            if(!hasPermission(su, command.getRequiredPermission())){
                MessagesUtils.addReaction(message, Emoji.X, "You do not have the required permission to use this command. Permission required: " + command.getRequiredPermission());
                return;
            }

            runOrRedirect(command, new MessageCommandRequest(message));
            return;
        }
    }

    private void processNoPrefix(Message message, Guild server){
        String messageContent = message.getContentRaw();
        String requestedInvoker = messageContent.split(" ")[0];
        SkuddUser su = pm.getUser(server.getIdLong(), message.getAuthor().getIdLong());

        for(Command command : noPrefixCommands){
            if(!matchesInvoker(command, requestedInvoker))
                continue;
            if(!isAllowedIn(command, Command.Location.SERVER))
                continue;
            if(!hasPermission(su, command.getRequiredPermission()))
                continue;

            command.run(new MessageCommandRequest(message));
        }
    }

    private void processPrivate(Message message){
        String commandPrefix = "!";
        if(!message.getContentRaw().startsWith(commandPrefix)) {
            processNoPrefixPrivate(message);
            return;
        }
        String messageContent = message.getContentRaw().substring(commandPrefix.length());
        String requestedInvoker = messageContent.split(" ")[0];
        PermissionManager permissions = new PermissionManager(message.getAuthor().getIdLong());

        for(Command command : commands){
            if(!matchesInvoker(command, requestedInvoker))
                continue;
            if(!isAllowedIn(command, Command.Location.DM))
                continue;
            if(!hasPermission(permissions, command.getRequiredPermission())){
                MessagesUtils.addReaction(message, Emoji.X, "You do not have the required permission to use this command. Permission required: " + command.getRequiredPermission());
                continue;
            }

            runOrRedirect(command, new MessageCommandRequest(message));
            return;
        }
    }

    private void processNoPrefixPrivate(Message message){
        String messageContent = message.getContentRaw();
        String requestedInvoker = messageContent.split(" ")[0];
        PermissionManager permissions = new PermissionManager(message.getAuthor().getIdLong());

        for(Command command : noPrefixCommands){
            if(!matchesInvoker(command, requestedInvoker))
                continue;
            if(!isAllowedIn(command, Command.Location.DM))
                continue;
            if(!hasPermission(permissions, command.getRequiredPermission()))
                continue;

            command.run(new MessageCommandRequest(message));
        }
    }

    private void runOrRedirect(Command command, MessageCommandRequest request){
        if(command instanceof SlashCapable){
            String redirect = Emoji.ARROW_RIGHT.getUnicode() + " This command has moved. Use `/" + command.getInvokers()[0] + "` instead.";
            if(hasRecentlyRestarted())
                redirect += "\n" + RECENT_RESTART_NOTICE;

            request.reply(redirect);
            return;
        }

        command.run(request);
    }

    private boolean hasRecentlyRestarted(){
        return ManagementFactory.getRuntimeMXBean().getUptime() < RECENT_RESTART_MILLIS;
    }

    private boolean matchesInvoker(Command command, String requestedInvoker){
        return Arrays.stream(command.getInvokers()).anyMatch(requestedInvoker::equalsIgnoreCase);
    }

    private boolean isAllowedIn(Command command, Command.Location location){
        return command.getAllowedLocation() == Command.Location.BOTH || command.getAllowedLocation() == location;
    }

    private boolean hasPermission(SkuddUser su, PermissionLevel permissionLevel){
        return hasPermission(su.getPermissions(), permissionLevel);
    }

    private boolean hasPermission(PermissionManager permissions, PermissionLevel permissionLevel){
        return permissions.hasPermission(permissionLevel);
    }

}
