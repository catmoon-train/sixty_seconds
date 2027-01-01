package net.exmo.sixty_seconds.client.screen;

import com.mojang.blaze3d.platform.NativeImage;
import net.exmo.sixty_seconds.client.SixtySecondsClientSeaChart;
import net.exmo.sixty_seconds.client.radar.*;
import net.exmo.sixty_seconds.island.*;
import net.exmo.sixty_seconds.network.*;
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

/** Navigation radar: bounded asynchronous coastlines, one upload/frame, static CRT overlay and live echoes. */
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
    private int mapX,mapY,size,cx,cy,radius,panelX,panelY,panelW,ticks,uploads,textureSerial;
    private int pressX,pressY,buttonY;
    private boolean following=true,dragging,moved,initialized;
    private static boolean animation=true,showLabels=true;
    private double pressWorldX,pressWorldZ;
    private Button sailButton,returnButton;
    private final long opened=System.nanoTime();
    private int maximumRange() {return Math.clamp(data.seaChartRadius(),256,8192);}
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
            if(selected!=null && selected.entry.unlocked() && data.teleportAllowed() && Minecraft.getInstance().player!=null) {
                Minecraft.getInstance().player.connection.sendCommand("60s island sail "+selected.entry.id());onClose();
            }
        }).bounds(panelX,Math.min(height-80,panelY+148),panelW,20).build());
        if(data.teleportAllowed()) returnButton=addRenderableWidget(Button.builder(text("return"),b->{if(canReturn()) ClientPlayNetworking.send(new SixtySecondsSeaChartReturnC2SPacket());})
                .bounds(panelX,Math.min(height-55,panelY+173),panelW,20).build());
        updateVisible();
        if(Minecraft.getInstance().getConnection()!=null) ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(true));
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
        if(ticks%100==0 && mc.getConnection()!=null) ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(true));
        if(following && mc.player!=null) {view.x=mc.player.getX();view.z=mc.player.getZ();}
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
        var p=Minecraft.getInstance().player;if(p==null) return true;double dx=x-p.getX(),dz=z-p.getZ();return dx*dx+dz*dz<=(double)maximumRange()*maximumRange();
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
        uploads=0;hovered=pick(mouseX,mouseY);
        double sweep=RadarView.sweep((System.nanoTime()-opened)/1e9);
        g.enableScissor(mapX,mapY,mapX+size,mapY+size);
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
                int color=!e.unlocked()?0xff496454:e.evacuation()?0xffe7cd77:DANGER[Math.clamp(e.level(),1,5)-1];
                color=((int)(echo*255)<<24)|(color&0xffffff);g.fill(x-2,y-2,x+3,y+3,color);
                if(t==selected) g.renderOutline(x-6,y-6,13,13,0xffeddfaa);
            }
        }
        liveMarkers(g);
        if(animation) for(int trail=0;trail<3;trail++) {
            double a=sweep-trail*.045;double dx=Math.cos(a),dy=Math.sin(a);
            for(int n=0;n<48;n++) {int x=cx+(int)(dx*radius*n/48),y=cy+(int)(dy*radius*n/48);g.fill(x,y,x+2,y+2,((90-trail*25)<<24)|0x6cce83);}
        }
        g.blit(MASK,mapX,mapY,size,size,0,0,256,256,256,256);
        // Only important labels are drawn, with a fixed bound and no per-frame text/layout generation.
        if(showLabels) {int count=0;for(var t:visible) if(t==selected || t==hovered || t.entry.evacuation()) {
            int x=sx(t.entry.centerX()),y=sy(t.entry.centerZ());if(!inside(x,y) || !inRange(t.entry.centerX(),t.entry.centerZ()) || ++count>8) continue;
            g.drawCenteredString(font,t.entry.unlocked()?t.name:text("unknown"),x,y+8,0xffc9d4b0);
        }}
        g.disableScissor();
        g.drawCenteredString(font,Component.literal("N"),cx,mapY-9,0xffa7cfb0);
        g.drawCenteredString(font,text("range",(int)view.range),cx,mapY+size+5,0xff8da68f);
        g.fill(panelX-6,panelY-4,width-10,Math.min(buttonY-6,panelY+size),0xff101f1b);
        renderPanel(g);
        sailButton.active=selected!=null && selected.entry.unlocked() && data.teleportAllowed();
        if(returnButton!=null) returnButton.active=canReturn();
        super.render(g,mouseX,mouseY,partial);
        if(hovered!=null) g.renderComponentTooltip(font,List.of(hovered.entry.unlocked()?hovered.name:text("unknown"),text("select_hint")),mouseX,mouseY);
    }
    private void liveMarkers(GuiGraphics g) {
        var p=Minecraft.getInstance().player;if(p==null) return;
        int px=sx(p.getX()),py=sy(p.getZ());
        if(inside(px,py)) {
            g.fill(px-3,py-3,px+4,py+4,0xffe1ead2);
            double a=Math.toRadians(p.getYRot()+90);for(int n=4;n<13;n++) {int x=px+(int)(Math.cos(a)*n),y=py+(int)(Math.sin(a)*n);g.fill(x,y,x+2,y+2,0xffdcebd2);}
        }
        var pos=SixtySecondsClientSeaChart.positions();
        if(pos!=null) {
            if(pos.hasShelter()) marker(g,pos.shelterX(),pos.shelterZ(),0xffa9da7b,5);
            for(var mate:pos.mates()) marker(g,mate.x(),mate.z(),mate.downed()?0xffef776b:0xff7bd5d6,3);
        }
        if(cachedArrivalPos!=null) marker(g,cachedArrivalPos.getX(),cachedArrivalPos.getZ(),0xffe8c77e,4);
    }
    private void marker(GuiGraphics g,int wx,int wz,int color,int r) {
        int x=sx(wx),y=sy(wz);if(inside(x,y) && inRange(wx,wz)) {g.renderOutline(x-r,y-r,r*2+1,r*2+1,color);}
    }
    private void line(GuiGraphics g,Component value,int y,int color) {
        g.drawString(font,font.plainSubstrByWidth(value.getString(),panelW-4),panelX,y,color);
    }
    private void renderPanel(GuiGraphics g) {
        int y=panelY+4;line(g,text("contacts",visible.size()),y,0xff9ac6a3);y+=18;
        Target t=selected!=null?selected:hovered;
        if(t==null) {line(g,text("select_hint"),y,0xff869f8e);}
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
        return p!=null && data.teleportAllowed() && cachedArrivalPos!=null && SixtySecondsSearchZonesClient.isInSearchZone()
                && !SixtySecondsCombatClient.isInCombat() && p.blockPosition().distSqr(cachedArrivalPos)<=16*16;
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        if(super.mouseClicked(x,y,button)) return true;
        if(button==0 && inside(x,y)) {dragging=true;moved=false;pressX=(int)x;pressY=(int)y;pressWorldX=view.x;pressWorldZ=view.z;return true;}
        if(button==1 && inside(x,y)) {selected=null;return true;}return false;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy) {
        if(dragging && button==0) {
            if(Math.hypot(x-pressX,y-pressY)>3) {moved=true;following=false;}
            if(moved) {view.x=pressWorldX-(x-pressX)*view.range/radius;view.z=pressWorldZ-(y-pressY)*view.range/radius;updateVisible();}return true;
        }return super.mouseDragged(x,y,button,dx,dy);
    }
    @Override public boolean mouseReleased(double x,double y,int button) {
        if(dragging && button==0) {dragging=false;if(!moved) selected=pick(x,y);return true;}return super.mouseReleased(x,y,button);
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
        if(Minecraft.getInstance().getConnection()!=null) ClientPlayNetworking.send(new SixtySecondsSeaChartWatchC2SPacket(false));
        rasters.close();for(var texture:textures.values()) Minecraft.getInstance().getTextureManager().release(texture);textures.clear();super.removed();
    }
    @Override public boolean isPauseScreen() {return false;}
}

