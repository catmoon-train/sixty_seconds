package net.exmo.sixty_seconds.mixin;

import net.exmo.sixty_seconds.weather.RoundTimeStopClient;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientLevel.class)
public abstract class RoundTimeStopClientMixin {
    @Inject(method="tickTime",at=@At("HEAD"),cancellable=true)
    private void sixtySeconds$clock(CallbackInfo ci) {if(RoundTimeStopClient.paused()) ci.cancel();}
}
