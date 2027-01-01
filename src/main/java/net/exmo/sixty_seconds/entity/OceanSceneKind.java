package net.exmo.sixty_seconds.entity;

/** 场景身份使用稳定名称保存，多个事件共用少量实体和烘焙模型。 */
public enum OceanSceneKind {
    FLOTSAM(false,2.6F,.7F), CONTAINER(false,2.8F,1.8F), WRECK(true,4,2.2F),
    LIFERAFT(false,2.8F,1), MERCHANT(true,3,2.3F), WORKBOAT(true,3,2.4F),
    BUOY(false,1.1F,2.8F), PLATFORM(false,4,1), LAB(true,3,2.8F),
    PIRATE_SKIFF(true,2.5F,1.6F), RAIDER(true,3,2.2F), FLAGSHIP(true,4,3),
    TRANSPORT(true,4,2.7F), MINE(false,1.2F,1.3F), DRONE(false,1.6F,.8F),
    CAGE(false,3,2.2F), FAUNA(false,2,1), BEACON(false,1.2F,3),
    THERMAL(false,3,2.6F), SIGNAL(false,2,2.6F),
    ARROW(false,1.4F,2.8F), CARCASS(false,4,2.2F);
    public final boolean ship; public final float width,height;
    OceanSceneKind(boolean ship,float width,float height) {this.ship=ship;this.width=width;this.height=height;}
    public String key() {return name().toLowerCase(java.util.Locale.ROOT);}
    public static OceanSceneKind from(String name) {
        for(var kind:values()) if(kind.key().equals(name)) return kind;
        return FLOTSAM;
    }
}
