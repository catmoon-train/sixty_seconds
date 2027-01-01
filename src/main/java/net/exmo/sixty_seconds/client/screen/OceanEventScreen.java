package net.exmo.sixty_seconds.client.screen;

import net.exmo.sixty_seconds.network.OceanEventPackets;
import net.exmo.sixty_seconds.logic.OceanEventDefinition;
import net.exmo.sixty_seconds.logic.OceanCooperativeWork;
import net.exmo.sixty_seconds.bridge.fabric.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** 一页显示目标、线索、可拒绝选择和当前状态；不暴露服务端配额实现细节。 */
public final class OceanEventScreen extends Screen {
    private final OceanEventPackets.Open data;private int x,y,w,panelHeight,storyBottom,scroll,maxScroll;
    public OceanEventScreen(OceanEventPackets.Open data) {
        super(Component.translatable(String.format(java.util.Locale.ROOT,"sea.event.e%03d.name",data.event())));this.data=data;
    }
    private void send(int action,int choice) {
        ClientPlayNetworking.send(new OceanEventPackets.Action(data.entity(),action,choice));
        if(action==2 || action==3) onClose();
    }
    @Override protected void init() {
        w=Math.min(500,width-24);panelHeight=Math.min(370,height-12);x=(width-w)/2;y=Math.max(6,(height-panelHeight)/2);
        int bottom=y+panelHeight-76;storyBottom=bottom-36;
        if(data.operation()>=OceanCooperativeWork.WORK) {
            bottom-=24;storyBottom=bottom-36;
            if(data.operation()==OceanCooperativeWork.VALVE) {
                for(int i=0;i<3;i++) {int choice=i;addRenderableWidget(Button.builder(Component.translatable("sea.play.control",i+1),b->send(7,choice))
                        .bounds(x+12+i*(w-24)/3,bottom,(w-30)/3,20).build());}
            } else {
                var start=addRenderableWidget(Button.builder(Component.translatable("sea.coop.start"),b->send(7,0)).bounds(x+12,bottom,w-24,20).build());
                start.active=data.operation()==OceanCooperativeWork.WORK;
            }
            addRenderableWidget(Button.builder(Component.translatable("sea.coop.cancel"),b->send(8,0)).bounds(x+12,bottom+24,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("sea.coop.refresh"),b->send(9,0)).bounds(x+18+(w-30)/2,bottom+24,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("sea.ui.shelter"),b->send(1,0)).bounds(x+12,bottom+48,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("sea.ui.leave"),b->send(3,0)).bounds(x+18+(w-30)/2,bottom+48,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("sea.play.exterior_only"),b->send(4,0)).bounds(x+12,bottom+72,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+18+(w-30)/2,bottom+72,(w-30)/2,20).build());
            return;
        }
        if(data.operation()<0) {
            addRenderableWidget(Button.builder(Component.translatable("sea.ui.join"),b->send(6,0)).bounds(x+12,bottom,w-24,20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+12,bottom+24,w-24,20).build());
            return;
        }
        if(data.completed()>=data.total()) {
            addRenderableWidget(Button.builder(Component.translatable(data.claimed()?"sea.ui.finished":"sea.ui.claim"),b->send(2,0))
                    .bounds(x+12,bottom,w-24,20).build());
        } else if((data.event()==71 && data.operation()==OceanEventDefinition.Operation.CHOOSE.ordinal())
                || (data.event()==80 && data.operation()==OceanEventDefinition.Operation.NEGOTIATE.ordinal())
                || (data.event()==48 && data.operation()==OceanEventDefinition.Operation.NAVIGATE.ordinal())
                || (data.event()==47 && data.operation()==OceanEventDefinition.Operation.NEGOTIATE.ordinal())) {
            String prefix="sea.branch."+(data.event()==71?"route_choice.":data.event()==80?"trial_choice.":data.event()==48?"blockade_choice.":"rivalry_choice.");
            for(int i=0;i<2;i++) {int choice=i;addRenderableWidget(Button.builder(Component.translatable(prefix+i),b->send(0,choice))
                    .bounds(x+12+i*(w-24)/2,bottom,(w-30)/2,20).build());}
        } else if((data.event()==78 || data.event()==79 || data.event()==20) && data.operation()==OceanEventDefinition.Operation.DECODE.ordinal()
                || data.event()==99 && data.operation()==OceanEventDefinition.Operation.VALVE.ordinal()) {
            String key=data.event()==78?"sonar_ping":data.event()==79?"calibrate":data.event()==20?"deliver":"rescue_source";
            addRenderableWidget(Button.builder(Component.translatable("sea.branch."+key),b->send(0,0)).bounds(x+12,bottom,w-24,20).build());
        } else if(data.event()==99 && data.operation()==OceanEventDefinition.Operation.DECODE.ordinal()) {
            for(int i=0;i<3;i++) {int choice=i;addRenderableWidget(Button.builder(Component.translatable("sea.branch.source."+i),b->send(0,choice))
                    .bounds(x+12+i*(w-24)/3,bottom,(w-30)/3,20).build());}
        } else if(data.event()==25 && data.operation()==OceanEventDefinition.Operation.TRADE.ordinal()) {
            addRenderableWidget(Button.builder(Component.translatable("sea.ui.proceed"),b->send(0,0)).bounds(x+12,bottom,w-24,20).build());
        } else if(data.event()==32 && data.operation()==OceanEventDefinition.Operation.CHOOSE.ordinal()
                || data.event()==25 && data.operation()==OceanEventDefinition.Operation.RESCUE.ordinal()
                || data.event()==28 && data.operation()==OceanEventDefinition.Operation.TRADE.ordinal()) {
            String prefix=data.event()==32?"sea.service.load.":data.event()==25?"sea.service.treat.":"sea.service.bid.";
            for(int i=0;i<3;i++) {int choice=i;addRenderableWidget(Button.builder(Component.translatable(prefix+i),b->send(0,choice))
                    .bounds(x+12+i*(w-24)/3,bottom,(w-30)/3,20).build());}
        } else if(data.operation()==OceanEventDefinition.Operation.DECODE.ordinal() || data.operation()==OceanEventDefinition.Operation.VALVE.ordinal() || data.operation()==OceanEventDefinition.Operation.SORT.ordinal() || data.operation()==OceanEventDefinition.Operation.TRADE.ordinal()) {
            String label=data.operation()==OceanEventDefinition.Operation.TRADE.ordinal()?"sea.play.buy":data.operation()==OceanEventDefinition.Operation.VALVE.ordinal()?"sea.play.control":data.operation()==OceanEventDefinition.Operation.SORT.ordinal()?"sea.play.compartment":"sea.ui.code";
            for(int i=0;i<3;i++) {int choice=i;addRenderableWidget(Button.builder(Component.translatable(label,i+1),b->send(0,choice))
                    .bounds(x+12+i*(w-24)/3,bottom,(w-30)/3,20).build());}
        } else if(data.operation()==OceanEventDefinition.Operation.CHOOSE.ordinal() || data.operation()==OceanEventDefinition.Operation.NEGOTIATE.ordinal() || data.operation()==OceanEventDefinition.Operation.ESCORT.ordinal() || data.operation()==OceanEventDefinition.Operation.RESCUE.ordinal() || data.operation()==OceanEventDefinition.Operation.REPAIR.ordinal() || data.operation()==OceanEventDefinition.Operation.POWER.ordinal() || data.operation()==OceanEventDefinition.Operation.OBSERVE.ordinal() && (data.event()==64 || data.event()==65)) {
            boolean negotiation=data.operation()==OceanEventDefinition.Operation.NEGOTIATE.ordinal() && data.event()>=41 && data.event()<=50;
            boolean escort=data.operation()==OceanEventDefinition.Operation.ESCORT.ordinal();
            boolean lure=data.operation()==OceanEventDefinition.Operation.OBSERVE.ordinal() && (data.event()==64 || data.event()==65);
            addRenderableWidget(Button.builder(Component.translatable(negotiation?"sea.play.fight":escort?"sea.play.escort":"sea.ui.accept"),b->send(0,0)).bounds(x+12,bottom,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable(lure?"sea.play.lure":negotiation?(data.event()==49?"sea.play.ransom":"sea.play.negotiate"):escort?"sea.play.report":"sea.ui.alternative"),b->send(0,1)).bounds(x+18+(w-30)/2,bottom,(w-30)/2,20).build());
        } else addRenderableWidget(Button.builder(Component.translatable("sea.ui.proceed"),b->send(0,0)).bounds(x+12,bottom,w-24,20).build());
        addRenderableWidget(Button.builder(Component.translatable(data.event()==33?"sea.service.free_repair":"sea.ui.shelter"),b->send(data.event()==33?5:1,0)).bounds(x+12,bottom+24,(w-30)/2,20).build());
        addRenderableWidget(Button.builder(Component.translatable("sea.ui.leave"),b->send(3,0)).bounds(x+18+(w-30)/2,bottom+24,(w-30)/2,20).build());
        if(data.event()<41 || data.event()>50) {
            addRenderableWidget(Button.builder(Component.translatable("sea.play.exterior_only"),b->send(4,0)).bounds(x+12,bottom+48,(w-30)/2,20).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+18+(w-30)/2,bottom+48,(w-30)/2,20).build());
        } else addRenderableWidget(Button.builder(Component.translatable("gui.done"),b->onClose()).bounds(x+12,bottom+48,w-24,20).build());
    }
    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(x,y,x+w,y+panelHeight,0xf018242a);g.renderOutline(x,y,w,panelHeight,0xff809e9b);
        g.drawCenteredString(font,title,width/2,y+12,0xffe6d6ac);
        int top=y+34,cursor=top-scroll;
        String story=Component.translatable(String.format(java.util.Locale.ROOT,"sea.event.e%03d.story",data.event())).getString();
        String text=story+"\n\n"+Component.translatable(data.objective()).getString()+"\n"+data.detail().getString();
        var lines=font.split(Component.literal(text),w-34);
        maxScroll=Math.max(0,lines.size()*(font.lineHeight+2)-(storyBottom-top));scroll=Math.min(scroll,maxScroll);
        g.enableScissor(x+8,top,x+w-8,storyBottom);
        for(var line:lines) {g.drawString(font,line,x+12,cursor,0xffd0ddd5);cursor+=font.lineHeight+2;}
        g.disableScissor();
        if(maxScroll>0) {
            int track=storyBottom-top,thumb=Math.max(12,track*track/(track+maxScroll));
            int offset=(track-thumb)*scroll/Math.max(1,maxScroll);
            g.fill(x+w-8,top,x+w-5,storyBottom,0xff2d4148);g.fill(x+w-8,top+offset,x+w-5,top+offset+thumb,0xffa8b7a1);
        }
        g.drawString(font,Component.translatable(data.objective()),x+12,storyBottom+4,0xffe6d6ac);
        if(data.progress()>0) g.drawString(font,Component.translatable("sea.ui.working",data.progress()),x+12,storyBottom+17,0xff8ed2bb);
        else if(data.wave()>0) g.drawString(font,Component.translatable("sea.ui.status",data.completed(),data.total(),data.wave(),data.waves()),x+12,storyBottom+17,0xffb6c9c9);
        super.render(g,mx,my,partial);
    }
    @Override public boolean mouseScrolled(double mx,double my,double horizontal,double vertical) {
        if(mx>=x && mx<=x+w && my>=y+34 && my<=storyBottom) {scroll=Math.max(0,Math.min(maxScroll,scroll-(int)(vertical*24)));return true;}
        return super.mouseScrolled(mx,my,horizontal,vertical);
    }
    @Override public boolean isPauseScreen() {return false;}
}
