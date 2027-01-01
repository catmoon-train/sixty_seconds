package net.exmo.sixty_seconds.client.weather;

import net.exmo.sixty_seconds.weather.*;
import javax.imageio.ImageIO;

/** Bounds, distant LOD, movement reuse and finite geometry for every regional weather shape. */
public final class RegionalCloudCheck {
    public static void main(String[] args) throws Exception {
        int meshes=0,vertices=0;
        for(var type:RegionalWeatherType.values()) for(int radius:new int[]{32,64,128})
            for(int quality=0;quality<=3;quality++) {
                var region=new RegionalWeatherRegion(1,type,120,81,-300,radius,400,4000,type.warning,73,.08F,.02F,1,false);
                var mesh=RegionalCloudMesh.get(region,quality);
                require(!mesh.vertices().isEmpty() && mesh.vertices().size()%4==0,"empty cloud");
                require(mesh.patches()==RegionalCloudMesh.patchBudget(quality),"unbounded cloud patches");
                require(mesh.vertices().size()<=RegionalCloudMesh.vertexBudget(quality),"vertex budget");
                require(mesh==RegionalCloudMesh.get(region.predict(20),quality),"moving weather rebuilt cloud mesh");
                for(var vertex:mesh.vertices()) {
                    require(Float.isFinite(vertex.x()+vertex.y()+vertex.z()+vertex.u()+vertex.v()),"invalid vertex");
                    require(vertex.y()>=1 && vertex.y()<=120,"cloud outside sea-relative altitude bounds");
                    if(type==RegionalWeatherType.SEA_FOG) require(vertex.y()<=16,"sea fog floated at storm-cloud altitude");
                    if(type==RegionalWeatherType.GEOTHERMAL_STEAM) require(vertex.y()<=45,"steam detached from its surface source");
                    if(type==RegionalWeatherType.CYCLONE) require(vertex.y()>=82,"cyclone cloud base");
                    require(Math.hypot(vertex.x(),vertex.z())<=radius+24,"cloud exaggerates weather boundary");
                    require(vertex.shade()>=.5 && vertex.shade()<=1,"invalid lighting");
                    if(type==RegionalWeatherType.SQUALL_LINE) {
                        double a=region.angle(),across=-vertex.x()*Math.sin(a)+vertex.z()*Math.cos(a);
                        require(Math.abs(across)<=7.01,"squall cloud widened into a disk");
                    }
                    if(type.anchored()) require(Math.hypot(vertex.x(),vertex.z())>=radius-24.01,"ring cloud filled safe island interior");
                }
                require(RegionalCloudMesh.cacheSize()<=8,"unbounded mesh cache");
                require(RegionalCloudMesh.appearance(region.visibility(false,true))==0,"suppressed cloud");
                meshes++;vertices+=mesh.vertices().size();
            }
        for(int q=0;q<=3;q++) {
            require(RegionalCloudMesh.quality(q,100)==q,"near quality setting");
            require(RegionalCloudMesh.quality(q,300)<=1 && RegionalCloudMesh.quality(q,600)==0,"missing distance LOD");
        }
        var warning=new RegionalWeatherRegion(1,RegionalWeatherType.RAINSTORM,0,81,0,64,60,4000,200,0,0,0,1,false);
        require(warning.strength()==0 && RegionalCloudMesh.appearance(warning)>0,"warning cloud invisible");
        try(var stream=RegionalCloudCheck.class.getResourceAsStream("/assets/sixty_seconds/textures/environment/regional_clouds.png")) {
            require(stream!=null,"missing cloud atlas");var texture=ImageIO.read(stream);
            require(texture.getWidth()==64 && texture.getHeight()==64 && texture.getColorModel().hasAlpha(),"cloud atlas size");
        }
        RegionalCloudMesh.clear();require(RegionalCloudMesh.cacheSize()==0,"world cleanup");
        System.out.println("RegionalCloudCheck passed: meshes="+meshes+", vertices="+vertices+", distant LOD and warning clouds");
    }
    private static void require(boolean value,String message) {if(!value) throw new AssertionError(message);}
}
