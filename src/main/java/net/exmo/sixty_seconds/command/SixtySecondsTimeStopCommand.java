package net.exmo.sixty_seconds.command;

import com.mojang.brigadier.context.CommandContext;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.logic.RoundTimeStop;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import static net.minecraft.commands.Commands.literal;

public final class SixtySecondsTimeStopCommand {
    private SixtySecondsTimeStopCommand() {}
    private static int set(CommandContext<CommandSourceStack> c,boolean value) {
        RoundTimeStop.set(c.getSource().getServer(),value);
        c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.timestop."+(value?"on":"off")),true);return 1;
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((d,r,e)->d.register(literal("60s")
            .then(literal("timestop").requires(s->s.hasPermission(2))
                .executes(c->set(c,!RoundTimeStop.paused(c.getSource().getServer())))
                .then(literal("on").executes(c->set(c,true)))
                .then(literal("off").executes(c->set(c,false)))
                .then(literal("status").executes(c->{c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.timestop."+
                    (RoundTimeStop.paused(c.getSource().getServer())?"paused":"running")),false);return 1;})))));
    }
}
