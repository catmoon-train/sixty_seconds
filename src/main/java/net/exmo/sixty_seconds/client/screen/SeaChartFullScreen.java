package net.exmo.sixty_seconds.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import net.exmo.sixty_seconds.client.SixtySecondsClientSeaChart;
import net.exmo.sixty_seconds.client.radar.*;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.network.*;
import net.exmo.sixty_seconds.weather.*;
import net.exmo.sixty_seconds.bridge.fabric.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import java.util.*;

/** Navigation radar: bounded asynchronous coastlines and six-second contact snapshots. */
public class SeaChartFullScreen extends Screen {
    private static final String OLD=SixtySecondsIsland.LANG;
    private static final ResourceLocation BACK=ResourceLocation.fromNamespaceAndPath("sixty_seconds","textures/gui/navigation_radar_scope.png");
    private static final ResourceLocation MASK=ResourceLocation.fromNamespaceAndPath("sixty_seconds","textures/gui/navigation_radar_mask.png");
    private static final int[] DANGER={0xff83b798,0xff70c0b1,0xffd5c779,0xffd79864,0xffdc6f64};
    public static BlockPos cachedArrivalPos;
    private SixtySecondsSeaChartS2CPacket data;
    private final RadarView view=new RadarView();
    private final RadarRasterCache rasters=new RadarRasterCache();
    private record Target(SixtySecondsSeaChartS2CPacket.Entry entry,RadarRasterCache.Key key,int extent,Component name) {}
    private RadarIndex<Target> index;
    private List<Target> targets=List.of(),visible=List.of();
    private final LinkedHashMap<RadarRasterCache.Key,ResourceLocation> textures=new LinkedHashMap<>(64,.75f,true);
    private Target hovered,selected;
    private RegionalWeatherRegion hoveredWeather;
    private int selectedWeather=-1;
    private static final Map<RegionalWeatherType,Component> WEATHER_NAMES=new EnumMap<>(RegionalWeatherType.class);
    static {for(var type:RegionalWeatherType.values()) WEATHER_NAMES.put(type,Component.translatable("sea.weather."+type.key));}
    private int mapX,mapY,size,cx,cy,radius,panelX,panelY,panelW,ticks,uploads,textureSerial;
    private int pressX,pressY,buttonY;
    private boolean following=true,dragging,moved,initialized,initialScanRequested;
    private static boolean animation=true,showLabels=true;
    private double pressWorldX,pressWorldZ;
    private Button sailButton,returnButton;
    private final long opened=System.nanoTime();
    private final RadarScan scan=new RadarScan(opened);
    private int maximumRange() {return RegionalWeatherClient.radarRange(Math.clamp(data.seaChartRadius(),256,8192));}
    private static Component text(String key,Object...args) {return Component.translatable("radar.sixty_seconds."+key,args);}
    public SeaChartFullScreen(SixtySecondsSeaChartS2CPacket data) {super(text("title"));this.data=data;rebuildIndex();}
    public void refresh(SixtySecondsSeaChartS2CPacket next) {
        if(!next.enabled() || !data.dimension().equals(next.dimension())) {onClose();return;}
        data=next;rebuildIndex();updateVisible();
    }
    private void rebuildIndex() {
        var list=new ArrayList<Target>();var cells=new ArrayList<RadarIndex.Site<Target>>();
        for(var e:data.islands()) {
            var key=new RadarRasterCache.Key(e,data.terrainVersion(),data.seaY());
            var island=RadarRasterCache.metadata(key);
            island.namePrefix=e.namePrefix();island.nameSuffix=e.nameSuffix();island.isEvacuation=e.evacuation();
            var target=new Target(e,key,SixtySecondsIslandGenerator.terrainRadius(island),island.name());
            list.add(target);cells.add(new RadarIndex.Site<>(target,e.centerX(),e.centerZ(),target.extent()));
        }
        if(selected!=null) {var old=selected;selected=list.stream().filter(t->t.entry.id()==old.entry.id() && t.entry.seed()==old.entry.seed()).findFirst().orElse(null);}
        targets=List.copyOf(list);index=new RadarIndex<>(cells);
    }
    @Override public void renderBackground(GuiGraphics g,int x,int y,float partial) {}
    @Override protected void init() {
        panelW=width>=460?164:Math.min(148,Math.max(112,width/3));
        size=Math.max(64,Math.min(height-92,width-panelW-40));
        mapX=Math.max(10,(width-panelW-size-32)/2);mapY=Math.max(36,(height-size)/2-4);
        cx=mapX+size/2;cy=mapY+size/2;radius=size/2-5;
        panelX=mapX+size+14;panelY=mapY;panelW=Math.max(96,width-panelX-12);buttonY=height-29;
        if(!initialized) {var p=Minecraft.getInstance().player;if(p!=null) {view.x=p.getX();view.z=p.getZ();}view.range=Math.min(1024,maximumRange());initialized=true;}
        int bw=Math.max(52,Math.min(94,(width-34)/4));
        addRenderableWidget(Button.builder(text("follow"),b->{following=true;updateVisible();}).bounds(10,buttonY,bw,20).build());
        addRenderableWidget(Button.builder(text("overview"),b->overview()).bounds(16+bw,buttonY,bw,20).build());
        addRenderableWidget(Button.builder(text(animation?"motion_on":"motion_off"),b->{animation=!animation;b.setMessage(text(animation?"motion_on":"motion_off"));}).bounds(22+bw*2,buttonY,bw,20).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(width-bw-10,buttonY,bw,20).build());
        sailButton=addRenderableWidget(Button.builder(text("sail"),b->{
            if(selected!=null && selected.entry.unlocked() && data.teleportAllowed() && Minecraft.getInstance().player!=null && Minecraft.getInstance().player.isCreative() && Minecraft.getInstance().player!=null) {
                Minecraft.getInstance().player.connection.sendCommand("60s island sail "+selected.entry.id());onClose();
            }
        }).bounds(panelX,Math.min(height-80,panelY+148),panelW,20).build());
        sailButton.visible=Minecraft.getInstance().player!=null && Minecraft.getInstance().player.isCreative();
        if(data.teleportAllowed()) returnButton=addRenderableWidget(Button.builder(text("return"),b->{if(canReturn()) ClientPlayNetworking.send(new SixtySecondsSeaChartReturnC2SPacket());})
                .bounds(panelX,Math.min(height-55,panelY+173),panelW,20).build());
        updateVisible();
        if(!initialScanRequested) {
            initialScanRequested=true;
            SixtySecondsClientSeaChart.clearPositions();
            if(scan.completed(System.nanoTime()) && Minecraft.getInstance().getConnection()!=null)
                ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(true));
        }
    }
    private void overview() {
        if(targets.isEmpty()) return;
        double x0=Double.MAX_VALUE,z0=x0,x1=-x0,z1=-x0;
        for(var t:targets) {x0=Math.min(x0,t.entry.centerX()-t.extent);x1=Math.max(x1,t.entry.centerX()+t.extent);z0=Math.min(z0,t.entry.centerZ()-t.extent);z1=Math.max(z1,t.entry.centerZ()+t.extent);}
        following=false;view.x=(x0+x1)/2;view.z=(z0+z1)/2;view.range=Math.min(maximumRange(),Math.max(256,Math.max(x1-x0,z1-z0)*.6));updateVisible();
    }
    @Override public void tick() {
        super.tick();ticks++;
        var mc=Minecraft.getInstance();
        if(mc.level==null || !mc.level.dimension().location().toString().equals(data.dimension())) {onClose();return;}
        if(scan.completed(System.nanoTime()) && mc.getConnection()!=null) ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(true));
        var self=selfContact();
        if(following && self!=null) {view.x=self.x();view.z=self.z();}
        if(view.range>maximumRange()) view.range=Math.max(maximumRange(),view.range*.9);
        if(ticks%5==0) updateVisible();
    }
    private void updateVisible() {visible=index.query(view.x,view.z,view.range,128);}
    private int sx(double x) {return (int)view.screenX(x,cx,radius);}
    private int sy(double z) {return (int)view.screenZ(z,cy,radius);}
    private boolean inside(double x,double y) {return RadarView.inside(x,y,cx,cy,radius);}
    private Target pick(double mx,double my) {
        if(!inside(mx,my)) return null;
        Target result=null;double best=Double.MAX_VALUE;
        for(var t:visible) {
            var e=t.entry;int x=sx(e.centerX()),y=sy(e.centerZ());
            if(!inside(x,y) || !inRange(e.centerX(),e.centerZ())) continue;
            double hit=Math.clamp(t.extent*radius/view.range,9,32),d=(mx-x)*(mx-x)+(my-y)*(my-y);
            if(d<=hit*hit && d<best) {result=t;best=d;}
        }
        return result;
    }
    private boolean inRange(double x,double z) {
        var p=selfContact();double dx=x-(p==null?view.x:p.x()),dz=z-(p==null?view.z:p.z());return dx*dx+dz*dz<=(double)maximumRange()*maximumRange();
    }
    private ResourceLocation texture(Target target) {
        var ready=textures.get(target.key);if(ready!=null) return ready;
        if(uploads>=1) return null;
        var pixels=rasters.request(target.key);if(pixels==null) return null;
        int res=RadarRasterCache.RESOLUTION;
        var image=new NativeImage(res,res,false);
        for(int y=0;y<res;y++) for(int x=0;x<res;x++) image.setPixelRGBA(x,y,pixels[y*res+x]);
        var texture=new DynamicTexture(image);texture.setFilter(true,false);
        var location=ResourceLocation.fromNamespaceAndPath("sixty_seconds","radar/"+Integer.toHexString(System.identityHashCode(this))+"/"+(textureSerial++));
        Minecraft.getInstance().getTextureManager().register(location,texture);textures.put(target.key,location);uploads++;
        while(textures.size()>RadarRasterCache.MAX_CACHED) {var it=textures.entrySet().iterator();var old=it.next();Minecraft.getInstance().getTextureManager().release(old.getValue());it.remove();}
        return location;
    }
    @Override public void render(GuiGraphics g,int mouseX,int mouseY,float partial) {
        g.fill(0,0,width,height,0xff101a19);g.fill(5,5,width-5,height-5,0xff182925);g.renderOutline(5,5,width-10,height-10,0xff56664e);
        g.drawString(font,title,14,14,0xffb9d6ac);g.drawString(font,text(following?"tracking":"manual"),Math.max(140,width-154),14,0xff74ac90);
        g.blit(BACK,mapX,mapY,size,size,0,0,256,256,256,256);
        boolean jammed=RegionalWeatherClient.jammed();
        uploads=0;hovered=jammed?null:pick(mouseX,mouseY);hoveredWeather=pickWeather(mouseX,mouseY);
        double sweep=RadarView.sweep((System.nanoTime()-opened)/1e9);
        g.enableScissor(mapX,mapY,mapX+size,mapY+size);
        weatherLayer(g,sweep,jammed);
        if(!jammed) {
        if(selected!=null) texture(selected); // Selected contact has first access to the upload budget.
        int terrainBodies=0;
        for(var t:visible) {
            var e=t.entry;if(!inRange(e.centerX(),e.centerZ())) continue;
            int x=sx(e.centerX()),y=sy(e.centerZ());int r=Math.max(1,(int)(t.extent*radius/view.range));
            if(x+r<mapX || x-r>mapX+size || y+r<mapY || y-r>mapY+size) continue;
            var tex=terrainBodies++<(selected==null?48:47) || t==selected?texture(t):null;
            if(tex!=null) g.blit(tex,x-r,y-r,r*2,r*2,0,0,128,128,128,128);
            if(inside(x,y)) {
                double angle=Math.atan2(y-cy,x-cx);double echo=animation?RadarView.echo(angle,sweep):1;
                int color=((int)(echo*255)<<24)|0xff5252;
                g.fill(x-1,y-2,x+2,y+3,color);g.fill(x-2,y-1,x+3,y+2,color);
                if(t==selected) g.renderOutline(x-6,y-6,13,13,0xffeddfaa);
            }
        }
        scanMarkers(g);
        } else {
            for(int n=0;n<96;n++) {int hash=n*73428767+(animation?ticks/2:0)*912931;int x=mapX+Math.floorMod(hash^(hash>>>9),size),y=mapY+Math.floorMod(hash*31^(hash>>>5),size);
                g.fill(x,y,x+2,y+1,0x6079a78c);}
        }
        if(animation) for(int trail=0;trail<3;trail++) {
            double a=sweep-trail*.045;double dx=Math.cos(a),dy=Math.sin(a);
            for(int n=0;n<48;n++) {int x=cx+(int)(dx*radius*n/48),y=cy+(int)(dy*radius*n/48);g.fill(x,y,x+2,y+2,((90-trail*25)<<24)|0x6cce83);}
        }
        g.blit(MASK,mapX,mapY,size,size,0,0,256,256,256,256);
        // Only important labels are drawn, with a fixed bound and no per-frame text/layout generation.
        if(showLabels && !jammed) {int count=0;for(var t:visible) if(t==selected || t==hovered || t.entry.evacuation()) {
            int x=sx(t.entry.centerX()),y=sy(t.entry.centerZ());if(!inside(x,y) || !inRange(t.entry.centerX(),t.entry.centerZ()) || ++count>6) continue;
            g.drawCenteredString(font,t.entry.unlocked()?t.name:text("unknown"),x,y+8,0xffc9d4b0);
        }}
        if(showLabels && !jammed) for(var r:RegionalWeatherClient.regions()) {int x=sx(r.x()),y=sy(r.z());if(inside(x,y) && inRange(r.x(),r.z())) g.drawCenteredString(font,WEATHER_NAMES.get(r.type()),x,y-12,weatherColor(r));}
        g.disableScissor();
        g.drawCenteredString(font,Component.literal("N"),cx,mapY-9,0xffa7cfb0);
        g.drawCenteredString(font,text("range",(int)view.range),cx,mapY+size+5,0xff8da68f);
        g.fill(panelX-6,panelY-4,width-10,Math.min(buttonY-6,panelY+size),0xff101f1b);
        renderPanel(g);
        int legendY=panelY+202;
        for(String key:List.of("legend_self","legend_team","legend_other","legend_hazards")) {
            if(legendY+font.lineHeight>=buttonY-6) break;
            line(g,text(key),legendY,key.equals("legend_self")?0xffffffff:key.equals("legend_team")?0xff65ed86:key.equals("legend_other")?0xffffdc62:0xffff5252);legendY+=12;
        }
        sailButton.active=!jammed && selected!=null && selected.entry.unlocked() && data.teleportAllowed() && Minecraft.getInstance().player!=null && Minecraft.getInstance().player.isCreative();
        if(returnButton!=null) returnButton.active=canReturn();
        super.render(g,mouseX,mouseY,partial);
        if(hovered!=null) {
            var hints=new ArrayList<Component>();hints.add(hovered.entry.unlocked()?hovered.name:text("unknown"));hints.add(text("select_hint"));
            var player=Minecraft.getInstance().player;
            if(player!=null) hints.add(Component.translatable("sea.radar.route_estimate",
                    (int)Math.hypot(hovered.entry.centerX()-player.getX(),hovered.entry.centerZ()-player.getZ())));
            g.renderComponentTooltip(font,hints,mouseX,mouseY);
        }
        else if(hoveredWeather!=null && !jammed) {var r=hoveredWeather;g.renderComponentTooltip(font,List.of(WEATHER_NAMES.get(r.type()),text("weather_remaining",(r.remaining()+19)/20),text("weather_danger",r.type().danger),Component.translatable("sea.weather."+r.type().key+".advice")),mouseX,mouseY);}
    }
    private int weatherColor(RegionalWeatherRegion r) {return switch(r.type().danger) {case 0->0xff72dbbc;case 1->0xffe4c879;default->0xffef7772;};}
    private RegionalWeatherRegion pickWeather(double x,double y) {
        if(!inside(x,y)) return null;double wx=view.x+(x-cx)*view.range/radius,wz=view.z+(y-cy)*view.range/radius;
        for(var r:RegionalWeatherClient.regions()) if(r.insideDistance(wx,wz)>=0 && inRange(r.x(),r.z())) return r;return null;
    }
    private void weatherLine(GuiGraphics g,int x0,int y0,int x1,int y1,int color) {
        var pose=g.pose();pose.pushPose();pose.translate(x0,y0,0);
        pose.mulPose(com.mojang.math.Axis.ZP.rotation((float)Math.atan2(y1-y0,x1-x0)));
        g.fill(0,-1,Math.max(1,(int)Math.ceil(Math.hypot(x1-x0,y1-y0))),1,color);pose.popPose();
    }
    private void weatherLayer(GuiGraphics g,double sweep,boolean jammed) {
        for(var r:RegionalWeatherClient.regions()) {
            if(jammed && r.type()!=RegionalWeatherType.THUNDERZONE || !inRange(r.x(),r.z())) continue;
            int x=sx(r.x()),y=sy(r.z()),screenRadius=(int)Math.ceil(r.radius()*radius/view.range);
            if(x+screenRadius<mapX || x-screenRadius>mapX+size || y+screenRadius<mapY || y-screenRadius>mapY+size) continue;
            double echo=animation?RadarView.echo(Math.atan2(y-cy,x-cx),sweep):1;int color=((int)(echo*220+35)<<24)|(weatherColor(r)&0xffffff);
            if(!jammed && r.type()!=RegionalWeatherType.SQUALL_LINE && !r.type().anchored()) {
                int rows=Math.min(48,Math.max(1,screenRadius/2));
                for(int n=0;n<rows;n++) {double dy=(n+.5)*2/rows-1;int span=(int)(screenRadius*Math.sqrt(1-dy*dy)),fy=y+(int)(screenRadius*dy);g.fill(x-span,fy,x+span+1,fy+1,0x204dbfb2);}
            }
            int segments=screenRadius<24?16:48;
            for(int ring=0;ring<(r.type().anchored()?2:1);ring++) {
                var previous=r.boundary(0,ring==1);
                for(int n=1;n<=segments;n++) {var next=r.boundary(n/(double)segments,ring==1);weatherLine(g,sx(previous.x),sy(previous.z),sx(next.x),sy(next.z),color);previous=next;}
            }
            if(r.type()==RegionalWeatherType.REEF_BREAKERS) for(double end:new double[]{0,1}) {var a=r.boundary(end,false);var b=r.boundary(end,true);weatherLine(g,sx(a.x),sy(a.z),sx(b.x),sy(b.z),0xff8af5d6);}
            if(inside(x,y)) {g.renderOutline(x-3,y-3,7,7,color);
                if(r.type()==RegionalWeatherType.GALE || r.type()==RegionalWeatherType.SQUALL_LINE) {var wind=r.wind();weatherLine(g,x,y,x+(int)(wind.x*16),y+(int)(wind.z*16),color);}}
        }
    }
    private SixtySecondsSeaChartPositionsS2CPacket.Contact selfContact() {
        return SixtySecondsClientSeaChart.self();
    }
    private void scanMarkers(GuiGraphics g) {
        var pos=SixtySecondsClientSeaChart.positions();
        if(pos!=null) {
            if(pos.hasShelter()) marker(g,pos.shelterX(),pos.shelterZ(),0xff65ed86,5);
            // Hazards and boats first; players on deck retain a readable arrow above their vessel.
            for(var c:pos.contacts()) if(c.kind()!=SixtySecondsSeaChartPositionsS2CPacket.Kind.PLAYER) contactIcon(g,c);
            for(var c:pos.contacts()) if(c.kind()==SixtySecondsSeaChartPositionsS2CPacket.Kind.PLAYER) contactIcon(g,c);
        }
        if(cachedArrivalPos!=null) marker(g,cachedArrivalPos.getX(),cachedArrivalPos.getZ(),0xffe8c77e,4);
    }
    private void contactIcon(GuiGraphics g,SixtySecondsSeaChartPositionsS2CPacket.Contact c) {
        int x=sx(c.x()),y=sy(c.z()),color=c.color();if(!inside(x,y) || !inRange(c.x(),c.z())) return;
        var pose=g.pose();pose.pushPose();pose.translate(x,y,0);
        switch(c.kind()) {
            case PLAYER -> {
                pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(c.yaw()+180));
                for(int row=-8;row<=4;row++) {int half=(row+8)/4;g.fill(-half,row,half+1,row+1,color);}
            }
            case BOAT -> {
                // Bow, wide hull, cabin and waterline form a distinct 13 x 15 boat silhouette.
                g.fill(-1,-7,2,-5,color);g.fill(-4,-5,5,5,color);g.fill(-6,-2,7,3,color);
                g.fill(-2,-3,3,2,0xff14271f);g.fill(-4,6,5,8,color);
            }
            case EVENT -> {g.fill(-1,-7,2,2,color);g.fill(-1,4,2,7,color);}
            case BOSS -> {
                // Crown above a skull; dark eyes remain legible against bright echoes.
                g.fill(-5,-7,-3,-3,color);g.fill(-1,-9,2,-3,color);g.fill(4,-7,6,-3,color);
                g.fill(-5,-4,6,4,color);g.fill(-3,4,4,7,color);
                g.fill(-3,-1,-1,2,0xff281818);g.fill(2,-1,4,2,0xff281818);g.fill(0,4,1,7,0xff281818);
            }
        }
        pose.popPose();
    }
    private void marker(GuiGraphics g,int wx,int wz,int color,int r) {
        int x=sx(wx),y=sy(wz);if(inside(x,y) && inRange(wx,wz)) {g.renderOutline(x-r,y-r,r*2+1,r*2+1,color);}
    }
    private void line(GuiGraphics g,Component value,int y,int color) {
        g.drawString(font,font.plainSubstrByWidth(value.getString(),panelW-4),panelX,y,color);
    }
    private void renderPanel(GuiGraphics g) {
        if(RegionalWeatherClient.jammed()) {line(g,text("jammed"),panelY+8,0xffef9c7d);
            var lines=font.split(text("jammed_advice"),panelW-4);for(int i=0;i<Math.min(5,lines.size());i++) g.drawString(font,lines.get(i),panelX,panelY+28+i*12,0xffadbcaa);return;}
        int y=panelY+4;line(g,text("contacts",visible.size()),y,0xff9ac6a3);y+=18;
        Target t=selected!=null?selected:hovered;
        if(t==null) {
            var weather=RegionalWeatherClient.regions().stream().filter(r->r.id()==selectedWeather).findFirst().orElse(hoveredWeather);
            if(weather==null) line(g,text("select_hint"),y,0xff869f8e);
            else {line(g,WEATHER_NAMES.get(weather.type()),y,weatherColor(weather));line(g,text("weather_remaining",(weather.remaining()+19)/20),y+16,0xff9abeb0);
                line(g,text("weather_danger",weather.type().danger),y+30,weatherColor(weather));
                var advice=font.split(Component.translatable("sea.weather."+weather.type().key+".advice"),panelW-4);
                for(int i=0;i<Math.min(4,advice.size());i++) g.drawString(font,advice.get(i),panelX,y+47+i*11,0xffa4b5a6);}
        }
        else {
            var e=t.entry;line(g,e.unlocked()?t.name:text("unknown"),y,0xffd8d9b5);y+=15;
            if(e.unlocked()) {line(g,text(e.evacuation()?"evacuation":"danger",e.level()),y,DANGER[Math.clamp(e.level(),1,5)-1]);y+=14;}
            var p=Minecraft.getInstance().player;
            if(p!=null) {double dx=e.centerX()-p.getX(),dz=e.centerZ()-p.getZ();line(g,text("distance",(int)Math.hypot(dx,dz)),y,0xff9abeb0);y+=14;line(g,text("bearing",(int)RadarView.bearing(dx,dz)),y,0xff9abeb0);y+=14;}
            line(g,text(e.visited()?"visited":"unvisited"),y,0xff7f9e88);y+=14;
            if(e.unlocked()) line(g,Component.literal(e.centerX()+", "+e.centerZ()),y,0xff7f9e88);
        }
        int statusY=Math.min(buttonY-20,panelY+126);
        line(g,text(rasters.pending()>0?"acquiring":"ready"),statusY,0xff6e9c7d);
        if(!data.teleportAllowed()) line(g,text("manual_navigation"),statusY+13,0xffcab67d);
    }
    private boolean canReturn() {
        var p=Minecraft.getInstance().player;
        return !RegionalWeatherClient.jammed() && p!=null && data.teleportAllowed() && cachedArrivalPos!=null && SixtySecondsSearchZonesClient.isInSearchZone()
                && !SixtySecondsCombatClient.isInCombat() && p.blockPosition().distSqr(cachedArrivalPos)<=16*16;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(super.mouseClicked(x,y,button)) return true;
        if(button==0 && inside(x,y)) {dragging=true;moved=false;pressX=(int)x;pressY=(int)y;pressWorldX=view.x;pressWorldZ=view.z;return true;}
        if(button==1 && inside(x,y)) {selected=null;selectedWeather=-1;return true;}return false;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(dragging && button==0) {
            if(Math.hypot(x-pressX,y-pressY)>3) {moved=true;following=false;}
            if(moved) {view.x=pressWorldX-(x-pressX)*view.range/radius;view.z=pressWorldZ-(y-pressY)*view.range/radius;updateVisible();}return true;
        }return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if(dragging && button==0) {dragging=false;if(!moved && !RegionalWeatherClient.jammed()) {selected=pick(x,y);var weather=pickWeather(x,y);selectedWeather=selected==null && weather!=null?weather.id():-1;}return true;}return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical) {
        if(!inside(x,y)) return super.mouseScrolled(x,y,horizontal,vertical);
        following=false;view.zoom(vertical,x,y,cx,cy,radius,maximumRange());updateVisible();return true;
    }
    @Override public boolean keyPressed(int key,int scan,int modifiers) {
        if(key==80) {following=true;return true;}if(key==82) {overview();return true;}
        if(key==76) {showLabels=!showLabels;return true;}return super.keyPressed(key,scan,modifiers);
    }
    @Override public void removed() {
        var player=Minecraft.getInstance().player;
        if(player!=null) net.exmo.sixty_seconds.content.item.SeaChartItem.startRadarCooldown(player);
        if(Minecraft.getInstance().getConnection()!=null) ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(false));
        rasters.close();for(var texture:textures.values()) Minecraft.getInstance().getTextureManager().release(texture);textures.clear();super.removed();
    }
    @Override public boolean isPauseScreen() {return false;}
}

