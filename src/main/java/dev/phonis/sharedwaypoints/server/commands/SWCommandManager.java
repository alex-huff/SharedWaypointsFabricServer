package dev.phonis.sharedwaypoints.server.commands;

import com.mojang.brigadier.Command;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import dev.phonis.sharedwaypoints.server.waypoints.Waypoint;
import dev.phonis.sharedwaypoints.server.waypoints.WaypointManager;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public class SWCommandManager
{

    private static final String errorPrefix = ChatFormatting.RED + "Command usage error " + ChatFormatting.GRAY + "➤ " +
                                              ChatFormatting.WHITE;
    private static final SuggestionProvider<CommandSourceStack> WAYPOINTS = SuggestionProviders.serverOnly(
        (server, ctx, builder) -> {
            WaypointManager.INSTANCE.forEachWaypoint(waypoint ->
            {
                if (waypoint.getName().startsWith(builder.getRemaining()))
                {
                    builder.suggest(waypoint.getName());
                }
            });

            return builder.buildFuture();
        }
    );

    public static void sendMessage(CommandContext<CommandSourceStack> context, String message)
    {
        context.getSource().sendSystemMessage(Component.nullToEmpty(message));
    }

    public static int replyWithError(CommandContext<CommandSourceStack> context, String error)
    {
        SWCommandManager.sendMessage(context, errorPrefix + error);

        return 0;
    }

    public static void register()
    {
        CommandRegistrationCallback.EVENT.register(SWCommandManager::registerCommands);
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                        CommandBuildContext registryAccess,
                                        Commands.CommandSelection env)
    {
        if (env.includeDedicated)
        {
            dispatcher.register(
                Commands.literal("waypoints")
                    .then(Commands.literal("list").executes(SWCommandManager::doWaypointList))
                    .then(
                        Commands.literal("set").executes(context -> SWCommandManager.replyWithError(context, "You must provide a waypoint name."))
                            .then(
                                Commands.argument("name", StringArgument.string()).executes(SWCommandManager::doWaypointSet)
                            )
                    )
                    .then(
                        Commands.literal("update").executes(context -> SWCommandManager.replyWithError(context, "You must provide a waypoint name."))
                            .then(
                                Commands.argument("name", StringArgument.string()).executes(SWCommandManager::doWaypointUpdateNoCoordinates)
                                    .suggests(SWCommandManager.WAYPOINTS)
                                    .then(
                                        Commands.argument("position", Vec3Argument.vec3()).executes(SWCommandManager::doWaypointUpdateWithCoordinates)
                                    )
                            )
                    )
                    .then(
                        Commands.literal("remove").executes(context -> SWCommandManager.replyWithError(context, "You must provide a waypoint name."))
                            .then(
                                Commands.argument("name", StringArgument.string()).executes(SWCommandManager::doWaypointRemove)
                                    .suggests(SWCommandManager.WAYPOINTS)
                            )
                    )
            );
        }
    }

    private static int doWaypointList(CommandContext<CommandSourceStack> context)
    {
        if (WaypointManager.INSTANCE.numWaypoints() == 0)
        {
            SWCommandManager.sendMessage(context, ChatFormatting.RED + "Currently there are no waypoints.");

            return 0;
        }

        StringBuilder messageBuilder = new StringBuilder();
        WaypointManager.INSTANCE.forEachWaypoint((waypoint, isLast) ->
        {
            messageBuilder.append(ChatFormatting.AQUA).append(waypoint.getName()).append(ChatFormatting.WHITE).append(" ➤ ")
                .append(ChatFormatting.GRAY).append(waypoint.getWorld()).append(" ").append((int) waypoint.getX())
                .append(" ").append((int) waypoint.getY()).append(" ").append((int) waypoint.getZ());
            if (!isLast)
            {
                messageBuilder.append('\n');
            }
        });
        SWCommandManager.sendMessage(context, messageBuilder.toString());

        return Command.SINGLE_SUCCESS;
    }

    private static int doWaypointSet(CommandContext<CommandSourceStack> context)
    {
        String name = StringArgument.getString(context, "name");
        Waypoint waypoint = WaypointManager.INSTANCE.addWaypoint(context, name);

        SWCommandManager.sendMessage(context,
            ChatFormatting.WHITE + "Waypoint '" + ChatFormatting.AQUA + waypoint.getName() + ChatFormatting.WHITE + "' ➤ " +
            ChatFormatting.GRAY + waypoint.getWorld() + " " + ChatFormatting.GRAY + (int) waypoint.getX() + " " +
            (int) waypoint.getY() + " " + (int) waypoint.getZ());

        return Command.SINGLE_SUCCESS;
    }

    private static int doWaypointUpdateNoCoordinates(CommandContext<CommandSourceStack> context)
    {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null)
        {
            return 0;
        }

        String name = StringArgument.getString(context, "name");

        return SWCommandManager.doWaypointUpdate(context, name, player.position(), player.level());
    }

    private static int doWaypointUpdateWithCoordinates(CommandContext<CommandSourceStack> context)
    {
        ServerPlayer player = context.getSource().getPlayer();
        if (player == null)
        {
            return 0;
        }

        String name = StringArgument.getString(context, "name");
        Vec3 position = Vec3Argument.getVec3(context, "position");

        return SWCommandManager.doWaypointUpdate(context, name, position, player.level());
    }

    private static int doWaypointUpdate(CommandContext<CommandSourceStack> context, String name, Vec3 position,
                                   ServerLevel world)
    {
        if (!WaypointManager.INSTANCE.hasWaypoint(name))
        {
            SWCommandManager.replyWithError(context, "Invalid waypoint to update.");

            return 0;
        }

        Waypoint waypoint = WaypointManager.INSTANCE.updateWaypoint(name, position, world);

        SWCommandManager.sendMessage(context,
            ChatFormatting.WHITE + "Position of '" + ChatFormatting.AQUA + waypoint.getName() + ChatFormatting.WHITE + "' ➤ " +
            ChatFormatting.AQUA + waypoint.getWorld() + ChatFormatting.WHITE + " ➤ " + ChatFormatting.GRAY + (int) waypoint.getX() +
            ", " + (int) waypoint.getY() + ", " + (int) waypoint.getZ());

        return Command.SINGLE_SUCCESS;
    }

    private static int doWaypointRemove(CommandContext<CommandSourceStack> context)
    {
        String name = StringArgument.getString(context, "name");
        Waypoint waypoint = WaypointManager.INSTANCE.removeWaypoint(name);
        if (waypoint == null)
        {
            SWCommandManager.replyWithError(context, "Invalid waypoint for removal.");

            return 0;
        }

        SWCommandManager.sendMessage(context,
            ChatFormatting.WHITE + "Waypoint '" + ChatFormatting.AQUA + waypoint.getName() + ChatFormatting.WHITE + "' removed.");

        return Command.SINGLE_SUCCESS;
    }

}
