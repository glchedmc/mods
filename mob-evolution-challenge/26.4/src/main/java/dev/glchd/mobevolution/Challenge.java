package dev.glchd.mobevolution;
import dev.glchd.mobevolution.core.*;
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
import static dev.glchd.mobevolution.ChallengeMod.*;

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

static final class E{Mob mob;int stage;long seen,next;}
static final Map<UUID,E> evolved=new HashMap<>();
static final Map<UUID,String> last=new HashMap<>();
static final String[] ABILITIES={"Leaping","Armored and leaping","Fire trails, armor and leaping"};
static int stage(String id){return Logic.stage(c().savedData.getOrDefault(id,0),c().killsPerStage,c().maxStage);}
static boolean eligible(LivingEntity e){
 return e instanceof Mob&&!boss(e)&&(e instanceof Enemy||(c().includePassive&&e instanceof net.minecraft.world.entity.animal.Animal));
}
static String pretty(String id){
 String s=id.substring(id.indexOf(':')+1).replace('_',' ');
 return s.isEmpty()?s:Character.toUpperCase(s.charAt(0))+s.substring(1);
}
public static void kill(ServerPlayer p,LivingEntity killed){
 if(!eligible(killed))return;
 String id=entityId(killed);int before=stage(id);
 int cap=c().killsPerStage*c().maxStage;
 int n=Math.min(100000,c().savedData.getOrDefault(id,0)+1);
 c().savedData.put(id,n);last.put(p.getUUID(),id);
 int after=stage(id);
 if(after>before){
  overlay(p,pretty(id)+" evolved to stage "+after+"! "+ABILITIES[after-1]);
  ring(p.level(),killed.position(),2.5,dust(c().warningColor));
  sound(p.level(),p.position(),SoundEvents.RAVAGER_ROAR,1.2f);
  for(Mob m:p.level().getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(c().radius),m->m.isAlive()&&entityId(m).equals(id))){
   if(eligible(m))apply(p,m,after);
  }
 }
 save();
}
public static void tick(ServerPlayer p,PlayerTrack t){
 if(c().ticks%10!=0)return;
 ServerLevel l=p.level();double r=c().radius;
 for(Mob m:l.getEntitiesOfClass(Mob.class,p.getBoundingBox().inflate(r),m->m.isAlive()&&m.distanceToSqr(p)<=r*r)){
  E old=evolved.get(m.getUUID());
  int st=eligible(m)?stage(entityId(m)):0;
  if(st<=0){if(old!=null){release(old);evolved.remove(m.getUUID());}continue;}
  apply(p,m,st);
 }
}
static void apply(ServerPlayer p,Mob m,int stage){
 E e=evolved.get(m.getUUID());
 if(e==null){e=new E();e.mob=m;e.next=c().ticks+60;evolved.put(m.getUUID(),e);}
 float ratio=m.getHealth()/Math.max(1,m.getMaxHealth());
 boolean changed=e.stage!=stage;
 e.stage=stage;e.seen=c().ticks;
 double power=stage*intensity(p);
 modifier(m,Attributes.SCALE,"evolution_scale",c().grow?Math.min(.9,.15*stage):0,AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(m,Attributes.MAX_HEALTH,"evolution_health",Math.min(2,.2*power),AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 modifier(m,Attributes.MOVEMENT_SPEED,"evolution_speed",Math.min(.8,.08*power),AttributeModifier.Operation.ADD_MULTIPLIED_BASE);
 if(changed)m.setHealth(Math.max(1,Math.min(m.getMaxHealth(),ratio*m.getMaxHealth())));
 ServerLevel l=(ServerLevel)m.level();
 if(c().ticks%10==0)particles(l,dust(stage>=3?c().warningColor:c().effectColor),m.getX(),m.getY()+m.getBbHeight()+.25,m.getZ(),stage+1,.22);
 if(stage>=2)effect(m,MobEffects.RESISTANCE,25,0);
 if(stage>=3)effect(m,MobEffects.FIRE_RESISTANCE,25,0);
 if(c().ticks<e.next||m.isNoAi()||!m.hasLineOfSight(p))return;
 double dist=m.distanceTo(p);
 if(!(m instanceof Enemy)||dist>12)return;
 e.next=c().ticks+Logic.cooldown(c().abilitySeconds,intensity(p));
 Vec3 h=flat(m.position(),p.position());
 if(dist>2.5&&m.onGround()){
  launch(m,new Vec3(h.x*Math.min(.9,.3+dist*.05),.42,h.z*Math.min(.9,.3+dist*.05)));
  ring(l,m.position(),1,dust(c().effectColor));
 }
 if(stage>=2&&dist<4){
  double f=.55;
  launch(p,new Vec3(-h.x*f,.35,-h.z*f));
  ring(l,m.position(),3,dust(c().warningColor));
  sound(l,m.position(),SoundEvents.WIND_CHARGE_BURST.value(),1.1f);
 }
 if(stage>=3){
  particles(l,ParticleTypes.FLAME,m.getX(),m.getY()+1,m.getZ(),24,.6);
  line(l,m.position().add(0,1,0),p.position().add(0,1,0),ParticleTypes.FLAME);
  if(dist<=7)p.igniteForSeconds((float)Math.min(5,2+intensity(p)));
 }
}
static void release(E e){
 Mob m=e.mob;
 removeModifier(m,Attributes.SCALE,"evolution_scale");
 removeModifier(m,Attributes.MAX_HEALTH,"evolution_health");
 removeModifier(m,Attributes.MOVEMENT_SPEED,"evolution_speed");
 if(m.isAlive()&&m.getHealth()>m.getMaxHealth())m.setHealth(m.getMaxHealth());
}
public static void serverTick(MinecraftServer s){
 if(c().ticks%20==0){
  Iterator<E> it=evolved.values().iterator();
  while(it.hasNext()){E e=it.next();if(!e.mob.isAlive()||e.mob.isRemoved()||c().ticks-e.seen>100){release(e);it.remove();}}
 }
 if(c().decay&&c().ticks%1200==0){
  for(String k:new ArrayList<>(c().savedData.keySet())){
   int v=c().savedData.get(k)-1;if(v<=0)c().savedData.remove(k);else c().savedData.put(k,v);
  }
 }
}
public static void death(LivingEntity entity,DamageSource source){
 E e=evolved.remove(entity.getUUID());if(e!=null)release(e);
}
public static void leave(UUID id){last.remove(id);}
public static void stop(){for(E e:evolved.values())release(e);clear();}
public static void clear(){evolved.clear();last.clear();}
public static void reset(){stop();c().savedData.clear();}
public static List<String> hud(ServerPlayer p){
 List<String> out=new ArrayList<>();
 String id=last.get(p.getUUID());
 int total=0;for(String k:c().savedData.keySet())if(stage(k)>0)total++;
 out.add("Evolved species: "+total);
 if(id==null){out.add("Defeat a hostile mob to begin evolution");return out;}
 int n=c().savedData.getOrDefault(id,0),st=stage(id);
 out.add("Last defeated: "+pretty(id)+" - stage "+st+"/"+c().maxStage);
 out.add(st>=c().maxStage?"Fully evolved":"Next evolution: "+(n%c().killsPerStage)+"/"+c().killsPerStage+" kills");
 if(st>0)out.add(ABILITIES[st-1]);
 return out;
}

public static void init(){

}

public static void breakBlock(ServerPlayer p,BlockPos pos,BlockState state){}
public static boolean allowDamage(LivingEntity e,DamageSource source,float amount){return true;}
public static void damaged(LivingEntity e,DamageSource source,float amount){}
public static void inactive(ServerPlayer p){}

}
