package net.exmo.sixty_seconds.logic;

import com.mojang.brigadier.CommandDispatcher;
import io.netty.buffer.Unpooled;
import net.exmo.sixty_seconds.bridge.fabric.CommandRegistrationCallback;
import net.exmo.sixty_seconds.command.SixtySecondsTimeStopCommand;
import net.exmo.sixty_seconds.network.*;
import net.exmo.sixty_seconds.weather.*;
import net.minecraft.commands.*;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.objectweb.asm.*;
import java.io.*;
import java.util.*;

/** Wire/command coverage, real vanilla Mixin target validation, and long client pause/resume. */
public final class RoundTimeStopCheck {
    private static int assertions;
    private static void require(boolean ok,String why) {assertions++;if(!ok) throw new AssertionError(why);}
    private static void targets(String mixin,String vanilla) throws Exception {
        var methods=new HashSet<String>();
        var calls=new HashSet<String>();
        try(var input=RoundTimeStopCheck.class.getResourceAsStream("/"+vanilla+".class")) {
            require(input!=null,"vanilla target missing");
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int a,String n,String d,String s,String[] e) {
                    methods.add(n);
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitMethodInsn(int op,String owner,String name,String desc,boolean itf) {
                            calls.add(n+"/"+owner+"/"+name+desc);
                        }
                    };
                }
            },ClassReader.SKIP_DEBUG|ClassReader.SKIP_FRAMES);
        }
        var injects=new HashSet<String>();
        try(var input=RoundTimeStopCheck.class.getResourceAsStream("/net/exmo/sixty_seconds/mixin/"+mixin+".class")) {
            require(input!=null,"mixin missing");
            new ClassReader(input).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int a,String n,String d,String s,String[] e) {
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public AnnotationVisitor visitAnnotation(String desc,boolean visible) {
                            if(!desc.endsWith("/Inject;")) return null;
                            return new AnnotationVisitor(Opcodes.ASM9) {
                                @Override public AnnotationVisitor visitArray(String name) {
                                    if(!name.equals("method")) return null;
                                    return new AnnotationVisitor(Opcodes.ASM9) {
                                        @Override public void visit(String key,Object value) {injects.add((String)value);}
                                    };
                                }
                            };
                        }
                    };
                }
            },ClassReader.SKIP_CODE);
        }
        require(!injects.isEmpty(),"no clock injections");
        for(var name:injects) require(methods.contains(name),"missing vanilla method "+name);
        require(injects.contains("tickTime"),"clock hook missing");
        if(vanilla.endsWith("ServerLevel")) {
            require(calls.contains("tick/net/minecraft/server/players/SleepStatus/areEnoughSleeping(I)Z"),"sleep redirect invocation missing");
            require(calls.contains("tickTime/net/minecraft/world/level/storage/ServerLevelData/setGameTime(J)V"),"gameTime write outside expected clock hook");
        }
    }
    public static void main(String[] args) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();net.minecraft.server.Bootstrap.bootStrap();
        targets("RoundTimeStopServerMixin","net/minecraft/server/level/ServerLevel");
        targets("RoundTimeStopClientMixin","net/minecraft/client/multiplayer/ClientLevel");
        SixtySecondsTimeStopCommand.register();var dispatcher=new CommandDispatcher<CommandSourceStack>();
        for(var callback:CommandRegistrationCallback.EVENT.invokers()) callback.register(dispatcher,null,Commands.CommandSelection.ALL);
        var command=dispatcher.getRoot().getChild("60s").getChild("timestop");
        require(command!=null && command.getCommand()!=null,"toggle command missing");
        for(var name:List.of("on","off","status")) require(command.getChild(name)!=null && command.getChild(name).getCommand()!=null,"subcommand "+name);
        for(int permission=0;permission<=4;permission++) {
            var source=new CommandSourceStack(CommandSource.NULL,net.minecraft.world.phys.Vec3.ZERO,net.minecraft.world.phys.Vec2.ZERO,null,
                    permission,"test",net.minecraft.network.chat.Component.literal("test"),null,null);
            require(command.getRequirement().test(source)==(permission>=2),"operator permission gate");
        }
        for(boolean stopped:List.of(false,true)) {
            var packet=new RoundTimeStopS2CPacket(stopped,"sixty_seconds:ocean",123456,18000);
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),RegistryAccess.EMPTY);
            try {RoundTimeStopS2CPacket.CODEC.encode(buf,packet);require(packet.equals(RoundTimeStopS2CPacket.CODEC.decode(buf)),"pause clock packet roundtrip");}
            finally {buf.release();}
        }
        var region=new RegionalWeatherRegion(1,RegionalWeatherType.GALE,0,81,0,64,400,4000,200,1,.1F,.02F,1,false);
        RegionalWeatherClient.set(new RegionalWeatherS2CPacket("sixty_seconds:ocean",false,List.of(region)));
        OceanWeatherClient.set(new OceanWeatherS2CPacket("echo_rain",1,0,81,0,96,800,false,"sixty_seconds:ocean",12345,1));
        RoundTimeStopClient.set(true);
        for(int i=0;i<2400;i++) {
            RegionalWeatherClient.tick(0,81,0,"sixty_seconds:ocean");OceanWeatherClient.tick(0,81,0);
            require(RegionalWeatherClient.regions().getFirst().age()==400,"regional age advanced or stale cleanup during pause");
            require(RegionalWeatherClient.regions().getFirst().x()==0,"regional drift during pause");
            require(OceanWeatherClient.remaining()==800 && OceanWeatherClient.signalClock()==12345,"event clock advanced during pause");
        }
        RoundTimeStopClient.set(false);
        for(int i=0;i<20;i++) {RegionalWeatherClient.tick(0,81,0,"sixty_seconds:ocean");OceanWeatherClient.tick(0,81,0);}
        require(RegionalWeatherClient.regions().getFirst().age()==420,"regional resume/catch-up error");
        require(OceanWeatherClient.remaining()==780 && OceanWeatherClient.signalClock()==12365,"event resume/catch-up error");
        RegionalWeatherClient.reset();OceanWeatherClient.reset();
        System.out.println("RoundTimeStopCheck passed "+assertions+" assertions");
    }
}
