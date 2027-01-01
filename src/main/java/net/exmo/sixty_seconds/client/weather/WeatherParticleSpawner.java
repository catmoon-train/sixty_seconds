package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.logic.SixtySecondsEventSystem;
import net.exmo.sixty_seconds.weather.ClientWeatherState;
import net.exmo.sixty_seconds.weather.WeatherVisualConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.world.phys.Vec3;

/**
 * 每客户端 tick 调用一次：当存在激活的主题化天气时，在玩家周围环形分布生成对应粒子。
 * 密度来自主题配置并受全局倍率与单 tick 上限约束（性能优先）。
 */
public final class WeatherParticleSpawner {
    private static final double RANGE = 16.0;
    private static final long EXPOSURE_CACHE_TICKS = 10L;
    private static net.minecraft.client.multiplayer.ClientLevel exposureLevel;
    private static BlockPos exposureColumn;
    private static long exposureCheckedAt = Long.MIN_VALUE;
    private static boolean playerExposed;
    private static final java.util.ArrayDeque<net.minecraft.client.particle.Particle> LIVE=new java.util.ArrayDeque<>();
    private static WeatherTheme previousTheme;
    private static boolean previousShelter;
    private static void clearParticles() {for(var particle:LIVE) particle.remove();LIVE.clear();}

    private WeatherParticleSpawner() {
    }

    public static void tick(Minecraft client) {
        if (client.level == null || client.player == null || client.isPaused()) {
            if(client.level==null) {clearParticles();exposureLevel=null;previousTheme=null;}
            return;
        }
        Vec3 camera=client.gameRenderer.getMainCamera().getPosition();
        net.exmo.sixty_seconds.weather.OceanWeatherClient.tick(camera.x,camera.y,camera.z,client.level.dimension().location().toString());
        net.exmo.sixty_seconds.weather.RegionalWeatherClient.tick(camera.x,camera.y,camera.z,client.level.dimension().location().toString());
        RegionalWeatherAmbience.update(client);
        if(client.level!=exposureLevel) clearParticles();
        LIVE.removeIf(particle->!particle.isAlive());
        if (!WeatherVisualConfig.ENABLED.get()) {
            clearParticles();
            return;
        }
        WeatherTheme theme = WeatherThemes.current();
        if(theme!=previousTheme) {clearParticles();previousTheme=theme;}
        if (theme == null) {
            return;
        }
        if(ClientWeatherState.usingRegional()) {tickRegional(client);return;}
        var local=net.exmo.sixty_seconds.weather.OceanWeatherClient.current();
        boolean regional=ClientWeatherState.usingLocal();
        boolean shelter=regional && local.sheltered();
        if(shelter!=previousShelter) {clearParticles();previousShelter=shelter;}
        if(shelter) return;
        var profile=OceanWeatherVisuals.current();
        if(profile!=null && profile.key().equals("echo_rain") && !WeatherVisualConfig.ECHO_MOTION.get()) {clearParticles();return;}

        Vec3 cam = client.player.position();
        BlockPos playerColumn = BlockPos.containing(cam.x, cam.y + 1.0, cam.z);
        long gameTime = client.level.getGameTime();
        if (client.level != exposureLevel
                || exposureColumn == null
                || !exposureColumn.equals(playerColumn)
                || gameTime - exposureCheckedAt >= EXPOSURE_CACHE_TICKS) {
            exposureLevel = client.level;
            exposureColumn = playerColumn;
            exposureCheckedAt = gameTime;
            // One cached sky check per 10 ticks prevents weather spawning
            // while the camera is under a solid roof, without ray-tracing
            // every particle or every frame.
            playerExposed = client.level.canSeeSky(playerColumn);
        }
        if (!playerExposed) {
            return;
        }

        int count = Math.round(theme.density * (float) WeatherVisualConfig.DENSITY_MULTIPLIER.get().doubleValue());
        if(regional) count=Math.round(count*net.exmo.sixty_seconds.weather.OceanWeatherClient.strength());
        count = Math.max(0,Math.min(384-LIVE.size(),Math.min(count,Math.min(24,WeatherVisualConfig.MAX_PER_TICK.get()))));
        if(client.options.particles().get()==net.minecraft.client.ParticleStatus.MINIMAL) {clearParticles();return;}
        if(client.options.particles().get()==net.minecraft.client.ParticleStatus.DECREASED) count=(count+1)/2;

        for (int i = 0; i < count; i++) {
            double x = cam.x + (client.level.random.nextDouble() - 0.5) * RANGE * 2.0;
            double z = cam.z + (client.level.random.nextDouble() - 0.5) * RANGE * 2.0;
            double y = cam.y + client.level.random.nextDouble() * 12.0 + 2.0;
            if(profile!=null) y=local.y()+profile.minY()+client.level.random.nextDouble()*profile.height();
            if(regional && net.exmo.sixty_seconds.weather.OceanWeatherClient.regionStrength(x,y,z)<=0) continue;

            // Do not create a particle below a roof or inside a building.
            // This is one bounded sky-visibility lookup per attempted spawn;
            // the player exposure result above avoids all of them indoors.
            if (!client.level.canSeeSky(BlockPos.containing(x, y, z))) {
                continue;
            }

            double vx = theme.vx + (client.level.random.nextDouble() - 0.5) * theme.jitter;
            double vy = theme.vy + (client.level.random.nextDouble() - 0.5) * theme.jitter * 0.5;
            double vz = theme.vz + (client.level.random.nextDouble() - 0.5) * theme.jitter;

            SimpleParticleType pt = (SimpleParticleType) theme.particle;
            var particle=client.particleEngine.createParticle(pt,x,y,z,vx,vy,vz);
            if(particle!=null) LIVE.add(particle);
        }
    }

