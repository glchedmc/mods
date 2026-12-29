package dev.glchd.returningchunks;
import dev.glchd.returningchunks.core.Config.Anchor;
import dev.glchd.returningchunks.core.*;
import java.util.*;
import net.minecraft.core.*;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.*;
import static dev.glchd.returningchunks.ChallengeMod.*;

public final class Challenge {

static DustParticleOptions dust(int color){return new DustParticleOptions(color&0xFFFFFF,1.2f);}
static void overlay(ServerPlayer p,String text){p.sendOverlayMessage(Component.literal(text));}
static String dimOf(Level l){return l.dimension().identifier().toString();}
static boolean boss(Entity e){
 String id=entityId(e);
 return id.equals("minecraft:ender_dragon")||id.equals("minecraft:wither")||id.equals("minecraft:elder_guardian")||id.equals("minecraft:warden");
}
static Entity findEntity(UUID id){
 if(server()==null)return null;
 return findLoaded(id);
}
static Entity findLoaded(UUID id){
 for(ServerLevel l:server().getAllLevels()){
  Entity e=l.getEntity(id);
  if(e!=null)return e;
 }
 return null;
}
static Vec3 flat(Vec3 from,Vec3 to){
 Vec3 d=new Vec3(to.x-from.x,0,to.z-from.z);
 return d.lengthSqr()<1e-6?new Vec3(1,0,0):d.normalize();
}

static long duration(ServerPlayer p){return Logic.duration(c().interval,intensity(p));}
static Config.Anchor anchor(ServerPlayer p){
 String key=p.getUUID().toString();
 Config.Anchor a=c().savedData.get(key);
 if(a==null||!a.dim.equals(dimOf(p.level()))){
  a=new Config.Anchor();c().savedData.put(key,a);mark(p,a,false);
 }
 return a;
}
static void mark(ServerPlayer p,Config.Anchor a,boolean moved){
 a.dim=dimOf(p.level());
 a.x=Math.floorDiv(p.blockPosition().getX(),16);
 a.z=Math.floorDiv(p.blockPosition().getZ(),16);
 a.y=p.blockPosition().getY();
 a.remaining=duration(p);a.overdue=0;a.left=false;a.kills=0;a.blocks=0;a.movePending=false;
 Vec3 center=center(a);
 drawArea(p.level(),p,a);
 sound(p.level(),p.position(),SoundEvents.BEACON_ACTIVATE,moved?1.4f:1f);
 particles(p.level(),ParticleTypes.END_ROD,center.x,center.y+1,center.z,12,.5);
 overlay(p,(moved?"New return area marked":"Return area marked")+" at X "+(int)Math.floor(center.x)+" Z "+(int)Math.floor(center.z));
}
static Vec3 center(Config.Anchor a){return new Vec3(a.x*16+8,a.y,a.z*16+8);}
static boolean inside(ServerPlayer p,Config.Anchor a){
 int cx=Math.floorDiv(p.blockPosition().getX(),16),cz=Math.floorDiv(p.blockPosition().getZ(),16);
 int r=c().area==1?1:0;
 return Math.abs(cx-a.x)<=r&&Math.abs(cz-a.z)<=r&&(!c().verticalLimit||Math.abs(p.getY()-a.y)<=24);
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(!(killed instanceof Enemy))return;
 Config.Anchor a=anchor(p);a.kills++;
 if(a.kills>=c().killsToMove)a.movePending=true;
}
public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){
 Config.Anchor a=anchor(p);a.blocks++;
 if(a.blocks>=c().blocksToMove)a.movePending=true;
}
public static void tick(ServerPlayer p,PlayerTrack t){
 Config.Anchor a=anchor(p);ServerLevel l=p.level();long now=c().ticks;
 if(a.movePending&&p.onGround()&&!p.isInWater()&&!p.isInLava()){
  // If overdue, the player must still return before progress can move the area.
  if(a.overdue==0){mark(p,a,true);return;}
 }
 if(inside(p,a)){
  if(a.left||a.overdue>0){
   a.left=false;a.overdue=0;a.remaining=duration(p);
   sound(l,p.position(),SoundEvents.AMETHYST_BLOCK_CHIME,1.3f);
   ring(l,p.position(),1.5,dust(c().effectColor));
   overlay(p,"Returned to the safe area. Timer reset.");
   p.removeEffect(MobEffects.SLOWNESS);
   p.removeEffect(MobEffects.WEAKNESS);
   p.removeEffect(MobEffects.MINING_FATIGUE);
   if(a.movePending)mark(p,a,true);
  }else a.remaining=duration(p);
 }else{
  a.left=true;
  if(a.remaining>0){
   a.remaining--;
   if(a.remaining==0){
    a.overdue=1;
    sound(l,p.position(),SoundEvents.BELL_BLOCK,.6f);
    overlay(p,"Time is up! Return to the marked area.");
   }else if(a.remaining<=c().warning*20L&&a.remaining%100==0){
    sound(l,p.position(),SoundEvents.NOTE_BLOCK_BELL.value(),a.remaining<=200?1.5f:1f);
   }
  }else{
   a.overdue++;
   int stage=Logic.stage(a.overdue,c().penaltySeconds,intensity(p));
   int step=Math.max(20,(int)Math.round(c().penaltySeconds*20.0/Math.sqrt(intensity(p))));
   if(a.overdue==1||(a.overdue-1)%step==0){
    effect(p,MobEffects.SLOWNESS,step+20,Math.min(2,stage-1));
    effect(p,MobEffects.HUNGER,step+20,Math.min(2,stage-1));
    if(stage>=2)effect(p,MobEffects.WEAKNESS,step+20,Math.min(1,stage-2));
    if(stage>=3)effect(p,MobEffects.MINING_FATIGUE,step+20,0);
    if(stage>=4)hurt(p,(float)Math.min(8,2+(stage-4)*2));
    ring(l,p.position(),1.2,dust(c().dangerColor));
    sound(l,p.position(),SoundEvents.WARDEN_HEARTBEAT,.8f);
    overlay(p,"Overdue penalty "+stage+": return to the marked area!");
   }
   if(now%40==0&&stage>=2){
    for(Mob m:mobs(l,p.position(),16))if(!boss(m)){m.setTarget(p);m.getNavigation().moveTo(p,1.1);}
   }
  }
 }
 if(now%10==0){
  Vec3 ce=center(a);
  double dx=p.getX()-ce.x,dz=p.getZ()-ce.z;
  if(dx*dx+dz*dz<64*64)drawArea(l,p,a);
  if(c().guide&&a.left){
   Vec3 h=flat(p.position(),ce);
   int col=a.overdue>0?c().dangerColor:a.remaining<=c().warning*20L?c().warningColor:c().effectColor;
   Vec3 start=p.position().add(0,.3,0);
   for(int i=1;i<=5;i++){
    Vec3 v=start.add(h.scale(i*.7));
    particles(l,dust(col),v.x,v.y,v.z,1,.02);
   }
   Vec3 side=new Vec3(-h.z,0,h.x);
   Vec3 tip=start.add(h.scale(3.8));
   line(l,tip,tip.add(side.scale(.5)).subtract(h.scale(.5)),dust(col));
   line(l,tip,tip.subtract(side.scale(.5)).subtract(h.scale(.5)),dust(col));
  }
 }
}
static void drawArea(ServerLevel l,ServerPlayer p,Config.Anchor a){
 if(!c().particles)return;
 int r=c().area==1?1:0;
 double x0=(a.x-r)*16,x1=(a.x+r+1)*16,z0=(a.z-r)*16,z1=(a.z+r+1)*16;
 double y=Math.abs(p.getY()-a.y)<=12?p.getY()+.15:a.y+.15;
 ParticleOptions color=dust(c().effectColor);
 int n=24;
 for(int i=0;i<=n;i++){
  double f=(double)i/n,x=x0+(x1-x0)*f,z=z0+(z1-z0)*f;
  l.sendParticles(color,x,y,z0,1,0,0,0,0);
  l.sendParticles(color,x,y,z1,1,0,0,0,0);
  l.sendParticles(color,x0,y,z,1,0,0,0,0);
  l.sendParticles(color,x1,y,z,1,0,0,0,0);
 }
 Vec3 ce=center(a);
 for(int i=0;i<8;i++)l.sendParticles(color,ce.x,a.y+.5+i*.8,ce.z,1,.03,0,.03,0);
}
static String direction(ServerPlayer p,Config.Anchor a){
 double dx=center(a).x-p.getX(),dz=center(a).z-p.getZ();
 String ns=Math.abs(dz)>=1?(dz<0?"North":"South"):"";
 String ew=Math.abs(dx)>=1?(dx<0?"West":"East"):"";
 String s=ns+(ns.isEmpty()||ew.isEmpty()?"":"-")+ew;
 return s.isEmpty()?"Here":s;
}
public static void leave(UUID id){}
public static void clear(){}
public static void reset(){c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 Config.Anchor a=c().savedData.get(p.getUUID().toString());
 if(a==null)return List.of("Marking return area...");
 Vec3 ce=center(a);
 String first=inside(p,a)?"Safe area: timer is full":
  a.overdue>0?"OVERDUE - penalty "+Logic.stage(a.overdue,c().penaltySeconds,intensity(p)):"Return in "+time(a.remaining);
 double dist=Math.hypot(ce.x-p.getX(),ce.z-p.getZ());
 return List.of(first,"Area: X "+(int)Math.floor(ce.x)+" Z "+(int)Math.floor(ce.z)+" ("+(int)dist+" blocks "+direction(p,a)+")",
  "Moves after "+Math.max(0,c().killsToMove-a.kills)+" more kills or "+Math.max(0,c().blocksToMove-a.blocks)+" more blocks");
}

public static void init(){

}

public static void serverTick(MinecraftServer s){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void death(LivingEntity e,DamageSource source){}
public static void inactive(ServerPlayer p){}
public static void stop(){clear();}

}
