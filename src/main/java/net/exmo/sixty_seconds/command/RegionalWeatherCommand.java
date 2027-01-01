package net.exmo.sixty_seconds.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.logic.RegionalWeatherDirector;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.commands.*;
import net.minecraft.network.chat.Component;
import java.util.Arrays;
import static net.minecraft.commands.Commands.*;

/** Operator-only, at the executing player's position; deliberately independent of daily lotteries. */
public final class RegionalWeatherCommand {
    private RegionalWeatherCommand() {}
    private static int summon(CommandContext<CommandSourceStack> c,int seconds,int radius) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var p=c.getSource().getPlayerOrException();String key=StringArgumentType.getString(c,"type");var type=RegionalWeatherType.find(key);
        if(type==null) {c.getSource().sendFailure(Component.translatable("command.sixty_seconds.regional.unknown",key));return 0;}
        float size=Math.clamp(radius==0?(type.minRadius+type.maxRadius)/2F:radius,16,type.maxRadius);
        if(type.anchored()) size=Math.max(32,size);
        // Shore-ring previews put the operator in the visible band instead of its empty centre.
        double x=p.getX()-(type==RegionalWeatherType.CYCLONE?size*.28:type.anchored()?size-12:0);
        var r=RegionalWeatherDirector.startTest(p.serverLevel(),type.key,x,p.getZ(),size,seconds*20);
        if(r==null) {c.getSource().sendFailure(Component.translatable("command.sixty_seconds.regional.unavailable"));return 0;}
        c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.regional.summoned",Component.translatable("sea.weather."+type.key),
                (int)r.x(),(int)r.z(),(int)r.radius(),r.remaining()/20,r.warning()/20),true);return 1;
    }
    public static void register() {
        CommandRegistrationCallback.EVENT.register((dispatcher,registry,environment)->dispatcher.register(literal("60s")
            .then(literal("regionalweather").requires(s->s.hasPermission(2))
                .then(literal("list").executes(c->{c.getSource().sendSuccess(()->Component.literal(String.join(", ",Arrays.stream(RegionalWeatherType.values()).map(t->t.key).toList())),false);return 1;}))
                .then(literal("status").executes(c->{var list=RegionalWeatherDirector.active(c.getSource().getLevel());
                    c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.regional.status",list.size(),RegionalWeatherDirector.MAX_ACTIVE),false);
                    for(var r:list) {
                        c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.regional.entry",r.id(),Component.translatable("sea.weather."+r.type().key),(int)r.x(),(int)r.z(),r.remaining()/20),false);
                        if(c.getSource().getEntity() instanceof net.minecraft.server.level.ServerPlayer player) {
                            boolean covered=net.exmo.sixty_seconds.logic.RegionalWeatherMechanics.visuallySheltered(player.serverLevel(),player);
                            boolean suppressed=RegionalWeatherDirector.eventAt(player.serverLevel(),player.getX(),player.getZ());
                            int visibility=Math.round(r.visualAt(player.getX(),player.getEyeY(),player.getZ())*100);
                            c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.regional.visibility",visibility,covered,suppressed),false);
                        }
                    }
                    return list.size();}))
                .then(literal("clear").executes(c->{int n=RegionalWeatherDirector.clear(c.getSource().getLevel());c.getSource().sendSuccess(()->Component.translatable("command.sixty_seconds.regional.cleared",n),true);return n;}))
                .then(literal("summon").then(argument("type",StringArgumentType.word())
                    .suggests((c,b)->SharedSuggestionProvider.suggest(Arrays.stream(RegionalWeatherType.values()).map(t->t.key),b))
                    .executes(c->summon(c,180,0))
                    .then(argument("seconds",IntegerArgumentType.integer(30,1140)).executes(c->summon(c,IntegerArgumentType.getInteger(c,"seconds"),0))
                        .then(argument("radius",IntegerArgumentType.integer(16,256)).executes(c->summon(c,IntegerArgumentType.getInteger(c,"seconds"),IntegerArgumentType.getInteger(c,"radius"))))))))));
    }
}