    private static void tickRegional(Minecraft client) {
        var r=net.exmo.sixty_seconds.weather.RegionalWeatherClient.current();
        if(r==null || !WeatherVisualConfig.REGIONAL_ENABLED.get() || r.sheltered() || client.options.particles().get()==net.minecraft.client.ParticleStatus.MINIMAL) {clearParticles();return;}
        var pos=client.player.blockPosition().above();long now=client.level.getGameTime();
        if(client.level!=exposureLevel || exposureColumn==null || !exposureColumn.equals(pos) || now-exposureCheckedAt>=10) {
            exposureLevel=client.level;exposureColumn=pos;exposureCheckedAt=now;playerExposed=client.level.canSeeSky(pos);
        }
        if(!playerExposed) {clearParticles();return;}
        int count=Math.round(RegionalWeatherVisuals.get(r.type()).theme().density*Math.min(1,net.exmo.sixty_seconds.weather.RegionalWeatherClient.strength())*WeatherVisualConfig.DENSITY_MULTIPLIER.get().floatValue());
        count=Math.min(384-LIVE.size(),Math.min(count,Math.min(24,Math.min(WeatherVisualConfig.MAX_PER_TICK.get(),WeatherVisualConfig.REGIONAL_PARTICLES.get()))));
        if(client.options.particles().get()==net.minecraft.client.ParticleStatus.DECREASED) count=(count+1)/2;
        var cam=client.gameRenderer.getMainCamera().getPosition();var random=client.level.random;var wind=r.wind();
        for(int n=0;n<count;n++) {
            boolean spray=n%3==0 && switch(r.type()) {case RAINSTORM,GALE,SQUALL_LINE,WATERSPOUT,REEF_BREAKERS,WHIRLPOOL->true;default->false;};
            double x=cam.x+(random.nextDouble()-.5)*40,z=cam.z+(random.nextDouble()-.5)*40,y=r.y()+.15+random.nextDouble()*4;
            double vx=wind.x*.09,vy=.008,vz=wind.z*.09;
            if(!spray) switch(r.type()) {
                case RAINSTORM,THUNDERZONE,HAIL,GALE,SQUALL_LINE->{y=cam.y+5+random.nextDouble()*12;vy=r.type()==net.exmo.sixty_seconds.weather.RegionalWeatherType.HAIL?-.65:-.85;vx=wind.x*.30;vz=wind.z*.30;}
                case WATERSPOUT->{double a=random.nextDouble()*Math.PI*2,d=4+random.nextDouble()*12;x=r.x()+Math.cos(a)*d;z=r.z()+Math.sin(a)*d;y=r.y()+random.nextDouble()*52;}
                case WHIRLPOOL,REEF_BREAKERS,BIOLUMINESCENCE->{y=r.y()+.1+random.nextDouble()*.6;vy=.002;}
                case ASHFALL,DRIFT_ICE->{y=cam.y+2+random.nextDouble()*10;vy=-.065;vx*=.4;vz*=.4;}
                case GEOTHERMAL_STEAM->{y=r.y()+.3+random.nextDouble()*4;vy=.03;}
                default->{}
            }
            if(r.visualAt(x,y,z)<=0 || !client.level.hasChunkAt(BlockPos.containing(x,y,z)) || !client.level.canSeeSky(BlockPos.containing(x,y,z))) continue;
            var particle=client.particleEngine.createParticle(spray?net.exmo.sixty_seconds.registry.ModParticles.REGIONAL_SPRAY:
                    net.exmo.sixty_seconds.registry.ModParticles.REGIONAL_WEATHER.get(r.type().key),x,y,z,vx,vy,vz);
            if(particle!=null) LIVE.add(particle);
        }
    }
}
