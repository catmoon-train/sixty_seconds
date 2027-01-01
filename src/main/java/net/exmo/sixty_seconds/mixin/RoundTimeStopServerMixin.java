package net.exmo.sixty_seconds.mixin;

import net.exmo.sixty_seconds.logic.RoundTimeStop;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public abstract class RoundTimeStopServerMixin {
    @Redirect(method="tick",at=@At(value="INVOKE",target="Lnet/minecraft/server/players/SleepStatus;areEnoughSleeping(I)Z"))
    private boolean sixtySeconds$sleep(net.minecraft.server.players.SleepStatus status,int percentage) {
        return !RoundTimeStop.paused((ServerLevel)(Object)this) && status.areEnoughSleeping(percentage);
    }
    @Inject(method="tickTime",at=@At("HEAD"),cancellable=true)
    private void sixtySeconds$clock(CallbackInfo ci) {
        if(RoundTimeStop.paused((ServerLevel)(Object)this)) ci.cancel();
    }
    @Inject(method="advanceWeatherCycle",at=@At("HEAD"),cancellable=true)
    private void sixtySeconds$weather(CallbackInfo ci) {
        if(RoundTimeStop.paused((ServerLevel)(Object)this)) ci.cancel();
    }
    // Also blocks sleep-based dawn skips and direct clock writes while paused.
    @Inject(method="setDayTime",at=@At("HEAD"),cancellable=true)
    private void sixtySeconds$day(long time,CallbackInfo ci) {
        if(RoundTimeStop.paused((ServerLevel)(Object)this)) ci.cancel();
    }
}
